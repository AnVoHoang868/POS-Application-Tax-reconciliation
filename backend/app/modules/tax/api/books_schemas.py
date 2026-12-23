"""Schemas of the book endpoints and of the expense document response (S7). snake_case, money is an int."""
from __future__ import annotations

from datetime import date
from decimal import Decimal
from typing import Any, Optional

from pydantic import BaseModel

from app.modules.expenses.schemas import ExpenseDetail
from app.modules.tax.api.schemas import WarningOut
from app.modules.tax.books.types import KIND_QTY, Book


class ColumnOut(BaseModel):
    key: str
    label: str
    ref: str
    kind: str  # text | money | qty
    source: str  # spec | assumed


class BookStoreOut(BaseModel):
    name: str
    tax_code: Optional[str]
    address: Optional[str]
    location_code: Optional[str]


class BookOut(BaseModel):
    """A book as a flat table. `rows[i]` has `row_type` (DATA, SECTION, SUBTOTAL, TOTAL) and one entry per column key;
    quantities are text with 3 decimals. `column_source` is "assumed" when any column layout is not from the form."""
    code: str
    title: str
    form_ref: str
    column_source: str
    period_from: Optional[date]
    period_to: Optional[date]
    store: BookStoreOut
    columns: list[ColumnOut]
    rows: list[dict[str, Any]]
    notes: list[str]
    truncated: bool


class ExpenseDocumentOut(ExpenseDetail):
    """`PUT /tax/expenses/{id}/document` response: the expense plus non-blocking tax warnings (group A only)."""
    warnings: list[WarningOut] = []


def book_view(book: Book) -> dict[str, Any]:
    qty_keys = [c.key for c in book.columns if c.kind == KIND_QTY]
    rows = [{**r, **{k: f"{Decimal(r[k]):.3f}" for k in qty_keys if r.get(k) is not None}} for r in book.rows]
    store, ctx = book.context.store, book.context
    return {
        "code": book.code, "title": book.title, "form_ref": book.form_ref, "column_source": book.column_source,
        "period_from": ctx.period_from, "period_to": ctx.period_to,
        "store": {"name": store.name, "tax_code": store.tax_code, "address": store.address,
                  "location_code": store.location_code},
        "columns": [{"key": c.key, "label": c.label, "ref": c.ref, "kind": c.kind, "source": c.source}
                    for c in book.columns],
        "rows": rows, "notes": list(book.notes), "truncated": book.truncated,
    }


class NoticePeriodOut(BaseModel):
    """One notification a new household files: `half` 1 is the first six months, 2 the last six."""

    half: int
    label: str
    due_date: date


class NoticePeriodsOut(BaseModel):
    """Notifications of a household that started business in the tax year (Nghị định 68 Điều 9 khoản 1); empty otherwise."""

    new_business: bool
    start_date: Optional[date]
    periods: list[NoticePeriodOut]


class OverpaidOut(BaseModel):
    """Surplus of the year the household can ask back on the annual notice (VND)."""

    vat: int
    pit: int
    total: int
