"""Schema của M8 kiểm kê. JSON dùng snake_case (D18)."""
from __future__ import annotations

import uuid
from datetime import date, datetime
from decimal import Decimal
from typing import Optional

from pydantic import AwareDatetime, BaseModel, ConfigDict, Field, field_validator, model_validator

from app.core.limits import MAX_QUANTITY
from app.db.enum import AdjustmentType
from app.modules.pos.pricing import QUANTITY_SCALE
from app.modules.pos.schemas import Uuid7


class NewBatchInput(BaseModel):
    """Lô mới khai báo ngay trên dòng phiếu tồn đầu kỳ của hàng theo dõi hạn dùng (chưa từng nhập kho)."""
    model_config = ConfigDict(extra="forbid")

    batch_code: str = Field(..., min_length=1, max_length=100)
    expiry_date: date
    manufacturing_date: Optional[date] = None

    @field_validator("batch_code")
    @classmethod
    def strip_code(cls, value: str) -> str:
        value = value.strip()
        if not value:
            raise ValueError("Mã lô không được để trống.")
        return value

    @model_validator(mode="after")
    def check_dates(self) -> "NewBatchInput":
        if self.manufacturing_date is not None and self.manufacturing_date > self.expiry_date:
            raise ValueError("Ngày sản xuất không được sau hạn dùng.")
        return self


class CountLineInput(BaseModel):
    model_config = ConfigDict(extra="forbid")

    product_id: uuid.UUID
    batch_id: Optional[uuid.UUID] = Field(None, description="Bắt buộc với hàng theo dõi hạn dùng")
    new_batch: Optional[NewBatchInput] = Field(
        None, description="Chỉ phiếu tồn đầu kỳ: tạo lô mới thay cho `batch_id` (hàng có hạn dùng chưa có lô)")
    actual_quantity: Decimal = Field(
        ..., ge=0, le=MAX_QUANTITY, max_digits=18, decimal_places=3, description='Số đếm thực tế, ví dụ "8.000"')
    counted_at: Optional[AwareDatetime] = Field(None, description="Thời điểm đếm (mặc định: lúc gửi)")

    @field_validator("actual_quantity")
    @classmethod
    def normalize_quantity(cls, value: Decimal) -> Decimal:
        return value.quantize(QUANTITY_SCALE)

    @model_validator(mode="after")
    def check_batch_choice(self) -> "CountLineInput":
        if self.batch_id is not None and self.new_batch is not None:
            raise ValueError("Chỉ chọn lô có sẵn (batch_id) hoặc tạo lô mới (new_batch), không dùng cả hai.")
        return self


class LineKey(BaseModel):
    model_config = ConfigDict(extra="forbid")

    product_id: uuid.UUID
    batch_id: Optional[uuid.UUID] = None


def _check_unique(lines: list[CountLineInput]) -> None:
    keys = [(line.product_id, line.batch_id, line.new_batch.batch_code if line.new_batch else None) for line in lines]
    if len(set(keys)) != len(keys):
        raise ValueError("Một sản phẩm (và lô) chỉ được xuất hiện một lần trong phiếu kiểm kê.")


class CreateAdjustmentRequest(BaseModel):
    """`id` (UUIDv7, do máy khách sinh) chống tạo trùng: cùng `id` cùng nội dung trả phiếu cũ (HTTP 200)."""
    model_config = ConfigDict(extra="forbid")

    id: Uuid7
    adjustment_type: AdjustmentType
    reason: Optional[str] = Field(None, max_length=500)
    lines: list[CountLineInput] = Field(..., min_length=1, max_length=500)

    @model_validator(mode="after")
    def check_lines(self) -> "CreateAdjustmentRequest":
        _check_unique(self.lines)
        return self


class UpdateAdjustmentRequest(BaseModel):
    """Sửa phiếu nháp: `lines` thêm hoặc đổi số đếm theo (sản phẩm, lô); `remove_lines` bỏ dòng."""
    model_config = ConfigDict(extra="forbid")

    reason: Optional[str] = Field(None, max_length=500)
    lines: list[CountLineInput] = Field(default_factory=list, max_length=500)
    remove_lines: list[LineKey] = Field(default_factory=list, max_length=500)

    @model_validator(mode="after")
    def check_lines(self) -> "UpdateAdjustmentRequest":
        _check_unique(self.lines)
        return self


class CancelAdjustmentRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    reason: Optional[str] = Field(None, max_length=500)


class AdjustmentLineResponse(BaseModel):
    id: int
    line_no: int
    product_id: uuid.UUID
    product_name: str
    sku: str
    batch_id: Optional[uuid.UUID] = None
    batch_code: Optional[str] = None
    counted_at: datetime
    actual_quantity: Decimal
    # Ẩn với người không có quyền duyệt (đếm không xem tồn hệ thống)
    system_quantity: Optional[Decimal] = None
    diff_quantity: Optional[Decimal] = None
    unit_cost: Optional[int] = None


class AdjustmentSummaryResponse(BaseModel):
    id: uuid.UUID
    adjustment_code: str
    adjustment_type: str
    status: str
    reason: Optional[str] = None
    created_by: uuid.UUID
    created_by_name: Optional[str] = None
    adjustment_time: datetime
    approved_at: Optional[datetime] = None
    line_count: int


class AdjustmentResponse(AdjustmentSummaryResponse):
    approved_by: Optional[uuid.UUID] = None
    cancelled_by: Optional[uuid.UUID] = None
    cancelled_at: Optional[datetime] = None
    cancel_reason: Optional[str] = None
    lines: list[AdjustmentLineResponse]
