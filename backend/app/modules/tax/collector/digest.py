"""Source digests for `inputs_hash` (ADR-M11-0001 6): one SHA-256 per source, over the sorted list of row keys.

A digest changes when a row enters or leaves the period, or when a row attribute that decides tax treatment changes
(expense status, document, group; the VAT reduction note of an ISSUED e-invoice). It is computed in SQL so the server never
loads the key lists. Read only, every query filters by `store_id`.
"""
from __future__ import annotations

import uuid

from sqlalchemy import ColumnElement, String, cast, func, literal_column, select
from sqlalchemy.dialects.postgresql import aggregate_order_by
from sqlalchemy.ext.asyncio import AsyncSession

from app.db.enum import EinvoiceKind, EinvoiceStatus, ExpenseType, InvoiceStatus, ReturnStatus
from app.db.models.einvoice import InvoiceEinvoice
from app.db.models.expense import Expense, ExpenseCategory
from app.db.models.invoice import Invoice
from app.db.models.return_order import ReturnOrder
from app.modules.tax.collector.window import other_income_filters, window_utc

_COMMA = literal_column("','")
_COLON = literal_column("':'")


def _digest(key: ColumnElement) -> ColumnElement[str]:
    """`encode(sha256(convert_to(coalesce(string_agg(key, ',' ORDER BY key), ''), 'UTF8')), 'hex')`."""
    joined = func.string_agg(key, aggregate_order_by(_COMMA, key))
    return func.encode(func.sha256(func.convert_to(func.coalesce(joined, ""), "UTF8")), "hex")


def _text(column: ColumnElement) -> ColumnElement[str]:
    return cast(column, String)


async def collect_source_digests(
    db: AsyncSession, store_id: uuid.UUID, year: int, through_quarter: int, *, with_expenses: bool, with_einvoices: bool,
) -> dict[str, str]:
    """Digests of sales, returns, other income and (optionally) expenses of the year and original einvoices of the sales.

    Sales, returns and other income cover Q1..`through_quarter`; expenses cover the whole year (annual settlement only).
    Other income: the vouchers the revenue collector counts (category with a tax group); the key carries the tax group,
    so moving a category to another group changes the digest.
    """
    start, end = window_utc(year, through_quarter)
    invoices = _digest(_text(Invoice.id))
    returns = _digest(_text(ReturnOrder.id))
    out = {
        "invoices": await db.scalar(select(invoices).where(
            Invoice.store_id == store_id, Invoice.status == InvoiceStatus.COMPLETED.value,
            Invoice.completed_at >= start, Invoice.completed_at < end)),
        "returns": await db.scalar(select(returns).where(
            ReturnOrder.store_id == store_id, ReturnOrder.status == ReturnStatus.COMPLETED.value,
            ReturnOrder.return_time >= start, ReturnOrder.return_time < end)),
    }
    income_key = func.concat(_text(Expense.id), _COLON, ExpenseCategory.tax_category_code)
    out["other_income"] = await db.scalar(
        select(_digest(income_key)).select_from(Expense)
        .join(ExpenseCategory, (ExpenseCategory.id == Expense.category_id) & (ExpenseCategory.store_id == store_id))
        .where(*other_income_filters(store_id, start, end)))
    if with_einvoices:
        # Only documents that carry the VAT reduction note matter for tax, and only whether they are ISSUED (the revenue
        # collector grants the reduction on ISSUED + noted). A document without the note moving PENDING -> FAILED ->
        # ISSUED leaves the digest, and so `inputs_hash`, unchanged.
        key = func.concat(_text(InvoiceEinvoice.id), _COLON, _text(InvoiceEinvoice.status == EinvoiceStatus.ISSUED.value))
        out["einvoices"] = await db.scalar(
            select(_digest(key)).select_from(InvoiceEinvoice).join(Invoice, Invoice.id == InvoiceEinvoice.invoice_id)
            .where(InvoiceEinvoice.store_id == store_id, InvoiceEinvoice.kind == EinvoiceKind.ORIGINAL.value,
                   InvoiceEinvoice.vat_reduction_noted.is_(True),
                   Invoice.store_id == store_id, Invoice.status == InvoiceStatus.COMPLETED.value,
                   Invoice.completed_at >= start, Invoice.completed_at < end))
    if with_expenses:
        year_start, year_end = window_utc(year)
        key = func.concat(_text(Expense.id), _COLON, Expense.status, _COLON, Expense.document_type, _COLON,
                          Expense.pit_expense_group)
        out["expenses"] = await db.scalar(
            select(_digest(key)).select_from(Expense)
            .join(ExpenseCategory, (ExpenseCategory.id == Expense.category_id) & (ExpenseCategory.store_id == store_id))
            .where(Expense.store_id == store_id, ExpenseCategory.type == ExpenseType.EXPENSE.value,
                   Expense.expense_time >= year_start, Expense.expense_time < year_end))
    return out
