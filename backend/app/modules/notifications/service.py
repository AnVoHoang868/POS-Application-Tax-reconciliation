"""Tạo và đọc thông báo.

`notify` chạy TRONG giao dịch của nghiệp vụ gọi nó (không commit): thông báo được ghi hoặc hủy cùng với thay đổi
nghiệp vụ, nên không mất thông báo khi lỗi và không có thông báo cho việc chưa xảy ra. Nội dung không chứa dữ liệu cá
nhân; chi tiết lấy khi mở (ứng dụng mở màn tương ứng theo `entity_type` và `entity_id`).
"""
from __future__ import annotations

import uuid
from datetime import datetime, timezone
from typing import Any, Iterable, Optional

from sqlalchemy import delete, func, select, update
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.pagination import build_page, clamp_limit, decode_cursor
from app.db.models.notification import DeviceToken, Notification
from app.db.models.user import User
from app.dependencies.auth import permissions_of
from app.modules.notifications.fcm import get_fcm_client

MAX_TOKENS_PER_USER = 10

# event_type -> (tiêu đề, nội dung). Chỉ chữ cố định, không chèn tên khách, số điện thoại hay số tiền.
EVENTS: dict[str, tuple[str, str]] = {
    "RETURN_PENDING": ("Phiếu trả chờ duyệt", "Có phiếu trả hàng đang chờ bạn duyệt."),
    "RETURN_APPROVED": ("Phiếu trả đã được duyệt", "Phiếu trả hàng của bạn đã được duyệt."),
    "RETURN_REJECTED": ("Phiếu trả bị từ chối", "Phiếu trả hàng của bạn đã bị từ chối."),
    "STOCK_COUNT_PENDING": ("Phiếu kiểm kê chờ duyệt", "Có phiếu kiểm kê đang chờ bạn duyệt."),
    "STOCK_COUNT_APPROVED": ("Phiếu kiểm kê đã được duyệt", "Phiếu kiểm kê của bạn đã được duyệt."),
    "STOCK_COUNT_CANCELLED": ("Phiếu kiểm kê đã bị hủy", "Phiếu kiểm kê của bạn đã bị hủy."),
    "TAX_NEAR_EXEMPT": ("Doanh thu gần chạm 1 tỷ đồng",
                        "Doanh thu lũy kế năm đã đạt khoảng 80% mức 1 tỷ đồng. Vượt mức này sẽ phát sinh thuế GTGT và TNCN."),
    "TAX_EXEMPT_EXCEEDED": ("Doanh thu đã vượt 1 tỷ đồng",
                            "Doanh thu lũy kế năm đã vượt 1 tỷ đồng, bạn cần kê khai thuế theo quý và đăng ký hóa đơn điện tử."),
    "TAX_EINVOICE_DUE_SOON": ("Sắp đến hạn đăng ký hóa đơn điện tử",
                              "Cửa hàng cần đăng ký hóa đơn điện tử và hạn đăng ký sắp đến."),
    "TAX_EINVOICE_OVERDUE": ("Đã quá hạn đăng ký hóa đơn điện tử",
                             "Cửa hàng đã quá hạn đăng ký hóa đơn điện tử, hãy đăng ký sớm."),
    "TAX_REVENUE_BACK_UNDER": ("Doanh thu năm giảm xuống dưới 1 tỷ đồng",
                               "Do trả hàng, doanh thu lũy kế năm đã không còn vượt 1 tỷ đồng. Hãy mở tờ khai để xem "
                               "cách xử lý thuế đã nộp."),
    "BANK_TRANSFER_REVIEW": ("Giao dịch cần xem lại",
                             "Có giao dịch chuyển khoản chưa khớp hoặc lệch số tiền so với hóa đơn, cần bạn xử lý."),
}


async def _recipients(db: AsyncSession, store_id: uuid.UUID, permission: Optional[str],
                      user_ids: Optional[Iterable[uuid.UUID]]) -> list[uuid.UUID]:
    q = select(User).where(User.store_id == store_id, User.status == "ACTIVE", User.deleted_at.is_(None))
    if user_ids is not None:
        q = q.where(User.id.in_(list(user_ids)))
    users = (await db.execute(q)).scalars().all()
    if permission is None:
        return [u.id for u in users]
    # Effective permissions mix role defaults with per-user grants, so they are resolved in code, not in SQL.
    return [u.id for u in users if permission in permissions_of(u)]


