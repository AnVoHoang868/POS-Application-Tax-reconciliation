"""Real data tools for the AI assistant (M13 Module 3): read-only queries, same names and schemas as `TOOL_SPECS`.

Every query filters on `ctx.store_id`, which comes from the JWT (never from the question or the LLM), so a store
can only ever see its own figures. Result keys must be listed in `pii.ALLOWED_KEYS`, or they never reach the LLM.

The answer model is told not to compute numbers (prompts.ANSWER_SYSTEM), and the graph plans once with at most
`AI_MAX_PLAN_STEPS` calls. So every derived figure a question may need (averages, change percent, best and worst
bucket, rankings) is computed here and returned ready to quote.

Definitions, kept consistent with the rest of the app:
- revenue: `payment_amount` of COMPLETED POS invoices by `completed_at`, minus refunds of COMPLETED returns by
  `created_at` (same period); gross profit uses invoice lines (COMBO_PARENT lines are display only, BR enum note).
- active days: days of the period from the store's first sale up to today; a period is partial when it is still
  running or starts before the first sale. Daily averages use active days, so a running month compares fairly.
- slow sellers (`order = bottom`): lowest figure in the period, products without any sale included (D-M13-08).
- low stock / near expiry: same rules as the product list filters (products/service.py, BR-PRD-10).
- stock value: `stock_quantity × average_cost` (moving average cost, BR-PRD-06).
"""
from __future__ import annotations

from datetime import date, datetime, timedelta, timezone
from decimal import Decimal
from typing import Any, Optional

from pydantic import BaseModel
from sqlalchemy import and_, func, literal_column, or_, select

from app.core.search import LIKE_ESCAPE, contains_pattern, unaccent_word_match
from app.db.enum import InvoiceLineType, InvoiceStatus, ProductType, ReturnStatus
from app.db.models.account import Account
from app.db.models.debt import SupplierDebt
from app.db.models.inventory import ImportReceipt, Supplier
from app.db.models.invoice import Invoice, InvoiceDetail
from app.db.models.product import InventoryBatch, Product
from app.db.models.return_order import ReturnOrder, ReturnOrderDetail
from app.db.models.store import Store
from app.modules.ai.tools import (
    BreakdownParams, ComparePeriodsParams, InventoryParams, PeriodParams, ProductStatusParams, SupplierDebtParams,
    ToolContext, ToolResult, TopProductsParams, period_label, previous_range, range_label, resolve_period, vn_date,
)
from app.modules.pos.repository import vn_day_start_utc
from app.services.ledger import VN_TZ

LIST_LIMIT = 10  # rows per list in a tool result: enough to answer, small enough for the prompt
MATCH_LIMIT = 5  # products returned by a name lookup


def _qty(value: Decimal | None) -> int | float:
    q = value or Decimal(0)
    return int(q) if q == q.to_integral_value() else float(q)  # "30", not "30.0", when no fraction


def _div(total: int, n: int) -> int:
    return round(total / n) if n else 0


def _percent(new: int, old: int) -> Optional[float]:
    return round((new - old) * 100 / old, 1) if old > 0 else None  # no base to compare against → null


def _utc_range(d_from: date, d_to: date) -> tuple[datetime, datetime]:
    """[start, end) in UTC for Vietnam calendar days d_from..d_to inclusive."""
    return vn_day_start_utc(d_from), vn_day_start_utc(d_to, days_after=1)


def _vn_day(column):
    # The zone is a literal, not a bind param: SELECT and GROUP BY must render the very same expression
    return func.date(func.timezone(literal_column("'Asia/Ho_Chi_Minh'"), column))


def _completed_in(start: datetime, end: datetime, store_id) -> tuple:
    return (Invoice.store_id == store_id, Invoice.status == InvoiceStatus.COMPLETED.value,
            Invoice.completed_at >= start, Invoice.completed_at < end)


def _returns_in(start: datetime, end: datetime, store_id) -> tuple:
    return (ReturnOrder.store_id == store_id, ReturnOrder.status == ReturnStatus.COMPLETED.value,
            ReturnOrder.created_at >= start, ReturnOrder.created_at < end)


