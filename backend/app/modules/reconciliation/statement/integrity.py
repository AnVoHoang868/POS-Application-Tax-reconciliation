"""Integrity checks that reject the WHOLE file (BR-M10-03, 09, 10, 11; Q-M10-02).

* every data row must have readable money (amount, direction, balance). A row whose money cannot be read makes the
  period sums and the balance chain impossible to verify, so the file is rejected with `IMPORT_FILE_INVALID`
  (`reason = ROW_MONEY_UNREADABLE`, `rows = [{row, reason}]`, never cell contents). Format errors that do not touch
  money (DATE_INVALID, TOO_LONG, ...) keep the row in `invalid_rows` because its money still feeds the checks below;
  the row is dropped from the import but never silently re-anchors the chain;
* account number in the file must equal the selected account's number (digits compared);
* balance chain: balance_i = balance_(i-1) + credit_i - debit_i, starting from the opening balance when the file has
  one; the first row that breaks the chain is reported;
* period total: opening + sum(credit) - sum(debit) = closing, the last balance = closing, and the sums equal the
  file's totals row.

`BalanceCheck.PASSED` = at least one comparison was made and all held; `SKIPPED` = nothing could be compared
(no balance column, no opening / closing / totals). Check names in error details: ACCOUNT, CHAIN, CLOSING_TOTAL,
END_BALANCE, TOTALS_ROW.
"""
from __future__ import annotations

import re
from dataclasses import dataclass
from enum import StrEnum
from typing import Optional

from app.modules.reconciliation.statement.engine import StatementDraft
from app.modules.reconciliation.statement.errors import account_mismatch, balance_mismatch, file_invalid
from app.modules.reconciliation.statement.normalize import NormalizedRow
from app.modules.reconciliation.statement.profiles.base import TxnType

MAX_REPORTED_BAD_ROWS = 20


class BalanceCheck(StrEnum):
    PASSED = "PASSED"
    SKIPPED = "SKIPPED"


@dataclass(frozen=True)
class IntegrityResult:
    balance_check: BalanceCheck
    opening_balance: Optional[int]
    closing_balance: Optional[int]
    statement_end_balance: Optional[int]     # balance of the last row that has one
    account_number_in_file: bool


@dataclass(frozen=True)
class _Walk:
    sum_credit: int
    sum_debit: int
    end_balance: Optional[int]
    comparisons: int


def digits_only(value: Optional[str]) -> str:
    return re.sub(r"\D", "", value or "")


def check_account_number(draft: StatementDraft, account_number: Optional[str]) -> bool:
    """True when the file carries an account number (and it matches). False = not in file (warning only).
    Raises IMPORT_ACCOUNT_MISMATCH when it differs, or when the selected account has no number to compare."""
    if draft.account_number is None:
        return False
    if digits_only(draft.account_number) != digits_only(account_number) or not digits_only(account_number):
        raise account_mismatch()
    return True


def _reject_unreadable_money(rows: list[NormalizedRow]) -> None:
    bad = [r for r in rows if r.money is None]
    if bad:
        raise file_invalid(
            "ROW_MONEY_UNREADABLE",
            rows=[{"row": r.row_number, "reason": r.issues[0]} for r in bad[:MAX_REPORTED_BAD_ROWS]],
            total_bad_rows=len(bad),
        )


def _walk_chain(draft: StatementDraft, rows: list[NormalizedRow]) -> _Walk:
    """Sum the period and verify the running balance row by row (every row has readable money here)."""
    running: Optional[int] = draft.opening_balance
    comparisons = 0
    sum_credit = sum_debit = 0
    end_balance: Optional[int] = None
    for row in rows:
        money = row.money
        if money is None:  # unreachable: _reject_unreadable_money ran first
            raise RuntimeError("row money must be readable here")
        if money.txn_type is TxnType.CREDIT:
            sum_credit += money.amount
        else:
            sum_debit += money.amount
        if running is not None:
            running += money.signed
        if money.balance_after_txn is not None:
            if running is not None:
                comparisons += 1
                if running != money.balance_after_txn:
                    raise balance_mismatch("CHAIN", row=row.row_number, expected=running,
                                           actual=money.balance_after_txn)
            running = money.balance_after_txn
            end_balance = money.balance_after_txn
    return _Walk(sum_credit, sum_debit, end_balance, comparisons)


def _check_period(draft: StatementDraft, walk: _Walk) -> int:
    """Period total, last balance and totals row. Returns how many comparisons were made."""
    checks = 0
    if draft.opening_balance is not None and draft.closing_balance is not None:
        checks += 1
        expected = draft.opening_balance + walk.sum_credit - walk.sum_debit
        if expected != draft.closing_balance:
            raise balance_mismatch("CLOSING_TOTAL", expected=expected, actual=draft.closing_balance)
    if draft.closing_balance is not None and walk.end_balance is not None:
        checks += 1
        if walk.end_balance != draft.closing_balance:
            raise balance_mismatch("END_BALANCE", expected=draft.closing_balance, actual=walk.end_balance)
    if draft.total_debit is not None and draft.total_credit is not None:
        checks += 1
        if walk.sum_debit != draft.total_debit:
            raise balance_mismatch("TOTALS_ROW", expected=draft.total_debit, actual=walk.sum_debit)
        if walk.sum_credit != draft.total_credit:
            raise balance_mismatch("TOTALS_ROW", expected=draft.total_credit, actual=walk.sum_credit)
    return checks


def _status(checks: int) -> BalanceCheck:
    return BalanceCheck.PASSED if checks > 0 else BalanceCheck.SKIPPED


def check_balances(draft: StatementDraft, rows: list[NormalizedRow]) -> IntegrityResult:
    _reject_unreadable_money(rows)
    walk = _walk_chain(draft, rows)
    checks = walk.comparisons + _check_period(draft, walk)
    return IntegrityResult(
        balance_check=_status(checks), opening_balance=draft.opening_balance,
        closing_balance=draft.closing_balance, statement_end_balance=walk.end_balance,
        account_number_in_file=draft.account_number is not None,
    )
