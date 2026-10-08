from typing import Annotated, Sequence
from fastapi import Depends, status
from fastapi.security import HTTPBearer, HTTPAuthorizationCredentials
import jwt
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.exceptions import AppException
from app.core.security import decode_access_token
from app.db.enum import UserRole, UserStatus
from app.db.models.user import User
from app.dependencies.db import get_db

security_scheme = HTTPBearer(auto_error=False)


async def get_current_user(
    credentials: Annotated[HTTPAuthorizationCredentials | None, Depends(security_scheme)],
    db: Annotated[AsyncSession, Depends(get_db)],
) -> User:
    """
    FastAPI Security Dependency:
    1. Extracts and decodes Bearer JWT token.
    2. Validates user existence in database.
    3. Checks soft-delete and account active status.
    """
    if credentials is None or not credentials.credentials:
        raise AppException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            code="AUTH_REQUIRED",
            message="Chưa cung cấp token xác thực (Missing Bearer Token)",
            headers={"WWW-Authenticate": "Bearer"},
        )

    token = credentials.credentials
    try:
        payload = decode_access_token(token)
        user_id_str: str = payload.get("sub")
        if not user_id_str:
            raise AppException(
                status_code=status.HTTP_401_UNAUTHORIZED,
                code="AUTH_TOKEN_INVALID",
                message="Token không chứa thông tin định danh hợp lệ",
                headers={"WWW-Authenticate": "Bearer"},
            )
        user_id = int(user_id_str)
    except jwt.ExpiredSignatureError:
        raise AppException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            code="AUTH_TOKEN_EXPIRED",
            message="Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.",
            headers={"WWW-Authenticate": "Bearer"},
        )
    except (jwt.PyJWTError, ValueError):
        raise AppException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            code="AUTH_TOKEN_INVALID",
            message="Token không hợp lệ hoặc đã hết hạn",
            headers={"WWW-Authenticate": "Bearer"},
        )

    stmt = select(User).where(User.id == user_id)
    result = await db.execute(stmt)
    user = result.scalar_one_or_none()

    if user is None:
        raise AppException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            code="AUTH_TOKEN_INVALID",
            message="Người dùng không tồn tại trong hệ thống",
            headers={"WWW-Authenticate": "Bearer"},
        )

    if user.deleted_at is not None:
        raise AppException(
            status_code=status.HTTP_403_FORBIDDEN,
            code="AUTH_ACCOUNT_LOCKED",
            message="Tài khoản này đã bị vô hiệu hóa / xóa",
        )

    if user.status != UserStatus.ACTIVE.value:
        raise AppException(
            status_code=status.HTTP_403_FORBIDDEN,
            code="AUTH_ACCOUNT_LOCKED",
            message=f"Tài khoản không ở trạng thái hoạt động (Trạng thái: {user.status})",
        )

    return user


def require_role(*allowed_roles: UserRole):
    """
    Role Guard Dependency factory:
    Enforces that current_user has one of the allowed roles (ADMIN or STAFF).
    """
    allowed_values = [r.value for r in allowed_roles]

    async def role_checker(
        current_user: Annotated[User, Depends(get_current_user)],
    ) -> User:
        if current_user.role not in allowed_values:
            raise AppException(
                status_code=status.HTTP_403_FORBIDDEN,
                code="PERMISSION_DENIED",
                message=f"Không đủ quyền thực hiện thao tác này. Yêu cầu vai trò: {allowed_values}",
            )
        return current_user

    return role_checker


# Type aliases for clean controller signatures
CurrentUser = Annotated[User, Depends(get_current_user)]
CurrentAdmin = Annotated[User, Depends(require_role(UserRole.ADMIN))]
CurrentManagerOrAdmin = Annotated[User, Depends(require_role(UserRole.ADMIN, UserRole.MANAGER))]
CurrentStaff = Annotated[User, Depends(require_role(UserRole.ADMIN, UserRole.MANAGER, UserRole.STAFF))]