# ==========================================
# REVENUE AND PROFIT
# ==========================================
async def _sales_and_refunds(ctx: ToolContext, start: datetime, end: datetime) -> tuple[int, int, int, int]:
    """(sales, invoice count, refunds, return count) of the range."""
    sales, count = (await ctx.db.execute(
        select(func.coalesce(func.sum(Invoice.payment_amount), 0), func.count(Invoice.id))
        .where(*_completed_in(start, end, ctx.store_id)))).one()
    refunds, returns = (await ctx.db.execute(
        select(func.coalesce(func.sum(ReturnOrder.total_refund_amount), 0), func.count(ReturnOrder.id))
        .where(*_returns_in(start, end, ctx.store_id)))).one()
    return int(sales), int(count), int(refunds), int(returns)


async def _gross_profit(ctx: ToolContext, start: datetime, end: datetime) -> int:
    line_profit = (await ctx.db.execute(
        select(func.coalesce(func.sum(InvoiceDetail.amount - InvoiceDetail.cost_price * InvoiceDetail.quantity), 0))
        .join(Invoice, InvoiceDetail.invoice_id == Invoice.id)
        .where(*_completed_in(start, end, ctx.store_id), InvoiceDetail.line_type != InvoiceLineType.COMBO_PARENT.value)
    )).scalar_one()
    returned_profit = (await ctx.db.execute(
        select(func.coalesce(func.sum(ReturnOrderDetail.amount - ReturnOrderDetail.unit_cost * ReturnOrderDetail.quantity), 0))
        .join(ReturnOrder, ReturnOrderDetail.return_order_id == ReturnOrder.id)
        .where(*_returns_in(start, end, ctx.store_id)))).scalar_one()
    return int(line_profit) - int(returned_profit)


async def _first_sale_date(ctx: ToolContext) -> Optional[date]:
    first = (await ctx.db.execute(
        select(func.min(Invoice.completed_at))
        .where(Invoice.store_id == ctx.store_id, Invoice.status == InvoiceStatus.COMPLETED.value))).scalar_one()
    return first.astimezone(VN_TZ).date() if first else None


async def _period_stats(ctx: ToolContext, d_from: date, d_to: date, first_sale: Optional[date]) -> dict[str, Any]:
    start, end = _utc_range(d_from, d_to)
    sales, count, refunds, returns = await _sales_and_refunds(ctx, start, end)
    cancelled = (await ctx.db.execute(
        select(func.count(Invoice.id))
        .where(Invoice.store_id == ctx.store_id, Invoice.status == InvoiceStatus.CANCELLED.value,
               Invoice.cancelled_at >= start, Invoice.cancelled_at < end))).scalar_one()
    revenue = sales - refunds
    first, last = (max(d_from, first_sale) if first_sale else None), min(d_to, ctx.today)
    active_days = max((last - first).days + 1, 0) if first else 0
    return {
        "revenue": revenue, "invoice_count": count, "gross_profit": await _gross_profit(ctx, start, end),
        "average_invoice_value": _div(revenue, count),
        "active_days": active_days, "daily_average_revenue": _div(revenue, active_days),
        "is_partial": d_to >= ctx.today or 0 < active_days < (d_to - d_from).days + 1,
        "refund_amount": refunds, "return_count": returns, "cancelled_count": int(cancelled),
    }


async def _today_overview(ctx: ToolContext, params: BaseModel) -> ToolResult:
    start, end = _utc_range(ctx.today, ctx.today)
    sales, count, refunds, _ = await _sales_and_refunds(ctx, start, end)
    return {"period_label": "hôm nay", "revenue": sales - refunds, "invoice_count": count,
            "gross_profit": await _gross_profit(ctx, start, end)}


async def _revenue_by_period(ctx: ToolContext, params: PeriodParams) -> ToolResult:
    stats = await _period_stats(ctx, *resolve_period(params, ctx.today), await _first_sale_date(ctx))
    return {"period_label": period_label(params), **stats}


async def _compare_revenue_periods(ctx: ToolContext, params: ComparePeriodsParams) -> ToolResult:
    d_from, d_to = resolve_period(params, ctx.today)
    p_from, p_to = previous_range(d_from, d_to, params.compare_to)
    first_sale = await _first_sale_date(ctx)
    current = await _period_stats(ctx, d_from, d_to, first_sale)
    previous = await _period_stats(ctx, p_from, p_to, first_sale)
    return {
        "compare_to": params.compare_to,
        "current": {"period_label": period_label(params), **current},
        "previous": {"period_label": range_label(p_from, p_to), **previous},
        "revenue_change": current["revenue"] - previous["revenue"],
        "revenue_change_percent": _percent(current["revenue"], previous["revenue"]),
        "daily_average_change_percent": _percent(current["daily_average_revenue"], previous["daily_average_revenue"]),
        # False → totals are not like for like (a period still running or cut by the opening day): quote daily averages
        "comparable": not (current["is_partial"] or previous["is_partial"]),
    }


