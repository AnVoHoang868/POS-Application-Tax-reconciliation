"""Cập nhật chứng từ thuế của phiếu chi cho M11 (ADR-M11-0001 7.3). Tách khỏi `service.py` cho gọn."""
from __future__ import annotations

import uuid
from typing import Optional

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError, not_found
from app.db.enum import ExpenseStatus
from app.db.models.expense import Expense, ExpenseCategory
from app.db.models.user import User
from app.modules.expenses.schemas import ExpenseDetail, ExpenseTaxDocumentRequest
from app.modules.expenses.service import ExpenseService
from app.modules.expenses.tax_document import ensure_allowed_for_type
from app.services.audit import audit


async def set_tax_document(
    db: AsyncSession, user: User, expense_id: uuid.UUID, payload: ExpenseTaxDocumentRequest,
    device_id: Optional[str] = None,
) -> ExpenseDetail:
    """Chỉ đổi 3 trường chứng từ; không đụng sổ cái và `request_hash` (gửi lại tạo phiếu vẫn trả 200).
    Giá trị mới bằng giá trị cũ: trả 200, không ghi audit, không commit (no-op idempotent)."""
    store_id = user.store_id
    exp = (await db.execute(
        select(Expense).where(Expense.id == expense_id, Expense.store_id == store_id)
        .with_for_update().execution_options(populate_existing=True))).scalar_one_or_none()
    if exp is None:
        raise not_found("Không tìm thấy phiếu.")
    if exp.status == ExpenseStatus.VOIDED.value:
        raise AppError("EXPENSE_ALREADY_VOIDED", "Phiếu đã được hủy", 409, {"status": exp.status})
    expense_type = await db.scalar(select(ExpenseCategory.type).where(
        ExpenseCategory.id == exp.category_id, ExpenseCategory.store_id == store_id))
    ensure_allowed_for_type(expense_type, payload.document_type, payload.pit_expense_group)
    before = {"document_type": exp.document_type, "document_ref": exp.document_ref,
              "pit_expense_group": exp.pit_expense_group}
    after = {"document_type": payload.document_type.value, "document_ref": payload.document_ref,
             "pit_expense_group": payload.pit_expense_group.value}
    if before == after:
        return await ExpenseService.get(db, user, expense_id)
    exp.document_type, exp.document_ref = after["document_type"], after["document_ref"]
    exp.pit_expense_group = after["pit_expense_group"]
    audit(db, store_id=store_id, user_id=user.id, module="EXPENSE", action="SET_TAX_DOCUMENT",
          entity="Expense", entity_id=exp.id, summary=f"Cập nhật chứng từ thuế phiếu {exp.expense_code}",
          before=before, after=after, device_id=device_id)
    await db.commit()
    return await ExpenseService.get(db, user, expense_id)
