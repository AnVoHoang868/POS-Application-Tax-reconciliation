from __future__ import annotations

from typing import Annotated
from fastapi import APIRouter, Depends, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.dependencies.db import get_db
from app.dependencies.auth import CurrentUser, CurrentAdmin
from app.db.enum import UserRole
from app.modules.auth.schemas import (
    LoginRequest,
    RegisterUserRequest,
    TokenResponse,
    UserProfileResponse,
)
from app.modules.auth.service import AuthService

router = APIRouter(prefix="/auth", tags=["Authentication & Identity"])


@router.post("/login", response_model=TokenResponse, summary="Đăng nhập tài khoản POS / Quản trị")
async def login(
    data: LoginRequest,
    db: Annotated[AsyncSession, Depends(get_db)],
):
    """
    Xác thực bằng Username hoặc Số điện thoại cùng Mật khẩu.
    Trả về Bearer JWT Token có hiệu lực 24h phục vụ ca làm việc.
    """
    user = await AuthService.authenticate(db, data)
    return AuthService.issue_token(user)


@router.get("/me", response_model=UserProfileResponse, summary="Lấy thông tin tài khoản hiện tại")
async def get_current_user_profile(
    current_user: CurrentUser,
):
    """
    Yêu cầu Header 'Authorization: Bearer <token>'.
    Trả về thông tin chi tiết và vai trò của tài khoản đang đăng nhập.
    """
    return UserProfileResponse.model_validate(current_user)


@router.post(
    "/register-staff",
    response_model=UserProfileResponse,
    status_code=status.HTTP_201_CREATED,
    summary="[Admin Only] Tạo tài khoản nhân viên / thu ngân mới",
)
async def register_staff(
    data: RegisterUserRequest,
    current_admin: CurrentAdmin,
    db: Annotated[AsyncSession, Depends(get_db)],
):
    """
    Guard: Chỉ người dùng có vai trò ADMIN mới được phép tạo nhân viên.
    Tài khoản mới sẽ tự động thuộc cùng store_id của Admin đang đăng nhập.
    """
    # Force staff account to belong to the admin's store
    data.store_id = current_admin.store_id
    user = await AuthService.register_user(db, data)
    return UserProfileResponse.model_validate(user)


@router.post(
    "/setup-initial-admin",
    response_model=TokenResponse,
    status_code=status.HTTP_201_CREATED,
    summary="Khởi tạo tài khoản Chủ cửa hàng (Admin) đầu tiên",
)
async def setup_initial_admin(
    data: RegisterUserRequest,
    db: Annotated[AsyncSession, Depends(get_db)],
):
    """
    Dùng để khởi tạo tài khoản Chủ cửa hàng / Quản trị ban đầu.
    Vai trò sẽ luôn được cố định là ADMIN.
    """
    data.role = UserRole.ADMIN
    user = await AuthService.register_user(db, data)
    return AuthService.issue_token(user)
