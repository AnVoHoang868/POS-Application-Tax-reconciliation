from __future__ import annotations

from typing import Annotated

from fastapi import APIRouter, Depends, File, UploadFile, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.dependencies.auth import CurrentUserAny
from app.dependencies.db import get_db
from app.modules.auth.schemas import (
    ChangePasswordRequest,
    LoginRequest,
    MeResponse,
    ProfileUpdateRequest,
    RegisterStoreRequest,
    TokenResponse,
    UserOut,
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


@router.patch("/me", response_model=UserOut, summary="Tự sửa hồ sơ (họ tên, số điện thoại)")
async def update_me(data: ProfileUpdateRequest, current_user: CurrentUserAny, db: DbSession):
    return await AuthService.update_profile(db, current_user, data)


@router.post("/me/avatar", response_model=UserOut,
             summary="Tải ảnh đại diện của chính mình (multipart, cắt vuông, nén WebP)")
async def upload_my_avatar(current_user: CurrentUserAny, db: DbSession, file: UploadFile = File(...)):
    raw = await file.read()
    return await AuthService.set_avatar(db, current_user, raw)
