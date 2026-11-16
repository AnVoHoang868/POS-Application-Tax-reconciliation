"""Plan quota checks (ROADMAP 4.3, M2 section 9).

The subscription core (M12) is not built yet, so `get_entitlements` returns no limits and every
check passes. M12 replaces the body of `get_entitlements` with the store's active plan; callers
(`enforce_limit`) stay as they are.

TODO(M12): replace `plan_features` in `app/services/entitlements.py` in the same change (same plan lookup, fail-closed:
no plan found means no features there).
"""
from __future__ import annotations

import uuid
from typing import Any

from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError


async def get_entitlements(db: AsyncSession, store_id: uuid.UUID) -> dict[str, Any]:
    """Limits of the store's plan, e.g. {"max_products": 500}. Empty dict = unlimited."""
    return {}


async def enforce_limit(db: AsyncSession, store_id: uuid.UUID, key: str, current_usage: int) -> None:
    """Raise 403 QUOTA_EXCEEDED when creating one more item would pass the plan limit."""
    limit = (await get_entitlements(db, store_id)).get(key)
    if limit is None:
        return
    if current_usage + 1 > int(limit):
        raise AppError("QUOTA_EXCEEDED", "Đã vượt hạn mức của gói dịch vụ", 403,
                       {"quota": key, "limit": int(limit), "usage": current_usage})
