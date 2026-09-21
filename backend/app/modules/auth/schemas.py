from __future__ import annotations

from datetime import datetime
from typing import Optional
from pydantic import BaseModel, Field
from app.db.enum import UserRole, UserStatus


class LoginRequest(BaseModel):
    username_or_phone: str = Field(..., description="Tên đăng nhập hoặc số điện thoại")
    password: str = Field(..., min_length=6, description="Mật khẩu tài khoản")


class UserProfileResponse(BaseModel):
    id: int
    store_id: int
    full_name: str
    username: str
    phone_number: Optional[str] = None
    email: Optional[str] = None
    role: str
    status: str
    avatar: Optional[str] = None
    last_login_at: Optional[datetime] = None

    model_config = {"from_attributes": True}


class TokenResponse(BaseModel):
    access_token: str
    token_type: str = "bearer"
    user: UserProfileResponse


class RegisterUserRequest(BaseModel):
    store_id: int = Field(default=1, description="ID của cửa hàng / hộ kinh doanh")
    full_name: str = Field(..., min_length=2, max_length=255)
    username: str = Field(..., min_length=3, max_length=100)
    phone_number: Optional[str] = Field(default=None, max_length=20)
    email: Optional[str] = Field(default=None, max_length=255)
    password: str = Field(..., min_length=6)
    role: UserRole = Field(default=UserRole.STAFF, description="ADMIN hoặc STAFF")
    avatar: Optional[str] = None
