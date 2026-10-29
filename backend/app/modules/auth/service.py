from __future__ import annotations

from datetime import datetime, timedelta, timezone

from sqlalchemy import func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.config import settings
from app.core.errors import AppError
from app.core.permissions import can_manage_expense_categories, can_view_balances, effective_permissions
from app.core.security import (
    create_access_token,
    hash_password,
    validate_password_strength,
    verify_password,
)
from app.db.enum import AccountType, UserRole, UserStatus
from app.db.models.account import Account
from app.db.models.store import Store
from app.db.models.user import User
from app.modules.auth.schemas import (
    ChangePasswordRequest,
    LoginRequest,
    MeResponse,
    ProfileUpdateRequest,
    RegisterStoreRequest,
    StoreOut,
    TokenResponse,
    UserOut,
)
from app.services.audit import audit
from app.services.media import compress_avatar, delete_product_image_file, save_avatar
from app.services.subscription import get_payload, start_trial

MAX_FAILED_LOGINS = 5  # [NHÁP] M1-R3
LOCK_MINUTES = 15


def user_out(user: User) -> UserOut:
    return UserOut(
        id=user.id, store_id=user.store_id, full_name=user.full_name, username=user.username,
        email=user.email, phone=user.phone, role=user.role, status=user.status,
        avatar=user.avatar, must_change_password=user.must_change_password,
        permissions=sorted(effective_permissions(user.role, user.permissions)),
        last_login_at=user.last_login_at, created_at=user.created_at,
    )


def check_password_strength(password: str) -> None:
    ok, msg = validate_password_strength(password)
    if not ok:
        raise AppError("PASSWORD_WEAK", msg, 400)


