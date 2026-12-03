"""Management reports (M11 `/reports/*`, roadmap 6.11 M11-R2, R4, R5). Read only, every query filters on `store_id`.

Figures come from `queries.py`, the same code the AI data tools call, so the screens and the assistant agree.
Warning counts (low stock, near expiry, pending invoices, supplier debt, reconciliation, e-invoice) are the state
right now, not bound to the requested range. Time is passed in (`today`), never read here.
"""
from __future__ import annotations

import uuid
from datetime import date, timedelta
from decimal import Decimal
from typing import Optional

from sqlalchemy import func, or_, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError, validation_error
from app.core.pagination import clamp_limit, decode_cursor, encode_cursor
from app.db.enum import (
    EinvoiceStatus, ExpenseStatus, ExpenseType, InvoiceStatus, PaymentStatus, ProcessingStatus,
    StockMovementType,
)
from app.db.models.debt import SupplierDebt
from app.db.models.einvoice import InvoiceEinvoice
from app.db.models.expense import Expense, ExpenseCategory
from app.db.models.invoice import Invoice, InvoicePayment
from app.db.models.ledger import Reconciliation
from app.db.models.product import InventoryBatch, Product, StockMovement
from app.db.models.return_order import ReturnOrder
from app.db.models.store import Store
from app.modules.reports import queries as q
from app.modules.reports.schemas import (
    Cashflow, CashflowDay, InventoryItem, InventoryValuation, Overview, PrevPeriod, ProfitLoss, RevenuePoint,
    RevenueReport, TopProductItem, TopProducts,
)

MAX_RANGE_DAYS = 366
CASH_METHOD = "CASH"  # every other payment method (QR, transfer, card, wallet) counts as "transfer"


def resolve_range(d_from: Optional[date], d_to: Optional[date], today: date) -> tuple[date, date]:
    """Inclusive Vietnam-date range. Missing `from` falls back to `to` (or today), missing `to` to today."""
    d_to = d_to or today
    d_from = d_from or d_to
    if d_from > d_to:
        raise validation_error("from", "from phải nhỏ hơn hoặc bằng to")
    if (d_to - d_from).days + 1 > MAX_RANGE_DAYS:
        raise AppError("REPORT_RANGE_TOO_LARGE", f"Khoảng thời gian tối đa {MAX_RANGE_DAYS} ngày.", 400,
                       {"max_days": MAX_RANGE_DAYS})
    if q.vn_day_start_utc(d_from) is None or q.vn_day_start_utc(d_to, days_after=1) is None:
        raise validation_error("from", "ngày ngoài phạm vi hỗ trợ")
    return d_from, d_to


def _days(d_from: date, d_to: date):
    for offset in range((d_to - d_from).days + 1):
        yield d_from + timedelta(days=offset)


def _bucket(day: date, group_by: str) -> tuple[date, date, str]:
    """(first day, last day, label) of the bucket a day falls in. Weeks start on Monday."""
    if group_by == "day":
        return day, day, day.strftime("%d/%m/%Y")
    if group_by == "week":
        monday = day - timedelta(days=day.weekday())
        return monday, monday + timedelta(days=6), f"Tuần từ {monday.strftime('%d/%m/%Y')}"
    first = day.replace(day=1)
    nxt = first.replace(year=first.year + 1, month=1) if first.month == 12 else first.replace(month=first.month + 1)
    return first, nxt - timedelta(days=1), f"Tháng {first.month}/{first.year}"


def _round_value(quantity, average_cost):
    return func.round(quantity * average_cost)


def _inventory_filter(store_id: uuid.UUID, include_zero: bool, stock_filter: str = "all") -> list:
    conditions = [Product.store_id == store_id, Product.is_deleted.is_(False), Product.is_inventory_tracked.is_(True)]
    if stock_filter == "low":  # still in stock but at or under its alert level
        conditions += [Product.stock_quantity > 0, Product.stock_quantity <= Product.min_stock_alert]
    elif stock_filter == "out":
        conditions.append(Product.stock_quantity <= 0)
    elif not include_zero:
        conditions.append(Product.stock_quantity > 0)
    return conditions


