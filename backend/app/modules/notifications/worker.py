"""Vòng gửi thông báo đẩy (FCM) cho các thông báo đang chờ (`push_state = PENDING`).

`send_due_once` nhận `now` và `client` để test gọi trực tiếp, không cần vòng lặp. Mỗi lượt khóa tối đa `limit` dòng
bằng `FOR UPDATE SKIP LOCKED` nên chạy nhiều tiến trình không gửi trùng. Token bị FCM báo hết hạn sẽ bị xóa.
Lỗi tạm thời được thử lại với khoảng cách tăng dần, tối đa `FCM_MAX_ATTEMPTS` lần rồi chuyển FAILED (thông báo vẫn xem
được trong ứng dụng).
"""
from __future__ import annotations

import asyncio
import logging
from datetime import datetime, timedelta, timezone
from typing import Optional

from sqlalchemy import delete, or_, select
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.core.config import settings
from app.db.models.notification import DeviceToken, Notification
from app.modules.notifications.fcm import FcmClient, FcmResult, get_fcm_client

logger = logging.getLogger("postax.notifications")

BATCH_LIMIT = 50
BACKOFF_SECONDS = (30, 120, 600, 1800, 3600)


def _retry_delay(attempts: int) -> timedelta:
    return timedelta(seconds=BACKOFF_SECONDS[min(attempts, len(BACKOFF_SECONDS)) - 1])


async def _deliver(db: AsyncSession, client: FcmClient, n: Notification, now: datetime) -> None:
    tokens = (await db.execute(select(DeviceToken).where(DeviceToken.user_id == n.user_id))).scalars().all()
    if not tokens:
        n.push_state = "SKIPPED"  # the recipient has no device: the notification is still in the app
        return
    data = {k: v for k, v in (n.data or {}).items() if v is not None}
    data["notification_id"] = str(n.id)
    results = [(t, await client.send(t.token, n.title, n.body, data)) for t in tokens]
    dead = [t.id for t, r in results if r == FcmResult.UNREGISTERED]
    if dead:
        await db.execute(delete(DeviceToken).where(DeviceToken.id.in_(dead)))
    outcomes = {r for _, r in results}
    if FcmResult.OK in outcomes:
        n.push_state, n.pushed_at = "SENT", now
    elif FcmResult.TRANSIENT in outcomes:
        n.push_attempts += 1
        if n.push_attempts >= settings.FCM_MAX_ATTEMPTS:
            n.push_state = "FAILED"
        else:
            n.next_attempt_at = now + _retry_delay(n.push_attempts)
    elif outcomes == {FcmResult.UNREGISTERED}:
        n.push_state = "SKIPPED"  # every token was dead and has been removed
    else:
        n.push_state = "FAILED"


async def send_due_once(session_factory: async_sessionmaker[AsyncSession], client: FcmClient,
                        now: Optional[datetime] = None, limit: int = BATCH_LIMIT) -> int:
    """Gửi một lượt; trả số thông báo đã xử lý."""
    now = now or datetime.now(timezone.utc)
    async with session_factory() as db:
        rows = (await db.execute(
            select(Notification)
            .where(Notification.push_state == "PENDING",
                   or_(Notification.next_attempt_at.is_(None), Notification.next_attempt_at <= now))
            .order_by(Notification.created_at).limit(limit).with_for_update(skip_locked=True))).scalars().all()
        for n in rows:
            await _deliver(db, client, n, now)
        await db.commit()
        return len(rows)


async def run_push_loop(session_factory: async_sessionmaker[AsyncSession], interval_seconds: float) -> None:
    """Vòng nền: lỗi một lượt không dừng vòng. Không có cấu hình FCM thì không làm gì."""
    while True:
        try:
            client = get_fcm_client()
            if client is not None:
                await send_due_once(session_factory, client)
        except asyncio.CancelledError:
            raise
        except Exception:  # keep the loop alive: the next pass retries the pending rows
            logger.exception("push pass failed")
        await asyncio.sleep(interval_seconds)
