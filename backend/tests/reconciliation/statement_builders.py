"""Synthetic bank statements for M10 tests.

Everything here is INVENTED: names, account numbers, phone numbers and amounts are made up. Only the column
structure follows the two real layouts described in the M10 spec (6.3); no real file was read or copied.
"""
from __future__ import annotations

import csv
import io
from dataclasses import dataclass
from typing import Any, Optional

import openpyxl

FAKE_ACCOUNT_MB = "9900112233445"
FAKE_ACCOUNT_VTB = "9988776655"


@dataclass
class Txn:
    time: str                     # text exactly as written in the file
    debit: int = 0
    credit: int = 0
    desc: str = "CK GIA LAP 0900000000"
    name: str = "NGUYEN VAN TEST"
    acct: str = "1234567890123"
    ref: Optional[str] = "FT000000000001"


def money(n: int) -> str:
    return f"{n:,}"


def default_mb_txns() -> list[Txn]:
    return [
        Txn("08/06/2026 09:30:00", credit=500_000, ref="FT26000000000001", desc="PTABCD2345 tien hang"),
        Txn("08/06/2026 10:00:00", debit=120_000, ref="FT26000000000002", desc="Thanh toan hoa don dien"),
        Txn("09/06/2026 08:15:30", credit=2_300_000, ref="FT26000000000003", desc="Khach A chuyen khoan"),
        Txn("10/06/2026 17:45:10", debit=700_000, ref="FT26000000000004", desc="Tra tien nha cung cap"),
    ]


def mb_grid(txns: Optional[list[Txn]] = None, opening: int = 1_000_000, account: Optional[str] = FAKE_ACCOUNT_MB,
            tamper_balance_row: Optional[int] = None, closing_delta: int = 0, totals_delta: int = 0,
            labeled_totals: bool = True, with_subheader: bool = True) -> list[list[Any]]:
    txns = default_mb_txns() if txns is None else txns
    grid: list[list[Any]] = [
        ["NGÂN HÀNG TMCP QUÂN ĐỘI"],
        ["SAO KÊ TÀI KHOẢN / Account Statement/Debit/Credit transaction"],
        ["Từ ngày/ From date: 08/06/2026", None, "Đến ngày/ To date: 10/06/2026"],
        [f"Tài khoản/ Account No: {account}" if account else "Tài khoản/ Account No:"],
        ["Tên chủ tài khoản: CONG TY TEST GIA LAP"],
        [f"Số dư đầu kỳ/ Opening Balance: {money(opening)} VND"],
        [],
        ["STT", "Ngày giao dịch", "Ngày hạch toán", "Số bút toán", "Phát sinh nợ", "Phát sinh có",
         "Số dư lũy kế", "Nội dung", "Tên đối ứng", "Tài khoản đối ứng", "Ngân hàng đối ứng"],
    ]
    if with_subheader:
        grid.append(["No", "Transaction Date", "Posting Date", "Reference No", "Debit", "Credit",
                     "Balance", "Description", "Counterparty", "Account", "Bank"])
    balance, total_debit, total_credit = opening, 0, 0
    for i, t in enumerate(txns, start=1):
        balance += t.credit - t.debit
        total_debit += t.debit
        total_credit += t.credit
        shown = balance + (777 if tamper_balance_row == i else 0)
        grid.append([i, t.time, t.time[:10], t.ref, money(t.debit) if t.debit else None,
                     money(t.credit) if t.credit else None, money(shown), t.desc, t.name, t.acct, "MB"])
    totals = [None, "Tổng phát sinh/ Total" if labeled_totals else None, None, None,
              money(total_debit + totals_delta), money(total_credit)]
    grid.append(totals)
    grid.append([f"Số dư cuối kỳ/ Closing Balance: {money(balance + closing_delta)} VND"])
    grid.append([])
    grid.append(["Người lập biểu", None, "Kiểm soát"])
    return grid


