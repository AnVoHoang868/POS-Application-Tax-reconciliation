"""Declarative bank profile (ADR-M10-0001 D-01, section 4.2).

A profile is DATA: frozen dataclasses, no functions. One shared engine (`statement.engine`) interprets it.
Adding a bank = adding one file here plus an anonymised fixture and tests; the engine is not touched.
All label strings are stored already folded (accents removed, lower case, single spaces, see `fold`).
"""
from __future__ import annotations

import enum
import re
import unicodedata
from dataclasses import dataclass, field
from typing import Optional

from app.db.enum import BankTxnType

TxnType = BankTxnType      # one definition of the transaction direction (W-1); values unchanged

DEFAULT_HEADER_SCAN_ROWS = 100   # rows searched for the header row
DEFAULT_SUBHEADER_WINDOW = 3     # a bilingual second header line sits at most this many rows below the header
DEFAULT_SUBHEADER_MIN_TOKENS = 2 # ... and carries at least this many English tokens


def fold(value: object) -> str:
    """Accent-free, lower-case, single-spaced text used for every label comparison."""
    text = "" if value is None else str(value)
    text = unicodedata.normalize("NFD", text.replace("đ", "d").replace("Đ", "D"))
    text = "".join(ch for ch in text if unicodedata.category(ch) != "Mn")
    return re.sub(r"\s+", " ", text).strip().lower()


class Field(str, enum.Enum):
    DATE = "date"
    DEBIT = "debit"
    CREDIT = "credit"
    AMOUNT = "amount"            # SIGNED / AMOUNT_WITH_DIRECTION modes
    DIRECTION = "direction"      # AMOUNT_WITH_DIRECTION mode
    BALANCE = "balance"
    CONTENT = "content"
    SOURCE_ID = "source_id"
    COUNTERPARTY_NAME = "counterparty_name"
    COUNTERPARTY_ACCOUNT = "counterparty_account"


class AmountMode(str, enum.Enum):
    DEBIT_CREDIT_COLUMNS = "DEBIT_CREDIT_COLUMNS"
    SIGNED = "SIGNED"                              # one column, negative = DEBIT (no real sample yet)
    AMOUNT_WITH_DIRECTION = "AMOUNT_WITH_DIRECTION"  # amount column + direction column (no real sample yet)


class ValuePlace(str, enum.Enum):
    SAME_CELL_REGEX = "SAME_CELL_REGEX"      # "Opening Balance: 1,409,651 VND" in the label cell itself
    COLUMN_OF_SAME_ROW = "COLUMN_OF_SAME_ROW"  # label in column A, value in the balance column of that row


@dataclass(frozen=True)
class LabelRule:
    """Find a row by label (folded substring, any cell) and read a value relative to it."""
    labels: tuple[str, ...]
    place: ValuePlace = ValuePlace.SAME_CELL_REGEX
    column_field: Optional[Field] = None     # for COLUMN_OF_SAME_ROW: which standard column holds the value


@dataclass(frozen=True)
class AccountNumberRule:
    """Regex over the folded text of one pre-header row; group 1 is the digits of the account number."""
    pattern: str


@dataclass(frozen=True)
class HeaderSpec:
    required: tuple[Field, ...]
    max_scan_rows: int = DEFAULT_HEADER_SCAN_ROWS
    # English sub-header rows within `subheader_window` rows below a bilingual header are skipped when they hold
    # >= `subheader_min_tokens` of these folded tokens
    subheader_tokens: tuple[str, ...] = ()
    subheader_window: int = DEFAULT_SUBHEADER_WINDOW
    subheader_min_tokens: int = DEFAULT_SUBHEADER_MIN_TOKENS


@dataclass(frozen=True)
class BankProfile:
    code: str                                   # "MB", "VIETINBANK", "GENERIC"
    provider: str                               # stored in bank_transactions.provider
    signatures: tuple[str, ...]                 # folded strings that must ALL appear in the first 30 rows
    header: HeaderSpec
    # standard field -> accepted folded header labels: substring match, or a whole-cell match when the alias starts
    # with "=" (used for short labels such as "=no", "=co")
    columns: dict[Field, tuple[str, ...]]
    amount_mode: AmountMode
    date_formats: tuple[str, ...]               # whitelisted tokens, see `values.DATE_FORMATS`
    thousand_separator: str                     # "," or "."
    direction_values: dict[str, TxnType] = field(default_factory=dict)
    account_number: Optional[AccountNumberRule] = None
    opening_balance: Optional[LabelRule] = None
    closing_balance: Optional[LabelRule] = None
    totals_row: Optional[LabelRule] = None
    footer_stop: tuple[str, ...] = ()
