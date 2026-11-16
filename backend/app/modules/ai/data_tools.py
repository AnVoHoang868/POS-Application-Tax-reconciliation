"""Real data tools for the AI assistant (M13 Module 3): read-only queries, same names and schemas as `TOOL_SPECS`.

Every query filters on `ctx.store_id`, which comes from the JWT (never from the question or the LLM), so a store
can only ever see its own figures. Result keys must be listed in `pii.ALLOWED_KEYS`, or they never reach the LLM.

Definitions, kept consistent with the rest of the app:
- revenue: `payment_amount` of COMPLETED POS invoices by `completed_at`, minus refunds of COMPLETED returns by
  `created_at` (same period); gross profit uses invoice lines (COMBO_PARENT lines are display only, BR enum note).
- low stock / near expiry: same rules as the product list filters (products/service.py, BR-PRD-10).
"""
from __future__ import annotations

from datetime import date, datetime, timedelta, timezone
from decimal import Decimal

from pydantic import BaseModel
from sqlalchemy import and_, func, or_, select

from app.db.enum import InvoiceLineType, InvoiceStatus, ReturnStatus
from app.db.models.account import Account
from app.db.models.debt import SupplierDebt
from app.db.models.inventory import Supplier
from app.db.models.invoice import Invoice, InvoiceDetail
from app.db.models.product import InventoryBatch, Product
from app.db.models.return_order import ReturnOrder, ReturnOrderDetail
from app.db.models.store import Store
from app.modules.ai.tools import PeriodParams, ToolContext, ToolResult, TopProductsParams, period_label, resolve_period
from app.modules.pos.repository import vn_day_start_utc

LIST_LIMIT = 10  # rows per list in a tool result: enough to answer, small enough for the prompt


def _qty(value: Decimal | None) -> int | float:
    q = value or Decimal(0)
    return int(q) if q == q.to_integral_value() else float(q)  # "30", not "30.0", when no fraction


def _utc_range(d_from: date, d_to: date) -> tuple[datetime, datetime]:
    """[start, end) in UTC for Vietnam calendar days d_from..d_to inclusive."""
    return vn_day_start_utc(d_from), vn_day_start_utc(d_to, days_after=1)


def _completed_in(start: datetime, end: datetime, store_id) -> tuple:
    return (Invoice.store_id == store_id, Invoice.status == InvoiceStatus.COMPLETED.value,
            Invoice.completed_at >= start, Invoice.completed_at < end)


def _returns_in(start: datetime, end: datetime, store_id) -> tuple:
    return (ReturnOrder.store_id == store_id, ReturnOrder.status == ReturnStatus.COMPLETED.value,
            ReturnOrder.created_at >= start, ReturnOrder.created_at < end)


async def _revenue(ctx: ToolContext, start: datetime, end: datetime) -> tuple[int, int]:
    sales, count = (await ctx.db.execute(
        select(func.coalesce(func.sum(Invoice.payment_amount), 0), func.count(Invoice.id))
        .where(*_completed_in(start, end, ctx.store_id)))).one()
    refunds = (await ctx.db.execute(
        select(func.coalesce(func.sum(ReturnOrder.total_refund_amount), 0))
        .where(*_returns_in(start, end, ctx.store_id)))).scalar_one()
    return int(sales) - int(refunds), int(count)


async def _today_overview(ctx: ToolContext, params: BaseModel) -> ToolResult:
    start, end = _utc_range(ctx.today, ctx.today)
    revenue, count = await _revenue(ctx, start, end)
    line_profit = (await ctx.db.execute(
        select(func.coalesce(func.sum(InvoiceDetail.amount - InvoiceDetail.cost_price * InvoiceDetail.quantity), 0))
        .join(Invoice, InvoiceDetail.invoice_id == Invoice.id)
        .where(*_completed_in(start, end, ctx.store_id), InvoiceDetail.line_type != InvoiceLineType.COMBO_PARENT.value)
    )).scalar_one()
    returned_profit = (await ctx.db.execute(
        select(func.coalesce(func.sum(ReturnOrderDetail.amount - ReturnOrderDetail.unit_cost * ReturnOrderDetail.quantity), 0))
        .join(ReturnOrder, ReturnOrderDetail.return_order_id == ReturnOrder.id)
        .where(*_returns_in(start, end, ctx.store_id)))).scalar_one()
    return {"period_label": "hôm nay", "revenue": revenue, "invoice_count": count,
            "gross_profit": int(line_profit) - int(returned_profit)}


async def _revenue_by_period(ctx: ToolContext, params: PeriodParams) -> ToolResult:
    revenue, count = await _revenue(ctx, *_utc_range(*resolve_period(params, ctx.today)))
    return {"period_label": period_label(params), "revenue": revenue, "invoice_count": count}


async def _top_products(ctx: ToolContext, params: TopProductsParams) -> ToolResult:
    start, end = _utc_range(*resolve_period(params, ctx.today))
    net_qty = InvoiceDetail.quantity - InvoiceDetail.returned_quantity
    qty = func.sum(net_qty)
    rows = (await ctx.db.execute(
        select(Product.name, qty, func.sum(func.round(InvoiceDetail.amount * net_qty / InvoiceDetail.quantity)))
        .join(Invoice, InvoiceDetail.invoice_id == Invoice.id)
        .join(Product, InvoiceDetail.product_id == Product.id)
        .where(*_completed_in(start, end, ctx.store_id),
               InvoiceDetail.line_type != InvoiceLineType.COMBO_PARENT.value, InvoiceDetail.quantity > 0)
        .group_by(Product.id, Product.name)
        .having(qty > 0)
        .order_by(qty.desc(), Product.name)
        .limit(params.limit))).all()
    if not rows:
        return None
    return {"period_label": period_label(params),
            "items": [{"product_name": n, "quantity": _qty(q), "revenue": int(r or 0)} for n, q, r in rows]}