class AuthService:
    @staticmethod
    def issue_token(user: User, store: Store | None = None,
                    subscription: dict | None = None) -> TokenResponse:
        expires = datetime.now(timezone.utc) + timedelta(minutes=settings.ACCESS_TOKEN_EXPIRE_MINUTES)
        token = create_access_token(
            {"sub": str(user.id), "store_id": str(user.store_id), "role": user.role,
             "tv": user.token_version},
        )
        return TokenResponse(
            access_token=token, expires_at=expires,
            must_change_password=user.must_change_password,
            user=user_out(user),
            store=StoreOut.model_validate(store) if store is not None else None,
            subscription=subscription,
        )

    @staticmethod
    async def register_store(db: AsyncSession, data: RegisterStoreRequest) -> TokenResponse:
        """M1-R1: Store + ADMIN + default cash account in one transaction."""
        check_password_strength(data.password)
        exists = await db.scalar(
            select(User.id).where(func.lower(User.email) == data.email, User.deleted_at.is_(None))
        )
        if exists is not None:
            raise AppError("EMAIL_ALREADY_USED", "Email đã được sử dụng", 409)

        store = Store(name=(data.store_name or f"Cửa hàng {data.admin_name}").strip(), phone=data.phone, email=data.email,
                      business_type=data.business_type, tax_code=data.tax_code, status="ACTIVE")
        db.add(store)
        await db.flush()
        admin = User(
            store_id=store.id, full_name=data.admin_name.strip(),
            username=data.email.split("@")[0][:100], email=data.email, phone=data.phone,
            hashed_password=hash_password(data.password), role=UserRole.ADMIN.value,
            status=UserStatus.ACTIVE.value, must_change_password=False,
        )
        db.add(admin)
        db.add(Account(store_id=store.id, name="Tiền mặt", account_type=AccountType.CASH.value,
                       opening_balance=0, current_balance=0, is_default=True))
        start_trial(db, store.id)
        await db.flush()
        audit(db, store_id=store.id, user_id=admin.id, module="AUTH", action="CREATE",
              entity="Store", entity_id=store.id, summary="Đăng ký cửa hàng")
        await db.commit()
        await db.refresh(admin)
        await db.refresh(store)
        return AuthService.issue_token(admin, store, await get_payload(db, store.id))

    @staticmethod
    async def login(db: AsyncSession, data: LoginRequest) -> TokenResponse:
        now = datetime.now(timezone.utc)
        user = (await db.execute(
            select(User).where(func.lower(User.email) == data.email, User.deleted_at.is_(None))
        )).scalar_one_or_none()
        bad = AppError("AUTH_INVALID_CREDENTIALS", "Sai email hoặc mật khẩu", 401)
        if user is None:
            raise bad

        if user.locked_until is not None and user.locked_until > now:
            raise AppError("AUTH_ACCOUNT_LOCKED",
                           "Tài khoản tạm khóa do nhập sai mật khẩu nhiều lần. Vui lòng thử lại sau",
                           403, {"locked_until": user.locked_until.isoformat()})

        if not verify_password(data.password, user.hashed_password):
            user.failed_login_count += 1
            if user.failed_login_count >= MAX_FAILED_LOGINS:
                user.locked_until = now + timedelta(minutes=LOCK_MINUTES)
                user.failed_login_count = 0
                audit(db, store_id=user.store_id, user_id=user.id, module="AUTH", action="LOCK",
                      entity="User", entity_id=user.id,
                      summary=f"Khóa tạm {LOCK_MINUTES} phút do nhập sai {MAX_FAILED_LOGINS} lần")
            await db.commit()
            raise bad

        if user.status != UserStatus.ACTIVE.value:
            raise AppError("AUTH_ACCOUNT_LOCKED", "Tài khoản đang bị khóa. Vui lòng liên hệ quản trị viên", 403)

        user.failed_login_count = 0
        user.locked_until = None
        user.last_login_at = now
        await db.commit()
        await db.refresh(user)
        store = await db.get(Store, user.store_id)
        return AuthService.issue_token(user, store, await get_payload(db, user.store_id))

    @staticmethod
    async def me(db: AsyncSession, user: User) -> MeResponse:
        store = await db.get(Store, user.store_id)
        staff_count = await db.scalar(
            select(func.count(User.id)).where(User.store_id == user.store_id, User.deleted_at.is_(None))
        )
        return MeResponse(
            user=user_out(user),
            permissions=sorted(effective_permissions(user.role, user.permissions)),
            can_view_balances=can_view_balances(user.role, effective_permissions(user.role, user.permissions)),
            can_manage_expense_categories=can_manage_expense_categories(
                user.role, effective_permissions(user.role, user.permissions)),
            store=StoreOut.model_validate(store),
            subscription=await get_payload(db, user.store_id), entitlements={}, usage={"staff_count": staff_count or 0},
        )

    @staticmethod
    async def change_password(db: AsyncSession, user: User, data: ChangePasswordRequest) -> TokenResponse:
        if not verify_password(data.current_password, user.hashed_password):
            raise AppError("AUTH_INVALID_CREDENTIALS", "Mật khẩu hiện tại không chính xác", 401)
        if data.current_password == data.new_password:
            raise AppError("VALIDATION_FAILED", "Mật khẩu mới phải khác mật khẩu hiện tại", 400,
                           {"fields": [{"field": "new_password", "message": "same_as_current"}]})
        check_password_strength(data.new_password)
        user.hashed_password = hash_password(data.new_password)
        user.must_change_password = False
        user.token_version += 1
        audit(db, store_id=user.store_id, user_id=user.id, module="AUTH", action="UPDATE",
              entity="User", entity_id=user.id, summary="Đổi mật khẩu")
        await db.commit()
        await db.refresh(user)
        store = await db.get(Store, user.store_id)
        return AuthService.issue_token(user, store, await get_payload(db, user.store_id))

    @staticmethod
    async def update_profile(db: AsyncSession, user: User, data: ProfileUpdateRequest) -> UserOut:
        """Tự sửa hồ sơ: họ tên, số điện thoại, email (gửi trường nào sửa trường đó; phone rỗng = xóa số).
        Email là định danh đăng nhập nên đổi email phải nhập đúng mật khẩu hiện tại và không được trùng."""
        fields = data.model_fields_set
        if data.email is not None and data.email != user.email.lower():
            if not data.current_password or not verify_password(data.current_password, user.hashed_password):
                raise AppError("AUTH_INVALID_CREDENTIALS", "Cần nhập đúng mật khẩu hiện tại để đổi email", 401)
            if await db.scalar(select(User.id).where(func.lower(User.email) == data.email,
                                                     User.deleted_at.is_(None), User.id != user.id)):
                raise AppError("EMAIL_ALREADY_USED", "Email đã được sử dụng", 409)
            user.email = data.email
        if "full_name" in fields and data.full_name is not None:
            user.full_name = data.full_name
        if "phone" in fields:
            user.phone = data.phone
        audit(db, store_id=user.store_id, user_id=user.id, module="AUTH", action="UPDATE",
              entity="User", entity_id=user.id, summary="Cập nhật hồ sơ cá nhân")
        await db.commit()
        await db.refresh(user)
        return user_out(user)

    @staticmethod
    async def set_avatar(db: AsyncSession, user: User, raw: bytes) -> UserOut:
        """Đổi ảnh đại diện của chính mình: nén WebP vuông, lưu tệp mới rồi xóa tệp cũ."""
        data = compress_avatar(raw)
        old = user.avatar
        user.avatar = save_avatar(user.store_id, user.id, data)
        audit(db, store_id=user.store_id, user_id=user.id, module="AUTH", action="UPDATE",
              entity="User", entity_id=user.id, summary="Đổi ảnh đại diện")
        await db.commit()
        await db.refresh(user)
        if old:
            delete_product_image_file(old)
        return user_out(user)
