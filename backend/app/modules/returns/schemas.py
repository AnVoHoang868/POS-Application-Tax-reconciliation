"""Schema của M8 trả hàng. JSON dùng snake_case (D18); số lượng là chuỗi thập phân 3 chữ số."""
from __future__ import annotations

import uuid
from datetime import datetime
from decimal import Decimal
from typing import Optional

from pydantic import BaseModel, ConfigDict, Field, field_validator, model_validator

from app.core.limits import MAX_QUANTITY
from app.db.enum import RefundMethod
from app.modules.pos.pricing import QUANTITY_SCALE
from app.modules.pos.schemas import RequiredText, Uuid7


# ==========================================
# REQUEST
# ==========================================
class ReturnLineInput(BaseModel):
    model_config = ConfigDict(extra="forbid")

    invoice_detail_id: uuid.UUID
    quantity: Decimal = Field(
        ..., gt=0, le=MAX_QUANTITY, max_digits=18, decimal_places=3, description='Số lượng trả, ví dụ "1.000"')
    serial: Optional[str] = Field(None, max_length=100, description="Serial/IMEI (bắt buộc với dòng hàng có serial)")
    restock: bool = Field(..., description="true: nhập lại kho bán được; false: hàng lỗi/hỏng, ghi hủy")
    reason: Optional[str] = Field(None, max_length=500)

    @field_validator("quantity")
    @classmethod
    def normalize_quantity(cls, value: Decimal) -> Decimal:
        return value.quantize(QUANTITY_SCALE)

    @field_validator("serial")
    @classmethod
    def strip_serial(cls, value: Optional[str]) -> Optional[str]:
        return (value.strip() or None) if value is not None else None


class CreateReturnRequest(BaseModel):
    """
    Phiếu trả hàng. `id` (UUIDv7, do máy khách sinh) chống tạo trùng: gửi lại cùng `id` và cùng nội dung
    trả phiếu cũ (HTTP 200); khác nội dung → 409 `DUPLICATE_REQUEST`.
    """
    model_config = ConfigDict(extra="forbid")

    id: Uuid7
    invoice_id: uuid.UUID
    lines: list[ReturnLineInput] = Field(..., min_length=1, max_length=200)
    refund_method: RefundMethod
    account_id: uuid.UUID
    reason: Optional[str] = Field(None, max_length=500)

    @model_validator(mode="after")
    def check_unique_lines(self) -> "CreateReturnRequest":
        ids = [line.invoice_detail_id for line in self.lines]
        if len(set(ids)) != len(ids):
            raise ValueError("Một dòng hóa đơn chỉ được xuất hiện một lần trong phiếu trả.")
        return self


class RejectReturnRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    reason: RequiredText


# ==========================================
# RESPONSE
# ==========================================
class ReturnLineResponse(BaseModel):
    id: uuid.UUID
    line_no: int
    line_type: str
    invoice_detail_id: uuid.UUID
    product_id: uuid.UUID
    product_name: str
    sku: str
    batch_id: Optional[uuid.UUID] = None
    quantity: Decimal
    refund_price: int
    amount: int
    restock: bool
    serial: Optional[str] = None
    reason: Optional[str] = None


class ReturnSummaryResponse(BaseModel):
    id: uuid.UUID
    return_code: str
    invoice_id: uuid.UUID
    invoice_code: str
    status: str
    total_refund_amount: int
    refund_method: str
    account_id: uuid.UUID
    created_by: uuid.UUID
    created_by_name: Optional[str] = None
    return_time: datetime
    reason: Optional[str] = None


class ReturnResponse(ReturnSummaryResponse):
    account_name: str
    customer_id: Optional[uuid.UUID] = None
    approved_by: Optional[uuid.UUID] = None
    approved_at: Optional[datetime] = None
    rejected_by: Optional[uuid.UUID] = None
    rejected_at: Optional[datetime] = None
    reject_reason: Optional[str] = None
    loyalty_points_reversed: int
    loyalty_points_restored: int
    lines: list[ReturnLineResponse]


class LookupLineResponse(BaseModel):
    invoice_detail_id: uuid.UUID
    line_type: str
    parent_id: Optional[uuid.UUID] = None
    product_id: uuid.UUID
    product_name: str
    sku: str
    batch_id: Optional[uuid.UUID] = None
    quantity: Decimal
    returned_quantity: Decimal
    returnable_quantity: Decimal  # 0 với dòng con combo (chỉ trả nguyên dòng cha)
    amount: int
    serial: Optional[str] = None


class LookupInvoiceResponse(BaseModel):
    invoice_id: uuid.UUID
    invoice_code: str
    return_status: str
    customer_id: Optional[uuid.UUID] = None
    customer_name: Optional[str] = None
    payment_amount: int
    completed_at: Optional[datetime] = None
    full_return_required: bool  # hóa đơn có voucher: phải trả hết một lần
    has_pending_return: bool
    lines: list[LookupLineResponse]
