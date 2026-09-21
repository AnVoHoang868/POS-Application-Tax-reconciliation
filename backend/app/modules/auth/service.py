from __future__ import annotations

from datetime import datetime, timezone
from typing import Optional
from fastapi import HTTPException, status
from sqlalchemy import select, or_
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.security import hash_password, verify_password, create_access_token
from app.db.enum import UserStatus
from app.db.models.user import User
from app.modules.auth.schemas import LoginRequest, RegisterUserRequest, TokenResponse, UserProfileResponse


class AuthService:
    @staticmethod
    async def authenticate(db: AsyncSession, data: LoginRequest) -> User:
        """
        Authenticate user by username or phone number and password.
        Updates last_login_at upon success.
        """
        identifier = data.username_or_phone.strip()
        stmt = select(User).where(
            or_(User.username == identifier, User.phone_number == identifier),
            User.deleted_at.is_(None),
        )
        result = await db.execute(stmt)
        user = result.scalar_one_or_none()

        if not user or not verify_password(data.password, user.hashed_password):
            raise HTTPException(
                status_code=status.HTTP_401_UNAUTHORIZED,
                detail="Tài khoản hoặc mật khẩu không chính xác",
                headers={"WWW-Authenticate": "Bearer"},
            )

        if user.status != UserStatus.ACTIVE.value:
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail=f"Tài khoản của bạn đang bị khóa ({user.status}). Vui lòng liên hệ quản trị viên.",
            )

        # Update last login timestamp
        user.last_login_at = datetime.now(timezone.utc)
        await db.commit()
        await db.refresh(user)
        return user

    @staticmethod
    async def register_user(db: AsyncSession, data: RegisterUserRequest) -> User:
        """
        Register a new user (Store Owner or Cashier Staff).
        """
        # Check duplicate username
        username_check = await db.execute(select(User).where(User.username == data.username))
        if username_check.scalar_one_or_none() is not None:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail=f"Tên đăng nhập '{data.username}' đã tồn tại trên hệ thống",
            )

        # Check duplicate phone number if provided
        if data.phone_number:
            phone_check = await db.execute(select(User).where(User.phone_number == data.phone_number))
            if phone_check.scalar_one_or_none() is not None:
                raise HTTPException(
                    status_code=status.HTTP_400_BAD_REQUEST,
                    detail=f"Số điện thoại '{data.phone_number}' đã được sử dụng",
                )

        new_user = User(
            store_id=data.store_id,
            full_name=data.full_name,
            username=data.username,
            phone_number=data.phone_number,
            email=data.email,
            hashed_password=hash_password(data.password),
            avatar=data.avatar,
            role=data.role.value,
            status=UserStatus.ACTIVE.value,
        )
        db.add(new_user)
        await db.commit()
        await db.refresh(new_user)
        return new_user

    @staticmethod
    def issue_token(user: User) -> TokenResponse:
        """
        Issue JWT access token with user identification and role payload.
        """
        payload = {
            "sub": str(user.id),
            "store_id": user.store_id,
            "role": user.role,
            "username": user.username,
        }
        token = create_access_token(payload)
        return TokenResponse(
            access_token=token,
            token_type="bearer",
            user=UserProfileResponse.model_validate(user),
        )
