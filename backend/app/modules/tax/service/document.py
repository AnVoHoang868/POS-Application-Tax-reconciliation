"""Cập nhật chứng từ thuế của phiếu chi, kèm kiểm khóa kỳ thuế (L-1), trong MỘT giao dịch.

Thứ tự khóa cố định `tax_profiles` (FOR SHARE) rồi `expenses` (FOR UPDATE, trong `set_tax_document`); finalize ở S5
khóa `tax_profiles` FOR UPDATE trước, nên hai luồng không khóa ngược thứ tự. Giá trị chứng từ không đổi so với hiện
tại thì đi thẳng vào `set_tax_document` (no-op 200, không ghi, không audit) mà KHÔNG kiểm kỳ.
"""
from __future__ import annotations

import uuid
from typing import Optional

from sqlalchemy.ext.asyncio import AsyncSession

from app.db.models.user import User
from app.modules.expenses.schemas import ExpenseDetail, ExpenseTaxDocumentRequest
from app.modules.expenses.tax_service import set_tax_document
from app.modules.tax.collector import get_expense_document
from app.modules.tax.service.period_lock import ensure_quarter_open


async def update_expense_document(
    db: AsyncSession, user: User, expense_id: uuid.UUID, payload: ExpenseTaxDocumentRequest,
    device_id: Optional[str] = None,
) -> ExpenseDetail:
    store_id = user.store_id
    current = await get_expense_document(db, store_id, expense_id)
    unchanged = current is not None and (current.document_type, current.document_ref, current.pit_expense_group) == (
        payload.document_type.value, payload.document_ref, payload.pit_expense_group.value)
    if current is not None and not unchanged:
        await ensure_quarter_open(db, store_id, current.expense_time)
    return await set_tax_document(db, user, expense_id, payload, device_id)
