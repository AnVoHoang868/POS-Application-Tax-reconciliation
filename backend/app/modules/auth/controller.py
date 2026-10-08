from __future__ import annotations

from typing import Annotated
from fastapi import APIRouter, Depends, BackgroundTasks, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.dependencies.db import get_db
from app.core.responses import ApiResponse, ok
from app.dependencies.auth import CurrentUser, CurrentAdmin
from app.db.enum import UserRole
from app.services.email_service import EmailService
from app.modules.auth.schemas import (
    LoginRequest,
    PublicRegisterRequest,
    RegisterUserRequest,
    InviteStaffRequest,
    InviteStaffResponse,
    ActivateAccountRequest,
    ChangePasswordRequest,
    MessageResponse,
    TokenResponse,
    UserProfileResponse,
)
from app.modules.auth.service import AuthService

router = APIRouter(prefix="/auth", tags=["Authentication & Identity"])


@router.post(
    "/register",
    response_model=ApiResponse[TokenResponse],
    status_code=status.HTTP_201_CREATED,
    summary="Đăng ký tài khoản công khai (Dành cho Chủ cửa hàng / Hộ kinh doanh)",
)
async def public_register(
    data: PublicRegisterRequest,
    db: Annotated[AsyncSession, Depends(get_db)],
):
    """
    Endpoint công khai cho phép người dùng tự đăng ký tài khoản quản trị.
    Hệ thống tự động khởi tạo Cửa hàng mới và cấp quyền ADMIN cùng JWT Access Token ngay lập tức.
    """
    new_user = await AuthService.public_register(db, data)
    return ok(AuthService.issue_token(new_user), message="Đăng ký cửa hàng thành công.")


@router.post(
    "/invite-staff",
    response_model=ApiResponse[InviteStaffResponse],
    status_code=status.HTTP_201_CREATED,
    summary="[Admin Only] Khởi tạo & Mời nhân viên (Quy trình 2 giai đoạn: Mời - Kích hoạt)",
)
async def invite_staff(
    data: InviteStaffRequest,
    background_tasks: BackgroundTasks,
    current_admin: CurrentAdmin,
    db: Annotated[AsyncSession, Depends(get_db)],
):
    """
    Guard: Chỉ ADMIN mới được mời nhân viên.
    Tài khoản nhân viên được tạo ở trạng thái INACTIVE với mật khẩu tạm và mã kích hoạt (TTL 24h).
    Hệ thống gửi thư mời kích hoạt trong background task.
    """
    user, temp_password, token = await AuthService.invite_staff(db, current_admin, data)

    # Dispatch background notification
    background_tasks.add_task(
        EmailService.send_activation_invitation,
        recipient_email=user.email,
        recipient_name=user.full_name,
        username=user.username,
        temporary_password=temp_password,
        activation_token=token,
    )

    return ok(
        InviteStaffResponse(
            user=UserProfileResponse.model_validate(user),
            temporary_password=temp_password,
            activation_token=token,
        ),
        message="Đã tạo lời mời nhân viên.",
    )


@router.post(
    "/activate",
    response_model=ApiResponse[TokenResponse],
    summary="Kích hoạt tài khoản & Đặt mật khẩu mới chính thức",
)
async def activate_account(
    data: ActivateAccountRequest,
    db: Annotated[AsyncSession, Depends(get_db)],
):
    """
    Endpoint công khai dành cho nhân viên kích hoạt tài khoản lần đầu.
    Xác minh mã token (TTL 24h), kiểm tra độ phức tạp mật khẩu mới,
    chuyển trạng thái tài khoản sang ACTIVE và đăng nhập tự động.
    """
    user = await AuthService.activate_account(db, data)
    return ok(AuthService.issue_token(user), message="Kích hoạt tài khoản thành công.")


@router.post("/login", response_model=ApiResponse[TokenResponse], summary="Đăng nhập tài khoản POS / Quản trị")
async def login(
    data: LoginRequest,
    db: Annotated[AsyncSession, Depends(get_db)],
):
    """
    Xác thực bằng Username hoặc Số điện thoại cùng Mật khẩu.
    Trả về Bearer JWT Token có hiệu lực 24h phục vụ ca làm việc.
    Chặn tài khoản INACTIVE hoặc SUSPENDED.
    """
    user = await AuthService.authenticate(db, data)
    return ok(AuthService.issue_token(user), message="Đăng nhập thành công.")


@router.get("/me", response_model=ApiResponse[UserProfileResponse], summary="Lấy thông tin tài khoản hiện tại")
async def get_current_user_profile(
    current_user: CurrentUser,
):
    """
    Yêu cầu Header 'Authorization: Bearer <token>'.
    Trả về thông tin chi tiết và vai trò của tài khoản đang đăng nhập.
    """
    return ok(UserProfileResponse.model_validate(current_user))


@router.post(
    "/change-password",
    response_model=ApiResponse[None],
    summary="Đổi mật khẩu tài khoản người dùng hiện tại",
)
@router.put(
    "/change-password",
    response_model=ApiResponse[None],
    summary="Đổi mật khẩu tài khoản người dùng hiện tại (PUT alias)",
)
async def change_password(
    data: ChangePasswordRequest,
    current_user: CurrentUser,
    db: Annotated[AsyncSession, Depends(get_db)],
):
    """
    Yêu cầu Header 'Authorization: Bearer <token>'.
    Xác minh mật khẩu hiện tại, kiểm tra độ phức tạp của mật khẩu mới
    và cập nhật mật khẩu mới cho người dùng đang đăng nhập.
    """
    result = await AuthService.change_password(db, current_user, data)
    return ok(message=result.message)


@router.post(

    "/register-staff",
    response_model=ApiResponse[UserProfileResponse],
    status_code=status.HTTP_201_CREATED,
    summary="[Admin Only] Tạo tài khoản nhân viên trực tiếp (Không qua kích hoạt)",
)
async def register_staff(
    data: RegisterUserRequest,
    current_admin: CurrentAdmin,
    db: Annotated[AsyncSession, Depends(get_db)],
):
    """
    Tạo trực tiếp tài khoản nhân viên kích hoạt sẵn.
    """
    data.store_id = current_admin.store_id
    user = await AuthService.register_user(db, data)
    return ok(UserProfileResponse.model_validate(user), message="Tạo tài khoản nhân viên thành công.")


@router.post(
    "/setup-initial-admin",
    response_model=ApiResponse[TokenResponse],
    status_code=status.HTTP_201_CREATED,
    summary="Khởi tạo tài khoản Quản trị viên mẫu",
)
async def setup_initial_admin(
    data: RegisterUserRequest,
    db: Annotated[AsyncSession, Depends(get_db)],
):
    data.role = UserRole.ADMIN
    user = await AuthService.register_user(db, data)
    return ok(AuthService.issue_token(user))
