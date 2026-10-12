from __future__ import annotations

import uuid
from typing import Annotated, Optional

from fastapi import APIRouter, Depends, Query, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.db.enum import UserRole, UserStatus
from app.core.permissions import ADMIN_ONLY, ALL_FLAGS, ROLE_DEFAULTS
from app.dependencies.auth import require_permission
from app.dependencies.db import get_db
from app.db.models.user import User
from app.modules.users.schemas import (
    LockRequest,
    ResetPasswordRequest,
    UserCreateRequest,
    UserUpdateRequest,
)
from app.modules.users.service import UserService

router = APIRouter(prefix="/users", tags=["Users & Staff"])

DbSession = Annotated[AsyncSession, Depends(get_db)]
Manager = Annotated[User, Depends(require_permission("user.manage"))]


@router.get("", summary="Danh sách nhân viên của cửa hàng")
@router.get("/", include_in_schema=False)
async def list_users(
    actor: Manager, db: DbSession,
    role: Optional[UserRole] = None,
    status_filter: Optional[UserStatus] = Query(None, alias="status"),
    q: Optional[str] = None,
    limit: int = Query(50, ge=1, le=200),
    cursor: Optional[str] = None,
):
    return await UserService.list_users(db, actor, role, status_filter, q, limit, cursor)


@router.post("", status_code=status.HTTP_201_CREATED, summary="ADMIN tạo thẳng tài khoản nhân viên")
@router.post("/", status_code=status.HTTP_201_CREATED, include_in_schema=False)
async def create_user(data: UserCreateRequest, actor: Manager, db: DbSession):
    return await UserService.create(db, actor, data)


@router.get("/permission-catalog", summary="Danh mục cờ quyền và bộ cờ mặc định theo vai trò")
async def permission_catalog(actor: Manager):
    return {
        "flags": ALL_FLAGS,
        "admin_only": sorted(ADMIN_ONLY),
        "role_defaults": {role: sorted(flags) for role, flags in ROLE_DEFAULTS.items()},
    }


@router.get("/{user_id}")
async def get_user(user_id: uuid.UUID, actor: Manager, db: DbSession):
    return await UserService.get(db, actor, user_id)


@router.patch("/{user_id}")
async def update_user(user_id: uuid.UUID, data: UserUpdateRequest, actor: Manager, db: DbSession):
    return await UserService.update(db, actor, user_id, data)


@router.post("/{user_id}/lock")
async def lock_user(user_id: uuid.UUID, actor: Manager, db: DbSession, data: LockRequest = LockRequest()):
    return await UserService.lock(db, actor, user_id, data)


@router.post("/{user_id}/unlock")
async def unlock_user(user_id: uuid.UUID, actor: Manager, db: DbSession, data: LockRequest = LockRequest()):
    return await UserService.unlock(db, actor, user_id, data)


@router.post("/{user_id}/reset-password")
async def reset_password(user_id: uuid.UUID, data: ResetPasswordRequest, actor: Manager, db: DbSession):
    return await UserService.reset_password(db, actor, user_id, data)


@router.delete("/{user_id}", status_code=status.HTTP_200_OK)
async def delete_user(user_id: uuid.UUID, actor: Manager, db: DbSession):
    await UserService.delete(db, actor, user_id)
    return {"deleted": True}