async def notify(
    db: AsyncSession, *, store_id: uuid.UUID, event_type: str, entity_type: Optional[str] = None,
    entity_id: Optional[uuid.UUID] = None, permission: Optional[str] = None,
    user_ids: Optional[Iterable[uuid.UUID]] = None, exclude_user_id: Optional[uuid.UUID] = None,
    data: Optional[dict[str, Any]] = None, dedupe_key: Optional[str] = None,
) -> int:
    """Ghi một thông báo cho mỗi người nhận (người có cờ `permission`, hoặc đúng `user_ids`). Không commit.
    Trả số thông báo mới. Cùng `dedupe_key` (mặc định `event_type:entity_id`) chỉ thông báo một lần cho mỗi người."""
    title, body = EVENTS[event_type]
    ids = await _recipients(db, store_id, permission, user_ids)
    ids = [i for i in ids if i != exclude_user_id]
    if not ids:
        return 0
    key = dedupe_key or (f"{event_type}:{entity_id}" if entity_id is not None else None)
    if key is not None:
        seen = set((await db.execute(select(Notification.user_id).where(
            Notification.user_id.in_(ids), Notification.dedupe_key == key))).scalars())
        ids = [i for i in ids if i not in seen]
    state = "PENDING" if get_fcm_client() is not None else "SKIPPED"
    payload = {"event": event_type, "entity_type": entity_type,
               "entity_id": str(entity_id) if entity_id is not None else None, **(data or {})}
    for user_id in ids:
        db.add(Notification(
            store_id=store_id, user_id=user_id, event_type=event_type, entity_type=entity_type, entity_id=entity_id,
            title=title, body=body, data=payload, dedupe_key=key, push_state=state))
    return len(ids)


async def list_for_user(db: AsyncSession, user: User, *, limit: int, cursor: Optional[str],
                        unread_only: bool) -> dict:
    limit, offset = clamp_limit(limit), decode_cursor(cursor)
    q = select(Notification).where(Notification.user_id == user.id)
    if unread_only:
        q = q.where(Notification.read_at.is_(None))
    rows = (await db.execute(q.order_by(Notification.created_at.desc(), Notification.id.desc())
                             .offset(offset).limit(limit + 1))).scalars().all()
    return build_page(list(rows), limit, offset)


async def unread_count(db: AsyncSession, user: User) -> int:
    return int(await db.scalar(select(func.count(Notification.id)).where(
        Notification.user_id == user.id, Notification.read_at.is_(None))) or 0)


async def mark_read(db: AsyncSession, user: User, *, ids: Optional[list[uuid.UUID]], all_: bool) -> int:
    q = update(Notification).where(Notification.user_id == user.id, Notification.read_at.is_(None))
    if not all_:
        q = q.where(Notification.id.in_(ids or []))
    result = await db.execute(q.values(read_at=datetime.now(timezone.utc)))
    await db.commit()
    return result.rowcount or 0


async def register_token(db: AsyncSession, user: User, *, token: str, device_id: Optional[str],
                         app_version: Optional[str]) -> None:
    """Gắn token FCM với người dùng hiện tại (đổi chủ khi người khác đăng nhập trên cùng máy); giữ tối đa
    MAX_TOKENS_PER_USER token mới nhất cho mỗi người."""
    store_id, user_id = user.store_id, user.id
    for _ in range(2):  # the second pass handles a concurrent insert of the same token
        row = (await db.execute(select(DeviceToken).where(DeviceToken.token == token))).scalar_one_or_none()
        if row is not None:
            row.user_id, row.store_id = user_id, store_id
            row.device_id, row.app_version = device_id, app_version
            row.last_seen_at = datetime.now(timezone.utc)
        else:
            db.add(DeviceToken(store_id=store_id, user_id=user_id, token=token, device_id=device_id,
                               app_version=app_version))
        try:
            await db.flush()
            break
        except IntegrityError:
            await db.rollback()
    stale = (await db.execute(select(DeviceToken.id).where(DeviceToken.user_id == user_id)
                              .order_by(DeviceToken.last_seen_at.desc()).offset(MAX_TOKENS_PER_USER))).scalars().all()
    if stale:
        await db.execute(delete(DeviceToken).where(DeviceToken.id.in_(stale)))
    await db.commit()


async def remove_token(db: AsyncSession, user: User, token: str) -> None:
    await db.execute(delete(DeviceToken).where(DeviceToken.token == token, DeviceToken.user_id == user.id))
    await db.commit()
