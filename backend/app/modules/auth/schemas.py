from __future__ import annotations

import uuid
from datetime import datetime
from typing import Any, List, Optional

from pydantic import BaseModel, Field, field_validator

from app.core.security import validate_email_format, validate_vietnam_phone
from app.services.tax_code import is_valid_tax_code, normalize_tax_code


class UserOut(BaseModel):
    id: uuid.UUID
    store_id: uuid.UUID
    full_name: str
    username: str
    email: str
    phone: Optional[str] = None
    role: str
    status: str
    avatar: Optional[str] = None
    must_change_password: bool = False
    permissions: List[str] = []
    last_login_at: Optional[datetime] = None
    created_at: Optional[datetime] = None


class StoreOut(BaseModel):
    id: uuid.UUID
    name: str
    tax_code: Optional[str] = None
    business_type: Optional[str] = None
    default_tax_category_code: Optional[str] = None
    tax_filing_period: str = "QUARTER"
    phone: Optional[str] = None
    email: Optional[str] = None
    address: Optional[str] = None
    timezone: str = "Asia/Ho_Chi_Minh"
    status: str = "ACTIVE"

    model_config = {"from_attributes": True}


class LoginRequest(BaseModel):
    email: str = Field(..., description="Email đăng nhập")
    password: str = Field(..., min_length=1)
    device_id: Optional[str] = Field(default=None, max_length=100)

    @field_validator("email")
    @classmethod
    def _email(cls, v: str) -> str:
        return v.strip().lower()


class MagicLinkRequest(BaseModel):
    email: str = Field(..., max_length=255, description="Email nhận link đăng nhập")

    @field_validator("email")
    @classmethod
    def _email(cls, v: str) -> str:
        return v.strip().lower()


class ForgotPasswordRequest(BaseModel):
    email: str = Field(..., max_length=255, description="Email chủ cửa hàng nhận mã xác nhận")

    @field_validator("email")
    @classmethod
    def _email(cls, v: str) -> str:
        return v.strip().lower()


class ResetPasswordRequest(BaseModel):
    email: str = Field(..., max_length=255)
    code: str = Field(..., min_length=6, max_length=6, pattern=r"^\d{6}$", description="Mã 6 số trong email")
    new_password: str = Field(..., max_length=128, description="Tối thiểu 8 ký tự, gồm chữ hoa, chữ thường, chữ số")

    @field_validator("email")
    @classmethod
    def _email(cls, v: str) -> str:
        return v.strip().lower()


class MagicLinkVerifyRequest(BaseModel):
    token: str = Field(..., min_length=1, max_length=2000, description="Token trong link email")


class RegisterStoreRequest(BaseModel):
    store_name: Optional[str] = Field(default=None, max_length=255)
    business_type: Optional[str] = Field(default=None, max_length=100)
    tax_code: Optional[str] = Field(default=None, max_length=50)
    admin_name: str = Field(..., min_length=2, max_length=255)
    email: str = Field(..., max_length=255)
    password: str = Field(..., description="Tối thiểu 8 ký tự, gồm chữ hoa, chữ thường, chữ số")
    phone: Optional[str] = Field(default=None, max_length=20)

    @field_validator("tax_code")
    @classmethod
    def _tax_code(cls, v: Optional[str]) -> Optional[str]:
        """Blank means no code; anything else must be a well-formed MST (same rule as PATCH /store)."""
        if v is None or not v.strip():
            return None
        if not is_valid_tax_code(v):
            raise ValueError("Mã số thuế phải có 10 số, 10 số-3 số hoặc 12 số")
        return normalize_tax_code(v)

    @field_validator("email")
    @classmethod
    def _email(cls, v: str) -> str:
        out = validate_email_format(v)
        if out is None:
            raise ValueError("Email là bắt buộc")
        return out

    @field_validator("phone")
    @classmethod
    def _phone(cls, v: Optional[str]) -> Optional[str]:
        return validate_vietnam_phone(v)


class ChangePasswordRequest(BaseModel):
    current_password: str
    new_password: str


class TokenResponse(BaseModel):
    access_token: str
    token_type: str = "bearer"
    expires_at: datetime
    must_change_password: bool = False
    user: UserOut
    store: Optional[StoreOut] = None
    subscription: Optional[dict[str, Any]] = None  # filled by M12 core when available


class MeResponse(BaseModel):
    user: UserOut
    permissions: List[str]
    can_view_balances: bool = False  # ADR-M9-0001 E10: the app shows balances only when true
    can_manage_expense_categories: bool = False  # ADMIN or MANAGER with cashbook.write
    store: StoreOut
    subscription: Optional[dict[str, Any]] = None
    entitlements: dict[str, Any] = {}
    usage: dict[str, Any] = {}


class MessageResponse(BaseModel):
    message: str


class ProfileUpdateRequest(BaseModel):
    """Người dùng tự sửa hồ sơ: họ tên, số điện thoại, email (đổi email phải nhập lại mật khẩu hiện tại)."""
    full_name: Optional[str] = Field(default=None, min_length=2, max_length=255)
    phone: Optional[str] = Field(default=None, max_length=20)
    email: Optional[str] = Field(default=None, max_length=255)
    current_password: Optional[str] = Field(default=None, max_length=128)

    @field_validator("email")
    @classmethod
    def _email(cls, v: Optional[str]) -> Optional[str]:
        return None if v is None else validate_email_format(v)

    @field_validator("full_name")
    @classmethod
    def _name(cls, v: Optional[str]) -> Optional[str]:
        if v is None:
            return None
        v = v.strip()
        if len(v) < 2:
            raise ValueError("full_name_too_short")
        return v

    @field_validator("phone")
    @classmethod
    def _phone(cls, v: Optional[str]) -> Optional[str]:
        return validate_vietnam_phone(v)
