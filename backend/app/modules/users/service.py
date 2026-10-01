from __future__ import annotations

from datetime import datetime, timezone
from typing import Optional
from fastapi import HTTPException, status
from sqlalchemy import select, func, or_
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.security import (
    hash_password,
    generate_temporary_password,
    validate_password_strength,
)
from app.db.enum import UserRole, UserStatus
from app.db.models.user import User
from app.db.models.audit import AuditLog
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


class UserService:
    @staticmethod
    async def list_users(
        db: AsyncSession,
        current_user: User,
        role: Optional[UserRole] = None,
        status_filter: Optional[UserStatus] = None,
        search: Optional[str] = None,
        limit: int = 20,
        offset: int = 0,
    ) -> UserListResponse:
        """
        Lấy danh sách nhân sự thuộc cửa hàng của người dùng hiện tại.
        Hỗ trợ lọc theo vai trò (ADMIN, MANAGER, STAFF), trạng thái (ACTIVE, INACTIVE, SUSPENDED),
        tìm kiếm theo từ khóa và phân trang.
        """
        base_filters = [
            User.store_id == current_user.store_id,
            User.deleted_at.is_(None),
        ]

        if role is not None:
            base_filters.append(User.role == role.value)

        if status_filter is not None:
            base_filters.append(User.status == status_filter.value)

        if search:
            kw = f"%{search.strip()}%"
            base_filters.append(
                or_(
                    User.full_name.ilike(kw),
                    User.username.ilike(kw),
                    User.phone_number.ilike(kw),
                    User.email.ilike(kw),
                )
            )

        # 1. Tính tổng số lượng bản ghi thỏa mãn điều kiện lọc
        count_stmt = select(func.count(User.id)).where(*base_filters)
        total_count = await db.scalar(count_stmt) or 0

        # 2. Truy vấn dữ liệu có phân trang
        data_stmt = (
            select(User)
            .where(*base_filters)
            .order_by(User.id.desc())
            .limit(limit)
            .offset(offset)
        )
        result = await db.execute(data_stmt)
        users = result.scalars().all()

        return UserListResponse(
            items=[UserResponse.model_validate(u) for u in users],
            total=total_count,
            limit=limit,
            offset=offset,
        )

    @staticmethod
    async def get_user_by_id(
        db: AsyncSession,
        current_user: User,
        user_id: int,
    ) -> User:
        """
        Xem chi tiết hồ sơ một nhân sự theo ID, đảm bảo cô lập theo store_id.
        """
        stmt = select(User).where(
            User.id == user_id,
            User.store_id == current_user.store_id,
            User.deleted_at.is_(None),
        )
        result = await db.execute(stmt)
        target_user = result.scalar_one_or_none()

        if target_user is None:
            raise HTTPException(
                status_code=status.HTTP_404_NOT_FOUND,
                detail=f"Không tìm thấy nhân sự có ID {user_id}",
            )
        return target_user

    @staticmethod
    async def create_user(
        db: AsyncSession,
        current_user: User,
        payload: UserCreateRequest,
    ) -> UserCreateResponse:
        """
        [Admin Only] Khởi tạo nhân sự mới (STAFF hoặc MANAGER).
        """
        # 1. Kiểm tra vai trò hợp lệ
        if payload.role == UserRole.ADMIN:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="Không thể tạo thêm tài khoản vai trò ADMIN qua API này",
            )

        # 2. Kiểm tra trùng lặp tên đăng nhập
        check_user = await db.scalar(
            select(User).where(User.username == payload.username.strip())
        )
        if check_user is not None:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail=f"Tên đăng nhập '{payload.username}' đã tồn tại trên hệ thống",
            )

        # 3. Kiểm tra trùng lặp số điện thoại nếu có
        if payload.phone_number:
            check_phone = await db.scalar(
                select(User).where(User.phone_number == payload.phone_number.strip())
            )
            if check_phone is not None:
                raise HTTPException(
                    status_code=status.HTTP_400_BAD_REQUEST,
                    detail=f"Số điện thoại '{payload.phone_number}' đã được sử dụng",
                )

        # 4. Xử lý mật khẩu
        temporary_password: Optional[str] = None
        if payload.password:
            raw_password = payload.password
        else:
            temporary_password = generate_temporary_password(12)
            raw_password = temporary_password

        # 5. Khởi tạo đối tượng User
        new_user = User(
            store_id=current_user.store_id,
            full_name=payload.full_name.strip(),
            username=payload.username.strip(),
            phone_number=payload.phone_number.strip() if payload.phone_number else None,
            email=payload.email.strip() if payload.email else None,
            hashed_password=hash_password(raw_password),
            role=payload.role.value,
            status=UserStatus.ACTIVE.value,
            avatar=payload.avatar,
        )
        db.add(new_user)
        await db.flush()

        # 6. Ghi vết AuditLog
        audit = AuditLog(
            store_id=current_user.store_id,
            user_id=current_user.id,
            function_module="USERS",
            action_type="CREATE",
            target_entity="User",
            target_id=str(new_user.id),
            changes_summary=f"Tạo mới tài khoản {new_user.username} vai trò {new_user.role}",
        )
        db.add(audit)
        await db.commit()
        await db.refresh(new_user)

        return UserCreateResponse(
            user=UserResponse.model_validate(new_user),
            temporary_password=temporary_password,
        )

    @staticmethod
    async def update_user(
        db: AsyncSession,
        current_user: User,
        user_id: int,
        payload: UserUpdateRequest,
    ) -> User:
        """
        Cập nhật thông tin hồ sơ nhân sự (Họ tên, SĐT, Email, Avatar).
        - ADMIN: có quyền cập nhật mọi nhân viên.
        - MANAGER: chỉ có quyền cập nhật STAFF.
        """
        target_user = await UserService.get_user_by_id(db, current_user, user_id)

        # Phân cấp quyền: Manager không được sửa Admin hoặc Manager khác
        if current_user.role == UserRole.MANAGER.value:
            if target_user.role in [UserRole.ADMIN.value, UserRole.MANAGER.value] and target_user.id != current_user.id:
                raise HTTPException(
                    status_code=status.HTTP_403_FORBIDDEN,
                    detail="Quản lý (MANAGER) chỉ có quyền cập nhật thông tin nhân viên (STAFF)",
                )

        # Kiểm tra trùng lặp SĐT nếu cập nhật
        if payload.phone_number and payload.phone_number.strip() != target_user.phone_number:
            check_phone = await db.scalar(
                select(User).where(
                    User.phone_number == payload.phone_number.strip(),
                    User.id != target_user.id,
                )
            )
            if check_phone is not None:
                raise HTTPException(
                    status_code=status.HTTP_400_BAD_REQUEST,
                    detail=f"Số điện thoại '{payload.phone_number}' đã được sử dụng bởi người dùng khác",
                )

        if payload.full_name is not None:
            target_user.full_name = payload.full_name.strip()
        if payload.phone_number is not None:
            target_user.phone_number = payload.phone_number.strip() if payload.phone_number else None
        if payload.email is not None:
            target_user.email = payload.email.strip() if payload.email else None
        if payload.avatar is not None:
            target_user.avatar = payload.avatar

        target_user.updated_at = datetime.now(timezone.utc)

        # Ghi log AuditLog
        audit = AuditLog(
            store_id=current_user.store_id,
            user_id=current_user.id,
            function_module="USERS",
            action_type="UPDATE",
            target_entity="User",
            target_id=str(target_user.id),
            changes_summary=f"Cập nhật thông tin hồ sơ nhân sự {target_user.username}",
        )
        db.add(audit)
        await db.commit()
        await db.refresh(target_user)
        return target_user

    @staticmethod
    async def update_status(
        db: AsyncSession,
        current_user: User,
        user_id: int,
        payload: UserStatusUpdateRequest,
    ) -> User:
        """
        Cập nhật trạng thái tài khoản (ACTIVE, INACTIVE, SUSPENDED).
        Bảo vệ an toàn:
        - Không thể tự đổi trạng thái của chính mình (chống self-lockout).
        - Không được phép thay đổi trạng thái của ADMIN.
        - MANAGER chỉ có quyền đổi trạng thái của STAFF.
        """
        target_user = await UserService.get_user_by_id(db, current_user, user_id)

        # 1. Chống tự khóa chính mình
        if target_user.id == current_user.id:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="Không thể tự thay đổi trạng thái hoạt động của chính tài khoản mình đang sử dụng",
            )

        # 2. Bảo vệ ADMIN
        if target_user.role == UserRole.ADMIN.value:
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail="Không được phép thay đổi trạng thái tài khoản Chủ cửa hàng (ADMIN)",
            )

        # 3. Phân cấp quyền: Manager chỉ đổi trạng thái STAFF
        if current_user.role == UserRole.MANAGER.value:
            if target_user.role != UserRole.STAFF.value:
                raise HTTPException(
                    status_code=status.HTTP_403_FORBIDDEN,
                    detail="Quản lý (MANAGER) chỉ có quyền thay đổi trạng thái của nhân viên (STAFF)",
                )

        old_status = target_user.status
        new_status = payload.status.value
        target_user.status = new_status
        target_user.updated_at = datetime.now(timezone.utc)

        # Ghi log AuditLog
        audit = AuditLog(
            store_id=current_user.store_id,
            user_id=current_user.id,
            function_module="USERS",
            action_type="UPDATE",
            target_entity="User",
            target_id=str(target_user.id),
            changes_summary=(
                f"Thay đổi trạng thái của {target_user.username} từ {old_status} sang {new_status}. "
                f"Lý do: {payload.reason or 'Không có lý do nêu cụ thể'}"
            ),
        )
        db.add(audit)
        await db.commit()
        await db.refresh(target_user)
        return target_user

    @staticmethod
    async def update_role(
        db: AsyncSession,
        current_user: User,
        user_id: int,
        payload: UserRoleUpdateRequest,
    ) -> User:
        """
        [Admin Only] Phân quyền vai trò giữa STAFF và MANAGER.
        """
        target_user = await UserService.get_user_by_id(db, current_user, user_id)

        # 1. Chống tự thay đổi vai trò của chính mình
        if target_user.id == current_user.id:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="Quản trị viên không thể tự thay đổi vai trò của chính mình",
            )

        # 2. Không được thay đổi vai trò của ADMIN
        if target_user.role == UserRole.ADMIN.value:
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail="Không thể thay đổi vai trò của tài khoản Chủ cửa hàng (ADMIN)",
            )

        # 3. Không cho phép gán vai trò ADMIN
        if payload.role == UserRole.ADMIN:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="Không thể nâng cấp tài khoản lên ADMIN qua API này",
            )

        old_role = target_user.role
        new_role = payload.role.value
        target_user.role = new_role
        target_user.updated_at = datetime.now(timezone.utc)

        # Ghi log AuditLog
        audit = AuditLog(
            store_id=current_user.store_id,
            user_id=current_user.id,
            function_module="USERS",
            action_type="UPDATE",
            target_entity="User",
            target_id=str(target_user.id),
            changes_summary=f"Thay đổi vai trò của {target_user.username} từ {old_role} sang {new_role}",
        )
        db.add(audit)
        await db.commit()
        await db.refresh(target_user)
        return target_user

    @staticmethod
    async def reset_password(
        db: AsyncSession,
        current_user: User,
        user_id: int,
        payload: UserResetPasswordRequest,
    ) -> UserResetPasswordResponse:
        """
        [Admin Only] Đặt lại mật khẩu cho nhân sự.
        """
        target_user = await UserService.get_user_by_id(db, current_user, user_id)

        # Không được reset mật khẩu của ADMIN khác
        if target_user.role == UserRole.ADMIN.value and target_user.id != current_user.id:
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail="Không được phép đặt lại mật khẩu của Quản trị viên khác",
            )

        temporary_password: Optional[str] = None
        if payload.new_password:
            is_strong, err_msg = validate_password_strength(payload.new_password)
            if not is_strong:
                raise HTTPException(
                    status_code=status.HTTP_400_BAD_REQUEST,
                    detail=err_msg,
                )
            raw_password = payload.new_password
        else:
            temporary_password = generate_temporary_password(12)
            raw_password = temporary_password

        target_user.hashed_password = hash_password(raw_password)
        target_user.updated_at = datetime.now(timezone.utc)

        # Ghi log AuditLog
        audit = AuditLog(
            store_id=current_user.store_id,
            user_id=current_user.id,
            function_module="USERS",
            action_type="UPDATE",
            target_entity="User",
            target_id=str(target_user.id),
            changes_summary=f"Đặt lại mật khẩu cho nhân sự {target_user.username}",
        )
        db.add(audit)
        await db.commit()

        return UserResetPasswordResponse(
            message=f"Đã đặt lại mật khẩu cho nhân sự '{target_user.username}' thành công.",
            temporary_password=temporary_password,
        )

    @staticmethod
    async def delete_user(
        db: AsyncSession,
        current_user: User,
        user_id: int,
    ) -> MessageResponse:
        """
        [Admin Only] Xóa mềm (Soft Delete) tài khoản nhân sự.
        """
        target_user = await UserService.get_user_by_id(db, current_user, user_id)

        # 1. Chống tự xóa chính mình
        if target_user.id == current_user.id:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="Không thể tự xóa tài khoản của chính mình",
            )

        # 2. Không được xóa ADMIN
        if target_user.role == UserRole.ADMIN.value:
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail="Không thể xóa tài khoản Quản trị viên tối cao (ADMIN)",
            )

        target_user.deleted_at = datetime.now(timezone.utc)
        target_user.status = UserStatus.INACTIVE.value

        # Ghi log AuditLog
        audit = AuditLog(
            store_id=current_user.store_id,
            user_id=current_user.id,
            function_module="USERS",
            action_type="DELETE",
            target_entity="User",
            target_id=str(target_user.id),
            changes_summary=f"Xóa mềm tài khoản nhân sự {target_user.username}",
        )
        db.add(audit)
        await db.commit()

        return MessageResponse(
            message=f"Đã xóa tài khoản nhân sự '{target_user.username}' thành công."
        )
