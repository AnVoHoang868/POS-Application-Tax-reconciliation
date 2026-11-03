"""Amount modes as a lookup table (ADR-M10-0001 4.2: the set of modes is closed, three values).

Each `AmountModeSpec` says which standard columns the header must offer (`header_fields`), which of them hold money
(`money_fields`, used to tell data rows from note rows) and how one row's cells become `(amount, direction)`.
`read` raises `MoneyError` with a stable row-issue code (AMOUNT_INVALID, DECIMAL_AMOUNT, NEGATIVE_AMOUNT,
BOTH_SIDES_SET, NO_AMOUNT, DIRECTION_INVALID); it never copies a cell value into the error.

NEGATIVE_AMOUNT: a negative number in a debit / credit column (or in the amount column of the direction mode) is NOT
read as its absolute value. Banks differ on what a negative debit means (a reversal?), so guessing could flip the
sign of a real transaction; use the SIGNED mode (one column, negative = DEBIT) when the file really is signed.
"""
from __future__ import annotations

from dataclasses import dataclass
from typing import Any, Callable

from app.modules.reconciliation.statement.profiles.base import AmountMode, BankProfile, Field, TxnType, fold
from app.modules.reconciliation.statement.issues import RowIssue
from app.modules.reconciliation.statement.values import MoneyError, parse_money

Cells = dict[Field, Any]
AmountReader = Callable[[Cells, BankProfile], tuple[int, TxnType]]


@dataclass(frozen=True)
class AmountModeSpec:
    header_fields: tuple[Field, ...]
    read: AmountReader

    @property
    def money_fields(self) -> tuple[Field, ...]:
        return tuple(f for f in self.header_fields if f is not Field.DIRECTION)


def _read_debit_credit(cells: Cells, profile: BankProfile) -> tuple[int, TxnType]:
    sep = profile.thousand_separator
    debit = parse_money(cells.get(Field.DEBIT), sep) or 0
    credit = parse_money(cells.get(Field.CREDIT), sep) or 0
    if debit < 0 or credit < 0:
        raise MoneyError(RowIssue.NEGATIVE_AMOUNT)
    if debit and credit:
        raise MoneyError(RowIssue.BOTH_SIDES_SET)
    if not debit and not credit:
        raise MoneyError(RowIssue.NO_AMOUNT)
    return (credit, TxnType.CREDIT) if credit else (debit, TxnType.DEBIT)


def _read_signed(cells: Cells, profile: BankProfile) -> tuple[int, TxnType]:
    value = parse_money(cells.get(Field.AMOUNT), profile.thousand_separator)
    if not value:
        raise MoneyError(RowIssue.NO_AMOUNT)
    return (value, TxnType.CREDIT) if value > 0 else (-value, TxnType.DEBIT)


def _read_amount_with_direction(cells: Cells, profile: BankProfile) -> tuple[int, TxnType]:
    value = parse_money(cells.get(Field.AMOUNT), profile.thousand_separator)
    if not value:
        raise MoneyError(RowIssue.NO_AMOUNT)
    if value < 0:
        raise MoneyError(RowIssue.NEGATIVE_AMOUNT)
    txn_type = profile.direction_values.get(fold(cells.get(Field.DIRECTION)))
    if txn_type is None:
        raise MoneyError(RowIssue.DIRECTION_INVALID)
    return value, txn_type


AMOUNT_MODES: dict[AmountMode, AmountModeSpec] = {
    AmountMode.DEBIT_CREDIT_COLUMNS: AmountModeSpec((Field.DEBIT, Field.CREDIT), _read_debit_credit),
    AmountMode.SIGNED: AmountModeSpec((Field.AMOUNT,), _read_signed),
    AmountMode.AMOUNT_WITH_DIRECTION: AmountModeSpec((Field.AMOUNT, Field.DIRECTION), _read_amount_with_direction),
}
