from __future__ import annotations

import uuid
from datetime import datetime, timezone
from typing import Annotated, Literal, Optional

from pydantic import BaseModel, ConfigDict, Field, field_validator

Money = Annotated[int, Field(ge=0, le=999_999_999_999)]
DiscountType = Literal["PERCENT", "FIXED_AMOUNT"]


def aware(value: Optional[datetime]) -> Optional[datetime]:
    """Naive timestamps are read as UTC (all stored times are UTC, D3)."""
    if value is not None and value.tzinfo is None:
        return value.replace(tzinfo=timezone.utc)
    return value


def check_rules(*, discount_type: str, discount_value: int, max_discount_amount: Optional[int],
                usage_limit: Optional[int], per_customer_limit: Optional[int],
                start_date: Optional[datetime], end_date: Optional[datetime]) -> list[dict]:
    """Cross-field rules; returns the list of invalid fields (empty = valid)."""
    bad: list[dict] = []
    if discount_type == "PERCENT":
        if not 1 <= discount_value <= 100:
            bad.append({"field": "discount_value", "message": "percent_1_100"})
    else:
        if discount_value < 1:
            bad.append({"field": "discount_value", "message": "min_1"})
        if max_discount_amount is not None:
            bad.append({"field": "max_discount_amount", "message": "only_for_percent"})
    if usage_limit is not None and usage_limit < 1:
        bad.append({"field": "usage_limit", "message": "min_1"})
    if per_customer_limit is not None and per_customer_limit < 1:
        bad.append({"field": "per_customer_limit", "message": "min_1"})
    if start_date is not None and end_date is not None and end_date <= start_date:
        bad.append({"field": "end_date", "message": "must_be_after_start_date"})
    return bad


class VoucherCreate(BaseModel):
    model_config = ConfigDict(extra="forbid")

    code: str = Field(..., min_length=1, max_length=100, pattern=r"^[A-Za-z0-9_\-]+$",
                      description="Không phân biệt hoa thường; lưu dạng chữ hoa")
    name: Optional[str] = Field(default=None, max_length=255)
    discount_type: DiscountType
    discount_value: int = Field(..., ge=1, le=999_999_999_999)
    max_discount_amount: Optional[Money] = None
    min_order_amount: Money = 0
    usage_limit: Optional[int] = Field(default=None, ge=1, le=1_000_000_000)
    per_customer_limit: Optional[int] = Field(default=None, ge=1, le=1_000_000_000)
    start_date: datetime
    end_date: datetime

    @field_validator("start_date", "end_date")
    @classmethod
    def _aware(cls, v: datetime) -> datetime:
        return aware(v)


class VoucherUpdate(BaseModel):
    """`code` and `discount_type` may change only while the voucher has never been used (M4-R5)."""
    model_config = ConfigDict(extra="forbid")

    code: Optional[str] = Field(default=None, min_length=1, max_length=100, pattern=r"^[A-Za-z0-9_\-]+$")
    name: Optional[str] = Field(default=None, max_length=255)
    discount_type: Optional[DiscountType] = None
    discount_value: Optional[int] = Field(default=None, ge=1, le=999_999_999_999)
    max_discount_amount: Optional[Money] = None
    min_order_amount: Optional[Money] = None
    usage_limit: Optional[int] = Field(default=None, ge=1, le=1_000_000_000)
    per_customer_limit: Optional[int] = Field(default=None, ge=1, le=1_000_000_000)
    start_date: Optional[datetime] = None
    end_date: Optional[datetime] = None
    status: Optional[Literal["ACTIVE", "INACTIVE"]] = None

    @field_validator("start_date", "end_date")
    @classmethod
    def _aware(cls, v: Optional[datetime]) -> Optional[datetime]:
        return aware(v)


class VoucherView(BaseModel):
    id: uuid.UUID
    store_id: uuid.UUID
    code: str
    name: Optional[str] = None
    discount_type: str
    discount_value: int
    max_discount_amount: Optional[int] = None
    min_order_amount: int = 0
    usage_limit: Optional[int] = None
    per_customer_limit: Optional[int] = None
    used_count: int = 0
    start_date: Optional[datetime] = None
    end_date: Optional[datetime] = None
    status: str = Field(description="ACTIVE | INACTIVE | EXPIRED (EXPIRED tính từ end_date)")
    created_at: datetime
    updated_at: Optional[datetime] = None


class VoucherValidateRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    code: str = Field(..., min_length=1, max_length=100)
    order_amount: Money
    customer_id: Optional[uuid.UUID] = None


class VoucherValidateResponse(BaseModel):
    valid: bool
    discount_amount: int = 0
    reason: Optional[str] = Field(default=None, description="Mã lý do khi valid = false, ví dụ VOUCHER_EXPIRED")
    message: Optional[str] = None
    voucher_id: Optional[uuid.UUID] = None
    code: Optional[str] = None


class VoucherAvailable(BaseModel):
    """Voucher dùng được/chưa dùng được cho giỏ hiện tại. Cố ý không có thông tin quản trị (used_count, usage_limit...)."""
    id: uuid.UUID
    code: str
    name: Optional[str] = None
    discount_type: str
    discount_value: int
    max_discount_amount: Optional[int] = None
    min_order_amount: int = 0
    end_date: Optional[datetime] = None
    eligible: bool
    estimated_discount: int = Field(0, description="Số giảm ước tính cho giỏ hiện tại; số chính thức do /validate và lúc chốt đơn")
    reason: Optional[str] = Field(default=None, description="Mã lý do khi eligible = false, ví dụ VOUCHER_MIN_ORDER_NOT_MET")
    message: Optional[str] = None
