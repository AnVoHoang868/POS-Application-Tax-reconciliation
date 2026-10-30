"""Hàm dùng chung của M9: giờ Việt Nam, snapshot đọc, cursor thời gian."""
from __future__ import annotations

import uuid
from datetime import date, datetime, timedelta, timezone
from typing import Optional

from sqlalchemy import text
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError
from app.services.ledger import VN_TZ, vn_day_start_utc, vn_next_day_start_utc  # noqa: F401  (re-exported)


def vn_date(moment: datetime) -> date:
    """Ngày lịch theo giờ Việt Nam (Asia/Ho_Chi_Minh, UTC+7 cố định)."""
    return moment.astimezone(VN_TZ).date()



def day_after_start_utc(day: date) -> datetime:    return vn_next_day_start_utc(day)


def validation_error(field: str, message: str) -> AppError:
    return AppError("VALIDATION_FAILED", "Dữ liệu gửi lên không hợp lệ", 400,
                    {"fields": [{"field": field, "message": message}]})


def iso_utc(moment: datetime) -> str:
    """ISO-8601 UTC có micro giây, dùng trong cursor và băm (ổn định, giữ nguyên độ chính xác)."""
    return moment.astimezone(timezone.utc).isoformat()


def parse_iso(value: str, field: str = "cursor") -> datetime:
    try:
        parsed = datetime.fromisoformat(value)
    except ValueError:
        raise validation_error(field, "invalid")
    if parsed.tzinfo is None:
        raise validation_error(field, "invalid")
    return parsed


def parse_uuid(value: str, field: str = "cursor") -> uuid.UUID:
    try:
        return uuid.UUID(value)
    except ValueError:
        raise validation_error(field, "invalid")


async def begin_snapshot(db: AsyncSession) -> None:
    """
    Một giao dịch REPEATABLE READ chỉ đọc cho các truy vấn cùng ảnh chụp (ADR 6.4, 8.2).
    Giao dịch đã mở bởi bước xác thực chỉ có SELECT: kiểm tra không có đối tượng mới/đã sửa/đã xóa rồi ROLLBACK
    (không phải commit, để một GET không bao giờ ghi gì). Rollback làm hết hiệu lực các đối tượng đã nạp, nên
    người gọi phải đọc store_id... từ `user` TRƯỚC khi gọi hàm này.
    """
    if db.new or db.dirty or db.deleted:
        raise RuntimeError("begin_snapshot: the session has pending writes; a read endpoint must not write")
    await db.rollback()
    await db.execute(text("SET TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY"))


def keyset_after(decoded: Optional[dict]) -> Optional[tuple[datetime, uuid.UUID]]:
    if decoded is None:
        return None
    return parse_iso(decoded["t"]), parse_uuid(decoded["i"])


def iso_utc_z(moment: datetime) -> str:
    """ISO-8601 UTC kết thúc bằng Z, dùng trong details của lỗi."""
    return iso_utc(moment).replace("+00:00", "Z")
