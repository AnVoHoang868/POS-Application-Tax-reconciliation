"""Real data tools for the AI assistant (M13 Module 3): read-only queries, same names and schemas as `TOOL_SPECS`.

Every query filters on `ctx.store_id`, which comes from the JWT (never from the question or the LLM), so a store
can only ever see its own figures. Result keys must be listed in `pii.ALLOWED_KEYS`, or they never reach the LLM.

The answer model is told not to compute numbers (prompts.ANSWER_SYSTEM), and the graph plans once with at most
`AI_MAX_PLAN_STEPS` calls. So every derived figure a question may need (averages, change percent, best and worst
bucket, rankings) is computed here and returned ready to quote.

Definitions, kept consistent with the rest of the app:
- revenue: `payment_amount` of COMPLETED POS invoices by `completed_at`, minus refunds of COMPLETED returns by
  `return_time` (same period); gross profit uses invoice lines (COMBO_PARENT lines are display only, BR enum note).
- active days: days of the period from the store's first sale up to today; a period is partial when it is still
  running or starts before the first sale. Daily averages use active days, so a running month compares fairly.
- slow sellers (`order = bottom`): lowest figure in the period, products without any sale included (D-M13-08).
- low stock / near expiry: same rules as the product list filters (products/service.py, BR-PRD-10).
- stock value: `stock_quantity × average_cost` (moving average cost, BR-PRD-06).
"""
from __future__ import annotations

from datetime import date, datetime, timedelta, timezone
from decimal import Decimal
from types import SimpleNamespace
from typing import Any, Optional

from pydantic import BaseModel
from sqlalchemy import and_, func, or_, select

from app.core.search import LIKE_ESCAPE, contains_pattern, unaccent_word_match
from app.db.enum import AccountStatus, AccountType, InvoiceStatus, ProductType, WebhookProvider
from app.db.models.account import Account
from app.db.models.debt import SupplierDebt
from app.db.models.inventory import ImportReceipt, Supplier
from app.db.models.invoice import Invoice
from app.db.models.product import InventoryBatch, Product
from app.db.models.return_order import ReturnOrder
from app.db.models.store import Store
from app.db.models.bank import BankTransaction, BankWebhook
from app.db.models.ledger import Reconciliation
from app.modules.reconciliation.service import ReconciliationService
from app.modules.tax.books.warning_labels import WARNING_LABELS
from app.modules.tax.engine.periods import due_date, quarter_last_day
from app.modules.tax.einvoice import queries as einvoice_queries
from app.modules.tax.service.declaration_queries import list_declarations
from app.modules.tax.service.inputs import find_profile
from app.modules.tax.service.summary import build_summary
from app.core.errors import AppError
from app.modules.ai.app_guide import APP_GUIDES, ETAX_NOTICE_GUIDE
from app.modules.ai.tools import (
    AppGuideParams, BreakdownParams, ComparePeriodsParams, InventoryParams, PeriodParams, ProductStatusParams,
    ReconciliationIssuesParams, SupplierDebtParams, TaxYearParams, ToolContext, ToolResult, TopProductsParams,
    period_label, previous_range, range_label, resolve_period, vn_date,
)
from app.modules.reports import queries as reports_queries
from app.modules.reports.service import ReportService
from app.services.ledger import VN_TZ, utcnow

LIST_LIMIT = 10  # rows per list in a tool result: enough to answer, small enough for the prompt
MATCH_LIMIT = 5  # products returned by a name lookup


def _qty(value: Decimal | None) -> int | float:
    q = value or Decimal(0)
    return int(q) if q == q.to_integral_value() else float(q)  # "30", not "30.0", when no fraction


def _div(total: int, n: int) -> int:
    return round(total / n) if n else 0


def _percent(new: int, old: int) -> Optional[float]:
    return round((new - old) * 100 / old, 1) if old > 0 else None  # no base to compare against → null


# Revenue, refund and profit definitions live in modules/reports/queries.py, shared with `/reports/*` (one source)
_utc_range = reports_queries.utc_range
_vn_day = reports_queries.vn_day
_completed_in = reports_queries.completed_in
_returns_in = reports_queries.returns_in


