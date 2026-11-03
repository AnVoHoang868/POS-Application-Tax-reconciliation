"""Minimal subscription core (M12 slice needed by M1): trial start and the status payload.

Plans, entitlements and payments are added with M12; until then every store is on a trial and
`read_only` is derived from the status/dates (BR-SUB-01).
"""
from __future__ import annotations

import uuid
from datetime import datetime, timedelta, timezone
from typing import Any, Optional

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.config import settings
from app.core.errors import AppError
from app.db.models.subscription import StoreSubscription

TRIAL_DAYS = 14  # [NHÁP]

BANK_RECONCILIATION = "BANK_RECONCILIATION"   # đối soát ngân hàng bằng nhập sao kê (M10)

# Tính năng theo gói, ĐÚNG ma trận SYSTEM_SPECIFICATION 3.4 (`[NHÁP]`): TRIAL, STANDARD, PRO có; BASIC không có.
# SS dặn "gói và giá do bảng cấu hình quyết định, không viết cứng": bảng gói chưa tồn tại (M12), nên đây là dữ liệu
# thay thế tạm; M12 thay thân `plan_features` bằng bảng, nơi gọi (`ensure_feature`) giữ nguyên.
_PLAN_FEATURES: dict[str, frozenset[str]] = {
    "TRIAL": frozenset({BANK_RECONCILIATION}),
    "BASIC": frozenset(),
    "STANDARD": frozenset({BANK_RECONCILIATION}),
    "PRO": frozenset({BANK_RECONCILIATION}),
}


def plan_features(plan_code: str) -> frozenset[str]:
    """Tính năng của một gói. Gói lạ (không có trong bảng) = không có tính năng nào (từ chối khi không rõ)."""
    return _PLAN_FEATURES.get(plan_code, frozenset())


def start_trial(db: AsyncSession, store_id: uuid.UUID) -> StoreSubscription:
    now = datetime.now(timezone.utc)
    sub = StoreSubscription(
        store_id=store_id, plan_code="TRIAL", status="TRIAL", source="MANUAL",
        trial_ends_at=now + timedelta(days=TRIAL_DAYS),
        current_period_start=now, current_period_end=now + timedelta(days=TRIAL_DAYS),
    )
    db.add(sub)
    return sub


def effective_status(sub: StoreSubscription, now: Optional[datetime] = None) -> str:
    now = now or datetime.now(timezone.utc)
    if sub.status == "TRIAL" and sub.trial_ends_at is not None and sub.trial_ends_at <= now:
        return "EXPIRED"
    if sub.status == "ACTIVE" and sub.current_period_end is not None and sub.current_period_end <= now:
        if sub.grace_ends_at is not None and sub.grace_ends_at > now:
            return "GRACE"
        return "EXPIRED"
    return sub.status


def to_payload(sub: Optional[StoreSubscription]) -> Optional[dict[str, Any]]:
    if sub is None:
        return None
    status = effective_status(sub)
    return {
        "status": status,
        "plan_code": sub.plan_code,
        "trial_ends_at": sub.trial_ends_at.isoformat() if sub.trial_ends_at else None,
        "current_period_end": sub.current_period_end.isoformat() if sub.current_period_end else None,
        "read_only": status in ("EXPIRED", "CANCELLED"),
    }


async def get_payload(db: AsyncSession, store_id: uuid.UUID) -> Optional[dict[str, Any]]:
    sub = (await db.execute(
        select(StoreSubscription).where(StoreSubscription.store_id == store_id)
    )).scalar_one_or_none()
    return to_payload(sub)


async def ensure_writable(db: AsyncSession, store_id: uuid.UUID) -> None:
    """Chặn thao tác ghi khi gói hết hạn (BR-SUB-01). Chỉ có hiệu lực khi bật `ENFORCE_SUBSCRIPTION_READ_ONLY`
    (bật sau khi M12 hoàn thiện gói dịch vụ); mặc định không chặn."""
    if not settings.ENFORCE_SUBSCRIPTION_READ_ONLY:
        return
    payload = await get_payload(db, store_id)
    if payload is not None and payload["read_only"]:
        raise AppError("SUBSCRIPTION_READ_ONLY", "Gói dịch vụ đã hết hạn, cửa hàng chỉ được xem dữ liệu.", 403)


async def ensure_feature(db: AsyncSession, store_id: uuid.UUID, feature: str) -> None:
    """403 ENTITLEMENT_REQUIRED khi gói của cửa hàng không có tính năng (SS 3.4, BR-SUB-04, M10 mục 11).

    Quyết định theo `plan_code`, KHÔNG theo trạng thái: thuê bao hết hạn vẫn giữ tính năng của gói (các API đọc vẫn
    xem được; chặn ghi là việc của `ensure_writable`). Cửa hàng không có dòng thuê bao (không xảy ra: BR-SUB-01) bị
    từ chối. Chỉ đọc, không khóa."""
    plan_code = (await db.execute(
        select(StoreSubscription.plan_code).where(StoreSubscription.store_id == store_id)
    )).scalar_one_or_none()
    if plan_code is None or feature not in plan_features(plan_code):
        raise AppError("ENTITLEMENT_REQUIRED", "Gói dịch vụ hiện tại không có tính năng này.", 403,
                       {"feature": feature})