async def _low_stock_and_near_expiry(ctx: ToolContext, params: BaseModel) -> ToolResult:
    sid = ctx.store_id
    low = (await ctx.db.execute(
        select(Product.name, Product.stock_quantity, Product.min_stock_alert)
        .where(Product.store_id == sid, Product.is_deleted.is_(False), Product.is_inventory_tracked.is_(True),
               Product.stock_quantity <= Product.min_stock_alert)
        .order_by(Product.stock_quantity - Product.min_stock_alert, Product.name)
        .limit(LIST_LIMIT))).all()
    store = await ctx.db.get(Store, sid)
    days = int((store.settings or {}).get("near_expiry_days", 30)) if store else 30
    near = (await ctx.db.execute(
        select(Product.name, InventoryBatch.quantity, InventoryBatch.expiry_date)
        .join(Product, InventoryBatch.product_id == Product.id)
        .where(InventoryBatch.store_id == sid, InventoryBatch.quantity > 0, Product.is_deleted.is_(False),
               InventoryBatch.expiry_date <= ctx.today + timedelta(days=days))
        .order_by(InventoryBatch.expiry_date, Product.name)
        .limit(LIST_LIMIT))).all()
    return {
        "low_stock": [{"product_name": n, "stock": _qty(s), "min_stock": _qty(m)} for n, s, m in low],
        "near_expiry": [{"product_name": n, "quantity": _qty(q), "expiry_date": d.isoformat()} for n, q, d in near],
    }


async def _supplier_debt(ctx: ToolContext, params: BaseModel) -> ToolResult:
    open_debt = and_(SupplierDebt.store_id == ctx.store_id, SupplierDebt.remain_amount > 0,
                     SupplierDebt.status.in_(("UNPAID", "PARTIAL")))
    overdue = and_(SupplierDebt.due_date.is_not(None), SupplierDebt.due_date < ctx.today)
    total, overdue_total, suppliers = (await ctx.db.execute(
        select(func.coalesce(func.sum(SupplierDebt.remain_amount), 0),
               func.coalesce(func.sum(SupplierDebt.remain_amount).filter(overdue), 0),
               func.count(func.distinct(SupplierDebt.supplier_id)))
        .where(open_debt))).one()
    remain = func.sum(SupplierDebt.remain_amount)
    top = (await ctx.db.execute(
        select(Supplier.name, remain)
        .join(Supplier, SupplierDebt.supplier_id == Supplier.id)
        .where(open_debt)
        .group_by(Supplier.id, Supplier.name)
        .order_by(remain.desc(), Supplier.name)
        .limit(5))).all()
    return {"total_remain": int(total), "overdue_remain": int(overdue_total), "supplier_count": int(suppliers),
            "top_suppliers": [{"supplier_name": n, "remain": int(r)} for n, r in top]}


async def _account_balances(ctx: ToolContext, params: BaseModel) -> ToolResult:
    rows = (await ctx.db.execute(
        select(Account.name, Account.account_type, Account.current_balance)
        .where(Account.store_id == ctx.store_id, Account.status == "ACTIVE")
        .order_by(Account.current_balance.desc(), Account.name))).all()
    if not rows:
        return None
    return {"total_balance": sum(int(b) for _, _, b in rows),
            "accounts": [{"account_name": n, "account_type": t, "balance": int(b)} for n, t, b in rows]}


async def _pending_invoices(ctx: ToolContext, params: BaseModel) -> ToolResult:
    now = datetime.now(timezone.utc)
    count, total, oldest = (await ctx.db.execute(
        select(func.count(Invoice.id), func.coalesce(func.sum(Invoice.payment_amount), 0), func.min(Invoice.created_time))
        .where(Invoice.store_id == ctx.store_id, Invoice.status == InvoiceStatus.PENDING_PAYMENT.value,
               or_(Invoice.pending_expires_at.is_(None), Invoice.pending_expires_at > now)))).one()
    return {"count": int(count), "total_amount": int(total),
            "oldest_minutes": int((now - oldest).total_seconds() // 60) if oldest else 0}


async def _current_tax_preview(ctx: ToolContext, params: BaseModel) -> ToolResult:
    # shortcut: no store-scoped tax calculation exists yet (the legacy tax_compliance module that read all stores' orders was removed), returns
    # "no data"; wire to the M11 tax declaration service when it lands
    return None


DATA_TOOL_RUNNERS = {
    "get_today_overview": _today_overview,
    "get_revenue_by_period": _revenue_by_period,
    "get_top_products": _top_products,
    "get_low_stock_and_near_expiry": _low_stock_and_near_expiry,
    "get_supplier_debt": _supplier_debt,
    "get_account_balances": _account_balances,
    "get_pending_invoices": _pending_invoices,
    "get_current_tax_preview": _current_tax_preview,
}
