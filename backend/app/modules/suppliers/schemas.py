from __future__ import annotations

import re
import unicodedata
import uuid
from datetime import datetime, date
from typing import Optional, List
from pydantic import BaseModel, ConfigDict, Field, field_validator

from app.core.security import validate_email_format
from app.db.enum import SupplierStatus

# NCC có thể dùng số bàn hoặc tổng đài, nên không ép định dạng di động như người dùng.
# [0-9] thay cho \d: \d của str khớp mọi chữ số Unicode (Ả Rập, Devanagari...)
SUPPLIER_PHONE_REGEX = re.compile(r"^\+?[0-9]{8,15}$")


def normalize_supplier_phone(phone: Optional[str]) -> Optional[str]:
    if phone is None:
        return None
    # NFKC đổi chữ số / dấu + toàn độ rộng (bàn phím IME) về ASCII để lưu và tìm kiếm thống nhất
    cleaned = re.sub(r"[\s\-.()]", "", unicodedata.normalize("NFKC", phone))
    if not cleaned:
        return None
    if not SUPPLIER_PHONE_REGEX.match(cleaned):
        raise ValueError("Số điện thoại không hợp lệ (8–15 chữ số, cho phép số bàn và tổng đài).")
    return cleaned


def clean_optional_text(value: Optional[str]) -> Optional[str]:
    """Bỏ khoảng trắng đầu cuối; chuỗi rỗng lưu NULL."""
    if value is None:
        return None
    return value.strip() or None


def normalize_name(name: Optional[str]) -> Optional[str]:
    if name is None:
        return None
    cleaned = name.strip()
    if not cleaned:
        raise ValueError("Tên nhà cung cấp không được để trống.")
    return cleaned


class SupplierCreate(BaseModel):
    model_config = ConfigDict(extra="forbid")

    name: str = Field(..., min_length=1, max_length=255, description="Tên nhà cung cấp")
    phone: Optional[str] = Field(None, max_length=20, description="Số điện thoại (không bắt buộc duy nhất)")
    email: Optional[str] = Field(None, max_length=255)
    address: Optional[str] = Field(None, max_length=500)
    note: Optional[str] = Field(None, max_length=2000)

    @field_validator("name")
    @classmethod
    def validate_name(cls, v: str) -> str:
        return normalize_name(v)

    @field_validator("phone")
    @classmethod
    def validate_phone(cls, v: Optional[str]) -> Optional[str]:
        return normalize_supplier_phone(v)

    @field_validator("email")
    @classmethod
    def validate_email(cls, v: Optional[str]) -> Optional[str]:
        return validate_email_format(v)

    @field_validator("address", "note")
    @classmethod
    def clean_text(cls, v: Optional[str]) -> Optional[str]:
        return clean_optional_text(v)


class SupplierUpdate(BaseModel):
    """
    Chỉ các trường được gửi lên mới bị thay đổi; gửi `null` để xóa phone/email/address/note.
    Chuyển `INACTIVE` được phép kể cả khi còn nợ (D-M3-01).
    """
    model_config = ConfigDict(extra="forbid")

    name: Optional[str] = Field(None, min_length=1, max_length=255)
    phone: Optional[str] = Field(None, max_length=20)
    email: Optional[str] = Field(None, max_length=255)
    address: Optional[str] = Field(None, max_length=500)
    note: Optional[str] = Field(None, max_length=2000)
    status: Optional[SupplierStatus] = Field(None, description="ACTIVE hoặc INACTIVE (ngừng hợp tác)")

    @field_validator("name")
    @classmethod
    def validate_name(cls, v: Optional[str]) -> Optional[str]:
        return normalize_name(v)

    @field_validator("phone")
    @classmethod
    def validate_phone(cls, v: Optional[str]) -> Optional[str]:
        return normalize_supplier_phone(v)

    @field_validator("email")
    @classmethod
    def validate_email(cls, v: Optional[str]) -> Optional[str]:
        return validate_email_format(v)

    @field_validator("address", "note")
    @classmethod
    def clean_text(cls, v: Optional[str]) -> Optional[str]:
        return clean_optional_text(v)


class SupplierResponse(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: uuid.UUID
    name: str
    phone: Optional[str] = None
    email: Optional[str] = None
    address: Optional[str] = None
    note: Optional[str] = None
    status: str
    current_debt: int = Field(..., description="Tổng tiền cửa hàng đang nợ NCC (VNĐ)")
    created_at: datetime
    updated_at: Optional[datetime] = None


class SupplierReceiptBrief(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: uuid.UUID
    receipt_code: str
    import_time: datetime
    total_amount: int
    paid_amount: int
    debt_amount: int = Field(..., description="Nợ phát sinh khi lập phiếu")
    debt_remain_amount: int = Field(0, description="Còn nợ hiện tại; 0 khi đã trả đủ, không nợ hoặc phiếu đã hủy")
    debt_status: Optional[str] = Field(None, description="UNPAID, PARTIAL, PAID, CANCELLED; null khi phiếu không có nợ")
    status: str


class SupplierDebtBrief(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: uuid.UUID
    import_receipt_id: uuid.UUID
    total_amount: int
    paid_amount: int
    remain_amount: int
    due_date: Optional[date] = None
    status: str
    created_at: datetime


class SupplierDetailResponse(SupplierResponse):
    recent_receipts: List[SupplierReceiptBrief] = Field(default_factory=list, description="10 phiếu nhập gần nhất")
    open_debts: List[SupplierDebtBrief] = Field(default_factory=list, description="Các khoản nợ UNPAID / PARTIAL")
