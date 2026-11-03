"""Stable row-level issue codes (ADR-M10-0001 4.1). The app translates them; a cell value is never part of a code.

`invalid_rows[].reason` carries these. Codes that touch money (the amount modes, `MONEY_ISSUES`) reject the whole
file in `integrity` because the period sums and the balance chain cannot be verified without that row's money.
"""
from enum import StrEnum


class RowIssue(StrEnum):
    DATE_INVALID = "DATE_INVALID"
    AMOUNT_INVALID = "AMOUNT_INVALID"
    DECIMAL_AMOUNT = "DECIMAL_AMOUNT"
    NEGATIVE_AMOUNT = "NEGATIVE_AMOUNT"
    BOTH_SIDES_SET = "BOTH_SIDES_SET"
    NO_AMOUNT = "NO_AMOUNT"
    DIRECTION_INVALID = "DIRECTION_INVALID"
    BALANCE_INVALID = "BALANCE_INVALID"
    TOO_LONG = "TOO_LONG"
    NO_DEDUP_KEY = "NO_DEDUP_KEY"
    SOURCE_ID_CONFLICT = "SOURCE_ID_CONFLICT"
    SOURCE_ID_RESERVED = "SOURCE_ID_RESERVED"      # the bank reference starts with a prefix the system generates (R3-09)


MONEY_ISSUES = frozenset({
    RowIssue.AMOUNT_INVALID, RowIssue.DECIMAL_AMOUNT, RowIssue.NEGATIVE_AMOUNT, RowIssue.BOTH_SIDES_SET,
    RowIssue.NO_AMOUNT, RowIssue.DIRECTION_INVALID, RowIssue.BALANCE_INVALID,
})
