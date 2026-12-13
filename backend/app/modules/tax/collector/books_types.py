"""Row types returned by the books collectors (S7). Money is an int (VND), quantities are Decimal."""
from __future__ import annotations

import uuid
from dataclasses import dataclass
from datetime import date, datetime
from decimal import Decimal
from enum import StrEnum
from typing import Optional


class RevenueKind(StrEnum):
    SALE = "SALE"
    RETURN = "RETURN"
    OTHER_INCOME = "OTHER_INCOME"  # M9 voucher of a category with a tax group (incl. the ones M10 posts)


class OpeningItemType(StrEnum):
    """`tax_opening_inventory_items.type` (ck_tax_opening_inventory_type)."""

    INVENTORY = "INVENTORY"
    MACHINE = "MACHINE"


@dataclass(frozen=True, slots=True)
class BookWindow:
    """[start, end) in UTC (cut at VN midnight) and the row limit of one book request."""

    start: datetime
    end: datetime
    limit: int


@dataclass(frozen=True, slots=True)
class RevenueRow:
    """One document per industry: a COMPLETED invoice (positive), a COMPLETED return (negative, on the return day)
    or an ACTIVE other-income voucher (positive, on its `expense_time`; `ref_code` holds the category name)."""

    kind: RevenueKind
    doc_id: uuid.UUID
    doc_code: str
    ref_code: Optional[str]  # original invoice code for a return
    moment: datetime
    industry_code: str
    amount: int


@dataclass(frozen=True, slots=True)
class RevenueRows:
    rows: tuple[RevenueRow, ...]
    truncated: bool
    totals: dict[str, int]  # net revenue per industry over the WHOLE window (not only the returned rows)

    @property
    def total(self) -> int:
        return sum(self.totals.values())


@dataclass(frozen=True, slots=True)
class ExpenseBookRow:
    expense_id: uuid.UUID
    expense_code: str
    moment: datetime
    document_ref: Optional[str]
    description: Optional[str]
    group: str
    amount: int


@dataclass(frozen=True, slots=True)
class ExpenseBook:
    rows: tuple[ExpenseBookRow, ...]  # eligible expenses only (same rule as the settlement)
    truncated: bool
    group_totals: dict[str, int]  # A..E over the whole window, COGS not included
    excluded_count: int
    excluded_amount: int


@dataclass(frozen=True, slots=True)
class StockLine:
    """Per product ledger summary of a window. Values are exact Decimals; the book rounds once per figure."""

    product_id: uuid.UUID
    sku: str
    name: str
    unit: str
    opening_qty: Decimal
    opening_value: Decimal
    in_qty: Decimal
    in_value: Decimal
    out_qty: Decimal  # positive number
    out_value: Decimal  # positive: sum of quantity x unit_cost of the issues (moving-average cost at issue time)


@dataclass(frozen=True, slots=True)
class StockBook:
    lines: tuple[StockLine, ...]  # every product with activity, not cut: the book cuts the rows and totals them all


@dataclass(frozen=True, slots=True)
class CashAccountLine:
    account_id: uuid.UUID
    name: str
    account_type: str
    bank_name: Optional[str]
    opening: int
    total_in: int
    total_out: int


@dataclass(frozen=True, slots=True)
class CashEntry:
    account_id: uuid.UUID
    txn_id: uuid.UUID
    moment: datetime
    txn_type: str
    ref_type: Optional[str]
    note: Optional[str]
    signed_amount: int


@dataclass(frozen=True, slots=True)
class CashBook:
    accounts: tuple[CashAccountLine, ...]
    entries: tuple[CashEntry, ...]
    truncated: bool


@dataclass(frozen=True, slots=True)
class PaymentAccountRow:
    account_type: str
    account_number: Optional[str]  # full number: printed on the form for the owner, never logged
    holder: Optional[str]
    bank_name: Optional[str]
    status: str
    closed_at: Optional[datetime]


@dataclass(frozen=True, slots=True)
class OpeningInventoryRow:
    as_of_date: date
    item_name: str
    unit: Optional[str]
    quantity: Decimal
    unit_value: Decimal
    type: OpeningItemType


@dataclass(frozen=True, slots=True)
class OpeningTotals:
    """Quantity and value (sum of the per-line rounded amounts) of one (as-of date, type) group."""

    quantity: Decimal
    value: int


@dataclass(frozen=True, slots=True)
class OpeningInventoryBook:
    """Listed rows are cut at the request limit; `totals` always cover every row of the returned days."""

    rows: tuple[OpeningInventoryRow, ...]
    totals: dict[tuple[date, OpeningItemType], OpeningTotals]
    truncated: bool


@dataclass(frozen=True, slots=True)
class StoreHeader:
    name: str
    tax_code: Optional[str]
    address: Optional[str]
    location_code: Optional[str] = None
