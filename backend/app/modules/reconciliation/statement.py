"""Bank statement reader (M10-R1..R4): xlsx / csv bytes -> normalized rows. Pure, no database."""
from __future__ import annotations

import csv
import hashlib
import io
import re
import unicodedata
import zipfile
from collections import Counter
from dataclasses import dataclass
from datetime import date, datetime, timezone
from decimal import Decimal
from typing import Any, Optional

from app.core.errors import AppError
from app.core.limits import MAX_MONEY_VND
from app.db.enum import BankTxnType
from app.modules.reconciliation.schemas import MAX_COLUMNS, ColumnMapping
from app.services.ledger import VN_TZ

MAX_FILE_BYTES = 5 * 1024 * 1024  # [NHÁP] M10-R1
MAX_ROWS = 5000  # [NHÁP] M10-R1
MAX_UNZIPPED_BYTES = 100 * 1024 * 1024  # an xlsx is a zip: refuse decompression bombs
MAX_SHEET_ROWS = 200_000  # stop walking a sheet that is mostly empty rows
HEADER_SCAN_ROWS = 40
PREVIEW_ROWS = 15

Grid = list[tuple[int, list[Any]]]  # (row number in the file from 1, cells); empty rows are left out

# Header words, already normalized (lowercase, no diacritics). Order matters: a column goes to the first
# field that claims it, so "so tien ghi co" becomes credit before the generic "so tien" (amount) can take it.
# shortcut: one generic alias table instead of per-bank templates; add templates once real sample files exist.
_ALIASES: tuple[tuple[str, tuple[str, ...]], ...] = (
    ("credit", ("ghi co", "phat sinh co", "tien vao", "so tien nhan", "credit", "co")),
    ("debit", ("ghi no", "phat sinh no", "tien ra", "so tien chuyen", "debit", "no")),
    ("balance", ("so du", "balance")),
    ("reference", ("so tham chieu", "ma giao dich", "ma gd", "so giao dich", "so gd", "so but toan", "so chung tu",
                   "so ct", "reference", "ref", "transaction id")),
    ("date", ("ngay giao dich", "ngay gd", "ngay hieu luc", "transaction date", "ngay", "date")),
    ("description", ("noi dung", "dien giai", "mo ta", "description", "details", "remark", "content")),
    ("amount", ("so tien", "amount")),
)
# A bare "no" / "co" is only the Vietnamese "Nợ" / "Có" (debit / credit): the English header "No." (row number) folds
# to the same letters and must not become the debit column.
_BARE_VIETNAMESE = {"no": "nợ", "co": "có"}
_DATE_FORMATS = (
    "%d/%m/%Y %H:%M:%S", "%d/%m/%Y %H:%M", "%d/%m/%Y", "%d-%m-%Y %H:%M:%S", "%d-%m-%Y %H:%M", "%d-%m-%Y",
    "%Y-%m-%d %H:%M:%S", "%Y-%m-%d %H:%M", "%Y-%m-%d", "%Y-%m-%dT%H:%M:%S",
)
_MONEY = re.compile(r"^([+-]?)(\d{1,3}(?:[.,]\d{3})+|\d+)(?:[.,](\d{1,2}))?$")


@dataclass
class StatementRow:
    row: int
    transaction_time: datetime  # UTC
    transaction_type: str
    amount: int  # always positive
    description: Optional[str]
    balance: Optional[int]
    reference: Optional[str]
    source_transaction_id: str = ""


def invalid_file(reason: str, message: str) -> AppError:
    return AppError("IMPORT_FILE_INVALID", message, 422, {"reason": reason})


def fold(text: str) -> str:
    """Lowercase without Vietnamese diacritics; every run of other characters becomes one space."""
    plain = unicodedata.normalize("NFD", text.lower().replace("đ", "d"))
    plain = "".join(ch for ch in plain if unicodedata.category(ch) != "Mn")
    return re.sub(r"[^a-z0-9]+", " ", plain).strip()


# --------------------------------------------------------------------------------------------- reading
def read_table(content: bytes, filename: str) -> Grid:
    name = filename.lower()
    if name.endswith(".xlsx"):
        return _read_xlsx(content)
    if name.endswith(".csv"):
        return _read_csv(content)
    raise invalid_file("UNSUPPORTED_TYPE", "Chỉ nhận tệp sao kê .xlsx hoặc .csv.")


