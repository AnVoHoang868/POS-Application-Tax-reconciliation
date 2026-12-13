"""Period bridge (plan M10+M11 section 6.3, `GET /reconciliation/period-bridge`): for one period, how the money that
arrived on the bank statements was explained, how the confirmed transfer payments of the period's invoices were proven
by statements, and which days have no bank line at all. Per bank account plus totals; read only.

Two figures from other modules sit next to the bank figures so the owner can compare: the declared revenue of the
period (M11 collector, the same code the declaration uses) and the other-income vouchers that are not in it yet.
"""
from __future__ import annotations

import re
import uuid
from collections import defaultdict
from datetime import date, datetime, timedelta
from typing import Optional

from sqlalchemy import and_, func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import validation_error
from app.db.enum import (
    AccountStatus, AccountType, BankTxnType, InvoiceStatus, PaymentStatus, ProcessingStatus, ResolutionAction,
)
from app.db.models.account import Account
from app.db.models.bank import BankTransaction
from app.db.models.invoice import Invoice, InvoicePayment
from app.db.models.ledger import Reconciliation
from app.modules.reconciliation.review import (
    SEEN_RESULTS, open_amount_sql, unclassified_other_income, unverified_manual_payments,
)
from app.modules.reconciliation.schemas import (
    AccountBridge, BridgeCoverage, BridgeStatement, BridgeTransfers, PeriodBridge, ReviewFigure,
)
from app.modules.tax.engine.periods import VN_TZ, quarter_first_day, quarter_last_day, quarter_range_utc

VN_ZONE = "Asia/Ho_Chi_Minh"  # Postgres time zone name for `timezone(...)` (same as the tax collector)
_PERIOD = re.compile(r"^(\d{4})(?:-Q([1-4]))?$")
MAX_MISSING_DAYS_LISTED = 31


def parse_period(period: str) -> tuple[date, date, datetime, datetime]:
    """`2026` (whole year) or `2026-Q3` -> (first day, last day, start UTC, end UTC)."""
    found = _PERIOD.match(period.strip())
    if found is None:
        raise validation_error("period", "expected YYYY or YYYY-Qn")
    year, quarter = int(found.group(1)), found.group(2)
    first, last = (1, 4) if quarter is None else (int(quarter), int(quarter))
    return (quarter_first_day(year, first), quarter_last_day(year, last),
            quarter_range_utc(year, first)[0], quarter_range_utc(year, last)[1])


def _statement(rows) -> BridgeStatement:
    out = BridgeStatement()
    by_reason: dict[str, int] = defaultdict(int)
    for result, status, action, reason, count, actual, open_amount in rows:
        count, actual, open_amount = int(count), int(actual), int(open_amount)
        if result in SEEN_RESULTS:
            out.applied_to_invoices += actual - open_amount
        if status == ProcessingStatus.UNHANDLED.value:
            out.unresolved_count += count
            out.unresolved_amount += open_amount
        elif action == ResolutionAction.RECORD_OTHER_INCOME.value:
            out.other_income += open_amount
        elif action == ResolutionAction.CLASSIFY_NON_REVENUE.value:
            out.non_revenue += open_amount
            by_reason[reason or "OTHER"] += open_amount
        elif action == ResolutionAction.REFUND_CUSTOMER.value:
            out.refunds += open_amount
    out.non_revenue_by_reason = dict(sorted(by_reason.items()))
    return out


def _add(total: BridgeStatement, part: BridgeStatement) -> None:
    for name in ("credit_count", "credit_amount", "debit_amount", "applied_to_invoices", "other_income",
                 "non_revenue", "refunds", "unresolved_count", "unresolved_amount"):
        setattr(total, name, getattr(total, name) + getattr(part, name))
    merged = defaultdict(int, total.non_revenue_by_reason)
    for reason, amount in part.non_revenue_by_reason.items():
        merged[reason] += amount
    total.non_revenue_by_reason = dict(sorted(merged.items()))