# ==========================================
# REVENUE AND PROFIT
# ==========================================
async def _sales_and_refunds(ctx: ToolContext, start: datetime, end: datetime) -> tuple[int, int, int, int]:
    """(sales, invoice count, refunds, return count) of the range."""
    t = await reports_queries.sales_and_refunds(ctx.db, ctx.store_id, start, end)
    return t.sales, t.order_count, t.refunds, t.return_count


async def _gross_profit(ctx: ToolContext, start: datetime, end: datetime) -> int:
    return await reports_queries.gross_profit(ctx.db, ctx.store_id, start, end)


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
    sale_day, return_day = _vn_day(Invoice.completed_at), _vn_day(ReturnOrder.return_time)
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


async def _sales_report(ctx: ToolContext, params: PeriodParams) -> ToolResult:
    """A detailed report of one period in a single call, so a small model does not have to combine four tools.

    Built only from functions that already exist: the totals of get_revenue_by_period, the split of
    get_revenue_breakdown (by day up to a month, else by month: at most 31 rows), the top 5 of get_top_products by
    revenue, and the cash/transfer totals of the /reports/cashflow screen. The figures therefore match those tools
    and the app's report screen. Money received is counted when the payment is confirmed, revenue when the invoice
    completes, so the two can differ slightly; the answer prompt says so."""
    period = params.model_dump()
    group_by = "day" if params.max_days() <= 31 else "month"
    split = await _revenue_breakdown(ctx, BreakdownParams(**period, group_by=group_by))
    if split is None:  # no sale yet in the period
        return None
    d_from, d_to = resolve_period(params, ctx.today)
    top = await _top_products(ctx, TopProductsParams(**period, limit=5, sort_by="revenue"))
    cash = await ReportService.cashflow(ctx.db, ctx.store_id, d_from, d_to)
    return {
        "period_label": period_label(params),
        **await _period_stats(ctx, d_from, d_to, await _first_sale_date(ctx)),
        "breakdown": {k: split[k] for k in ("group_by", "rows", "best", "worst", "average_revenue")},
        "top_products": top["items"] if top else [],
        "payments_received": {"cash": cash.total_cash, "transfer": cash.total_transfer, "fees": cash.total_fees},
    }


# ==========================================
# PRODUCTS AND STOCK
# ==========================================
def _sales_by_product(ctx: ToolContext, start: datetime, end: datetime):
    """Net quantity, revenue and gross profit per product in the range (returned units taken out)."""
    return reports_queries.sales_by_product(ctx.store_id, start, end)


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


