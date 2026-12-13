"""What M10 hands to the other modules (M11 tax warnings and books, the period bridge): read-only figures over a UTC
window, every query filtered by `store_id`. Nothing here writes, and nothing here imports the M10 service, so the tax
module can import this file without pulling the import/resolve machinery.

- "Seen on a statement": a payment whose money showed up on a bank line (MATCHED, MANUAL_CONFIRMED, OVERPAID).
- "Open amount" of a bank line: the money not yet explained, i.e. the excess once the payment was honored, else all
  of it (BR-REC-03).
"""
from __future__ import annotations

import uuid
from dataclasses import dataclass
from datetime import datetime, timedelta

from sqlalchemy import ColumnElement, and_, case, exists, func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.db.enum import (
    ConfirmationSource, ExpenseStatus, ExpenseType, PaymentStatus, ProcessingStatus, ReconciliationResult,
)
from app.db.models.bank import BankTransaction
from app.db.models.expense import Expense, ExpenseCategory
from app.db.models.invoice import InvoicePayment
from app.db.models.ledger import Reconciliation
from app.modules.pos.lifecycle import load_store_settings

DEFAULT_REVIEW_HOURS = 48  # Store.settings.manual_confirm_review_hours (BR-POS-08)
# Results that prove the payment's money arrived on a statement
SEEN_RESULTS = (ReconciliationResult.MATCHED.value, ReconciliationResult.MANUAL_CONFIRMED.value,
                ReconciliationResult.OVERPAID.value)


@dataclass(frozen=True, slots=True)
class ReviewCount:
    count: int
    amount: int


def seen_on_statement() -> ColumnElement[bool]:
    """EXISTS: the payment of the current `InvoicePayment` row has a bank line proving its money arrived."""
    return exists().where(Reconciliation.payment_id == InvoicePayment.id, Reconciliation.result.in_(SEEN_RESULTS))


def open_amount_sql() -> ColumnElement[int]:
    return case((Reconciliation.result.in_(SEEN_RESULTS), Reconciliation.difference_amount),
                else_=Reconciliation.actual_amount)


def open_amount(rec: Reconciliation) -> int:
    """Money of the bank line not yet explained: the excess once the payment was honored, else all of it."""
    return rec.difference_amount if rec.result in SEEN_RESULTS else rec.actual_amount


async def review_hours(db: AsyncSession, store_id: uuid.UUID) -> int:
    settings = await load_store_settings(db, store_id)
    return int(settings.get("manual_confirm_review_hours", DEFAULT_REVIEW_HOURS))


def _count(row) -> ReviewCount:
    count, amount = row
    return ReviewCount(int(count or 0), int(amount or 0))


async def unresolved_bank_lines(db: AsyncSession, store_id: uuid.UUID, start: datetime, end: datetime) -> ReviewCount:
    """Money-in lines with `transaction_time` in [start, end) whose result is still UNHANDLED, and their open amount."""
    return _count((await db.execute(
        select(func.count(), func.coalesce(func.sum(open_amount_sql()), 0))
        .select_from(Reconciliation)
        .join(BankTransaction, BankTransaction.id == Reconciliation.bank_transaction_id)
        .where(Reconciliation.store_id == store_id,
               Reconciliation.processing_status == ProcessingStatus.UNHANDLED.value,
               BankTransaction.transaction_time >= start, BankTransaction.transaction_time < end))).one())


def unverified_manual_conditions(store_id: uuid.UUID, deadline: datetime) -> list[ColumnElement[bool]]:
    """Transfer payments a cashier confirmed by hand before `deadline` that no statement line has proven (M10-R9)."""
    return [
        InvoicePayment.store_id == store_id, InvoicePayment.status == PaymentStatus.CONFIRMED.value,
        InvoicePayment.confirmation_source == ConfirmationSource.MANUAL.value,
        InvoicePayment.confirmed_at <= deadline, ~seen_on_statement(),
    ]


async def unverified_manual_payments(
    db: AsyncSession, store_id: uuid.UUID, start: datetime, end: datetime, *, now: datetime,
) -> ReviewCount:
    """Payments confirmed by hand in [start, end), past the grace time at `now`, with no bank line proving them."""
    deadline = now - timedelta(hours=await review_hours(db, store_id))
    return _count((await db.execute(
        select(func.count(), func.coalesce(func.sum(InvoicePayment.payment_amount), 0))
        .where(*unverified_manual_conditions(store_id, deadline),
               InvoicePayment.confirmed_at >= start, InvoicePayment.confirmed_at < end))).one())


async def unclassified_other_income(db: AsyncSession, store_id: uuid.UUID, start: datetime, end: datetime) -> ReviewCount:
    """Other-income vouchers (M9, including the ones M10 posts) whose category carries no tax group: they are NOT in
    the declared revenue until the owner sets `tax_category_code` on the category."""
    return _count((await db.execute(
        select(func.count(), func.coalesce(func.sum(Expense.amount), 0))
        .select_from(Expense)
        .join(ExpenseCategory, and_(ExpenseCategory.id == Expense.category_id, ExpenseCategory.store_id == store_id))
        .where(Expense.store_id == store_id, Expense.status == ExpenseStatus.ACTIVE.value,
               ExpenseCategory.type == ExpenseType.OTHER_INCOME.value, ExpenseCategory.tax_category_code.is_(None),
               Expense.expense_time >= start, Expense.expense_time < end))).one())
