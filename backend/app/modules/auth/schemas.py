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


class PublicRegisterRequest(BaseModel):
    """
    Dành cho người dùng công khai đăng ký mở tài khoản Chủ cửa hàng / Hộ kinh doanh.
    """
    full_name: str = Field(..., min_length=2, max_length=255, description="Họ và tên chủ cửa hàng")
    username: str = Field(..., min_length=3, max_length=100, description="Tên đăng nhập duy nhất")
    password: str = Field(..., min_length=6, description="Mật khẩu khởi tạo")
    phone_number: Optional[str] = Field(default=None, max_length=20, description="Số điện thoại")
    email: Optional[str] = Field(default=None, max_length=255, description="Email liên hệ")
    store_name: Optional[str] = Field(default=None, description="Tên cửa hàng (Mặc định: Cửa hàng của <Họ tên>)")


class RegisterUserRequest(BaseModel):
    store_id: int = Field(default=1, description="ID của cửa hàng / hộ kinh doanh")
    full_name: str = Field(..., min_length=2, max_length=255)
    username: str = Field(..., min_length=3, max_length=100)
    phone_number: Optional[str] = Field(default=None, max_length=20)
    email: Optional[str] = Field(default=None, max_length=255)
    password: str = Field(..., min_length=6)
    role: UserRole = Field(default=UserRole.STAFF, description="ADMIN, MANAGER hoặc STAFF")
    avatar: Optional[str] = None



class InviteStaffRequest(BaseModel):
    """
    Admin gửi yêu cầu khởi tạo nhân viên theo cơ chế 2-phase Onboarding.
    """
    full_name: str = Field(..., min_length=2, max_length=255)
    username: str = Field(..., min_length=3, max_length=100)
    phone_number: Optional[str] = Field(default=None, max_length=20)
    email: Optional[str] = Field(default=None, max_length=255)
    avatar: Optional[str] = None


class InviteStaffResponse(BaseModel):
    user: UserProfileResponse
    temporary_password: str = Field(..., description="Mật khẩu tạm thời được hệ thống sinh ngẫu nhiên")
    activation_token: str = Field(..., description="Mã token kích hoạt (hiệu lực 24h)")


class ActivateAccountRequest(BaseModel):
    """
    Nhân viên kích hoạt tài khoản lần đầu bằng token và đặt mật khẩu mới.
    """
    username_or_phone: str = Field(..., description="Tên đăng nhập hoặc số điện thoại")
    activation_token: str = Field(..., description="Mã kích hoạt nhận qua email/admin")
    new_password: str = Field(..., min_length=8, description="Mật khẩu mới (tối thiểu 8 ký tự, gồm chữ hoa, thường, số)")


class ChangePasswordRequest(BaseModel):
    """
    Yêu cầu đổi mật khẩu cho tài khoản người dùng đang đăng nhập.
    """
    current_password: str = Field(..., min_length=6, description="Mật khẩu hiện tại của người dùng")
    new_password: str = Field(..., min_length=8, description="Mật khẩu mới (tối thiểu 8 ký tự, gồm chữ hoa, thường, số)")


class MessageResponse(BaseModel):
    """
    Thông báo phản hồi kết quả thao tác.
    """
    message: str = Field(..., description="Nội dung thông báo")

