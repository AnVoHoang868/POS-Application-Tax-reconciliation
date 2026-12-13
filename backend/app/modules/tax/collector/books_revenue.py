"""Revenue rows for the books S1a, S2a, S2b, S2c (spec 7, ADR 2.2: books read through the collector).

Same rules as the declaration revenue (spec 3.3): lines NORMAL and COMBO_CHILD of COMPLETED invoices by
`completed_at`, minus return lines of COMPLETED returns by `return_time`, plus other-income vouchers of categories with
a tax group by `expense_time`; every query filters `store_id`; the window is
[start_utc, end_utc) cut at VN midnight, so a return is subtracted on the day it was made, not on the sale day.
The per-industry totals come from `collect_net_revenue_by_industry` (the same code as the declaration), never from the
listed rows, so a row limit cannot change a total.
"""
from __future__ import annotations

import uuid
from datetime import datetime

from sqlalchemy import and_, func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.db.models.expense import Expense, ExpenseCategory
from app.db.models.invoice import Invoice, InvoiceDetail
from app.db.models.return_order import ReturnOrder, ReturnOrderDetail
from app.db.models.tax import TaxCategory
from app.modules.tax.collector.books_types import BookWindow, RevenueKind, RevenueRow, RevenueRows
from app.modules.tax.collector.revenue import collect_net_revenue_by_industry
from app.modules.tax.collector.window import other_income_filters, return_line_filters, sale_line_filters


async def _sale_rows(
    db: AsyncSession, store_id: uuid.UUID, start: datetime, end: datetime, limit: int,
) -> list[RevenueRow]:
    stmt = (
        select(Invoice.id, Invoice.invoice_code, Invoice.completed_at, TaxCategory.industry_code,
               func.sum(InvoiceDetail.amount))
        .select_from(Invoice).join(InvoiceDetail, InvoiceDetail.invoice_id == Invoice.id)
        .join(TaxCategory, TaxCategory.id == InvoiceDetail.tax_category_code)
        .where(*sale_line_filters(store_id, start, end))
        .group_by(Invoice.id, Invoice.invoice_code, Invoice.completed_at, TaxCategory.industry_code)
        .order_by(Invoice.completed_at, Invoice.id, TaxCategory.industry_code).limit(limit))
    return [RevenueRow(RevenueKind.SALE, i, code, None, at, industry, int(total))
            for i, code, at, industry, total in (await db.execute(stmt)).all()]


async def _return_rows(
    db: AsyncSession, store_id: uuid.UUID, start: datetime, end: datetime, limit: int,
) -> list[RevenueRow]:
    stmt = (
        select(ReturnOrder.id, ReturnOrder.return_code, Invoice.invoice_code, ReturnOrder.return_time,
               TaxCategory.industry_code, func.sum(ReturnOrderDetail.amount))
        .select_from(ReturnOrder).join(ReturnOrderDetail, ReturnOrderDetail.return_order_id == ReturnOrder.id)
        .join(InvoiceDetail, InvoiceDetail.id == ReturnOrderDetail.invoice_detail_id)
        .join(Invoice, (Invoice.id == ReturnOrder.invoice_id) & (Invoice.store_id == store_id))
        .join(TaxCategory, TaxCategory.id == InvoiceDetail.tax_category_code)
        .where(*return_line_filters(store_id, start, end))
        .group_by(ReturnOrder.id, ReturnOrder.return_code, Invoice.invoice_code, ReturnOrder.return_time,
                  TaxCategory.industry_code)
        .order_by(ReturnOrder.return_time, ReturnOrder.id, TaxCategory.industry_code).limit(limit))
    return [RevenueRow(RevenueKind.RETURN, i, code, ref, at, industry, -int(total))
            for i, code, ref, at, industry, total in (await db.execute(stmt)).all()]


async def _other_income_rows(
    db: AsyncSession, store_id: uuid.UUID, start: datetime, end: datetime, limit: int,
) -> list[RevenueRow]:
    stmt = (
        select(Expense.id, Expense.expense_code, ExpenseCategory.name, Expense.expense_time, TaxCategory.industry_code,
               Expense.amount)
        .select_from(Expense)
        .join(ExpenseCategory, and_(ExpenseCategory.id == Expense.category_id, ExpenseCategory.store_id == store_id))
        .join(TaxCategory, TaxCategory.id == ExpenseCategory.tax_category_code)
        .where(*other_income_filters(store_id, start, end))
        .order_by(Expense.expense_time, Expense.id).limit(limit))
    return [RevenueRow(RevenueKind.OTHER_INCOME, i, code, category, at, industry, int(amount))
            for i, code, category, at, industry, amount in (await db.execute(stmt)).all()]


async def collect_revenue_rows(db: AsyncSession, store_id: uuid.UUID, window: BookWindow) -> RevenueRows:
    """First `limit` document rows in time order plus the exact net totals per industry of the whole window."""
    limit = window.limit
    merged = [*await _sale_rows(db, store_id, window.start, window.end, limit + 1),
              *await _return_rows(db, store_id, window.start, window.end, limit + 1),
              *await _other_income_rows(db, store_id, window.start, window.end, limit + 1)]
    merged.sort(key=lambda r: (r.moment, str(r.doc_id), r.industry_code))
    totals = await collect_net_revenue_by_industry(db, store_id, window.start, window.end)
    return RevenueRows(rows=tuple(merged[:limit]), truncated=len(merged) > limit, totals=totals)