async def build_period_bridge(db: AsyncSession, store_id: uuid.UUID, period: str, *, now: datetime) -> PeriodBridge:
    first_day, last_day, start, end = parse_period(period)
    accounts = (await db.execute(select(Account).where(
        Account.store_id == store_id, Account.account_type == AccountType.BANK.value,
        Account.status != AccountStatus.CLOSED.value).order_by(Account.name, Account.id))).scalars().all()
    in_window = [BankTransaction.store_id == store_id, BankTransaction.transaction_time >= start,
                 BankTransaction.transaction_time < end]

    # How each money-in line of the period ended up (one row per account and outcome)
    outcomes: dict[uuid.UUID, list] = defaultdict(list)
    for row in (await db.execute(
            select(BankTransaction.account_id, Reconciliation.result, Reconciliation.processing_status,
                   Reconciliation.resolution_action, Reconciliation.non_revenue_reason, func.count(),
                   func.sum(Reconciliation.actual_amount), func.sum(open_amount_sql()))
            .select_from(Reconciliation)
            .join(BankTransaction, BankTransaction.id == Reconciliation.bank_transaction_id)
            .where(Reconciliation.store_id == store_id, *in_window)
            .group_by(BankTransaction.account_id, Reconciliation.result, Reconciliation.processing_status,
                      Reconciliation.resolution_action, Reconciliation.non_revenue_reason))).all():
        outcomes[row[0]].append(row[1:])
    # Every line of the period by direction (credits also count lines without a result, which do not exist today)
    totals_by_type: dict[tuple[uuid.UUID, str], tuple[int, int]] = {
        (account_id, txn_type): (int(count), int(amount))
        for account_id, txn_type, count, amount in (await db.execute(
            select(BankTransaction.account_id, BankTransaction.transaction_type, func.count(),
                   func.sum(BankTransaction.amount))
            .where(*in_window).group_by(BankTransaction.account_id, BankTransaction.transaction_type))).all()}
    # Confirmed transfer payments of invoices completed in the period: proven by a statement line or not
    # (Postgres cannot GROUP BY a correlated EXISTS, so the proven payments come from a joined subquery)
    proven = (select(Reconciliation.payment_id.label("payment_id"))
              .where(Reconciliation.store_id == store_id, Reconciliation.result.in_(SEEN_RESULTS))
              .distinct().subquery())
    seen = proven.c.payment_id.is_not(None)
    transfers: dict[tuple[uuid.UUID, bool], tuple[int, int]] = {
        (account_id, bool(flag)): (int(count), int(amount))
        for account_id, flag, count, amount in (await db.execute(
            select(InvoicePayment.account_id, seen, func.count(), func.sum(InvoicePayment.payment_amount))
            .select_from(InvoicePayment)
            .join(Invoice, and_(Invoice.id == InvoicePayment.invoice_id, Invoice.store_id == store_id))
            .outerjoin(proven, proven.c.payment_id == InvoicePayment.id)
            .where(InvoicePayment.store_id == store_id, InvoicePayment.status == PaymentStatus.CONFIRMED.value,
                   InvoicePayment.transfer_code.is_not(None), Invoice.status == InvoiceStatus.COMPLETED.value,
                   Invoice.completed_at >= start, Invoice.completed_at < end)
            .group_by(InvoicePayment.account_id, seen))).all()}
    # Coverage: Vietnam days of the period (up to today) with at least one line, and the latest import of the account
    local_day = func.date(func.timezone(VN_ZONE, BankTransaction.transaction_time))
    days_with_lines: dict[uuid.UUID, set[date]] = defaultdict(set)
    for account_id, day in (await db.execute(
            select(BankTransaction.account_id, local_day).where(*in_window).distinct())).all():
        days_with_lines[account_id].add(day)
    imported = dict((await db.execute(
        select(BankTransaction.account_id, func.max(BankTransaction.imported_at))
        .where(BankTransaction.store_id == store_id).group_by(BankTransaction.account_id))).all())
    today = now.astimezone(VN_TZ).date()
    coverage_last = min(last_day, today)
    period_days = [first_day + timedelta(days=i) for i in range((coverage_last - first_day).days + 1)]

    statement_total, transfers_total = BridgeStatement(), BridgeTransfers()
    items: list[AccountBridge] = []
    for account in accounts:
        statement = _statement(outcomes.get(account.id, []))
        statement.credit_count, statement.credit_amount = totals_by_type.get(
            (account.id, BankTxnType.CREDIT.value), (0, 0))
        statement.debit_amount = totals_by_type.get((account.id, BankTxnType.DEBIT.value), (0, 0))[1]
        seen = transfers.get((account.id, True), (0, 0))
        unseen = transfers.get((account.id, False), (0, 0))
        proof = BridgeTransfers(seen_count=seen[0], seen_amount=seen[1], unseen_count=unseen[0], unseen_amount=unseen[1])
        missing = [day for day in period_days if day not in days_with_lines.get(account.id, set())]
        items.append(AccountBridge(
            account_id=account.id, account_name=account.name, statement=statement, transfers=proof,
            coverage=BridgeCoverage(
                days_in_period=len(period_days), days_with_lines=len(period_days) - len(missing),
                missing_days=missing[:MAX_MISSING_DAYS_LISTED], last_imported_at=imported.get(account.id))))
        _add(statement_total, statement)
        for name in ("seen_count", "seen_amount", "unseen_count", "unseen_amount"):
            setattr(transfers_total, name, getattr(transfers_total, name) + getattr(proof, name))

    from app.modules.tax.collector.revenue import collect_net_revenue_by_industry  # lazy: tax imports M10 review too

    declared = await collect_net_revenue_by_industry(db, store_id, start, end)
    unclassified = await unclassified_other_income(db, store_id, start, end)
    unverified = await unverified_manual_payments(db, store_id, start, end, now=now)
    return PeriodBridge(
        period=period.strip(), date_from=first_day, date_to=last_day, accounts=items,
        statement=statement_total, transfers=transfers_total, declared_revenue=sum(declared.values()),
        unclassified_other_income=ReviewFigure(count=unclassified.count, amount=unclassified.amount),
        unverified_manual_payments=ReviewFigure(count=unverified.count, amount=unverified.amount))
