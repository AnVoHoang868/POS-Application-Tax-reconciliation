"""Plan feature checks (ADR-M11-0001 7.2, ROADMAP 4.3).

TODO(M12): the subscription core is not built, so `plan_features` grants every known feature. M12 must replace the
body of `plan_features` here AND `get_entitlements` in `app/services/quota.py` (same plan lookup, two views).

Design is fail-closed: when M12 cannot find the store's plan it must return `frozenset()` (no features), never a
"no restriction" marker, so a missing plan yields 403 ENTITLEMENT_REQUIRED instead of free access.
"""
from __future__ import annotations

import uuid

from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError

KNOWN_FEATURES = frozenset({"TAX_EXPORT", "REPORTS", "BANK_RECONCILIATION"})


async def plan_features(db: AsyncSession, store_id: uuid.UUID) -> frozenset[str]:
    """Features of the store's plan. Until M12 every store has every known feature."""
    return KNOWN_FEATURES


async def ensure_feature(db: AsyncSession, store_id: uuid.UUID, feature: str) -> None:
    """Raise 403 ENTITLEMENT_REQUIRED when the store's plan does not include the feature."""
    if feature not in await plan_features(db, store_id):
        raise AppError("ENTITLEMENT_REQUIRED", "Gói dịch vụ hiện tại không có tính năng này", 403,
                       {"feature": feature})
