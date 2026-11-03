"""Cell value parsing: money, date-times (Vietnam time), masking. Pure functions, no I/O."""
from __future__ import annotations

import re
import unicodedata
from datetime import date, datetime, time, timedelta, timezone
from decimal import Decimal, InvalidOperation
from typing import Any, Optional

from app.core.limits import MAX_MONEY_VND
from app.modules.reconciliation.statement.issues import RowIssue

VN_TZ = timezone(timedelta(hours=7))  # Asia/Ho_Chi_Minh has no DST; a fixed offset needs no tz database
NBSP = "\u00a0"  # no-break space: Excel exports use it as a thousands separator or padding

# Whitelisted date formats: token -> (full-match regex, strptime format). Checked per row (BR-M10-07).
DATE_FORMATS: dict[str, tuple[re.Pattern[str], str]] = {
    "dd/MM/yyyy HH:mm:ss": (re.compile(r"\d{2}/\d{2}/\d{4} \d{2}:\d{2}:\d{2}"), "%d/%m/%Y %H:%M:%S"),
    "dd-MM-yyyy HH:mm:ss": (re.compile(r"\d{2}-\d{2}-\d{4} \d{2}:\d{2}:\d{2}"), "%d-%m-%Y %H:%M:%S"),
    "dd/MM/yyyy": (re.compile(r"\d{2}/\d{2}/\d{4}"), "%d/%m/%Y"),
    "dd-MM-yyyy": (re.compile(r"\d{2}-\d{2}-\d{4}"), "%d-%m-%Y"),
    "yyyy-MM-dd HH:mm:ss": (re.compile(r"\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}"), "%Y-%m-%d %H:%M:%S"),
}


class MoneyError(ValueError):
    """`code` is a stable row-issue code: AMOUNT_INVALID, DECIMAL_AMOUNT (parse_money) or any code raised by an amount
    mode (NEGATIVE_AMOUNT, BOTH_SIDES_SET, NO_AMOUNT, DIRECTION_INVALID; see `amount_modes`)."""

    def __init__(self, code: str):
        super().__init__(code)
        self.code = code


def is_blank(cell: Any) -> bool:
    return cell is None or (isinstance(cell, str) and cell.strip() == "")


def clean_text(value: Any) -> str:
    """Trim and drop control / bidi characters (spec: control and bidi characters are rejected as text)."""
    if value is None:
        return ""
    text = str(value)
    text = "".join(" " if ch in "\r\n\t" else ch for ch in text
                   if ch in "\r\n\t" or unicodedata.category(ch) not in ("Cc", "Cf"))
    return re.sub(r" {2,}", " ", text).strip()


def normalize_source_code(value: Any) -> str:
    """The bank / administrator code of a transaction: `clean_text`, then every space removed ("" when blank).
    One function for statement rows (`normalize`) and manual entry (`manual`), so the same code typed either way is
    the same `source_transaction_id` and is seen as a duplicate (N-5)."""
    return clean_text(value).replace(" ", "")


RESERVED_SOURCE_PREFIXES = ("H:", "MANUAL-")


def is_reserved_source_code(code: Optional[str]) -> bool:
    """Prefixes the system generates itself (`H:<sha256>` for a statement row without a reference, `MANUAL-<id>` for a
    manual entry without a code). A code typed by a person or printed by a bank must not start with them, or it could
    be the same string as a generated id and be taken for a duplicate of an unrelated row (R3-09)."""
    return bool(code) and code.upper().startswith(RESERVED_SOURCE_PREFIXES)


