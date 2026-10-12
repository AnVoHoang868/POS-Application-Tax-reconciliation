from __future__ import annotations

import uuid
from typing import Optional

from sqlalchemy import func, or_, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError
from app.core.pagination import build_page, clamp_limit, decode_cursor
from app.core.permissions import validate_overrides
from app.core.security import hash_password
from app.db.enum import UserRole, UserStatus
from app.db.models.user import User
from app.modules.auth.schemas import UserOut
from app.modules.auth.service import check_password_strength, user_out
from app.modules.users.schemas import (
    LockRequest,
    ResetPasswordRequest,
    UserCreateRequest,
    UserUpdateRequest,
)
from app.services.audit import audit

PROTECTED = "STAFF_PROTECTED"


class UserService:
    @staticmethod
    async def _get(db: AsyncSession, actor: User, user_id: uuid.UUID) -> User:
        u = (await db.execute(
            select(User).where(User.id == user_id, User.store_id == actor.store_id,
                               User.deleted_at.is_(None))
        )).scalar_one_or_none()
        if u is None:
            raise AppError("NOT_FOUND", "Không tìm thấy người dùng", 404)
        return u

    @staticmethod
    def _overrides(p) -> dict:
        try:
            return validate_overrides(p.model_dump() if p is not None else None)
        except ValueError as e:
            raise AppError("VALIDATION_FAILED", str(e), 400,
                           {"fields": [{"field": "permissions", "message": str(e)}]})

    @staticmethod
    async def list_users(db: AsyncSession, actor: User, role: Optional[UserRole],
                         status_filter: Optional[UserStatus], q: Optional[str],
                         limit: int, cursor: Optional[str]) -> dict:
        limit = clamp_limit(limit)
        offset = decode_cursor(cursor)
        filters = [User.store_id == actor.store_id, User.deleted_at.is_(None)]
        if role:
            filters.append(User.role == role.value)
        if status_filter:
            filters.append(User.status == status_filter.value)
        if q:
            kw = f"%{q.strip()}%"
            filters.append(or_(User.full_name.ilike(kw), User.username.ilike(kw),
                               User.email.ilike(kw), User.phone.ilike(kw)))
        total = await db.scalar(select(func.count(User.id)).where(*filters)) or 0
        rows = (await db.execute(
            select(User).where(*filters).order_by(User.id.desc()).limit(limit + 1).offset(offset)
        )).scalars().all()
        page = build_page(list(rows), limit, offset, total)
        page["items"] = [user_out(u) for u in page["items"]]
        return page

    @staticmethod
    async def get(db: AsyncSession, actor: User, user_id: uuid.UUID) -> UserOut:
        return user_out(await UserService._get(db, actor, user_id))

    @staticmethod
    async def create(db: AsyncSession, actor: User, data: UserCreateRequest) -> UserOut:
        if data.role == UserRole.ADMIN:
            raise AppError(PROTECTED, "Mỗi cửa hàng chỉ có một ADMIN (chủ cửa hàng)", 422)
        check_password_strength(data.password)
        if await db.scalar(select(User.id).where(func.lower(User.email) == data.email,
                                                  User.deleted_at.is_(None))):
            raise AppError("EMAIL_ALREADY_USED", "Email đã được sử dụng", 409)
        username = data.username.strip()
        if await db.scalar(select(User.id).where(User.store_id == actor.store_id,
                                                  User.username == username,
                                                  User.deleted_at.is_(None))):
            raise AppError("USERNAME_ALREADY_USED", "Tên đăng nhập đã tồn tại trong cửa hàng", 409)
        user = User(
            store_id=actor.store_id, full_name=data.full_name.strip(), username=username,
            email=data.email, phone=data.phone, hashed_password=hash_password(data.password),
            role=data.role.value, status=UserStatus.ACTIVE.value, must_change_password=True,
            permissions=UserService._overrides(data.permissions),
        )
        db.add(user)
        await db.flush()
        audit(db, store_id=actor.store_id, user_id=actor.id, module="USER", action="CREATE",
              entity="User", entity_id=user.id, summary=f"Tạo nhân viên {user.email} ({user.role})")
        await db.commit()
        await db.refresh(user)
        return user_out(user)

    @staticmethod
    async def update(db: AsyncSession, actor: User, user_id: uuid.UUID,
                     data: UserUpdateRequest) -> UserOut:
        user = await UserService._get(db, actor, user_id)
        bump = False
        if data.full_name is not None:
            user.full_name = data.full_name.strip()
        if data.email is not None and data.email != user.email.lower():
            if await db.scalar(select(User.id).where(func.lower(User.email) == data.email,
                                                     User.deleted_at.is_(None), User.id != user.id)):
                raise AppError("EMAIL_ALREADY_USED", "Email đã được sử dụng", 409)
            user.email = data.email
        if data.phone is not None:
            user.phone = data.phone
        if data.role is not None and data.role.value != user.role:
            if user.role == UserRole.ADMIN.value or data.role == UserRole.ADMIN:
                raise AppError(PROTECTED, "Không thể đổi vai trò ADMIN hoặc tạo thêm ADMIN", 422)
            user.role = data.role.value
            bump = True
        if data.permissions is not None:
            if user.role == UserRole.ADMIN.value:
                raise AppError(PROTECTED, "ADMIN luôn có đủ quyền", 422)
            user.permissions = UserService._overrides(data.permissions)
            bump = True
        if bump:
            user.token_version += 1
        audit(db, store_id=actor.store_id, user_id=actor.id, module="USER", action="UPDATE",
              entity="User", entity_id=user.id,
              summary="Cập nhật người dùng" + (" (đổi vai trò/quyền)" if bump else ""))
        await db.commit()
        await db.refresh(user)
        return user_out(user)

    @staticmethod
    def _guard_target(actor: User, user: User, what: str) -> None:
        if user.role == UserRole.ADMIN.value or user.id == actor.id:
            raise AppError(PROTECTED, f"Không thể {what} ADMIN hoặc chính mình", 422)

    @staticmethod
    async def lock(db: AsyncSession, actor: User, user_id: uuid.UUID, data: LockRequest) -> UserOut:
        user = await UserService._get(db, actor, user_id)
        UserService._guard_target(actor, user, "khóa")
        user.status = UserStatus.LOCKED.value
        user.token_version += 1
        audit(db, store_id=actor.store_id, user_id=actor.id, module="USER", action="LOCK",
              entity="User", entity_id=user.id, summary=data.reason or "Khóa tài khoản")
        await db.commit()
        await db.refresh(user)
        return user_out(user)

    @staticmethod
    async def unlock(db: AsyncSession, actor: User, user_id: uuid.UUID, data: LockRequest) -> UserOut:
        user = await UserService._get(db, actor, user_id)
        user.status = UserStatus.ACTIVE.value
        user.locked_until = None
        user.failed_login_count = 0
        user.token_version += 1
        audit(db, store_id=actor.store_id, user_id=actor.id, module="USER", action="UNLOCK",
              entity="User", entity_id=user.id, summary=data.reason or "Mở khóa tài khoản")
        await db.commit()
        await db.refresh(user)
        return user_out(user)

    @staticmethod
    async def reset_password(db: AsyncSession, actor: User, user_id: uuid.UUID,
                             data: ResetPasswordRequest) -> UserOut:
        user = await UserService._get(db, actor, user_id)
        if user.role == UserRole.ADMIN.value and user.id != actor.id:
            raise AppError(PROTECTED, "Không thể đặt lại mật khẩu của ADMIN khác", 422)
        check_password_strength(data.new_password)
        user.hashed_password = hash_password(data.new_password)
        user.must_change_password = True
        user.failed_login_count = 0
        user.locked_until = None
        user.token_version += 1
        audit(db, store_id=actor.store_id, user_id=actor.id, module="USER", action="RESET_PASSWORD",
              entity="User", entity_id=user.id, summary="Đặt lại mật khẩu")
        await db.commit()
        await db.refresh(user)
        return user_out(user)

    @staticmethod
    async def delete(db: AsyncSession, actor: User, user_id: uuid.UUID) -> None:
        from datetime import datetime, timezone
        user = await UserService._get(db, actor, user_id)
        UserService._guard_target(actor, user, "xóa")
        user.deleted_at = datetime.now(timezone.utc)
        user.token_version += 1
        audit(db, store_id=actor.store_id, user_id=actor.id, module="USER", action="DELETE",
              entity="User", entity_id=user.id, summary=f"Xóa mềm {user.email}")
        await db.commit()
