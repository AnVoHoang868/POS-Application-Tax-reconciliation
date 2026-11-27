"""Shared read-only queries behind the management reports (M11 `/reports/*`) and the AI data tools.

One definition per figure, so the report screens and the assistant can never disagree:
- sales: `payment_amount` of COMPLETED invoices by `completed_at`. Discounts are allocated onto the lines, so this equals
  the sum of NORMAL + COMBO_CHILD line amounts (COMBO_PARENT lines are display only); a test pins the equality.
- refunds: `total_refund_amount` of COMPLETED returns by `return_time` (a pending return enters the period in which it
  is approved, because approval resets `return_time`).
- gross profit: line amount minus the cost captured on the line (`cost_price`), minus the same for returned lines.
- all windows are [start, end) in UTC, cut at Vietnam midnight (`vn_day_start_utc`).
Every query filters on `store_id`.
"""
from __future__ import annotations

import uuid
from dataclasses import dataclass
from datetime import date, datetime
from typing import Optional

from sqlalchemy import ColumnElement, exists, func, literal_column, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.db.enum import InvoiceLineType, InvoiceStatus, PaymentStatus, ReturnStatus
from app.db.models.invoice import Invoice, InvoiceDetail, InvoicePayment
from app.db.models.return_order import ReturnOrder, ReturnOrderDetail
from app.modules.pos.repository import vn_day_start_utc

REVENUE_LINE_TYPES = (InvoiceLineType.NORMAL.value, InvoiceLineType.COMBO_CHILD.value)
VN_ZONE = "Asia/Ho_Chi_Minh"


def utc_range(d_from: date, d_to: date) -> tuple[datetime, datetime]:
    """[start, end) in UTC for Vietnam calendar days d_from..d_to inclusive."""
    return vn_day_start_utc(d_from), vn_day_start_utc(d_to, days_after=1)


def vn_day(column):
    """Vietnam calendar date of a timestamp column. The zone is a literal so SELECT and GROUP BY render one expression."""
    return func.date(func.timezone(literal_column(f"'{VN_ZONE}'"), column))


def completed_in(start: datetime, end: datetime, store_id: uuid.UUID) -> tuple:
    return (Invoice.store_id == store_id, Invoice.status == InvoiceStatus.COMPLETED.value,
            Invoice.completed_at >= start, Invoice.completed_at < end)


def returns_in(start: datetime, end: datetime, store_id: uuid.UUID) -> tuple:
    return (ReturnOrder.store_id == store_id, ReturnOrder.status == ReturnStatus.COMPLETED.value,
            ReturnOrder.return_time >= start, ReturnOrder.return_time < end)


def invoice_scope(store_id: uuid.UUID, payment_method: Optional[str], created_by: Optional[uuid.UUID]) -> list[ColumnElement]:
    """Optional filters on the invoice itself. A split-payment invoice matches every method it was paid with."""
    conditions: list[ColumnElement] = []
    if created_by is not None:
        conditions.append(Invoice.created_by == created_by)
    if payment_method is not None:
        conditions.append(exists().where(
            InvoicePayment.invoice_id == Invoice.id, InvoicePayment.store_id == store_id,
            InvoicePayment.payment_method == payment_method, InvoicePayment.status == PaymentStatus.CONFIRMED.value))
    return conditions


def returns_scope(store_id: uuid.UUID, payment_method: Optional[str], created_by: Optional[uuid.UUID]) -> list[ColumnElement]:
    """The same invoice filters applied to returns (through the invoice the goods came back from)."""
    scope = invoice_scope(store_id, payment_method, created_by)
    if not scope:
        return []
    return [ReturnOrder.invoice_id.in_(select(Invoice.id).where(Invoice.store_id == store_id, *scope))]


@dataclass(frozen=True)
class SalesTotals:
    sales: int
    order_count: int
    refunds: int
    return_count: int


async def sales_and_refunds(
    db: AsyncSession, store_id: uuid.UUID, start: datetime, end: datetime, *,
    payment_method: Optional[str] = None, created_by: Optional[uuid.UUID] = None,
) -> SalesTotals:
    sales, count = (await db.execute(
        select(func.coalesce(func.sum(Invoice.payment_amount), 0), func.count(Invoice.id))
        .where(*completed_in(start, end, store_id), *invoice_scope(store_id, payment_method, created_by)))).one()
    refunds, returns = (await db.execute(
        select(func.coalesce(func.sum(ReturnOrder.total_refund_amount), 0), func.count(ReturnOrder.id))
        .where(*returns_in(start, end, store_id), *returns_scope(store_id, payment_method, created_by)))).one()
    return SalesTotals(int(sales), int(count), int(refunds), int(returns))


def line_cost():
    """Cost captured on an invoice line, rounded to whole VND (moving-average cost at sale time, never today's cost)."""
    return func.round(InvoiceDetail.cost_price * InvoiceDetail.quantity)


async def cost_of_goods(db: AsyncSession, store_id: uuid.UUID, start: datetime, end: datetime) -> int:
    """Captured cost of the lines sold in the window minus the cost of the lines returned in it."""
    sold = (await db.execute(
        select(func.coalesce(func.sum(line_cost()), 0))
        .join(Invoice, InvoiceDetail.invoice_id == Invoice.id)
        .where(*completed_in(start, end, store_id), InvoiceDetail.line_type.in_(REVENUE_LINE_TYPES)))).scalar_one()
    returned = (await db.execute(
        select(func.coalesce(func.sum(func.round(ReturnOrderDetail.unit_cost * ReturnOrderDetail.quantity)), 0))
        .join(ReturnOrder, ReturnOrderDetail.return_order_id == ReturnOrder.id)
        .where(*returns_in(start, end, store_id), ReturnOrderDetail.line_type.in_(REVENUE_LINE_TYPES)))).scalar_one()
    return int(sold) - int(returned)


async def gross_profit(db: AsyncSession, store_id: uuid.UUID, start: datetime, end: datetime) -> int:
    """Net revenue minus cost of goods; the single definition used by overview, profit-loss and the AI tools."""
    totals = await sales_and_refunds(db, store_id, start, end)
    return totals.sales - totals.refunds - await cost_of_goods(db, store_id, start, end)


def sales_by_product(store_id: uuid.UUID, start: datetime, end: datetime):
    """Net quantity, revenue and gross profit per product in the window (returned units taken out)."""
    net_qty = InvoiceDetail.quantity - InvoiceDetail.returned_quantity
    line_revenue = func.round(InvoiceDetail.amount * net_qty / InvoiceDetail.quantity)
    return (
        select(InvoiceDetail.product_id.label("product_id"), func.sum(net_qty).label("quantity"),
               func.sum(line_revenue).label("revenue"),
               func.sum(line_revenue - func.round(InvoiceDetail.cost_price * net_qty)).label("gross_profit"))
        .join(Invoice, InvoiceDetail.invoice_id == Invoice.id)
        .where(*completed_in(start, end, store_id),
               InvoiceDetail.line_type != InvoiceLineType.COMBO_PARENT.value, InvoiceDetail.quantity > 0)
        .group_by(InvoiceDetail.product_id)
        .subquery()
    )


