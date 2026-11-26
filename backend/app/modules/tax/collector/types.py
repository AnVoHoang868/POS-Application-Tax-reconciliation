"""Kiểu trả về của collector (ADR-M11-0001 6). Kiểu vào engine nằm ở `engine/types.py`."""
from __future__ import annotations

import uuid
from collections.abc import Mapping
from dataclasses import dataclass, field
from decimal import Decimal
from enum import StrEnum

from app.modules.tax.engine.types import Money, SettlementIn


class ExclusionReason(StrEnum):
    """Lý do khoản chi không được trừ; lấy lý do đầu tiên gặp theo thứ tự khai báo (ADR 6)."""

    VOIDED = "VOIDED"
    NOT_DEDUCTIBLE_CATEGORY = "NOT_DEDUCTIBLE_CATEGORY"
    NO_DOCUMENT = "NO_DOCUMENT"
    NO_GROUP = "NO_GROUP"
    CASH_OVER_LIMIT = "CASH_OVER_LIMIT"


@dataclass(frozen=True, slots=True)
class ExcludedExpense:
    expense_id: uuid.UUID
    amount: Money
    reason: ExclusionReason


@dataclass(frozen=True, slots=True)
class DuplicateDocumentRef:
    """Nhóm phiếu chi được trừ dùng chung một số chứng từ (cùng loại, so sánh không phân biệt hoa thường, bỏ khoảng
    trắng hai đầu). Chỉ để cảnh báo, không đổi số tiền được trừ."""

    document_type: str
    document_ref: str  # đã chuẩn hóa: lower(trim())
    expense_ids: tuple[uuid.UUID, ...]
    total_amount: Money


@dataclass(frozen=True, slots=True)
class ExpenseCollection:
    """Tổng chi phí đủ điều kiện theo nhóm A..E (đủ 6 khóa), khoản bị loại kèm lý do, và số chứng từ trùng."""

    groups: Mapping[str, Money]
    excluded: tuple[ExcludedExpense, ...] = ()
    duplicate_document_refs: tuple[DuplicateDocumentRef, ...] = ()


@dataclass(frozen=True, slots=True)
class SettlementManual:
    """Số liệu quyết toán do người dùng nhập tay: [15] đã tạm nộp (None = chưa nhập) và [16] giảm thiên tai."""

    pit_provisional_paid: Money | None = None
    disaster_reduction: Money = field(default=Decimal(0))


@dataclass(frozen=True, slots=True)
class SettlementCollection:
    settlement: SettlementIn
    excluded_expenses: tuple[ExcludedExpense, ...]
    duplicate_document_refs: tuple[DuplicateDocumentRef, ...] = ()


@dataclass(frozen=True, slots=True)
class ProductRef:
    """Sản phẩm kèm ngành của nhóm thuế ghi trên dòng hóa đơn đã bán (để biết hàng nào cần đổi nhóm)."""

    product_id: uuid.UUID
    name: str
    industry_code: str