# The meaning of every code a tool hands to the answer model. The model words a meaning; it never sees a code it
# could echo ("[revenue_group là UP_TO_EXEMPT]") or misread. An unknown code passes through unchanged.
CODE_LABELS: dict[str, dict[str, str]] = {
    "revenue_group": {
        "UP_TO_EXEMPT": "chưa vượt ngưỡng miễn thuế", "ABOVE_EXEMPT": "đã vượt ngưỡng miễn thuế",
        "OVER_PCT_MAX": "đã vượt mức tối đa của phương pháp tính thuế theo tỷ lệ trên doanh thu"},
    "year_end_type": {
        "ANNUAL_NOTICE": "cuối năm chỉ cần thông báo doanh thu năm (Mẫu 01/TKN-CNKD)",
        "QUARTER": "kê khai và nộp thuế theo quý (Mẫu 01/CNKD)"},
    "pit_method": {
        "REVENUE_PERCENT": "thuế TNCN tính theo tỷ lệ trên doanh thu",
        "PROFIT_BASED": "thuế TNCN tính theo thu nhập tính thuế (lợi nhuận)"},
    "scope_status": {
        "IN_SCOPE": "hệ thống tính được thuế cho cửa hàng", "OUT_OF_SCOPE": "ngoài phạm vi tính thuế của hệ thống"},
    "scope_reason": {
        "FORCED_OVER_3B": "doanh thu năm trước trên 3 tỷ đồng nên bắt buộc tính thuế TNCN theo lợi nhuận",
        "LOCKED": "cửa hàng đã chọn tính thuế TNCN theo lợi nhuận và lựa chọn này còn hiệu lực",
        "STORED_PROFIT_BASED": "hồ sơ thuế đang chọn tính thuế TNCN theo lợi nhuận"},
    "einvoice_status": {
        "NOT_REQUIRED": "chưa bắt buộc dùng hóa đơn điện tử",
        "OPTIONAL_REGISTERED": "chưa bắt buộc nhưng đã đăng ký dùng hóa đơn điện tử",
        "REQUIRED_PENDING_REGISTRATION": "đã bắt buộc dùng hóa đơn điện tử nhưng chưa đăng ký",
        "REGISTERED": "đã bắt buộc và đã đăng ký hóa đơn điện tử"},
    "declaration_status": {"DRAFT": "nháp", "FINALIZED": "đã chốt, chưa nộp", "SUBMITTED": "đã nộp"},
    "registration_status": {
        "NONE": "chưa đăng ký", "PENDING": "đã gửi đăng ký, chờ cơ quan thuế chấp nhận",
        "ACCEPTED": "đã được cơ quan thuế chấp nhận", "REJECTED": "bị cơ quan thuế từ chối"},
    "setup_status": {
        "NOT_CONNECTED": "chưa kết nối SePay", "WAITING_TAX_APPROVAL": "chờ cơ quan thuế duyệt",
        "NEEDS_SELECTION": "cần chọn tài khoản, mẫu và ký hiệu hóa đơn", "READY": "sẵn sàng phát hành",
        "SUSPENDED": "tạm ngừng", "REJECTED": "bị từ chối"},
    "missing_reason": {
        "NO_EINVOICE": "chưa có hóa đơn điện tử", "PENDING": "đang chờ phát hành", "FAILED": "phát hành lỗi",
        "CANCELLED": "đã hủy", "OUTCOME_UNKNOWN": "chưa rõ kết quả phát hành, cần người kiểm tra"},
    "result": {
        "MATCHED": "khớp", "MANUAL_CONFIRMED": "khớp (đã xác nhận tay trước đó)", "UNDERPAID": "thiếu tiền",
        "OVERPAID": "thừa tiền", "UNMATCHED": "không khớp"},
    "processing_status": {"UNHANDLED": "chờ xử lý", "RESOLVED": "đã xử lý"},
    "data_source": {"STATEMENT_IMPORT": "nhập sao kê", "WEBHOOK": "SePay tự báo khi tiền về", "MANUAL": "nhập tay"},
    "discrepancy_reason": {
        "NO_TRANSFER_CODE": "nội dung chuyển khoản không có mã chuyển khoản của hóa đơn nào",
        "ACCOUNT_MISMATCH": "tiền vào tài khoản khác với tài khoản của mã QR",
        "PAYMENT_ALREADY_MATCHED": "khoản thanh toán của hóa đơn đã khớp với một giao dịch khác",
        "EXPIRED_PAYMENT": "tiền về sau khi hóa đơn đã hết thời gian chờ thanh toán",
        "PAYMENT_CANCELLED": "hóa đơn đã bị hủy",
        "MANUAL_CONFIRMED_SHORT": "hóa đơn đã được xác nhận tay là đủ tiền nhưng tiền về ít hơn",
        "COLLECTED_PARTIAL": "đã nhận số tiền chuyển, phần còn lại thu bằng cách khác"},
}


# Every system code the answer must never show (graph.strip_internal_names). A fixed list, not an UPPER_SNAKE
# pattern: a store's own names ("BANK_01" for an account) are data the answer may quote.
INTERNAL_CODES = frozenset({code for labels in CODE_LABELS.values() for code in labels}
                           | {str(code) for code in WARNING_LABELS})


def _vi(field: str, code: Any) -> Optional[str]:
    return None if code is None else CODE_LABELS[field].get(str(code), str(code))


def _warning_text(warning: dict[str, Any]) -> str:
    """A tax warning in the engine's own Vietnamese words, so the model repeats a decided conclusion (e.g. tax paid
    earlier can be refunded once returns pull the year back under the threshold) instead of guessing from a code."""
    text = WARNING_LABELS.get(warning["code"], str(warning["code"]))
    return f"Quý {warning['quarter']}: {text}" if warning["quarter"] else text