def _bucket(day: date, group_by: str) -> tuple[date, date, str]:
    """(first day, last day, label) of the bucket a day falls in."""
    if group_by == "day":
        return day, day, vn_date(day)
    if group_by == "week":
        monday = day - timedelta(days=day.weekday())
        return monday, monday + timedelta(days=6), f"tuần từ {vn_date(monday)}"
    first = day.replace(day=1)
    nxt = first.replace(year=first.year + 1, month=1) if first.month == 12 else first.replace(month=first.month + 1)
    return first, nxt - timedelta(days=1), f"tháng {first.month}/{first.year}"


async def _revenue_breakdown(ctx: ToolContext, params: BreakdownParams) -> ToolResult:
    d_from, d_to = resolve_period(params, ctx.today)
    first_sale = await _first_sale_date(ctx)
    if first_sale is None:
        return None
    lo, hi = max(d_from, first_sale), min(d_to, ctx.today)  # no buckets before the opening day or in the future
    if lo > hi:
        return None
    start, end = _utc_range(lo, hi)
    sale_day, return_day = _vn_day(Invoice.completed_at), _vn_day(ReturnOrder.created_at)
    sales = {d: (int(amount), int(n)) for d, amount, n in (await ctx.db.execute(
        select(sale_day, func.sum(Invoice.payment_amount), func.count(Invoice.id))
        .where(*_completed_in(start, end, ctx.store_id)).group_by(sale_day))).all()}
    refunds = {d: int(amount) for d, amount in (await ctx.db.execute(
        select(return_day, func.sum(ReturnOrder.total_refund_amount))
        .where(*_returns_in(start, end, ctx.store_id)).group_by(return_day))).all()}

    rows: dict[date, dict[str, Any]] = {}
    for offset in range((hi - lo).days + 1):
        day = lo + timedelta(days=offset)
        bucket_from, bucket_to, label = _bucket(day, params.group_by)
        row = rows.setdefault(bucket_from, {"label": label, "revenue": 0, "invoice_count": 0,
                                            "is_partial": bucket_to >= ctx.today})
        amount, count = sales.get(day, (0, 0))
        row["revenue"] += amount - refunds.get(day, 0)
        row["invoice_count"] += count
    result = list(rows.values())
    ranked = [r for r in result if not r["is_partial"]] or result  # a bucket still running is not best or worst
    pick = lambda row: {"label": row["label"], "revenue": row["revenue"]}  # noqa: E731
    return {
        "period_label": period_label(params), "group_by": params.group_by, "rows": result,
        "best": pick(max(ranked, key=lambda r: r["revenue"])), "worst": pick(min(ranked, key=lambda r: r["revenue"])),
        "average_revenue": _div(sum(r["revenue"] for r in ranked), len(ranked)),
    }


# ==========================================
# PRODUCTS AND STOCK
# ==========================================
def _sales_by_product(ctx: ToolContext, start: datetime, end: datetime):
    """Net quantity, revenue and gross profit per product in the range (returned units taken out)."""
    net_qty = InvoiceDetail.quantity - InvoiceDetail.returned_quantity
    line_revenue = func.round(InvoiceDetail.amount * net_qty / InvoiceDetail.quantity)
    return (
        select(InvoiceDetail.product_id.label("product_id"), func.sum(net_qty).label("quantity"),
               func.sum(line_revenue).label("revenue"),
               func.sum(line_revenue - InvoiceDetail.cost_price * net_qty).label("gross_profit"))
        .join(Invoice, InvoiceDetail.invoice_id == Invoice.id)
        .where(*_completed_in(start, end, ctx.store_id),
               InvoiceDetail.line_type != InvoiceLineType.COMBO_PARENT.value, InvoiceDetail.quantity > 0)
        .group_by(InvoiceDetail.product_id)
        .subquery()
    )


