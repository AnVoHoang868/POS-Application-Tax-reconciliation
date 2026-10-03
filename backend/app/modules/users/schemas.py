from __future__ import annotations

from datetime import datetime
from typing import Optional, List
from pydantic import BaseModel, Field, field_validator
from app.db.enum import UserRole, UserStatus
from app.core.security import (
    validate_email_format,
    validate_vietnam_phone,
    validate_strong_password,
)


class UserResponse(BaseModel):
    id: int
    store_id: int
    full_name: str
    username: str
    phone_number: Optional[str] = None
    email: Optional[str] = None
    role: UserRole
    status: UserStatus
    avatar: Optional[str] = None
    last_login_at: Optional[datetime] = None
    created_at: datetime
    updated_at: Optional[datetime] = None

    model_config = {"from_attributes": True}


class UserListResponse(BaseModel):
    items: List[UserResponse]
    total: int
    limit: int
    offset: int


class UserCreateRequest(BaseModel):
    full_name: str = Field(..., min_length=2, max_length=255, description="Họ và tên")
    username: str = Field(..., min_length=3, max_length=100, description="Tên đăng nhập duy nhất")
    password: Optional[str] = Field(None, min_length=8, description="Mật khẩu khởi tạo (bỏ trống để hệ thống tự sinh ngẫu nhiên)")
    phone_number: Optional[str] = Field(None, max_length=20, description="Số điện thoại di động Việt Nam")
    email: Optional[str] = Field(None, max_length=255, description="Email liên hệ hợp lệ")
    role: UserRole = Field(default=UserRole.STAFF, description="Vai trò: STAFF hoặc MANAGER")
    avatar: Optional[str] = None

    @field_validator("email")
    @classmethod
    def validate_email(cls, v: Optional[str]) -> Optional[str]:
        return validate_email_format(v)

    @field_validator("phone_number")
    @classmethod
    def validate_phone(cls, v: Optional[str]) -> Optional[str]:
        return validate_vietnam_phone(v)

    @field_validator("password")
    @classmethod
    def validate_password(cls, v: Optional[str]) -> Optional[str]:
        if v is not None and v.strip():
            return validate_strong_password(v)
        return None


class UserCreateResponse(BaseModel):
    user: UserResponse
    temporary_password: Optional[str] = Field(None, description="Mật khẩu tạm thời nếu hệ thống tự sinh ngẫu nhiên")


class UserUpdateRequest(BaseModel):
    full_name: Optional[str] = Field(None, min_length=2, max_length=255)
    phone_number: Optional[str] = Field(None, max_length=20)
    email: Optional[str] = Field(None, max_length=255)
    avatar: Optional[str] = None

    @field_validator("email")
    @classmethod
    def validate_email(cls, v: Optional[str]) -> Optional[str]:
        return validate_email_format(v)

    @field_validator("phone_number")
    @classmethod
    def validate_phone(cls, v: Optional[str]) -> Optional[str]:
        return validate_vietnam_phone(v)


class UserStatusUpdateRequest(BaseModel):
    status: UserStatus = Field(..., description="Trạng thái mới: ACTIVE, INACTIVE, SUSPENDED")
    reason: Optional[str] = Field(None, max_length=500, description="Lý do cập nhật trạng thái phục vụ kiểm toán")


class UserRoleUpdateRequest(BaseModel):
    role: UserRole = Field(..., description="Vai trò mới: STAFF hoặc MANAGER")


class UserResetPasswordRequest(BaseModel):
    new_password: Optional[str] = Field(None, min_length=8, description="Mật khẩu mới (bỏ trống để hệ thống tự sinh ngẫu nhiên)")

    @field_validator("new_password")
    @classmethod
    def validate_new_password(cls, v: Optional[str]) -> Optional[str]:
        if v is not None and v.strip():
            return validate_strong_password(v)
        return None


class UserResetPasswordResponse(BaseModel):
    message: str
    temporary_password: Optional[str] = None


class MessageResponse(BaseModel):
    message: str
