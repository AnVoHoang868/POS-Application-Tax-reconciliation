"""Hàm dùng chung của M9: giờ Việt Nam, cursor thời gian. Phần dùng chung với module khác nằm ở `app/core`
(validation_error, begin_snapshot, cursor thời gian + id) và được re-export ở đây để mã M9 giữ nguyên tên."""
from __future__ import annotations

import uuid
from datetime import date, datetime, timezone
from typing import Optional

from app.core.db_snapshot import begin_snapshot  # noqa: F401  (re-exported)
from app.core.errors import validation_error  # noqa: F401  (re-exported)
from app.core.pagination import decode_time_id_cursor
from app.services.ledger import VN_TZ, vn_date, vn_day_start_utc, vn_next_day_start_utc  # noqa: F401  (re-exported)


def day_after_start_utc(day: date) -> datetime:
    return vn_next_day_start_utc(day)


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


def keyset_after(decoded: Optional[dict]) -> Optional[tuple[datetime, uuid.UUID]]:
    """Khóa (thời điểm, id) từ cursor đã giải (giữ cho mã M9 cũ); logic giải ở `core.pagination`."""
    if decoded is None:
        return None
    return parse_iso(decoded["t"]), parse_uuid(decoded["i"])


def iso_utc_z(moment: datetime) -> str:
    """ISO-8601 UTC kết thúc bằng Z, dùng trong details của lỗi."""
    return iso_utc(moment).replace("+00:00", "Z")