def _keep(grid: Grid, row_no: int, cells: list[Any]) -> None:
    if any(c is not None and str(c).strip() != "" for c in cells):
        if len(grid) >= MAX_ROWS + HEADER_SCAN_ROWS:
            raise invalid_file("TOO_MANY_ROWS", f"Tệp sao kê vượt quá {MAX_ROWS} dòng.")
        grid.append((row_no, cells))


def _read_xlsx(content: bytes) -> Grid:
    from openpyxl import load_workbook  # imported here so the app still starts where openpyxl is not installed yet

    try:
        with zipfile.ZipFile(io.BytesIO(content)) as archive:
            if sum(info.file_size for info in archive.infolist()) > MAX_UNZIPPED_BYTES:
                raise invalid_file("TOO_LARGE_UNZIPPED", "Tệp sao kê quá lớn sau khi giải nén.")
        workbook = load_workbook(io.BytesIO(content), read_only=True, data_only=True)
        grid: Grid = []
        for row_no, cells in enumerate(workbook.worksheets[0].iter_rows(values_only=True, max_col=MAX_COLUMNS), 1):
            if row_no > MAX_SHEET_ROWS:
                break
            _keep(grid, row_no, list(cells))
        return grid
    except AppError:
        raise
    except Exception:
        raise invalid_file("UNREADABLE", "Không đọc được tệp Excel. Hãy tải lại sao kê dạng .xlsx từ ngân hàng.")


def _read_csv(content: bytes) -> Grid:
    try:
        text = content.decode("utf-8-sig")
    except UnicodeDecodeError:
        raise invalid_file("ENCODING", "Tệp CSV phải dùng bảng mã UTF-8.")
    try:
        dialect = csv.Sniffer().sniff(text[:4096], delimiters=",;\t|")
    except csv.Error:
        dialect = csv.excel
    grid: Grid = []
    try:
        for row_no, cells in enumerate(csv.reader(io.StringIO(text), dialect), 1):
            _keep(grid, row_no, cells[:MAX_COLUMNS])
    except csv.Error:
        raise invalid_file("UNREADABLE", "Không đọc được tệp CSV.")
    return grid


def preview(grid: Grid) -> list[dict]:
    """First rows as text, for the column picker shown when the columns cannot be detected."""
    return [{"row": row_no, "cells": [("" if c is None else str(c))[:80] for c in cells]}
            for row_no, cells in grid[:PREVIEW_ROWS]]


# --------------------------------------------------------------------------------------------- columns
def _header_has(raw: str, folded: str, alias: str) -> bool:
    if not re.search(rf"\b{alias}\b", folded):
        return False
    bare = _BARE_VIETNAMESE.get(alias)
    return bare is None or bare in unicodedata.normalize("NFC", raw.lower())


def detect_mapping(grid: Grid) -> Optional[ColumnMapping]:
    """Find the header row and its columns by well-known header words; None when not sure."""
    for row_no, cells in grid[:HEADER_SCAN_ROWS]:
        raws = ["" if c is None else str(c) for c in cells]
        headers = [fold(raw) for raw in raws]
        found: dict[str, int] = {}
        for field, aliases in _ALIASES:
            for index, header in enumerate(headers):
                if index not in found.values() and any(_header_has(raws[index], header, a) for a in aliases):
                    found[field] = index
                    break
        if "date" in found and "description" in found and ("credit" in found or "amount" in found):
            return ColumnMapping(header_row=row_no, **found)
    return None


# --------------------------------------------------------------------------------------------- rows
def _cell(cells: list[Any], index: Optional[int]) -> Any:
    if index is None or index >= len(cells):
        return None
    value = cells[index]
    return None if isinstance(value, str) and value.strip() == "" else value


def _parse_time(value: Any) -> datetime:
    if isinstance(value, datetime):
        moment = value
    elif isinstance(value, date):
        moment = datetime(value.year, value.month, value.day)
    else:
        text = " ".join(str(value).split())
        for fmt in _DATE_FORMATS:
            try:
                moment = datetime.strptime(text, fmt)
                break
            except ValueError:
                continue
        else:
            raise ValueError("date")
    if moment.tzinfo is None:  # statements print Vietnam local time
        moment = moment.replace(tzinfo=VN_TZ)
    try:
        return moment.astimezone(timezone.utc)
    except OverflowError:
        raise ValueError("date")


