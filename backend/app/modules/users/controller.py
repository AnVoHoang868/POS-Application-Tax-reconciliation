from __future__ import annotations

from typing import Optional
from fastapi import APIRouter, Depends, Query, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.dependencies.db import get_db
from app.core.responses import ApiResponse, ok
from app.dependencies.auth import CurrentAdmin, CurrentManagerOrAdmin
from app.db.enum import UserRole, UserStatus
from app.modules.users.schemas import (
    UserListResponse,
    UserResponse,
    UserCreateRequest,
    UserCreateResponse,
    UserUpdateRequest,
    UserStatusUpdateRequest,
    UserRoleUpdateRequest,
    UserResetPasswordRequest,
    UserResetPasswordResponse,
    MessageResponse,
)
from app.modules.users.service import UserService

router = APIRouter(prefix="/users", tags=["Users & Staff Management (Quản lý Nhân sự & Phân quyền)"])


@router.get(
    "/",
    response_model=ApiResponse[UserListResponse],
    summary="Danh sách nhân sự cửa hàng (Lọc theo vai trò, trạng thái, tìm kiếm & phân trang)",
)
async def list_users(
    role: Optional[UserRole] = Query(None, description="Lọc theo vai trò: ADMIN, MANAGER, STAFF"),
    user_status: Optional[UserStatus] = Query(None, alias="status", description="Lọc theo trạng thái: ACTIVE, INACTIVE, SUSPENDED"),
    search: Optional[str] = Query(None, description="Tìm kiếm theo họ tên, tên đăng nhập, SĐT hoặc email"),
    limit: int = Query(20, ge=1, le=100, description="Số lượng bản ghi mỗi trang"),
    offset: int = Query(0, ge=0, description="Vị trí bắt đầu lấy dữ liệu"),
    current_user: CurrentManagerOrAdmin = None,
    db: AsyncSession = Depends(get_db),
):
    """
    Quyền: ADMIN hoặc MANAGER.
    STAFF bị chặn (HTTP 403 Forbidden).
    Trả về danh sách nhân sự thuộc cửa hàng với đầy đủ thông tin trạng thái hoạt động.
    """
    result = await UserService.list_users(
        db=db,
        current_user=current_user,
        role=role,
        status_filter=user_status,
        search=search,
        limit=limit,
        offset=offset,
    )
    return ok(result)


@router.get(
    "/{user_id}",
    response_model=ApiResponse[UserResponse],
    summary="Xem chi tiết hồ sơ nhân sự",
)
async def get_user(
    user_id: int,
    current_user: CurrentManagerOrAdmin,
    db: AsyncSession = Depends(get_db),
):
    """
    Quyền: ADMIN hoặc MANAGER.
    Xem thông tin chi tiết một nhân viên/quản lý theo ID trong cùng cửa hàng.
    """
    user = await UserService.get_user_by_id(db, current_user, user_id)
    return ok(UserResponse.model_validate(user))


@router.post(
    "/",
    response_model=ApiResponse[UserCreateResponse],
    status_code=status.HTTP_201_CREATED,
    summary="[Admin Only] Khởi tạo nhân sự mới (STAFF hoặc MANAGER)",
)
async def create_user(
    payload: UserCreateRequest,
    current_admin: CurrentAdmin,
    db: AsyncSession = Depends(get_db),
):
    """
    Quyền: ADMIN.
    Tạo tài khoản nhân viên hoặc quản lý mới trong cửa hàng.
    Tự động sinh mật khẩu tạm thời 12 ký tự ngẫu nhiên nếu không truyền mật khẩu.
    """
    result = await UserService.create_user(
        db=db,
        current_user=current_admin,
        payload=payload,
    )
    return ok(result, message="Tạo nhân sự thành công.")


