from __future__ import annotations

from typing import Annotated

from fastapi import APIRouter, Depends, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.dependencies.auth import CurrentUserAny
from app.dependencies.db import get_db
from app.modules.auth.schemas import (
    ChangePasswordRequest,
    LoginRequest,
    MeResponse,
    RegisterStoreRequest,
    TokenResponse,
)
from app.modules.auth.service import AuthService

router = APIRouter(prefix="/auth", tags=["Authentication & Identity"])

DbSession = Annotated[AsyncSession, Depends(get_db)]


@router.post("/register-store", response_model=TokenResponse, status_code=status.HTTP_201_CREATED,
             summary="Đăng ký cửa hàng (tạo kèm ADMIN và quỹ tiền mặt)")
async def register_store(data: RegisterStoreRequest, db: DbSession):
    return await AuthService.register_store(db, data)


@router.post("/login", response_model=TokenResponse, summary="Đăng nhập bằng email + mật khẩu")
async def login(data: LoginRequest, db: DbSession):
    return await AuthService.login(db, data)


@router.get("/me", response_model=MeResponse, summary="Thông tin tài khoản, quyền hiệu lực, cửa hàng")
async def me(current_user: CurrentUserAny, db: DbSession):
    # Allowed while a password change is still required (M1-R6).
    return await AuthService.me(db, current_user)


@router.post("/change-password", response_model=TokenResponse,
             summary="Đổi mật khẩu; trả access token mới")
async def change_password(data: ChangePasswordRequest, current_user: CurrentUserAny, db: DbSession):
    return await AuthService.change_password(db, current_user, data)
