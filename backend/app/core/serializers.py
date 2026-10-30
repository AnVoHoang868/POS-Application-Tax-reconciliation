"""Kiểu dữ liệu tuần tự hóa dùng chung: thời điểm trả về luôn là UTC kết thúc bằng Z."""
from __future__ import annotations

from datetime import datetime, timezone
from typing import Annotated

from pydantic import PlainSerializer


def utc_z(value: datetime) -> str:
    if value.tzinfo is None:
        # asyncpg trả datetime NAIVE (đã là UTC) cho timestamptz sát cận miền (0001-01-01, 9999-12-31); astimezone
        # trên giá trị naive coi là giờ máy và ném ValueError ở hai cận này.
        value = value.replace(tzinfo=timezone.utc)
    return value.astimezone(timezone.utc).isoformat().replace("+00:00", "Z")


UtcDatetime = Annotated[datetime, PlainSerializer(utc_z, return_type=str, when_used="json")]
