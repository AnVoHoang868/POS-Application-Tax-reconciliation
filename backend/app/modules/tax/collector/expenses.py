"""Chi phí được trừ [10b]..[10e] (spec 3.6.2, ADR 6): chỉ khoản đủ điều kiện, tổng theo nhóm A..E.

Khoản đủ điều kiện khi đồng thời: phiếu ACTIVE; cờ `is_tax_deductible` của PHIẾU (chụp từ danh mục lúc lập, M9 D-14);
`document_type` khác NONE; `pit_expense_group` khác NONE; và (số tiền dưới ngưỡng không dùng tiền mặt, hoặc trả
bằng tài khoản BANK/E_WALLET). Giới hạn: mô hình M9 mỗi phiếu là một lần thanh toán từ đúng một tài khoản, nên
"chứng từ thanh toán không dùng tiền mặt" được suy ra từ loại tài khoản của phiếu, không có chứng từ riêng.
Chỉ phiếu của danh mục loại EXPENSE được xét; phiếu thu khác (OTHER_INCOME) không phải chi phí.

Số chứng từ trùng giữa các phiếu được tính (đủ điều kiện) được báo ở `duplicate_document_refs`; không đổi số tiền trừ.
"""
from __future__ import annotations

import uuid
from collections import defaultdict
from datetime import datetime
from decimal import Decimal
from typing import NamedTuple, Optional

from sqlalchemy import ColumnElement, Numeric, and_, func, literal, or_, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.db.enum import AccountType, DocumentType, ExpenseStatus, ExpenseType, PitExpenseGroup
from app.db.models.account import Account
from app.db.models.expense import Expense, ExpenseCategory
from app.modules.tax.collector.types import (
    DuplicateDocumentRef, ExcludedExpense, ExclusionReason, ExpenseCollection,
)
from app.modules.tax.collector.window import window_utc
from app.modules.tax.engine.codes import EXPENSE_GROUPS

_NONCASH_ACCOUNTS = (AccountType.BANK.value, AccountType.E_WALLET.value)
_ROW_COLUMNS = (Expense.id, Expense.amount, Expense.status, Expense.is_tax_deductible, Expense.document_type,
                Expense.document_ref, Expense.pit_expense_group, Account.account_type)


class ExpenseRow(NamedTuple):
    id: uuid.UUID
    amount: int
    status: str
    is_tax_deductible: bool
    document_type: str
    document_ref: Optional[str]
    pit_expense_group: str
    account_type: str


def exclusion_reason(row: ExpenseRow, noncash_min: Optional[Decimal]) -> ExclusionReason | None:
    """Lý do đầu tiên khiến khoản chi không được trừ; None nếu đủ điều kiện.

    `noncash_min` None means "no rule set": the cash limit is not evaluated (the books say so in a note)."""
    if row.status != ExpenseStatus.ACTIVE.value:
        return ExclusionReason.VOIDED
    if not row.is_tax_deductible:
        return ExclusionReason.NOT_DEDUCTIBLE_CATEGORY
    if row.document_type == DocumentType.NONE:
        return ExclusionReason.NO_DOCUMENT
    if row.pit_expense_group == PitExpenseGroup.NONE:
        return ExclusionReason.NO_GROUP
    if noncash_min is not None and Decimal(row.amount) >= noncash_min and row.account_type not in _NONCASH_ACCOUNTS:
        return ExclusionReason.CASH_OVER_LIMIT
    return None


def eligible_clause(noncash_min: Optional[Decimal]) -> ColumnElement[bool]:
    """SQL form of `exclusion_reason(...) is None`; keep the two in step (a parity test compares them)."""
    clauses = [Expense.status == ExpenseStatus.ACTIVE.value, Expense.is_tax_deductible.is_(True),
               Expense.document_type != DocumentType.NONE.value,
               Expense.pit_expense_group != PitExpenseGroup.NONE.value]
    if noncash_min is not None:
        clauses.append(or_(Expense.amount < literal(noncash_min, Numeric(30, 3)), Account.account_type.in_(_NONCASH_ACCOUNTS)))
    return and_(*clauses)


