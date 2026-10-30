"""Opaque cursor pagination (SYSTEM_SPECIFICATION 4.4).

The cursor is an opaque base64 token; clients never interpret it.
"""
from __future__ import annotations

import base64
import uuid
from datetime import datetime, timezone
import json
from typing import Generic, List, Optional, TypeVar

from pydantic import BaseModel

from app.core.errors import AppError

T = TypeVar("T")
MAX_LIMIT = 200


class Page(BaseModel, Generic[T]):
    items: List[T]
    next_cursor: Optional[str] = None
    total: Optional[int] = None


def encode_cursor(offset: int) -> str:
    return base64.urlsafe_b64encode(json.dumps({"o": offset}).encode()).decode()


def decode_cursor(cursor: Optional[str]) -> int:
    if not cursor:
        return 0
    try:
        return max(0, int(json.loads(base64.urlsafe_b64decode(cursor.encode()))["o"]))
    except Exception:
        raise AppError("VALIDATION_FAILED", "cursor không hợp lệ", 400,
                       {"fields": [{"field": "cursor", "message": "invalid"}]})


def clamp_limit(limit: int) -> int:
    return max(1, min(limit, MAX_LIMIT))


def build_page(rows: list, limit: int, offset: int, total: Optional[int] = None) -> dict:
    """rows must be fetched with limit+1 to detect a next page."""
    has_next = len(rows) > limit
    return {
        "items": rows[:limit],
        "next_cursor": encode_cursor(offset + limit) if has_next else None,
        "total": total,
    }


def encode_keyset(key: dict) -> str:
    """Opaque keyset cursor: base64url of the sort key of the last row of the page (ADR-M9-0001 6.2)."""
    return base64.urlsafe_b64encode(json.dumps(key, separators=(",", ":")).encode()).decode()


def decode_keyset(cursor: Optional[str], keys: tuple[str, ...]) -> Optional[dict]:
    """Decode a keyset cursor; None when absent; 400 VALIDATION_FAILED (cursor) when malformed."""
    if not cursor:
        return None
    try:
        data = json.loads(base64.urlsafe_b64decode(cursor.encode()))
        if not isinstance(data, dict) or any(k not in data or not isinstance(data[k], str) for k in keys):
            raise ValueError("bad keys")
        return data
    except Exception:
        raise AppError("VALIDATION_FAILED", "cursor không hợp lệ", 400,
                       {"fields": [{"field": "cursor", "message": "invalid"}]})


def encode_time_id_cursor(moment, row_id) -> str:
    """Cursor keyset (thời điểm, id) của dòng cuối trang: {"t": ISO UTC, "i": uuid}."""
    return encode_keyset({"t": moment.astimezone(timezone.utc).isoformat(), "i": str(row_id)})


def decode_time_id_cursor(cursor: Optional[str]):
    """
    Giải cursor (thời điểm, id) -> (datetime UTC, UUID) hoặc None khi không có cursor.
    Sai định dạng/khóa/giá trị, thiếu múi giờ, tràn miền datetime khi đổi UTC -> 400 VALIDATION_FAILED (cursor).
    """
    data = decode_keyset(cursor, ("t", "i"))
    if data is None:
        return None
    try:
        moment = datetime.fromisoformat(data["t"])
        if moment.tzinfo is None:
            raise ValueError("naive")
        return moment.astimezone(timezone.utc), uuid.UUID(data["i"])
    except (ValueError, OverflowError, TypeError):
        raise AppError("VALIDATION_FAILED", "cursor không hợp lệ", 400,
                       {"fields": [{"field": "cursor", "message": "invalid"}]})