async def _current_tax_preview(ctx: ToolContext, params: TaxYearParams) -> ToolResult:
    """`GET /tax/summary` of M11 for the store, trimmed to what an answer needs. Every figure and conclusion
    (revenue group, e-invoice obligation, warnings) comes from the tax engine; the model only words them."""
    try:
        s = await build_summary(ctx.db, ctx.store_id, params.tax_year or ctx.today.year, ctx.today)
    except AppError:  # year outside the engine's range: nothing to report
        return None
    q = s["current_quarter"]
    year = s["tax_year"]
    quarter_end = date(year + (q["quarter"] == 4), (q["quarter"] % 4) * 3 + 1, 1) - timedelta(days=1)
    profile = await find_profile(ctx.db, ctx.store_id, year)
    start = profile.business_start_date if profile else None
    started_this_year = bool(start and start.year == year)
    last_month = ctx.today.month if ctx.today.year == year else 12  # months of the year that have begun
    page = await list_declarations(ctx.db, ctx.store_id, ctx.today, tax_year=year, period_type=None, status=None,
                                   limit=50, cursor=None)
    declared = [{"period": _period_label(r), "status": r["status"], "total_payable": r["total_payable"]}
                for r in page["items"] if r["is_latest"] and r["status"] != "DRAFT"]
    return {
        # the year-end filing the engine's revenue group implies (NĐ 68 Điều 8): a notice below the threshold
        "year_end_type": _vi("year_end_type",
                             "ANNUAL_NOTICE" if str(s["revenue_group"]) == "UP_TO_EXEMPT" else "QUARTER"),
        "annual_notice_deadline": vn_date(due_date(year, "ANNUAL_NOTICE", 0)),  # weekend → next working day
        # the quarterly return is due at the end of the next quarter's first month (NĐ 68 Điều 8 khoản 3)
        "current_quarter_due_date": (vn_date(due_date(year, "QUARTER", q["quarter"]))
                                    if str(s["revenue_group"]) != "UP_TO_EXEMPT" else None),
        "business_start_date": vn_date(start) if start else None, "started_this_year": started_this_year,
        "months_active": (last_month - start.month + 1) if started_this_year else last_month,
        "declared_quarters": [{**d, "status": _vi("declaration_status", d["status"])} for d in declared],
        "declared_total_payable": sum(d["total_payable"] or 0 for d in declared if d["status"] == "SUBMITTED"),
        "tax_year": s["tax_year"], "as_of": vn_date(ctx.today), "through_quarter": s["through_quarter"],
        "revenue_cumulative": s["revenue_cumulative"], "exempt_threshold": s["exempt_threshold"],
        "pct_method_max": s["pct_method_max"], "revenue_group": _vi("revenue_group", s["revenue_group"]),
        "pit_method": _vi("pit_method", s["pit_method"]), "profile_exists": s["profile_exists"],
        "scope_status": _vi("scope_status", s["scope_status"]),
        "scope_reason": _vi("scope_reason", s["scope_reason"]),
        # engine `partial` = some revenue sits in an industry without a rate, so the tax figure is incomplete;
        # `is_running` = the quarter has not ended yet (the engine does not know today), both named for the model
        "current_quarter": {**{k: q[k] for k in ("quarter", "computed", "revenue_period", "vat_period", "pit_period",
                                                 "total_period", "revenue_cum", "vat_cum", "pit_cum", "total_cum")},
                            "is_running": ctx.today <= quarter_end, "tax_incomplete": q["partial"]},
        "einvoice_status": _vi("einvoice_status", s["einvoice_status"]),
        "einvoice_deadline": vn_date(s["einvoice_deadline"]) if s["einvoice_deadline"] else None,
        "blocked": s["blocked"],
        "warnings": [_warning_text(w) for w in s["warnings"]],
        "unsupported_products": [p["name"] for p in s["unsupported_products"]][:LIST_LIMIT],
    }


_PERIOD_TYPE_LABELS = {"QUARTER": "quý {no}/{year}", "ANNUAL_NOTICE": "thông báo cả năm {year}",
                       "ANNUAL_SETTLEMENT": "quyết toán năm {year}"}


def _period_label(row: dict[str, Any]) -> str:
    return _PERIOD_TYPE_LABELS.get(row["period_type"], "{year}").format(no=row["period_no"], year=row["tax_year"])