@router.put(
    "/{user_id}",
    response_model=ApiResponse[UserResponse],
    summary="Cập nhật hồ sơ nhân sự",
)
@router.patch(
    "/{user_id}",
    response_model=ApiResponse[UserResponse],
    include_in_schema=False,
)
async def update_user(
    user_id: int,
    payload: UserUpdateRequest,
    current_user: CurrentManagerOrAdmin,
    db: AsyncSession = Depends(get_db),
):
    """
    Quyền: ADMIN hoặc MANAGER (Manager chỉ được sửa hồ sơ của STAFF).
    Cập nhật họ và tên, số điện thoại, email hoặc ảnh đại diện.
    """
    updated_user = await UserService.update_user(
        db=db,
        current_user=current_user,
        user_id=user_id,
        payload=payload,
    )
    return ok(UserResponse.model_validate(updated_user), message="Cập nhật nhân sự thành công.")


@router.patch(
    "/{user_id}/status",
    response_model=ApiResponse[UserResponse],
    summary="Cập nhật trạng thái hoạt động nhân sự (ACTIVE, INACTIVE, SUSPENDED)",
)
async def update_user_status(
    user_id: int,
    payload: UserStatusUpdateRequest,
    current_user: CurrentManagerOrAdmin,
    db: AsyncSession = Depends(get_db),
):
    """
    Quyền: ADMIN hoặc MANAGER (Manager chỉ được đổi trạng thái của STAFF).
    - ACTIVE: Cho phép đăng nhập và thao tác bình thường.
    - INACTIVE: Tài khoản tạm ngừng hoặc chưa kích hoạt.
    - SUSPENDED: Khóa tài khoản ngay lập tức (chặn login và chặn mọi API token hiện hành).
    - Ràng buộc: Không được tự đổi trạng thái chính mình, không được khóa ADMIN.
    """
    updated_user = await UserService.update_status(
        db=db,
        current_user=current_user,
        user_id=user_id,
        payload=payload,
    )
    return ok(UserResponse.model_validate(updated_user), message="Cập nhật nhân sự thành công.")


@router.patch(
    "/{user_id}/role",
    response_model=ApiResponse[UserResponse],
    summary="[Admin Only] Phân quyền vai trò nhân sự (STAFF <-> MANAGER)",
)
async def update_user_role(
    user_id: int,
    payload: UserRoleUpdateRequest,
    current_admin: CurrentAdmin,
    db: AsyncSession = Depends(get_db),
):
    """
    Quyền: ADMIN.
    Thăng cấp STAFF lên MANAGER hoặc giáng cấp MANAGER về STAFF.
    Ràng buộc: Không thể tự hạ quyền của chính mình, không thể đổi vai trò của Chủ cửa hàng (ADMIN).
    """
    updated_user = await UserService.update_role(
        db=db,
        current_user=current_admin,
        user_id=user_id,
        payload=payload,
    )
    return ok(UserResponse.model_validate(updated_user), message="Cập nhật nhân sự thành công.")


@router.post(
    "/{user_id}/reset-password",
    response_model=ApiResponse[UserResetPasswordResponse],
    summary="[Admin Only] Đặt lại mật khẩu nhân sự",
)
async def reset_password(
    user_id: int,
    payload: UserResetPasswordRequest,
    current_admin: CurrentAdmin,
    db: AsyncSession = Depends(get_db),
):
    """
    Quyền: ADMIN.
    Đặt lại mật khẩu cho nhân sự. Nếu không truyền mật khẩu mới, hệ thống tự sinh mật khẩu tạm thời 12 ký tự ngẫu nhiên.
    """
    result = await UserService.reset_password(
        db=db,
        current_user=current_admin,
        user_id=user_id,
        payload=payload,
    )
    return ok(result, message=result.message)


@router.delete(
    "/{user_id}",
    response_model=ApiResponse[None],
    summary="[Admin Only] Xóa tài khoản nhân sự (Xóa mềm - Soft Delete)",
)
async def delete_user(
    user_id: int,
    current_admin: CurrentAdmin,
    db: AsyncSession = Depends(get_db),
):
    """
    Quyền: ADMIN.
    Xóa mềm tài khoản nhân sự (gán deleted_at và chuyển trạng thái sang INACTIVE).
    Ràng buộc: Không thể tự xóa chính mình, không thể xóa Chủ cửa hàng (ADMIN).
    """
    result = await UserService.delete_user(
        db=db,
        current_user=current_admin,
        user_id=user_id,
    )
    return ok(message=result.message)