def expense_stmt(store_id: uuid.UUID, start: datetime, end: datetime, *columns):
    """SELECT of `columns` over the EXPENSE-category expenses of the store with `expense_time` in [start, end).

    The one place that defines "an expense of the period" for the settlement and for the S2c book."""
    return (
        select(*columns).select_from(Expense)
        .join(ExpenseCategory, (ExpenseCategory.id == Expense.category_id) & (ExpenseCategory.store_id == store_id))
        .join(Account, (Account.id == Expense.account_id) & (Account.store_id == store_id))
        .where(Expense.store_id == store_id, ExpenseCategory.type == ExpenseType.EXPENSE.value,
               Expense.expense_time >= start, Expense.expense_time < end)
    )


async def _load_rows(db: AsyncSession, store_id: uuid.UUID, start: datetime, end: datetime) -> list[ExpenseRow]:
    stmt = expense_stmt(store_id, start, end, *_ROW_COLUMNS).order_by(Expense.expense_time, Expense.id)
    return [ExpenseRow(*r) for r in (await db.execute(stmt)).all()]


def find_duplicate_refs(counted: list[ExpenseRow]) -> tuple[DuplicateDocumentRef, ...]:
    """Nhóm các phiếu được tính theo (loại chứng từ, lower(trim(số))); lấy nhóm có từ 2 phiếu trở lên."""
    by_key: dict[tuple[str, str], list[ExpenseRow]] = defaultdict(list)
    for row in counted:
        ref = (row.document_ref or "").strip().lower()
        if ref:
            by_key[(str(row.document_type), ref)].append(row)
    return tuple(
        DuplicateDocumentRef(document_type=key[0], document_ref=key[1], expense_ids=tuple(r.id for r in rows),
                             total_amount=sum((Decimal(r.amount) for r in rows), Decimal(0)))
        for key, rows in sorted(by_key.items()) if len(rows) > 1
    )


async def collect_expense_groups_between(
    db: AsyncSession, store_id: uuid.UUID, start: datetime, end: datetime, noncash_min: Optional[Decimal],
) -> ExpenseCollection:
    groups = {group: Decimal(0) for group in EXPENSE_GROUPS}
    excluded: list[ExcludedExpense] = []
    counted: list[ExpenseRow] = []
    for row in await _load_rows(db, store_id, start, end):
        reason = exclusion_reason(row, noncash_min)
        if reason is None:
            groups[row.pit_expense_group] += Decimal(row.amount)
            counted.append(row)
        else:
            excluded.append(ExcludedExpense(row.id, Decimal(row.amount), reason))
    return ExpenseCollection(groups=groups, excluded=tuple(excluded), duplicate_document_refs=find_duplicate_refs(counted))


async def collect_expense_groups(
    db: AsyncSession, store_id: uuid.UUID, year: int, noncash_min: Decimal,
) -> ExpenseCollection:
    """`noncash_min` là tham số luật NONCASH_PAYMENT_MIN (5.000.000 đ, ND68 Điều 6) lấy từ bộ luật."""
    start, end = window_utc(year)
    return await collect_expense_groups_between(db, store_id, start, end, noncash_min)


async def collect_group_a_total(
    db: AsyncSession, store_id: uuid.UUID, year: int, noncash_min: Decimal,
) -> Decimal:
    """Deductible group A expenses of the year in one SUM (same rule as the settlement), for the overlap warning."""
    start, end = window_utc(year)
    stmt = expense_stmt(store_id, start, end, func.coalesce(func.sum(Expense.amount), 0)).where(
        eligible_clause(noncash_min), Expense.pit_expense_group == PitExpenseGroup.A.value)
    return Decimal(await db.scalar(stmt))


class ExpenseDocument(NamedTuple):
    """Thời điểm chi và chứng từ thuế hiện tại của một phiếu."""

    expense_time: datetime
    document_type: str
    document_ref: Optional[str]
    pit_expense_group: str


async def get_expense_document(
    db: AsyncSession, store_id: uuid.UUID, expense_id: uuid.UUID,
) -> Optional[ExpenseDocument]:
    """Chứng từ hiện tại của phiếu thuộc cửa hàng; None khi không có (hoặc thuộc cửa hàng khác)."""
    row = (await db.execute(
        select(Expense.expense_time, Expense.document_type, Expense.document_ref, Expense.pit_expense_group)
        .where(Expense.id == expense_id, Expense.store_id == store_id))).one_or_none()
    return None if row is None else ExpenseDocument(*row)
