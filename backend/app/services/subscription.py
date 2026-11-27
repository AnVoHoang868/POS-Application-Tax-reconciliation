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
        # Reported to clients only while read-only is enforced; otherwise the app would show a banner and dim
        # buttons for a restriction the server never applies.
        "read_only": settings.ENFORCE_SUBSCRIPTION_READ_ONLY and status in ("EXPIRED", "CANCELLED"),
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
