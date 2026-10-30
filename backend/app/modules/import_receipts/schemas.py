from __future__ import annotations

import uuid
from datetime import datetime, date, timezone
from decimal import Decimal
from typing import Optional, List
from pydantic import BaseModel, ConfigDict, Field, field_validator

from app.core.limits import MAX_MONEY_VND, MAX_QUANTITY, MAX_UNIT_PRICE_VND


# ==========================================
# REQUEST SCHEMAS
# ==========================================
class ImportReceiptLineCreate(BaseModel):
    model_config = ConfigDict(extra="forbid")

    product_id: uuid.UUID
    quantity: Decimal = Field(
        ..., gt=0, le=MAX_QUANTITY, max_digits=18, decimal_places=3, description='Số lượng nhập, ví dụ "10.000"'
    )
    unit_price: int = Field(..., ge=0, le=MAX_UNIT_PRICE_VND, description="Đơn giá nhập (VNĐ)")
    batch_code: Optional[str] = Field(None, max_length=100, description="Số lô (bắt buộc với hàng có hạn dùng)")
    expiry_date: Optional[date] = Field(None, description="Hạn dùng (bắt buộc với hàng có hạn dùng)")

    @field_validator("batch_code")
    @classmethod
    def strip_batch_code(cls, v: Optional[str]) -> Optional[str]:
        if v is None:
            return None
        return v.strip() or None


class ImportReceiptCreate(BaseModel):
    """
    Phiếu nhập kho. `id` (UUID) do máy khách sinh để chống gửi trùng:
    gửi lại cùng `id` và cùng nội dung → trả phiếu cũ (HTTP 200); khác nội dung → 409 DUPLICATE_REQUEST.
    """
    model_config = ConfigDict(extra="forbid")

    id: uuid.UUID = Field(..., description="UUIDv7 chứng từ do máy khách sinh")
    supplier_id: uuid.UUID
    import_time: Optional[datetime] = Field(
        None, description="Ngày chứng từ (ISO-8601 có múi giờ); mặc định lúc lưu, lùi tối đa 30 ngày"
    )
    lines: List[ImportReceiptLineCreate] = Field(..., min_length=1, max_length=200)
    paid_amount: int = Field(0, ge=0, le=MAX_MONEY_VND, description="Số tiền trả ngay (VNĐ)")
    account_id: Optional[uuid.UUID] = Field(None, description="Tài khoản chi, bắt buộc khi paid_amount > 0")
    due_date: Optional[date] = Field(None, description="Hạn trả phần còn nợ")
    note: Optional[str] = Field(None, max_length=1000)

    @field_validator("id")
    @classmethod
    def require_uuid7(cls, v: uuid.UUID) -> uuid.UUID:
        if v.version != 7:
            raise ValueError("id phải là UUIDv7")
        return v

    @field_validator("import_time")
    @classmethod
    def require_timezone(cls, v: Optional[datetime]) -> Optional[datetime]:
        if v is None:
            return None
        if v.tzinfo is None:
            raise ValueError("import_time phải kèm múi giờ (ví dụ 2026-10-08T03:15:00Z).")
        try:
            return v.astimezone(timezone.utc)
        except OverflowError:  # 0001-01-01 / 9999-12-31 lệch múi giờ ra ngoài phạm vi datetime
            raise ValueError("import_time nằm ngoài phạm vi cho phép.")


class ImportReceiptCancelRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    reason: str = Field(..., min_length=1, max_length=500, description="Lý do hủy phiếu (bắt buộc)")

    @field_validator("reason")
    @classmethod
    def strip_reason(cls, v: str) -> str:
        cleaned = v.strip()
        if not cleaned:
            raise ValueError("Lý do hủy phiếu không được để trống.")
        return cleaned


# ==========================================
# RESPONSE SCHEMAS
# ==========================================
class SupplierBrief(BaseModel):
    id: uuid.UUID
    name: str


class ImportReceiptResponse(BaseModel):
    id: uuid.UUID
    receipt_code: str
    supplier: SupplierBrief
    import_time: datetime
    total_amount: int
    paid_amount: int
    debt_amount: int = Field(..., description="Nợ phát sinh khi lập phiếu (= tổng - trả ngay), không đổi sau khi trả nợ")
    debt_remain_amount: int = Field(0, description="Còn nợ hiện tại của phiếu (theo khoản nợ NCC); 0 khi không nợ, đã trả đủ hoặc phiếu đã hủy")
    debt_status: Optional[str] = Field(None, description="UNPAID, PARTIAL, PAID hoặc CANCELLED; null khi phiếu không có nợ")
    account_id: Optional[uuid.UUID] = None
    supplier_debt_id: Optional[uuid.UUID] = None
    status: str
    note: Optional[str] = None
    created_by: uuid.UUID
    created_at: datetime
    cancelled_at: Optional[datetime] = None
    cancelled_by: Optional[uuid.UUID] = None
    cancel_reason: Optional[str] = None


class ImportReceiptLineResponse(BaseModel):
    line_no: int
    product_id: uuid.UUID
    product_name: str
    sku: str
    unit: Optional[str] = None
    quantity: Decimal
    unit_price: int
    amount: int
    batch_id: Optional[uuid.UUID] = None
    batch_code: Optional[str] = None
    expiry_date: Optional[date] = None
    image_url: Optional[str] = None


class ImportReceiptDebtResponse(BaseModel):
    id: uuid.UUID
    total_amount: int
    paid_amount: int
    remain_amount: int
    due_date: Optional[date] = None
    status: str


class ImportReceiptDetailResponse(ImportReceiptResponse):
    lines: List[ImportReceiptLineResponse]
    debt: Optional[ImportReceiptDebtResponse] = None