async def _tax_declarations(ctx: ToolContext, params: TaxYearParams) -> ToolResult:
    """Latest version of each declaration period (M11 list), newest first, with the days left to its due date
    computed here because the answer model has no calendar (D-M13-11)."""
    page = await list_declarations(ctx.db, ctx.store_id, ctx.today, tax_year=params.tax_year, period_type=None,
                                   status=None, limit=50, cursor=None)
    rows = [r for r in page["items"] if r["is_latest"]]
    items = [{
        "period": _period_label(r), "status": r["status"], "due_date": vn_date(r["due_date"]), "days_to_due": (r["due_date"] - ctx.today).days,
        "is_overdue": r["is_overdue"],
        "submitted_at": vn_date(r["submitted_at"].astimezone(VN_TZ).date()) if r["submitted_at"] else None,
        "total_payable": r["total_payable"],
    } for r in rows]
    open_items = [i for i in items if i["status"] != "SUBMITTED"]

    def shown(item: dict[str, Any]) -> dict[str, Any]:
        return {**item, "status": _vi("declaration_status", item["status"])}

    return {
        "tax_year": params.tax_year or ctx.today.year, "as_of": vn_date(ctx.today), "count": len(items),
        "draft_count": sum(i["status"] == "DRAFT" for i in items),
        "submitted_count": sum(i["status"] == "SUBMITTED" for i in items),
        "overdue_count": sum(i["is_overdue"] for i in items),
        "next_due": shown(min(open_items, key=lambda i: i["days_to_due"])) if open_items else None,
        "declarations": [shown(i) for i in items[:LIST_LIMIT]],
    }


async def _einvoice_status(ctx: ToolContext, params: BaseModel) -> ToolResult:
    """Registration state and the year's sales without an issued e-invoice (M11). The provider is not called."""
    now = utcnow()
    reg = await einvoice_queries.registration_view(ctx.db, ctx.store_id, ctx.today)
    missing = await einvoice_queries.list_missing(ctx.db, ctx.store_id, date(ctx.today.year, 1, 1), ctx.today,
                                                  ctx.today, now)
    return {
        "as_of": vn_date(ctx.today), "registration_status": _vi("registration_status", reg["registration_status"]),
        "setup_status": _vi("setup_status", reg["setup_status"]),
        "einvoice_status": _vi("einvoice_status", reg["einvoice_status"]),
        "einvoice_deadline": vn_date(reg["einvoice_deadline"]) if reg["einvoice_deadline"] else None,
        "overdue": reg["overdue"], "issuing_since": vn_date(reg["issuing_since"]) if reg["issuing_since"] else None,
        "missing_count": missing["count"], "missing_amount": sum(i["payment_amount"] for i in missing["items"]),
        "failed_count": sum(i["reason"] == "FAILED" for i in missing["items"]),
        "missing": [{"invoice_code": i["invoice_code"], "completed_at": vn_date(i["completed_at"].astimezone(VN_TZ).date()),
                     "payment_amount": i["payment_amount"], "reason": _vi("missing_reason", i["reason"]),
                     "error_message": i["error_message"]} for i in missing["items"][:LIST_LIMIT]],
    }


def _store_user(ctx: ToolContext) -> Any:
    # shortcut: the M10 service takes a User but reads only `store_id`; pass a stand-in instead of loading the
    # row. Replace with a `store_id` parameter if the service ever reads another attribute.
    return SimpleNamespace(store_id=ctx.store_id)


async def _auto_sync(ctx: ToolContext) -> dict[str, Any]:
    """Whether SePay pushes the store's transfers (the deployment team sets it up) and when it last did."""
    last = (await ctx.db.execute(select(BankWebhook.last_received_at).where(
        BankWebhook.store_id == ctx.store_id, BankWebhook.provider == WebhookProvider.SEPAY.value))).first()
    return {"enabled": last is not None,
            "last_received": last[0].astimezone(VN_TZ).strftime("%H:%M %d/%m/%Y") if last and last[0] else None}


async def _reconciliation_overview(ctx: ToolContext, params: BaseModel) -> ToolResult:
    """M10 dashboard for the store: no statement text reaches the model, only counts, sums and balances."""
    d = await ReconciliationService.dashboard(ctx.db, _store_user(ctx), date_from=None, date_to=None)
    if not d.counts and not d.accounts:
        return None
    return {
        "pending_count": d.pending_count, "pending_amount": d.pending_amount,
        "unverified_payment_count": d.unverified_payment_count, "auto_sync": await _auto_sync(ctx),
        "results": [{"result": _vi("result", c.result), "processing_status": _vi("processing_status", c.processing_status),
                     "count": c.count, "total_amount": c.amount} for c in d.counts],
        "accounts": [{"account_name": a.account_name, "book_balance": a.book_balance,
                      "statement_balance": a.statement_balance, "difference": a.difference,
                      "last_imported_at": vn_date(a.last_imported_at.astimezone(VN_TZ).date()) if a.last_imported_at else None}
                     for a in d.accounts],
    }


