from __future__ import annotations

import uuid
from datetime import date, datetime, timezone
from typing import List, Optional
from pydantic import BaseModel, ConfigDict, Field, field_validator

from app.core.limits import MAX_MONEY_VND
from app.modules.import_receipts.schemas import SupplierBrief


# ==========================================
# REQUEST SCHEMAS
# ==========================================
class SupplierDebtPaymentCreate(BaseModel):
    """
    Một đợt trả nợ NCC. `id` (UUID) do máy khách sinh để chống gửi trùng:
    gửi lại cùng `id` và cùng nội dung → trả đợt trả cũ (HTTP 200); khác nội dung → 409 DUPLICATE_REQUEST.
    """
    model_config = ConfigDict(extra="forbid")

    id: uuid.UUID = Field(..., description="UUIDv7 chứng từ do máy khách sinh")
    amount: int = Field(..., gt=0, le=MAX_MONEY_VND, description="Số tiền trả đợt này (VNĐ)")
    account_id: uuid.UUID = Field(..., description="Tài khoản chi")
    payment_time: Optional[datetime] = Field(
        None, description="Ngày trả (ISO-8601 có múi giờ); mặc định lúc lưu, không trước ngày nhập hàng"
    )
    note: Optional[str] = Field(None, max_length=1000)

    @field_validator("id")
    @classmethod
    def require_uuid7(cls, v: uuid.UUID) -> uuid.UUID:
        if v.version != 7:
            raise ValueError("id phải là UUIDv7")
        return v

    @field_validator("payment_time")
    @classmethod
    def require_timezone(cls, v: Optional[datetime]) -> Optional[datetime]:
        if v is None:
            return None
        if v.tzinfo is None:
            raise ValueError("payment_time phải kèm múi giờ (ví dụ 2026-10-08T03:15:00Z).")
        try:
            return v.astimezone(timezone.utc)
        except OverflowError:  # 0001-01-01 / 9999-12-31 lệch múi giờ ra ngoài phạm vi datetime
            raise ValueError("payment_time nằm ngoài phạm vi cho phép.")

    @field_validator("note")
    @classmethod
    def clean_note(cls, v: Optional[str]) -> Optional[str]:
        if v is None:
            return None
        return v.strip() or None


# ==========================================
# RESPONSE SCHEMAS
# ==========================================
class DebtReceiptBrief(BaseModel):
    """Phiếu nhập gốc của khoản nợ."""
    id: uuid.UUID
    receipt_code: str
    import_time: datetime
    total_amount: int
    paid_amount: int = Field(..., description="Số tiền đã trả ngay khi lập phiếu")
    status: str


class SupplierDebtResponse(BaseModel):
    id: uuid.UUID
    supplier: SupplierBrief
    import_receipt: DebtReceiptBrief
    total_amount: int = Field(..., description="Số tiền nợ ban đầu (phần chưa trả ngay của phiếu nhập)")
    paid_amount: int = Field(..., description="Đã trả qua các đợt trả nợ")
    remain_amount: int
    due_date: Optional[date] = None
    status: str = Field(..., description="UNPAID, PARTIAL, PAID hoặc CANCELLED (phiếu nhập đã hủy)")
    is_overdue: bool = Field(..., description="Đã qua hạn trả (giờ Việt Nam) và còn nợ")
    overdue_days: int = Field(0, description="Số ngày quá hạn, 0 khi chưa quá hạn")
    note: Optional[str] = None
    created_at: datetime
    updated_at: Optional[datetime] = None


class PaymentAccountBrief(BaseModel):
    id: uuid.UUID
    name: str
    account_type: str


class SupplierDebtPaymentResponse(BaseModel):
    id: uuid.UUID
    debt_id: uuid.UUID
    amount: int
    account: PaymentAccountBrief
    payment_method: str = Field(..., description="CASH (tài khoản tiền mặt) hoặc BANK_TRANSFER")
    payment_time: datetime
    created_by: uuid.UUID
    note: Optional[str] = None


class SupplierDebtDetailResponse(SupplierDebtResponse):
    payments: List[SupplierDebtPaymentResponse] = Field(default_factory=list, description="Các đợt trả, cũ nhất trước")


class SupplierDebtPaymentResult(BaseModel):
    payment: SupplierDebtPaymentResponse
    debt: SupplierDebtResponse


class DebtPaymentAccountResponse(BaseModel):
    """Tài khoản chi trả nợ cho người có `debt.pay`: tên và loại, không kèm số dư."""
    model_config = ConfigDict(from_attributes=True)

    id: uuid.UUID
    name: str
    account_type: str
    bank_name: Optional[str] = None


class TopSupplierDebt(BaseModel):
    supplier_id: uuid.UUID
    name: str
    remain_amount: int
    overdue_amount: int
    debt_count: int


class SupplierDebtSummaryResponse(BaseModel):
    total_remain: int = Field(..., description="Tổng còn nợ của các khoản UNPAID / PARTIAL")
    overdue_remain: int = Field(..., description="Phần còn nợ đã quá hạn")
    open_debt_count: int
    overdue_debt_count: int
    supplier_count: int = Field(..., description="Số nhà cung cấp đang nợ")
    top_suppliers: List[TopSupplierDebt] = Field(default_factory=list, description="Nhà cung cấp nợ nhiều nhất")
