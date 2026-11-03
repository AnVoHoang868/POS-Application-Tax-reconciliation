"""Cấu hình cửa hàng (`Store.settings`) cho module khác (ADR-M10-0001 3.2): `get` chỉ đọc; `set_nested` và `merge`
ghi MỘT câu UPDATE nguyên tử (không đọc-sửa-ghi cả đối tượng nên hai cập nhật đồng thời không làm mất nhau)."""
from __future__ import annotations

import json
import uuid
from typing import Any

from sqlalchemy import text
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.db.models.store import Store

DEFAULT_MANUAL_CONFIRM_REVIEW_HOURS = 48


async def get(db: AsyncSession, store_id: uuid.UUID) -> dict:
    """Toàn bộ `settings` của cửa hàng (rỗng khi chưa có). Không khóa."""
    return (await db.execute(select(Store.settings).where(Store.id == store_id))).scalar_one_or_none() or {}


async def set_nested(db: AsyncSession, store_id: uuid.UUID, key: str, subkey: str, value: Any) -> bool:
    """Đặt `settings[key][subkey] = value` bằng một câu UPDATE (khóa dòng cửa hàng trong lúc ghi, không khóa lâu).

    Các khóa khác và các khóa con khác của `key` giữ nguyên, kể cả khi người khác vừa ghi chúng (UPDATE đọc lại bản mới
    nhất sau khi chờ khóa dòng). Nếu `settings[key]` chưa có hoặc không phải đối tượng thì tạo mới đối tượng.
    Không commit (người gọi giữ giao dịch). Trả False khi cửa hàng không tồn tại. `key`, `subkey` là văn bản, `value`
    là JSON hợp lệ (dict, list, số, chuỗi...)."""
    result = await db.execute(
        text("""
            UPDATE stores SET settings = jsonb_set(
                COALESCE(settings, '{}'::jsonb), ARRAY[CAST(:key AS text)],
                (CASE WHEN jsonb_typeof(COALESCE(settings, '{}'::jsonb) -> CAST(:key AS text)) = 'object'
                      THEN settings -> CAST(:key AS text) ELSE '{}'::jsonb END)
                || jsonb_build_object(CAST(:subkey AS text), CAST(:value AS jsonb)), true)
            WHERE id = :store_id"""),
        {"key": key, "subkey": subkey, "value": json.dumps(value, ensure_ascii=False), "store_id": store_id})
    return result.rowcount == 1


async def merge(db: AsyncSession, store_id: uuid.UUID, values: dict[str, Any]) -> dict:
    """`settings = settings || values` (khóa cấp 1) bằng một câu UPDATE, trả `settings` mới. Không commit."""
    row = (await db.execute(
        text("UPDATE stores SET settings = COALESCE(settings, '{}'::jsonb) || CAST(:values AS jsonb) "
             "WHERE id = :store_id RETURNING settings"),
        {"values": json.dumps(values, ensure_ascii=False), "store_id": store_id})).first()
    return row[0] if row is not None else {}


def manual_confirm_review_hours(settings: dict) -> int:
    """Số giờ chờ trước khi khoản xác nhận tay vào danh sách rà soát (số nguyên >= 1, mặc định 48)."""
    value = settings.get("manual_confirm_review_hours", DEFAULT_MANUAL_CONFIRM_REVIEW_HOURS)
    if isinstance(value, bool) or not isinstance(value, int) or value < 1:
        return DEFAULT_MANUAL_CONFIRM_REVIEW_HOURS
    return value