_ISSUE_RESULTS = {"underpaid": "UNDERPAID", "overpaid": "OVERPAID", "unmatched": "UNMATCHED"}


async def _reconciliation_issues(ctx: ToolContext, params: ReconciliationIssuesParams) -> ToolResult:
    """Unhandled bank lines with their invoice, or manually confirmed payments not yet seen on a statement (M10).
    The bank description is left out on purpose: it carries the payer's name and account number. The period filters
    bank lines by transaction date; it does not apply to `unverified`, whose list says so with period_label None."""
    if params.kind == "unverified":
        page = await ReconciliationService.unverified_payments(ctx.db, _store_user(ctx), limit=params.limit, cursor=None)
        return {"kind": params.kind, "period_label": None, "count": page.total, "total_amount": page.total_amount,
                "items": [{"invoice_code": p.invoice_code, "account_name": p.account_name,
                           "payment_amount": p.payment_amount, "hours_waiting": p.hours_waiting,
                           "confirmed_at": vn_date(p.confirmed_at.astimezone(VN_TZ).date())} for p in page.items]}
    conds = [Reconciliation.store_id == ctx.store_id]
    if params.invoice_code:
        conds.append(Invoice.invoice_code.ilike(contains_pattern(params.invoice_code), escape=LIKE_ESCAPE))
    else:
        conds.append(Reconciliation.processing_status == "UNHANDLED")
        if params.kind != "pending":
            conds.append(Reconciliation.result == _ISSUE_RESULTS[params.kind])
    if params.period is not None:
        start, end = _utc_range(*resolve_period(params, ctx.today))
        conds += [BankTransaction.transaction_time >= start, BankTransaction.transaction_time < end]
    stmt = (select(Reconciliation, Invoice.invoice_code, BankTransaction.transaction_time, BankTransaction.data_source)
            .join(BankTransaction, BankTransaction.id == Reconciliation.bank_transaction_id)
            .outerjoin(Invoice, Invoice.id == Reconciliation.invoice_id)
            .where(*conds).order_by(BankTransaction.transaction_time.desc()))
    rows = (await ctx.db.execute(stmt)).all()
    if not rows:
        return None
    items = [{"invoice_code": code, "result": _vi("result", r.result),
              "processing_status": _vi("processing_status", r.processing_status),
              "expected_amount": r.expected_amount, "actual_amount": r.actual_amount,
              "difference_amount": r.difference_amount,
              "discrepancy_reason": _vi("discrepancy_reason", r.discrepancy_reason),
              "source": _vi("data_source", source),
              "transaction_date": vn_date(when.astimezone(VN_TZ).date())} for r, code, when, source in rows]
    return {"kind": params.kind, "period_label": period_label(params) if params.period else None,
            "invoice_code": params.invoice_code, "count": len(items),
            "total_amount": sum(i["actual_amount"] for i in items), "items": items[:params.limit]}