async def _top_products(ctx: ToolContext, params: TopProductsParams) -> ToolResult:
    sales = _sales_by_product(ctx, *_utc_range(*resolve_period(params, ctx.today)))
    qty, revenue, profit = (func.coalesce(c, 0) for c in (sales.c.quantity, sales.c.revenue, sales.c.gross_profit))
    metric = {"quantity": qty, "revenue": revenue, "gross_profit": profit}[params.sort_by]
    query = (select(Product.name, qty, revenue, profit, Product.stock_quantity).select_from(Product)
             .where(Product.store_id == ctx.store_id).limit(params.limit))
    if params.order == "top":
        query = (query.join(sales, sales.c.product_id == Product.id).where(sales.c.quantity > 0)
                 .order_by(metric.desc(), Product.name))
    else:  # slow sellers: products on sale today, unsold ones included; a combo sells through its child lines
        query = (query.outerjoin(sales, sales.c.product_id == Product.id)
                 .where(Product.is_deleted.is_(False), Product.product_type != ProductType.COMBO.value)
                 .order_by(metric.asc(), Product.name))
    rows = (await ctx.db.execute(query)).all()
    if not rows:
        return None
    return {"period_label": period_label(params), "sort_by": params.sort_by, "order": params.order,
            "items": [{"product_name": n, "quantity": _qty(q), "revenue": int(r), "gross_profit": int(p),
                       "stock": _qty(s)} for n, q, r, p, s in rows]}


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
        "near_expiry": [{"product_name": n, "quantity": _qty(q), "expiry_date": d.isoformat(),
                         "is_expired": d < ctx.today, "days_to_expiry": max((d - ctx.today).days, 0)}
                        for n, q, d in near],
    }


async def _inventory_overview(ctx: ToolContext, params: InventoryParams) -> ToolResult:
    sid = ctx.store_id
    tracked = (Product.store_id == sid, Product.is_deleted.is_(False), Product.is_inventory_tracked.is_(True))
    value = Product.stock_quantity * Product.average_cost
    total, skus, out_of_stock = (await ctx.db.execute(
        select(func.coalesce(func.sum(value), 0), func.count(Product.id),
               func.count(Product.id).filter(Product.stock_quantity <= 0))
        .where(*tracked))).one()
    if not skus:
        return None
    order = Product.stock_quantity if params.sort_by == "quantity" else value
    rows = (await ctx.db.execute(
        select(Product.name, Product.stock_quantity, value)
        .where(*tracked, Product.stock_quantity > 0)
        .order_by(order.desc(), Product.name)
        .limit(params.limit))).all()
    batches, expired_qty, expired_value = (await ctx.db.execute(
        select(func.count(InventoryBatch.id), func.coalesce(func.sum(InventoryBatch.quantity), 0),
               func.coalesce(func.sum(InventoryBatch.quantity * Product.average_cost), 0))
        .join(Product, InventoryBatch.product_id == Product.id)
        .where(InventoryBatch.store_id == sid, InventoryBatch.quantity > 0, Product.is_deleted.is_(False),
               InventoryBatch.expiry_date < ctx.today))).one()
    return {
        "sort_by": params.sort_by, "total_stock_value": round(total), "sku_count": int(skus),
        "out_of_stock_count": int(out_of_stock),
        "items": [{"product_name": n, "stock": _qty(s), "stock_value": round(v)} for n, s, v in rows],
        "expired_stock": {"batch_count": int(batches), "quantity": _qty(expired_qty),
                          "stock_value": round(expired_value)},
    }


async def _product_status(ctx: ToolContext, params: ProductStatusParams) -> ToolResult:
    # Every word of the query must be in the name, in any order. Accent-sensitive first, so "bơ" does not bring
    # back "bò"; if that finds nothing the query was typed without accents ("sua tuoi") or the plan model put
    # them back wrongly ("sửa tươi"), so fall back to matching word starts with diacritics ignored
    words = params.product_query.split()
    own = (Product.store_id == ctx.store_id, Product.is_deleted.is_(False))
    for match in (lambda w: Product.name.ilike(contains_pattern(w), escape=LIKE_ESCAPE),
                  lambda w: unaccent_word_match(Product.name, w)):
        matching = (*own, *(match(word) for word in words))
        total = (await ctx.db.execute(select(func.count(Product.id)).where(*matching))).scalar_one()
        if total:
            break
    else:
        return None
    sales = _sales_by_product(ctx, *_utc_range(*resolve_period(params, ctx.today)))
    qty, revenue = func.coalesce(sales.c.quantity, 0), func.coalesce(sales.c.revenue, 0)
    in_stock = (InventoryBatch.product_id == Product.id, InventoryBatch.quantity > 0)
    expired_qty = (select(func.coalesce(func.sum(InventoryBatch.quantity), 0))
                   .where(*in_stock, InventoryBatch.expiry_date < ctx.today).correlate(Product).scalar_subquery())
    nearest_expiry = (select(func.min(InventoryBatch.expiry_date))
                      .where(*in_stock, InventoryBatch.expiry_date >= ctx.today).correlate(Product).scalar_subquery())
    rows = (await ctx.db.execute(
        select(Product.name, Product.selling_price, Product.stock_quantity, Product.min_stock_alert, qty, revenue,
               expired_qty, nearest_expiry)
        .select_from(Product).outerjoin(sales, sales.c.product_id == Product.id)
        .where(*matching)
        .order_by(qty.desc(), Product.name)
        .limit(MATCH_LIMIT))).all()
    matches = []
    for name, price, stock, min_stock, sold, sold_revenue, expired, expiry in rows:
        # `sold_*`, not `quantity`: next to `stock` the model read a bare "quantity" as stock still in date.
        # The answer model has no date and must not subtract, so expired and sellable stock are given ready-made
        match = {"product_name": name, "selling_price": int(price), "stock": _qty(stock),
                 "sellable_stock": _qty(max(stock - expired, Decimal(0))), "min_stock": _qty(min_stock),
                 "sold_quantity": _qty(sold), "sold_revenue": int(sold_revenue)}
        if expired:
            match["expired_quantity"] = _qty(expired)
        if expiry:  # nearest batch still within its date
            match |= {"expiry_date": expiry.isoformat(), "days_to_expiry": (expiry - ctx.today).days}
        matches.append(match)
    return {"period_label": period_label(params), "match_count": int(total), "matches": matches}


