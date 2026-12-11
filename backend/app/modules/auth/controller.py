from __future__ import annotations

from typing import Annotated
from urllib.parse import quote

from fastapi import APIRouter, Depends, File, Request, UploadFile, status
from fastapi.responses import HTMLResponse
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.config import settings
from app.dependencies.auth import CurrentUserAny
from app.dependencies.db import get_db
from app.modules.auth.schemas import (
    ChangePasswordRequest,
    ForgotPasswordRequest,
    LoginRequest,
    MagicLinkRequest,
    MagicLinkVerifyRequest,
    MeResponse,
    MessageResponse,
    ProfileUpdateRequest,
    RegisterStoreRequest,
    ResetPasswordRequest,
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


@router.post("/magic-link", response_model=MessageResponse,
             summary="Gửi link đăng nhập qua email (không cần mật khẩu)")
async def request_magic_link(data: MagicLinkRequest, request: Request, db: DbSession):
    # The public base URL comes from settings, never from the request Host header (host-header poisoning).
    open_url = settings.PUBLIC_BASE_URL.rstrip("/") + request.app.url_path_for("open_magic_link")
    await AuthService.request_magic_link(db, data.email, open_url)
    return MessageResponse(message="Nếu email tồn tại, link đăng nhập đã được gửi. Vui lòng kiểm tra hộp thư")


@router.post("/forgot-password", response_model=MessageResponse,
             summary="Gửi mã xác nhận đặt lại mật khẩu về email chủ cửa hàng")
async def forgot_password(data: ForgotPasswordRequest, db: DbSession):
    await AuthService.request_password_reset(db, data.email)
    return MessageResponse(message="Nếu email là của chủ cửa hàng, mã xác nhận đã được gửi. Vui lòng kiểm tra hộp thư")


@router.post("/reset-password", response_model=MessageResponse,
             summary="Đặt mật khẩu mới bằng mã xác nhận trong email")
async def reset_password(data: ResetPasswordRequest, db: DbSession):
    await AuthService.reset_password(db, data)
    return MessageResponse(message="Đã đặt lại mật khẩu. Vui lòng đăng nhập bằng mật khẩu mới")


@router.get("/magic-link/open", include_in_schema=False, name="open_magic_link")
async def open_magic_link(token: str):
    """Trang trung gian: link https trong email bấm được ở mọi app mail, rồi chuyển hướng vào app qua deep link."""
    target = f"{settings.MAGIC_LINK_APP_SCHEME}?token={quote(token, safe='')}"
    return HTMLResponse(
        f'<!doctype html><meta charset="utf-8"><meta http-equiv="refresh" content="0;url={target}">'
        f'<p>Đang mở ứng dụng PosTax… <a href="{target}">Bấm vào đây</a> nếu không tự chuyển.</p>'
    )


@router.post("/magic-link/verify", response_model=TokenResponse,
             summary="Đổi token trong link email lấy access token")
async def verify_magic_link(data: MagicLinkVerifyRequest, db: DbSession):
    return await AuthService.login_with_magic_link(db, data.token)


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
    raw = await file.read(settings.PRODUCT_IMAGE_MAX_UPLOAD_BYTES + 1)  # bounded read, see products upload
    return await AuthService.set_avatar(db, current_user, raw)
