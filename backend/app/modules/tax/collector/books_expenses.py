"""Expense lines and totals of the S2c book (spec 7), over any [start, end) window.

Totals per group and the count of excluded expenses are SQL aggregates over the whole window; the listed rows are the
first `limit` eligible ones. The eligibility rule is `expenses.eligible_clause` (the settlement rule), so the book and
the settlement agree. `noncash_min` None means no rule set covers the period: the cash limit is then not applied.
"""
from __future__ import annotations

import uuid
from decimal import Decimal
from typing import Optional

from sqlalchemy import func, not_
from sqlalchemy.ext.asyncio import AsyncSession

from app.db.models.expense import Expense
from app.modules.tax.collector.books_types import BookWindow, ExpenseBook, ExpenseBookRow
from app.modules.tax.collector.expenses import eligible_clause, expense_stmt
from app.modules.tax.engine.codes import EXPENSE_GROUPS


async def collect_expense_book(
    db: AsyncSession, store_id: uuid.UUID, window: BookWindow, noncash_min: Optional[Decimal],
) -> ExpenseBook:
    eligible = eligible_clause(noncash_min)

    def select_of(*columns):
        return expense_stmt(store_id, window.start, window.end, *columns)

    by_group = dict((await db.execute(
        select_of(Expense.pit_expense_group, func.sum(Expense.amount)).where(eligible)
        .group_by(Expense.pit_expense_group))).all())
    excluded_count, excluded_amount = (await db.execute(
        select_of(func.count(), func.coalesce(func.sum(Expense.amount), 0)).where(not_(eligible)))).one()
    rows = (await db.execute(
        select_of(Expense.id, Expense.expense_code, Expense.expense_time, Expense.document_ref, Expense.description,
                  Expense.pit_expense_group, Expense.amount)
        .where(eligible).order_by(Expense.expense_time, Expense.id).limit(window.limit + 1))).all()
    return ExpenseBook(
        rows=tuple(ExpenseBookRow(*r[:6], int(r[6])) for r in rows[:window.limit]), truncated=len(rows) > window.limit,
        group_totals={group: int(by_group.get(group, 0)) for group in EXPENSE_GROUPS},
        excluded_count=int(excluded_count), excluded_amount=int(excluded_amount))
