"""Chứng từ thuế của phiếu chi (M11, ADR-M11-0001 3.5, 7.3): loại chứng từ, số chứng từ, nhóm chi phí TNCN.

- Giá trị mặc định (NONE, không số chứng từ, NONE) KHÔNG đưa vào `request_hash`, nên request theo định dạng cũ
  vẫn băm ra đúng số cũ và gửi lại vẫn trả 200 (D-05 của M9).
- Phiếu `OTHER_INCOME` phải giữ NONE ở cả hai trường (kiểm ở service vì loại phiếu suy ra từ danh mục).
- Gửi bất kỳ trường khác mặc định khi lập phiếu cần thêm cờ `tax.manage` (kiểm trước replay idempotency).
"""
from __future__ import annotations

from typing import Optional

from app.core.errors import validation_error
from app.db.enum import DocumentType, ExpenseType, PitExpenseGroup


def is_default_document(document_type: str, document_ref: Optional[str], group: str) -> bool:
    return document_type == DocumentType.NONE and document_ref is None and group == PitExpenseGroup.NONE


def check_document_fields(document_type: str, document_ref: Optional[str]) -> None:
    """Quy tắc không cần biết loại phiếu: HOA_DON bắt buộc số chứng từ; NONE thì không có số."""
    if document_type == DocumentType.HOA_DON and document_ref is None:
        raise ValueError("document_ref is required when document_type is HOA_DON")
    if document_type == DocumentType.NONE and document_ref is not None:
        raise ValueError("document_ref must be empty when document_type is NONE")


def ensure_allowed_for_type(expense_type: str, document_type: str, group: str) -> None:
    """OTHER_INCOME không có chứng từ chi và không có nhóm chi phí (400 VALIDATION_FAILED)."""
    if expense_type == ExpenseType.EXPENSE.value:
        return
    if document_type != DocumentType.NONE:
        raise validation_error("document_type", "income vouchers cannot carry a tax document")
    if group != PitExpenseGroup.NONE:
        raise validation_error("pit_expense_group", "income vouchers cannot carry an expense group")


def hash_fields(document_type: str, document_ref: Optional[str], group: str) -> dict:
    """Phần thêm vào payload băm; rỗng khi cả ba trường ở mặc định (giữ hash cũ)."""
    if is_default_document(document_type, document_ref, group):
        return {}
    return {"document_type": str(document_type), "document_ref": document_ref, "pit_expense_group": str(group)}
