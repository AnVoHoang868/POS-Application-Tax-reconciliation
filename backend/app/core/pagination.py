"""Opaque cursor pagination (SYSTEM_SPECIFICATION 4.4).

The cursor is an opaque base64 token; clients never interpret it.
"""
from __future__ import annotations

import base64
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
