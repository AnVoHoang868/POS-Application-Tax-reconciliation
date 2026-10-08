from __future__ import annotations

from datetime import datetime, timezone
from typing import Optional, Tuple
from fastapi import HTTPException, status
from sqlalchemy import select, or_
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.exceptions import AppException
from app.core.security import (
    hash_password,
    verify_password,
    create_access_token,
    generate_temporary_password,
    validate_password_strength,
)
from app.db.enum import UserRole, UserStatus
from app.db.models.user import User
from app.db.models.store import Store
from app.services.activation_token_service import ActivationTokenService
from app.modules.auth.schemas import (
    LoginRequest,
    RegisterUserRequest,
    PublicRegisterRequest,
    InviteStaffRequest,
    ActivateAccountRequest,
    ChangePasswordRequest,
    MessageResponse,
    TokenResponse,
    UserProfileResponse,
)


class AuthService:
    @staticmethod
    async def authenticate(db: AsyncSession, data: LoginRequest) -> User:
        """
        Authenticate user by username, email, or phone number and password.
        Rejects INACTIVE and SUSPENDED accounts.
        Updates last_login_at upon success.
        """
        identifier = data.username_or_phone.strip()
        stmt = select(User).where(
            or_(
                User.username == identifier,
                User.phone_number == identifier,
                User.email == identifier,
            ),
            User.deleted_at.is_(None),
        )
        result = await db.execute(stmt)
        user = result.scalar_one_or_none()

        if not user or not verify_password(data.password, user.hashed_password):
            raise AppException(
                status_code=status.HTTP_401_UNAUTHORIZED,
                code="AUTH_INVALID_CREDENTIALS",
                message="Tài khoản hoặc mật khẩu không chính xác",
                headers={"WWW-Authenticate": "Bearer"},
            )

        if user.status == UserStatus.INACTIVE.value:
            raise AppException(
                status_code=status.HTTP_403_FORBIDDEN,
                code="AUTH_ACCOUNT_LOCKED",
                message="Tài khoản chưa được kích hoạt. Vui lòng sử dụng mã kích hoạt để hoàn tất trước khi đăng nhập.",
            )

        if user.status != UserStatus.ACTIVE.value:
            raise AppException(
                status_code=status.HTTP_403_FORBIDDEN,
                code="AUTH_ACCOUNT_LOCKED",
                message=f"Tài khoản của bạn đang bị khóa ({user.status}). Vui lòng liên hệ quản trị viên.",
            )

        # Update last login timestamp
        user.last_login_at = datetime.now(timezone.utc)
        await db.commit()
        await db.refresh(user)
        return user

    @staticmethod
    async def public_register(db: AsyncSession, data: PublicRegisterRequest) -> User:
        """
        Public self-registration for store owners / business merchants.
        Automatically provisions their Store and assigns them ADMIN role with ACTIVE status.
        """
        # 1. Check duplicate username
        check_user = await db.scalar(select(User).where(User.username == data.username.strip()))
        if check_user is not None:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail=f"Tên đăng nhập '{data.username}' đã được sử dụng.",
            )

        # 2. Check duplicate phone
        if data.phone_number:
            check_phone = await db.scalar(select(User).where(User.phone_number == data.phone_number.strip()))
            if check_phone is not None:
                raise HTTPException(
                    status_code=status.HTTP_400_BAD_REQUEST,
                    detail=f"Số điện thoại '{data.phone_number}' đã được sử dụng.",
                )

        # 3. Check duplicate email
        if data.email:
            check_email = await db.scalar(select(User).where(User.email == data.email.strip()))
            if check_email is not None:
                raise HTTPException(
                    status_code=status.HTTP_400_BAD_REQUEST,
                    detail=f"Email '{data.email}' đã được sử dụng.",
                )

        # 4. Provision Store (Tenant)
        store_name = (data.store_name or f"Cửa hàng {data.full_name}").strip()
        store = Store(
            name=store_name,
            phone=data.phone_number,
            email=data.email,
            status="ACTIVE",
        )
        db.add(store)
        await db.flush()  # Populates store.id

        # 5. Create Owner User
        owner_user = User(
            store_id=store.id,
            full_name=data.full_name.strip(),
            username=data.username.strip(),
            phone_number=data.phone_number.strip() if data.phone_number else None,
            email=data.email.strip() if data.email else None,
            hashed_password=hash_password(data.password),
            role=UserRole.ADMIN.value,
            status=UserStatus.ACTIVE.value,
        )
        db.add(owner_user)
        await db.commit()
        await db.refresh(owner_user)
        return owner_user

    @staticmethod
    async def invite_staff(
        db: AsyncSession, admin_user: User, data: InviteStaffRequest
    ) -> Tuple[User, str, str]:
        """
        Admin invites a new staff member (2-phase onboarding).
        User is created with INACTIVE status, temporary password, and activation token (TTL 24h).
        """
        # 1. Check duplicate username
        check_user = await db.scalar(select(User).where(User.username == data.username.strip()))
        if check_user is not None:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail=f"Tên đăng nhập '{data.username}' đã tồn tại trên hệ thống",
            )

        if data.phone_number:
            check_phone = await db.scalar(select(User).where(User.phone_number == data.phone_number.strip()))
            if check_phone is not None:
                raise HTTPException(
                    status_code=status.HTTP_400_BAD_REQUEST,
                    detail=f"Số điện thoại '{data.phone_number}' đã được sử dụng",
                )

        # 2. Generate secure temporary password
        temporary_password = generate_temporary_password(12)

        # 3. Create inactive staff member
        new_staff = User(
            store_id=admin_user.store_id,
            full_name=data.full_name.strip(),
            username=data.username.strip(),
            phone_number=data.phone_number.strip() if data.phone_number else None,
            email=data.email.strip() if data.email else None,
            hashed_password=hash_password(temporary_password),
            avatar=data.avatar,
            role=UserRole.STAFF.value,
            status=UserStatus.INACTIVE.value,
        )
        db.add(new_staff)
        await db.flush()

        # 4. Generate activation token (stored hash with 24h TTL)
        activation_token = await ActivationTokenService.create_token(new_staff.id)

        await db.commit()
        await db.refresh(new_staff)

        return new_staff, temporary_password, activation_token

    @staticmethod
    async def activate_account(db: AsyncSession, data: ActivateAccountRequest) -> User:
        """
        Phase 2: User completes activation with token and sets new permanent password.
        Transitions status from INACTIVE to ACTIVE.
        """
        # 1. Validate new password strength
        is_strong, err_msg = validate_password_strength(data.new_password)
        if not is_strong:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail=err_msg,
            )

        # 2. Find user
        identifier = data.username_or_phone.strip()
        stmt = select(User).where(
            or_(
                User.username == identifier,
                User.phone_number == identifier,
                User.email == identifier,
            ),
            User.deleted_at.is_(None),
        )
        user = await db.scalar(stmt)
        if not user:
            raise HTTPException(
                status_code=status.HTTP_404_NOT_FOUND,
                detail="Không tìm thấy tài khoản người dùng tương ứng",
            )

        # 3. Verify activation token
        is_valid = await ActivationTokenService.verify_token(user.id, data.activation_token.strip())
        if not is_valid:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="Mã kích hoạt không hợp lệ hoặc đã hết hạn (24 giờ). Vui lòng yêu cầu cấp lại.",
            )

        # 4. Update permanent password and activate
        user.hashed_password = hash_password(data.new_password)
        user.status = UserStatus.ACTIVE.value
        user.last_login_at = datetime.now(timezone.utc)

        # 5. Invalidate token
        ActivationTokenService.invalidate_token(user.id)

        await db.commit()
        await db.refresh(user)
        return user

    @staticmethod
    async def register_user(db: AsyncSession, data: RegisterUserRequest) -> User:
        """
        Direct user creation (Admin helper).
        """
        username_check = await db.execute(select(User).where(User.username == data.username))
        if username_check.scalar_one_or_none() is not None:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail=f"Tên đăng nhập '{data.username}' đã tồn tại trên hệ thống",
            )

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

    @staticmethod
    async def change_password(
        db: AsyncSession, current_user: User, data: ChangePasswordRequest
    ) -> MessageResponse:
        """
        Đổi mật khẩu cho người dùng đang đăng nhập:
        - Kiểm tra mật khẩu hiện tại
        - Kiểm tra mật khẩu mới không trùng với mật khẩu hiện tại
        - Kiểm tra độ phức tạp của mật khẩu mới
        - Cập nhật hashed_password mới vào database
        """
        # 1. Xác thực mật khẩu hiện tại
        if not verify_password(data.current_password, current_user.hashed_password):
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="Mật khẩu hiện tại không chính xác.",
            )

        # 2. Kiểm tra mật khẩu mới không trùng mật khẩu cũ
        if data.current_password == data.new_password:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="Mật khẩu mới không được trùng với mật khẩu hiện tại.",
            )

        # 3. Kiểm tra độ phức tạp của mật khẩu mới
        is_strong, err_msg = validate_password_strength(data.new_password)
        if not is_strong:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail=err_msg,
            )

        # 4. Hash và lưu mật khẩu mới
        current_user.hashed_password = hash_password(data.new_password)
        await db.commit()
        await db.refresh(current_user)

        return MessageResponse(message="Đổi mật khẩu thành công.")