class ReportService:
    # ------------------------------------------------------------------ cash flow
    @staticmethod
    async def _cash_by_day(db: AsyncSession, store_id: uuid.UUID, d_from: date, d_to: date) -> dict[date, dict[str, int]]:
        """Per VN day: cash and transfer received (confirmed payments), fees, refunds paid out."""
        start, end = q.utc_range(d_from, d_to)
        rows: dict[date, dict[str, int]] = {d: {"cash": 0, "transfer": 0, "fees": 0, "refunded": 0}
                                            for d in _days(d_from, d_to)}
        day = q.vn_day(InvoicePayment.confirmed_at)
        is_cash = InvoicePayment.payment_method == CASH_METHOD
        paid = (await db.execute(
            select(day, func.coalesce(func.sum(InvoicePayment.payment_amount).filter(is_cash), 0),
                   func.coalesce(func.sum(InvoicePayment.payment_amount).filter(~is_cash), 0),
                   func.coalesce(func.sum(InvoicePayment.payment_fee), 0))
            .where(InvoicePayment.store_id == store_id, InvoicePayment.status == PaymentStatus.CONFIRMED.value,
                   InvoicePayment.confirmed_at >= start, InvoicePayment.confirmed_at < end)
            .group_by(day))).all()
        for d, cash, transfer, fees in paid:
            rows[d].update(cash=int(cash), transfer=int(transfer), fees=int(fees))
        ret_day = q.vn_day(ReturnOrder.return_time)
        refunds = (await db.execute(
            select(ret_day, func.coalesce(func.sum(ReturnOrder.total_refund_amount), 0))
            .where(*q.returns_in(start, end, store_id)).group_by(ret_day))).all()
        for d, amount in refunds:
            rows[d]["refunded"] = int(amount)
        return rows

    @staticmethod
    async def cashflow(db: AsyncSession, store_id: uuid.UUID, d_from: date, d_to: date) -> Cashflow:
        rows = await ReportService._cash_by_day(db, store_id, d_from, d_to)
        by_day = [CashflowDay(date=d, net=r["cash"] + r["transfer"] - r["fees"] - r["refunded"], **r)
                  for d, r in rows.items()]
        total = {k: sum(r[k] for r in rows.values()) for k in ("cash", "transfer", "fees", "refunded")}
        return Cashflow(
            from_=d_from, to=d_to, total_received=total["cash"] + total["transfer"], total_cash=total["cash"],
            total_transfer=total["transfer"], total_fees=total["fees"], total_refunded=total["refunded"],
            net=total["cash"] + total["transfer"] - total["fees"] - total["refunded"], by_day=by_day)

    # ------------------------------------------------------------------ revenue series
    @staticmethod
    async def revenue(
        db: AsyncSession, store_id: uuid.UUID, d_from: date, d_to: date, group_by: str, *,
        payment_method: Optional[str] = None, created_by: Optional[uuid.UUID] = None,
    ) -> RevenueReport:
        start, end = q.utc_range(d_from, d_to)
        sale_day, return_day = q.vn_day(Invoice.completed_at), q.vn_day(ReturnOrder.return_time)
        sales = {d: (int(amount), int(n)) for d, amount, n in (await db.execute(
            select(sale_day, func.sum(Invoice.payment_amount), func.count(Invoice.id))
            .where(*q.completed_in(start, end, store_id), *q.invoice_scope(store_id, payment_method, created_by))
            .group_by(sale_day))).all()}
        refunds = {d: int(amount) for d, amount in (await db.execute(
            select(return_day, func.sum(ReturnOrder.total_refund_amount))
            .where(*q.returns_in(start, end, store_id), *q.returns_scope(store_id, payment_method, created_by))
            .group_by(return_day))).all()}

        buckets: dict[date, dict] = {}
        for day in _days(d_from, d_to):  # every bucket of the range, empty ones as zero, so a chart has no gaps
            first, last, label = _bucket(day, group_by)
            b = buckets.setdefault(first, {"bucket_start": max(first, d_from), "bucket_end": min(last, d_to),
                                           "label": label, "revenue": 0, "order_count": 0, "refund_amount": 0})
            amount, count = sales.get(day, (0, 0))
            b["revenue"] += amount
            b["order_count"] += count
            b["refund_amount"] += refunds.get(day, 0)
        points = [RevenuePoint(net_revenue=b["revenue"] - b["refund_amount"], **b) for b in buckets.values()]
        return RevenueReport(
            from_=d_from, to=d_to, group_by=group_by, total_revenue=sum(p.revenue for p in points),
            total_orders=sum(p.order_count for p in points), total_refund_amount=sum(p.refund_amount for p in points),
            total_net_revenue=sum(p.net_revenue for p in points), points=points)

    # ------------------------------------------------------------------ top products
    @staticmethod
    async def top_products(
        db: AsyncSession, store_id: uuid.UUID, d_from: date, d_to: date, *, limit: int, by: str, with_profit: bool,
    ) -> TopProducts:
        sales = q.sales_by_product(store_id, *q.utc_range(d_from, d_to))
        metric = {"quantity": sales.c.quantity, "revenue": sales.c.revenue, "profit": sales.c.gross_profit}[by]
        rows = (await db.execute(
            select(Product.id, Product.name, Product.sku, sales.c.quantity, sales.c.revenue, sales.c.gross_profit)
            .join(sales, sales.c.product_id == Product.id)
            .where(Product.store_id == store_id, sales.c.quantity > 0)
            .order_by(metric.desc(), Product.name, Product.id).limit(limit))).all()
        return TopProducts(items=[
            TopProductItem(product_id=pid, name=name, sku=sku, quantity=qty, revenue=int(rev),
                           profit=int(profit) if with_profit else None)
            for pid, name, sku, qty, rev, profit in rows])

    # ------------------------------------------------------------------ profit and loss
    @staticmethod
    async def _operating_expense(db: AsyncSession, store_id: uuid.UUID, start, end) -> int:
        return int((await db.execute(
            select(func.coalesce(func.sum(Expense.amount), 0))
            .join(ExpenseCategory, ExpenseCategory.id == Expense.category_id)
            .where(Expense.store_id == store_id, Expense.status == ExpenseStatus.ACTIVE.value,
                   ExpenseCategory.type == ExpenseType.EXPENSE.value,
                   Expense.expense_time >= start, Expense.expense_time < end))).scalar_one())

    @staticmethod
    async def _payment_fees(db: AsyncSession, store_id: uuid.UUID, start, end) -> int:
        return int((await db.execute(
            select(func.coalesce(func.sum(InvoicePayment.payment_fee), 0))
            .where(InvoicePayment.store_id == store_id, InvoicePayment.status == PaymentStatus.CONFIRMED.value,
                   InvoicePayment.confirmed_at >= start, InvoicePayment.confirmed_at < end))).scalar_one())

    @staticmethod
    async def _shrinkage(db: AsyncSession, store_id: uuid.UUID, start, end) -> int:
        """Cost of stock written off (`WRITE_OFF`) or found short in a count (`ADJUST_OUT`), at the cost on the movement."""
        return int((await db.execute(
            select(func.coalesce(func.sum(-StockMovement.quantity * StockMovement.unit_cost), 0))
            .where(StockMovement.store_id == store_id,
                   StockMovement.movement_type.in_((StockMovementType.WRITE_OFF.value, StockMovementType.ADJUST_OUT.value)),
                   StockMovement.occurred_at >= start, StockMovement.occurred_at < end))).scalar_one())

    @staticmethod
    async def profit_loss(db: AsyncSession, store_id: uuid.UUID, d_from: date, d_to: date) -> ProfitLoss:
        """Management profit and loss (M11-R4); not the tax declaration figures.

        Assumptions (the roadmap marks shrinkage and payment fees `[CẦN DUYỆT]`):
        - cost of goods = captured line cost sold minus captured cost of ALL returned lines (returned goods go back to
          stock first; a return that is not restocked is then written off, so its loss lands in `shrinkage`, once);
        - shrinkage = WRITE_OFF + ADJUST_OUT (count shortage) valued at the cost on the stock movement; count surplus
          (ADJUST_IN) is not netted off;
        - payment fees = fees of payments confirmed in the range (cash basis, same as the cash flow).
        """
        start, end = q.utc_range(d_from, d_to)
        totals = await q.sales_and_refunds(db, store_id, start, end)
        net = totals.sales - totals.refunds
        cogs = await q.cost_of_goods(db, store_id, start, end)
        opex = await ReportService._operating_expense(db, store_id, start, end)
        fees = await ReportService._payment_fees(db, store_id, start, end)
        shrink = await ReportService._shrinkage(db, store_id, start, end)
        gross = net - cogs
        return ProfitLoss(
            from_=d_from, to=d_to, sales_amount=totals.sales, refund_amount=totals.refunds, net_revenue=net,
            cost_of_goods=cogs, gross_profit=gross, operating_expense=opex, payment_fees=fees, shrinkage=shrink,
            net_profit=gross - opex - fees - shrink)

    # ------------------------------------------------------------------ inventory
    @staticmethod
    async def inventory_valuation(
        db: AsyncSession, store_id: uuid.UUID, *, limit: int, cursor: Optional[str], include_zero: bool,
        stock_filter: str = "all", search: Optional[str] = None,
    ) -> InventoryValuation:
        limit, offset = clamp_limit(limit), decode_cursor(cursor)
        scope = _inventory_filter(store_id, include_zero, stock_filter)
        listed = list(scope)  # the totals ignore the search box; only the listed rows narrow down
        term = (search or "").strip()
        if term:
            pattern = "%" + term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
            listed.append(or_(Product.name.ilike(pattern, escape="\\"), Product.sku.ilike(pattern, escape="\\")))
        value = _round_value(Product.stock_quantity, Product.average_cost)
        total_value, total_qty, count = (await db.execute(
            select(func.coalesce(func.sum(value), 0), func.coalesce(func.sum(Product.stock_quantity), 0),
                   func.count(Product.id)).where(*scope))).one()
        rows = (await db.execute(
            select(Product.id, Product.name, Product.sku, Product.stock_quantity, Product.average_cost, value,
                   Product.min_stock_alert)
            .where(*listed).order_by(value.desc(), Product.name, Product.id)
            .limit(limit + 1).offset(offset))).all()
        items = [InventoryItem(product_id=pid, name=name, sku=sku, quantity=qty, average_cost=int(cost), value=int(val),
                              min_stock_alert=alert)
                 for pid, name, sku, qty, cost, val, alert in rows[:limit]]
        return InventoryValuation(
            total_value=int(total_value), total_quantity=Decimal(total_qty), product_count=int(count), items=items,
            next_cursor=encode_cursor(offset + limit) if len(rows) > limit else None)

    # ------------------------------------------------------------------ overview
    @staticmethod
    async def overview(db: AsyncSession, store_id: uuid.UUID, d_from: date, d_to: date, today: date) -> Overview:
        start, end = q.utc_range(d_from, d_to)
        totals = await q.sales_and_refunds(db, store_id, start, end)
        length = (d_to - d_from).days + 1
        prev_from, prev_to = d_from - timedelta(days=length), d_from - timedelta(days=1)
        prev_start, prev_end = q.utc_range(prev_from, prev_to)
        prev_totals = await q.sales_and_refunds(db, store_id, prev_start, prev_end)

        cash = await ReportService._cash_by_day(db, store_id, d_from, d_to)
        cash_in = sum(r["cash"] for r in cash.values())
        transfer_in = sum(r["transfer"] for r in cash.values())
        net_received = cash_in + transfer_in - sum(r["fees"] + r["refunded"] for r in cash.values())

        inventory_value = int((await db.execute(
            select(func.coalesce(func.sum(_round_value(Product.stock_quantity, Product.average_cost)), 0))
            .where(*_inventory_filter(store_id, include_zero=False)))).scalar_one())
        low_stock = (await db.execute(
            select(func.count(Product.id))
            .where(Product.store_id == store_id, Product.is_deleted.is_(False), Product.is_inventory_tracked.is_(True),
                   Product.stock_quantity <= Product.min_stock_alert))).scalar_one()
        store = await db.get(Store, store_id)
        days = int((store.settings or {}).get("near_expiry_days", 30)) if store else 30
        near_expiry = (await db.execute(  # products whose batches in stock expire within the window, as the product list filter
            select(func.count(func.distinct(Product.id)))
            .join(InventoryBatch, InventoryBatch.product_id == Product.id)
            .where(Product.store_id == store_id, Product.is_deleted.is_(False), Product.track_expiry.is_(True),
                   InventoryBatch.quantity > 0, InventoryBatch.expiry_date <= today + timedelta(days=days)))).scalar_one()
        # Pending invoices that are still payable; the expiry job closes the rest, so they are not counted
        pending = (await db.execute(
            select(func.count(Invoice.id))
            .where(Invoice.store_id == store_id, Invoice.status == InvoiceStatus.PENDING_PAYMENT.value,
                   or_(Invoice.pending_expires_at.is_(None), Invoice.pending_expires_at > func.now())))).scalar_one()
        open_debt = (SupplierDebt.store_id == store_id, SupplierDebt.remain_amount > 0,
                     SupplierDebt.status.in_(("UNPAID", "PARTIAL")))
        debt_total, debt_overdue = (await db.execute(
            select(func.coalesce(func.sum(SupplierDebt.remain_amount), 0),
                   func.count(SupplierDebt.id).filter(SupplierDebt.due_date.is_not(None), SupplierDebt.due_date < today))
            .where(*open_debt))).one()
        unmatched = (await db.execute(
            select(func.count(Reconciliation.id))
            .where(Reconciliation.store_id == store_id,
                   Reconciliation.processing_status == ProcessingStatus.UNHANDLED.value))).scalar_one()
        failed_einvoice = (await db.execute(
            select(func.count(InvoiceEinvoice.id))
            .where(InvoiceEinvoice.store_id == store_id,
                   InvoiceEinvoice.status == EinvoiceStatus.FAILED.value))).scalar_one()
        return Overview(
            from_=d_from, to=d_to, revenue_net=totals.sales - totals.refunds,
            gross_profit=await q.gross_profit(db, store_id, start, end),
            expense_total=await ReportService._operating_expense(db, store_id, start, end), net_received=net_received,
            order_count=totals.order_count, cash_received=cash_in, transfer_received=transfer_in,
            inventory_value=inventory_value, low_stock_count=int(low_stock), near_expiry_count=int(near_expiry),
            pending_invoice_count=int(pending), supplier_debt_overdue_count=int(debt_overdue),
            supplier_debt_total=int(debt_total),
            prev_period=PrevPeriod(revenue_net=prev_totals.sales - prev_totals.refunds,
                                   gross_profit=await q.gross_profit(db, store_id, prev_start, prev_end)),
            unmatched_reconciliation_count=int(unmatched), failed_einvoice_count=int(failed_einvoice))
