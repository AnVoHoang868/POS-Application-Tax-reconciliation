"""StatementDraft rows -> NormalizedRow (ADR-M10-0001 section 4.1): money, direction, time (+07 -> UTC), masking.

`issues` are stable `RowIssue` codes (see `issues`); a cell value is never copied into an issue. The counterparty
account number is masked here, so the full number does not travel beyond this module.
"""
from __future__ import annotations

from dataclasses import dataclass, field
from datetime import datetime
from typing import Any, Optional

from app.modules.reconciliation.statement.amount_modes import AMOUNT_MODES
from app.modules.reconciliation.statement.engine import DraftRow, StatementDraft
from app.modules.reconciliation.statement.issues import RowIssue
from app.modules.reconciliation.statement.profiles.base import BankProfile, Field, TxnType
from app.modules.reconciliation.statement.reader import MAX_CELL_CHARS
from app.modules.reconciliation.statement.values import (
    MoneyError, clean_text, is_blank, mask_account, normalize_source_code, parse_datetime, parse_money,
)

MAX_DESCRIPTION_CHARS = 1000
MAX_NAME_CHARS = 255
MAX_SOURCE_CODE_CHARS = 255


@dataclass(frozen=True)
class Money:
    """Usable money of a row; present even when other parts of the row are invalid, so the balance chain and the
    totals can still be checked."""
    amount: int                      # > 0
    txn_type: TxnType
    balance_after_txn: Optional[int]

    @property
    def signed(self) -> int:
        return self.amount if self.txn_type is TxnType.CREDIT else -self.amount


@dataclass(frozen=True)
class NormalizedTxn:
    row_number: int
    transaction_time: datetime       # UTC, timezone-aware
    amount: int
    transaction_type: TxnType
    balance_after_txn: Optional[int]
    description: str
    counterparty_name: Optional[str]
    counterparty_account_masked: Optional[str]
    source_code: Optional[str]       # bank reference when the file has one


@dataclass
class NormalizedRow:
    row_number: int
    issues: list[RowIssue] = field(default_factory=list)
    money: Optional[Money] = None    # None = amount / direction / balance unreadable: rejects the file in `integrity`
    txn: Optional[NormalizedTxn] = None
    # set by dedup
    source_transaction_id: Optional[str] = None
    in_file_duplicate: bool = False


def _issue(row: NormalizedRow, code: RowIssue) -> None:
    if code not in row.issues:
        row.issues.append(code)


def _text_cell(row: NormalizedRow, cell: Any, limit: int) -> str:
    """Cleaned text; > MAX_CELL_CHARS in the raw cell or > limit after cleaning flags TOO_LONG."""
    if isinstance(cell, str) and len(cell) > MAX_CELL_CHARS:
        _issue(row, RowIssue.TOO_LONG)
    text = clean_text(cell)
    if len(text) > limit:
        _issue(row, RowIssue.TOO_LONG)
    return text


def _money_of(row: NormalizedRow, cells: dict[Field, Any], profile: BankProfile) -> Optional[Money]:
    try:
        amount, txn_type = AMOUNT_MODES[profile.amount_mode].read(cells, profile)
    except MoneyError as exc:
        _issue(row, RowIssue(exc.code))
        return None
    try:
        balance = parse_money(cells.get(Field.BALANCE), profile.thousand_separator)
    except MoneyError:
        _issue(row, RowIssue.BALANCE_INVALID)
        return None
    return Money(amount=amount, txn_type=txn_type, balance_after_txn=balance)


def normalize_row(draft_row: DraftRow, profile: BankProfile) -> NormalizedRow:
    cells = draft_row.cells
    row = NormalizedRow(row_number=draft_row.row_no)
    row.money = _money_of(row, cells, profile)
    moment = parse_datetime(cells.get(Field.DATE), profile.date_formats)
    if moment is None:
        _issue(row, RowIssue.DATE_INVALID)
    description = _text_cell(row, cells.get(Field.CONTENT), MAX_DESCRIPTION_CHARS)
    name = _text_cell(row, cells.get(Field.COUNTERPARTY_NAME), MAX_NAME_CHARS) or None
    code = normalize_source_code(_text_cell(row, cells.get(Field.SOURCE_ID), MAX_SOURCE_CODE_CHARS)) or None
    masked = None if is_blank(cells.get(Field.COUNTERPARTY_ACCOUNT)) else mask_account(
        cells.get(Field.COUNTERPARTY_ACCOUNT))
    if not row.issues and row.money is not None and moment is not None:
        row.txn = NormalizedTxn(
            row_number=row.row_number, transaction_time=moment, amount=row.money.amount,
            transaction_type=row.money.txn_type, balance_after_txn=row.money.balance_after_txn,
            description=description, counterparty_name=name, counterparty_account_masked=masked, source_code=code,
        )
    return row


def normalize(draft: StatementDraft) -> list[NormalizedRow]:
    return [normalize_row(r, draft.profile) for r in draft.rows]