# ==========================================
# DEBTS, CASH, PENDING INVOICES, TAX
# ==========================================
async def _supplier_debt(ctx: ToolContext, params: SupplierDebtParams) -> ToolResult:
    open_debt = and_(SupplierDebt.store_id == ctx.store_id, SupplierDebt.remain_amount > 0,
                     SupplierDebt.status.in_(("UNPAID", "PARTIAL")))
    overdue = and_(SupplierDebt.due_date.is_not(None), SupplierDebt.due_date < ctx.today)
    due_soon = and_(SupplierDebt.due_date >= ctx.today,
                    SupplierDebt.due_date <= ctx.today + timedelta(days=params.due_within_days))
    remain = func.sum(SupplierDebt.remain_amount)
    total, overdue_total, overdue_count, due_soon_total, suppliers = (await ctx.db.execute(
        select(func.coalesce(remain, 0), func.coalesce(remain.filter(overdue), 0),
               func.count(SupplierDebt.id).filter(overdue), func.coalesce(remain.filter(due_soon), 0),
               func.count(func.distinct(SupplierDebt.supplier_id)))
        .where(open_debt))).one()
    top = (await ctx.db.execute(
        select(Supplier.name, remain)
        .join(Supplier, SupplierDebt.supplier_id == Supplier.id)
        .where(open_debt)
        .group_by(Supplier.id, Supplier.name)
        .order_by(remain.desc(), Supplier.name)
        .limit(5))).all()
    debts = (await ctx.db.execute(
        select(ImportReceipt.receipt_code, Supplier.name, SupplierDebt.remain_amount, SupplierDebt.due_date)
        .join(Supplier, SupplierDebt.supplier_id == Supplier.id)
        .outerjoin(ImportReceipt, SupplierDebt.import_receipt_id == ImportReceipt.id)
        .where(open_debt, or_(overdue, due_soon))
        .order_by(SupplierDebt.due_date.asc().nulls_last(), SupplierDebt.remain_amount.desc())
        .limit(LIST_LIMIT))).all()
    return {
        "total_remain": int(total), "overdue_remain": int(overdue_total), "overdue_count": int(overdue_count),
        "due_within_days": params.due_within_days, "due_soon_remain": int(due_soon_total),
        "supplier_count": int(suppliers),
        "top_suppliers": [{"supplier_name": n, "remain": int(r)} for n, r in top],
        # only debts that need action (overdue, or due within the window), earliest due first
        "debts": [{"receipt_code": code, "supplier_name": name, "remain": int(amount),
                   "due_date": due.isoformat() if due else None,
                   "days_overdue": max((ctx.today - due).days, 0) if due else 0}
                  for code, name, amount, due in debts],
    }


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
    "compare_revenue_periods": _compare_revenue_periods,
    "get_revenue_breakdown": _revenue_breakdown,
    "get_top_products": _top_products,
    "get_low_stock_and_near_expiry": _low_stock_and_near_expiry,
    "get_inventory_overview": _inventory_overview,
    "get_product_status": _product_status,
    "get_supplier_debt": _supplier_debt,
    "get_account_balances": _account_balances,
    "get_pending_invoices": _pending_invoices,
    "get_current_tax_preview": _current_tax_preview,
}
