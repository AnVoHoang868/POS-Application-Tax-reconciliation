"""Dependency của router M11. Thứ tự (RM 4.2): token, cờ quyền, gói, rồi cửa hàng ghi được, rồi validate."""
from typing import Annotated, Callable

from fastapi import Depends
from sqlalchemy.ext.asyncio import AsyncSession

from app.db.models.user import User
from app.core.errors import AppError
from app.dependencies.auth import (
    permissions_of, require_any_permission, require_permission, require_writable_store,
)
from app.dependencies.db import get_db
from app.services.entitlements import ensure_feature

TAX_FEATURE = "TAX_EXPORT"
DbSession = Annotated[AsyncSession, Depends(get_db)]


def _permission_then_feature(permission_check: Callable) -> Callable:
    """Kiểm cờ quyền trước, rồi mới kiểm gói (403 PERMISSION_DENIED thắng 403 ENTITLEMENT_REQUIRED)."""

    async def checker(user: Annotated[User, Depends(permission_check)], db: DbSession) -> User:
        await ensure_feature(db, user.store_id, TAX_FEATURE)
        return user

    return checker


TaxViewer = Annotated[User, Depends(_permission_then_feature(require_any_permission("tax.view", "tax.manage")))]
TaxManager = Annotated[User, Depends(_permission_then_feature(require_permission("tax.manage")))]
# Khai báo SAU TaxManager: dependency quyền và gói chạy trước, gói chỉ đọc sau
WritableStore = Annotated[User, Depends(require_writable_store)]


def ensure_product_write(user: User, details: dict) -> None:
    """403 PERMISSION_DENIED without `product.write`: books and lists that show stock cost need it on top of `tax.view`."""
    if "product.write" not in permissions_of(user):
        raise AppError("PERMISSION_DENIED", "Bạn không có quyền xem giá vốn hàng tồn kho", 403,
                       {**details, "required": ["product.write"]})


async def _tax_viewer_with_product_write(user: TaxViewer) -> User:
    ensure_product_write(user, {})
    return user


# `tax.view` or `tax.manage` (and the plan) first, then `product.write`
CostViewer = Annotated[User, Depends(_tax_viewer_with_product_write)]
