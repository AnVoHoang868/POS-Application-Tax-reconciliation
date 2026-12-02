from __future__ import annotations

import uuid
from datetime import datetime
from typing import Literal, Optional

from pydantic import BaseModel, ConfigDict, Field, field_validator

from app.core.security import validate_email_format, validate_vietnam_phone


def normalize_phone(value: Optional[str]) -> Optional[str]:
    """Validate a VN mobile number and store it in the local 0xxxxxxxxx form, so that
    0981234567, +84981234567 and 84981234567 are one number (M4-R1 uniqueness)."""
    phone = validate_vietnam_phone(value)
    if phone is None:
        return None
    if phone.startswith("+84"):
        return "0" + phone[3:]
    if phone.startswith("84") and len(phone) == 11:
        return "0" + phone[2:]
    return phone


def _clean(value: Optional[str]) -> Optional[str]:
    if value is None:
        return None
    value = value.strip()
    return value or None


class _CustomerFields(BaseModel):
    @field_validator("phone", check_fields=False)
    @classmethod
    def _phone(cls, v: Optional[str]) -> Optional[str]:
        return normalize_phone(v)

    @field_validator("email", check_fields=False)
    @classmethod
    def _email(cls, v: Optional[str]) -> Optional[str]:
        return validate_email_format(v)

    @field_validator("name", check_fields=False)
    @classmethod
    def _name(cls, v: Optional[str]) -> Optional[str]:
        if v is None:
            return v
        v = v.strip()
        if not v:
            raise ValueError("Tên khách hàng không được để trống")
        return v

    @field_validator("address", "note", check_fields=False)
    @classmethod
    def _text(cls, v: Optional[str]) -> Optional[str]:
        return _clean(v)


class CustomerCreate(_CustomerFields):
    model_config = ConfigDict(extra="forbid")

    id: Optional[uuid.UUID] = Field(default=None, description="UUIDv7 do máy khách sinh; gửi lại cùng id thì không tạo hai lần")
    name: str = Field(..., min_length=1, max_length=255)
    phone: Optional[str] = Field(default=None, max_length=20)
    email: Optional[str] = Field(default=None, max_length=255)
    address: Optional[str] = Field(default=None, max_length=500)
    note: Optional[str] = Field(default=None, max_length=2000)

    @field_validator("id")
    @classmethod
    def _id_is_v7(cls, v: Optional[uuid.UUID]) -> Optional[uuid.UUID]:
        # Client-generated ids must be UUIDv7 like every other idempotent document (SYSTEM_SPECIFICATION 4.7).
        if v is not None and v.version != 7:
            raise ValueError("id phải là UUIDv7")
        return v


class CustomerUpdate(_CustomerFields):
    model_config = ConfigDict(extra="forbid")

    name: Optional[str] = Field(default=None, min_length=1, max_length=255)
    phone: Optional[str] = Field(default=None, max_length=20)
    email: Optional[str] = Field(default=None, max_length=255)
    address: Optional[str] = Field(default=None, max_length=500)
    note: Optional[str] = Field(default=None, max_length=2000)
    status: Optional[Literal["ACTIVE", "INACTIVE"]] = None


class CustomerView(BaseModel):
    id: uuid.UUID
    store_id: uuid.UUID
    name: str
    phone: Optional[str] = None
    email: Optional[str] = None
    address: Optional[str] = None
    note: Optional[str] = None
    loyalty_points: int = 0
    status: str = "ACTIVE"
    created_at: datetime
    updated_at: Optional[datetime] = None

    model_config = ConfigDict(from_attributes=True)


class CustomerDetail(CustomerView):
    order_count: int = 0
    total_spent: int = 0


class CustomerInvoice(BaseModel):
    id: uuid.UUID
    code: str
    total_amount: int
    status: str
    created_at: datetime
    completed_at: Optional[datetime] = None