def default_vtb_txns() -> list[Txn]:
    return [
        Txn("30-09-2026 08:00:00", credit=250_000, ref="174C61001AAAAAAA", desc="Thu tien khach le"),
        Txn("01-10-2026 09:10:11", debit=50_000, ref="174C61001BBBBBBB", desc="Phi dich vu"),
        Txn("01-10-2026 09:10:11", debit=50_000, ref=None, desc="Phi thuong nien"),      # no code, balance kept
        Txn("01-10-2026 09:10:11", debit=50_000, ref=None, desc="Phi thuong nien"),      # identical twin
        Txn("05-10-2026 14:00:00", credit=1_000_000, ref="174C61001CCCCCCC", desc="PTWXYZ2345 thanh toan"),
    ]


def vtb_grid(txns: Optional[list[Txn]] = None, opening: int = 591_169, account: Optional[str] = FAKE_ACCOUNT_VTB,
             tamper_balance_row: Optional[int] = None, closing_delta: int = 0) -> list[list[Any]]:
    txns = default_vtb_txns() if txns is None else txns
    grid: list[list[Any]] = [
        ["NGÂN HÀNG TMCP CÔNG THƯƠNG VIỆT NAM"],
        ["SAO KÊ CHI TIẾT GIAO DỊCH"],
        [f"Tài khoản số: {account}" if account else "Tài khoản: (không có)"],
        ["Chủ tài khoản: CUA HANG TEST GIA LAP"],
        [],
        ["Ngày giao dịch", "Mã giao dịch", "Ghi Nợ", "Ghi Có", "Số dư cuối", "Tài khoản đối ứng",
         "Tên đối ứng", "Ngân hàng đối ứng", "Nội dung"],
        ["Transaction date", "Reference No", "Debit", "Credit", "Balance", "Account", "Name", "Bank", "Description"],
        ["Số dư đầu kỳ", None, None, None, money(opening)],
    ]
    balance, total_debit, total_credit = opening, 0, 0
    for i, t in enumerate(txns, start=1):
        balance += t.credit - t.debit
        total_debit += t.debit
        total_credit += t.credit
        shown = balance + (555 if tamper_balance_row == i else 0)
        grid.append([t.time, t.ref, money(t.debit) if t.debit else None, money(t.credit) if t.credit else None,
                     money(shown), t.acct, t.name, "VTB", t.desc])
    grid.append(["Số dư cuối kỳ", None, None, None, money(balance + closing_delta)])
    grid.append(["Doanh số phát sinh kỳ báo cáo", None, money(total_debit), money(total_credit)])
    grid.append([])
    grid.append(["Người lập", None, "Kiểm soát"])
    return grid


def generic_grid(txns: list[Txn], with_balance: bool = True, opening: int = 0) -> list[list[Any]]:
    head = ["Ngày giao dịch", "Ghi Nợ", "Ghi Có"] + (["Số dư"] if with_balance else []) + ["Nội dung", "Mã giao dịch"]
    grid: list[list[Any]] = [["Sao kê ngân hàng khác"], head]
    balance = opening
    for t in txns:
        balance += t.credit - t.debit
        row = [t.time, money(t.debit) if t.debit else None, money(t.credit) if t.credit else None]
        if with_balance:
            row.append(money(balance))
        row += [t.desc, t.ref]
        grid.append(row)
    return grid


def to_xlsx(grid: list[list[Any]]) -> bytes:
    wb = openpyxl.Workbook()
    ws = wb.active
    for row in grid:
        ws.append(row)
    buf = io.BytesIO()
    wb.save(buf)
    return buf.getvalue()


def to_csv(grid: list[list[Any]], delimiter: str = ",") -> bytes:
    buf = io.StringIO(newline="")
    writer = csv.writer(buf, delimiter=delimiter)
    for row in grid:
        writer.writerow(["" if c is None else c for c in row])
    return buf.getvalue().encode("utf-8")


def big_csv(n_rows: int) -> bytes:
    """n_rows data rows with a valid balance chain (generic layout, bank references present)."""
    txns = [Txn(f"01/01/2026 {i // 3600 % 24:02d}:{i // 60 % 60:02d}:{i % 60:02d}", credit=1000 + i,
                ref=f"REF{i:06d}", desc=f"gd {i}") for i in range(n_rows)]
    return to_csv(generic_grid(txns))