async def _next_filing(ctx: ToolContext) -> dict[str, Any]:
    """The form, period and deadline this store files next, decided here because the model has no calendar."""
    year = ctx.today.year
    try:
        s = await build_summary(ctx.db, ctx.store_id, year, ctx.today)
        if ctx.today <= due_date(year - 1, "ANNUAL_NOTICE", 0):  # January: last year's filing is still open
            last = await build_summary(ctx.db, ctx.store_id, year - 1, ctx.today)
            if last["revenue_cumulative"]:
                year, s = year - 1, last
    except AppError:  # year outside the engine's range
        return {}
    kind, quarter, warnings = "ANNUAL_NOTICE", 4, []
    if str(s["revenue_group"]) != "UP_TO_EXEMPT":
        # returns are due from the quarter that passed the threshold on (NĐ 68 Điều 8 khoản 1)
        crossed = next((w["quarter"] for w in s["warnings"] if w["code"] == "EXEMPT_THRESHOLD_EXCEEDED"), 1)
        kind, quarter = "QUARTER", next(q for q in range(crossed, 5) if due_date(year, "QUARTER", q) >= ctx.today)
        if crossed > 1 and quarter == crossed:  # the engine taxes the year's whole revenue here; the law is silent
            warnings = [f"Quý {quarter}/{year} là quý đầu tiên vượt 01 tỷ đồng: PosTax tính thuế trên toàn bộ doanh thu từ "
                        "đầu năm, nên số thuế có thể lớn hơn số eTax Mobile tính từ doanh thu riêng của quý. Quy định chưa "
                        "nói rõ trường hợp này; hỏi cơ quan thuế quản lý cách nhập doanh thu trước khi nộp."]
    due, opens = due_date(year, kind, quarter), quarter_last_day(year, quarter) + timedelta(days=1)
    return {
        "revenue_group": _vi("revenue_group", s["revenue_group"]), "year_end_type": _vi("year_end_type", kind),
        "next_due": {"period": _period_label({"period_type": kind, "period_no": quarter, "tax_year": year}),
                     "status": (f"chưa hết kỳ, khai được từ {vn_date(opens)}" if ctx.today < opens
                                else "đã hết kỳ, khai được ngay"),
                     "due_date": vn_date(due), "days_to_due": (due - ctx.today).days},
        "warnings": warnings,
    }


async def _guide_status(ctx: ToolContext, topic: str) -> dict[str, Any]:
    """The store's current state for one guide, so the answer starts from where the owner is."""
    if topic == "einvoice_sepay":
        reg = await einvoice_queries.registration_view(ctx.db, ctx.store_id, ctx.today)
        return {"connection_status": _vi("setup_status", reg["setup_status"]),
                "einvoice_status": _vi("einvoice_status", reg["einvoice_status"])}
    if topic == "statement_import":
        banks = await ctx.db.scalar(select(func.count()).select_from(Account).where(
            Account.store_id == ctx.store_id, Account.account_type == AccountType.BANK.value,
            Account.status != AccountStatus.CLOSED.value))
        return {"bank_account_count": int(banks)}
    if topic == "resolve_reconciliation":
        d = await ReconciliationService.dashboard(ctx.db, _store_user(ctx), date_from=None, date_to=None)
        return {"pending_count": d.pending_count, "pending_amount": d.pending_amount,
                "unverified_payment_count": d.unverified_payment_count}
    if topic == "tax_filing":
        tax = await _current_tax_preview(ctx, TaxYearParams())
        return {k: tax[k] for k in ("revenue_group", "year_end_type", "annual_notice_deadline",
                                    "current_quarter_due_date")} if tax else {}
    if topic == "etax_mobile":
        return await _next_filing(ctx)
    return {"auto_sync": await _auto_sync(ctx)}


async def _app_guide(ctx: ToolContext, params: AppGuideParams) -> ToolResult:
    """Fixed steps written against the app's screens (app_guide.py) plus the store's state: the model repeats the
    steps instead of inventing buttons."""
    status = await _guide_status(ctx, params.topic)
    notice = (params.topic == "etax_mobile"
              and status.get("year_end_type") == _vi("year_end_type", "ANNUAL_NOTICE"))
    return {**(ETAX_NOTICE_GUIDE if notice else APP_GUIDES[params.topic]), "current_status": status}


DATA_TOOL_RUNNERS = {
    "get_today_overview": _today_overview,
    "get_revenue_by_period": _revenue_by_period,
    "compare_revenue_periods": _compare_revenue_periods,
    "get_revenue_breakdown": _revenue_breakdown,
    "get_sales_report": _sales_report,
    "get_top_products": _top_products,
    "get_low_stock_and_near_expiry": _low_stock_and_near_expiry,
    "get_inventory_overview": _inventory_overview,
    "get_product_status": _product_status,
    "get_supplier_debt": _supplier_debt,
    "get_account_balances": _account_balances,
    "get_pending_invoices": _pending_invoices,
    "get_current_tax_preview": _current_tax_preview,
    "get_tax_declarations": _tax_declarations,
    "get_einvoice_status": _einvoice_status,
    "get_reconciliation_overview": _reconciliation_overview,
    "get_reconciliation_issues": _reconciliation_issues,
    "get_app_guide": _app_guide,
}
