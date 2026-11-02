import uuid
from typing import Annotated

from fastapi import Depends
from fastapi.security import HTTPBearer, HTTPAuthorizationCredentials
import jwt
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError
from app.core.permissions import can_manage_expense_categories, can_view_balances, effective_permissions
from app.core.security import decode_access_token
from app.db.enum import UserRole, UserStatus
from app.db.models.user import User
from app.dependencies.db import get_db
from app.services.subscription import ensure_writable

security_scheme = HTTPBearer(auto_error=False)


async def _load_user(credentials, db: AsyncSession) -> User:
    """Steps 1 of ROADMAP 4.2: token, tokenVersion, status, soft-delete."""
    if credentials is None or not credentials.credentials:
        raise AppError("AUTH_TOKEN_INVALID", "Chưa cung cấp token xác thực", 401)
    try:
        payload = decode_access_token(credentials.credentials)
        user_id = uuid.UUID(str(payload.get("sub")))
        token_version = int(payload.get("tv", -1))
    except jwt.ExpiredSignatureError:
        raise AppError("AUTH_TOKEN_EXPIRED", "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại", 401)
    except (jwt.PyJWTError, ValueError, TypeError):
        raise AppError("AUTH_TOKEN_INVALID", "Token không hợp lệ", 401)
    if payload.get("purpose"):  # token mục đích riêng (link email) không phải access token
        raise AppError("AUTH_TOKEN_INVALID", "Token không hợp lệ", 401)

    user = (await db.execute(select(User).where(User.id == user_id))).scalar_one_or_none()
    if user is None or user.deleted_at is not None or user.token_version != token_version:
        raise AppError("AUTH_TOKEN_REVOKED", "Phiên đăng nhập đã bị thu hồi, vui lòng đăng nhập lại", 401)
    if user.status != UserStatus.ACTIVE.value:
        raise AppError("AUTH_ACCOUNT_LOCKED", "Tài khoản đang bị khóa. Vui lòng liên hệ quản trị viên", 403)
    return user


async def get_current_user_any(
    credentials: Annotated[HTTPAuthorizationCredentials | None, Depends(security_scheme)],
    db: Annotated[AsyncSession, Depends(get_db)],
) -> User:
    """Authenticated user, even while a password change is still required (M1-R6)."""
    return await _load_user(credentials, db)


async def get_current_user(
    user: Annotated[User, Depends(get_current_user_any)],
) -> User:
    if user.must_change_password:
        raise AppError("AUTH_MUST_CHANGE_PASSWORD", "Bạn phải đổi mật khẩu trước khi sử dụng", 403)
    return user


def permissions_of(user: User) -> set[str]:
    return effective_permissions(user.role, user.permissions)


def require_permission(*flags: str):
    """Permission-flag guard (SYSTEM_SPECIFICATION 3.1)."""

    async def checker(user: Annotated[User, Depends(get_current_user)]) -> User:
        have = permissions_of(user)
        missing = [f for f in flags if f not in have]
        if missing:
            raise AppError("PERMISSION_DENIED", "Bạn không có quyền thực hiện thao tác này", 403,
                           {"required": missing})
        return user

    return checker


def require_any_permission(*flags: str):
    """Passes when the user holds AT LEAST ONE of the flags (e.g. read access for import.create or debt.pay)."""

    async def checker(user: Annotated[User, Depends(get_current_user)]) -> User:
        if not permissions_of(user) & set(flags):
            raise AppError("PERMISSION_DENIED", "Bạn không có quyền thực hiện thao tác này", 403,
                           {"required_any": sorted(flags)})
        return user

    return checker


def require_role(*allowed_roles: UserRole):
    """Legacy role guard, kept for modules not yet moved to flags."""
    allowed_values = [r.value for r in allowed_roles]

    async def role_checker(user: Annotated[User, Depends(get_current_user)]) -> User:
        if user.role not in allowed_values:
            raise AppError("PERMISSION_DENIED", "Bạn không có quyền thực hiện thao tác này", 403)
        return user

    return role_checker


CurrentUser = Annotated[User, Depends(get_current_user)]
CurrentUserAny = Annotated[User, Depends(get_current_user_any)]
CurrentAdmin = Annotated[User, Depends(require_role(UserRole.ADMIN))]
CurrentManagerOrAdmin = Annotated[User, Depends(require_role(UserRole.ADMIN, UserRole.MANAGER))]
CurrentStaff = Annotated[User, Depends(require_role(UserRole.ADMIN, UserRole.MANAGER, UserRole.STAFF))]


def user_can_view_balances(user: User) -> bool:
    return can_view_balances(user.role, permissions_of(user))


async def require_balance_viewer(user: Annotated[User, Depends(get_current_user)]) -> User:
    """Only people who may see account balances (ADR-M9-0001 D-08): 403 PERMISSION_DENIED otherwise."""
    if not user_can_view_balances(user):
        raise AppError("PERMISSION_DENIED", "Bạn không có quyền xem số dư tài khoản", 403)
    return user


async def require_writable_store(
    user: Annotated[User, Depends(get_current_user)], db: Annotated[AsyncSession, Depends(get_db)],
) -> User:
    """Subscription read-only guard as a dependency, declared AFTER the permission guard (RM 4.2: 403 before 400)."""
    await ensure_writable(db, user.store_id)
    return user


def user_can_manage_expense_categories(user: User) -> bool:
    return can_manage_expense_categories(user.role, permissions_of(user))


async def require_category_manager(user: Annotated[User, Depends(get_current_user)]) -> User:
    """Write access to expense categories: ADMIN or MANAGER with cashbook.write."""
    if not user_can_manage_expense_categories(user):
        raise AppError("PERMISSION_DENIED", "Bạn không có quyền quản lý danh mục thu chi", 403)
    return user