def _parse_money(value: Any) -> Optional[int]:
    """Whole VND from a cell: 1234567, "1.234.567", "1,234,567.00", "-200.000 VND". None for an empty cell."""
    if value is None or isinstance(value, bool):
        return None
    if isinstance(value, (int, float, Decimal)):
        number = Decimal(str(value))
        if number != number.to_integral_value():
            raise ValueError("amount")
        amount = int(number)
    else:
        text = re.sub(r"(?i)vnd|đ|\s", "", str(value)).replace(" ", "")
        if text in ("", "-"):
            return None
        match = _MONEY.match(text)
        if match is None or (match.group(3) or "0").strip("0"):
            raise ValueError("amount")
        amount = int(re.sub(r"[.,]", "", match.group(2)))
        if match.group(1) == "-":
            amount = -amount
    if abs(amount) > MAX_MONEY_VND:
        raise ValueError("amount")
    return amount


def _parse_row(row_no: int, cells: list[Any], mapping: ColumnMapping) -> StatementRow:
    moment = _parse_time(_cell(cells, mapping.date))
    credit = _parse_money(_cell(cells, mapping.credit)) or 0
    debit = _parse_money(_cell(cells, mapping.debit)) or 0
    signed = _parse_money(_cell(cells, mapping.amount)) or 0
    if credit and debit:
        raise ValueError("amount")
    signed = abs(credit) - abs(debit) if (credit or debit) else signed
    if signed == 0:
        raise ValueError("amount")
    text = _cell(cells, mapping.description)
    reference = _cell(cells, mapping.reference)
    try:
        balance = _parse_money(_cell(cells, mapping.balance))
    except ValueError:
        balance = None  # the balance is only a reference figure
    return StatementRow(
        row=row_no, transaction_time=moment, amount=abs(signed),
        transaction_type=(BankTxnType.CREDIT if signed > 0 else BankTxnType.DEBIT).value,
        description=" ".join(str(text).split())[:1000] if text is not None else None, balance=balance,
        reference=str(reference).strip()[:200] if reference is not None else None,
    )


def parse_rows(grid: Grid, mapping: ColumnMapping) -> tuple[list[StatementRow], list[dict]]:
    """
    Rows after the header, oldest first. A row with an empty date cell is not a transaction (totals, notes)
    and is skipped; a row with a date but a bad date or amount is reported in the second list.
    """
    rows: list[StatementRow] = []
    invalid: list[dict] = []
    for row_no, cells in grid:
        if row_no <= mapping.header_row or _cell(cells, mapping.date) is None:
            continue
        try:
            rows.append(_parse_row(row_no, cells, mapping))
        except ValueError as exc:
            invalid.append({"row": row_no, "reason": "DATE_INVALID" if str(exc) == "date" else "AMOUNT_INVALID"})
    if len(rows) > MAX_ROWS:
        raise invalid_file("TOO_MANY_ROWS", f"Tệp sao kê vượt quá {MAX_ROWS} dòng.")
    # Banking apps usually export newest first.
    # shortcut: a date-only statement covering a single day gives no hint and is read as oldest first.
    if rows and rows[0].transaction_time > rows[-1].transaction_time:
        rows.reverse()
    _assign_source_ids(rows)
    return rows, invalid


def _assign_source_ids(rows: list[StatementRow]) -> None:
    """
    Stable id of a line for de-duplication (M10-R4): the bank's reference when there is one, else a hash of the
    line. Lines that are identical inside one file get "#2", "#3"... so none of them is lost.
    """
    seen: Counter[str] = Counter()
    for row in rows:
        if row.reference:
            base = f"R:{row.reference}"
        else:
            parts = (row.transaction_time.isoformat(), row.transaction_type, str(row.amount),
                     "" if row.balance is None else str(row.balance), fold(row.description or ""))
            base = "H:" + hashlib.sha256("|".join(parts).encode()).hexdigest()
        seen[base] += 1
        row.source_transaction_id = base if seen[base] == 1 else f"{base}#{seen[base]}"