def parse_datetime(cell: Any, formats: tuple[str, ...]) -> Optional[datetime]:
    """Cell -> timezone-aware UTC datetime, or None when it does not fit any allowed format.

    Text is read as Vietnam local time (+07). An Excel date cell (data_only=True) arrives as `datetime` and is
    treated the same way. Numbers (Excel serials) are not accepted.
    """
    if cell is None or isinstance(cell, bool):
        return None
    if isinstance(cell, datetime):
        local = cell if cell.tzinfo is not None else cell.replace(tzinfo=VN_TZ)
        return local.astimezone(timezone.utc)
    if isinstance(cell, date):
        if not any("HH" not in f for f in formats):
            return None
        return datetime.combine(cell, time.min, tzinfo=VN_TZ).astimezone(timezone.utc)
    if not isinstance(cell, str):
        return None
    text = cell.strip()
    for token in formats:
        pattern, fmt = DATE_FORMATS[token]
        if pattern.fullmatch(text):
            try:
                return datetime.strptime(text, fmt).replace(tzinfo=VN_TZ).astimezone(timezone.utc)
            except ValueError:
                return None
    return None


def vn_date(moment: datetime) -> date:
    return moment.astimezone(VN_TZ).date()


_CURRENCY_WORDS = re.compile(r"(vnd|vnđ|đ|₫)", re.IGNORECASE)


def parse_money(cell: Any, thousand_separator: str = ",") -> Optional[int]:
    """Cell -> signed integer VND, None when empty. Raises MoneyError(AMOUNT_INVALID | DECIMAL_AMOUNT).

    Text such as '1,409,651' (thousands ',', decimal '.') or '1.409.651' (thousands '.', decimal ',').
    A non-zero fraction is an error (BR-M10-06); '1,409,651.00' is accepted.
    """
    if cell is None:
        return None
    if isinstance(cell, bool):
        raise MoneyError(RowIssue.AMOUNT_INVALID)
    negative = False
    if isinstance(cell, (int, float, Decimal)):
        try:
            value = Decimal(cell) if isinstance(cell, (int, Decimal)) else Decimal(repr(cell))
        except InvalidOperation:
            raise MoneyError(RowIssue.AMOUNT_INVALID) from None
        if not value.is_finite():
            raise MoneyError(RowIssue.AMOUNT_INVALID)
    elif isinstance(cell, str):
        text = _CURRENCY_WORDS.sub("", cell).replace(" ", "").replace(NBSP, "")
        if text in ("", "-", "–"):
            return None
        if text.startswith("(") and text.endswith(")"):
            negative, text = True, text[1:-1]
        if text.startswith("-"):
            negative, text = not negative, text[1:]
        elif text.startswith("+"):
            text = text[1:]
        sep = re.escape(thousand_separator)
        dec = re.escape("." if thousand_separator == "," else ",")
        match = re.fullmatch(rf"(\d{{1,3}}(?:{sep}\d{{3}})+|\d+)(?:{dec}(\d+))?", text)
        if match is None:
            raise MoneyError(RowIssue.AMOUNT_INVALID)
        whole = match.group(1).replace(thousand_separator, "")
        value = Decimal(whole + ("." + match.group(2) if match.group(2) else ""))
    else:
        raise MoneyError(RowIssue.AMOUNT_INVALID)
    if value != value.to_integral_value():
        raise MoneyError(RowIssue.DECIMAL_AMOUNT)
    number = int(value)
    if negative:
        number = -number
    if abs(number) > MAX_MONEY_VND:
        raise MoneyError(RowIssue.AMOUNT_INVALID)
    return number


_NUMBER_TOKEN = re.compile(r"-?\d[\d.,]*")


def last_number_token(text: str) -> Optional[str]:
    """Last number-like token in a label sentence ("Opening Balance: 1,409,651 VND" -> "1,409,651")."""
    tokens = _NUMBER_TOKEN.findall(text)
    return tokens[-1].rstrip(".,") if tokens else None


def mask_account(raw: Any) -> Optional[str]:
    """Counterparty account kept only as '******1234' (ADR 4.1; fewer than 4 digits -> '****' + digits).
    The full number never leaves this function."""
    if raw is None:
        return None
    digits = re.sub(r"\D", "", str(raw))
    if not digits:
        return None
    return "******" + digits[-4:] if len(digits) >= 4 else "****" + digits
