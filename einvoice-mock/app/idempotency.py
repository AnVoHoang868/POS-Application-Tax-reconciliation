"""Idempotency-Key handling: same key and body replays the first response, same key and other body is a 409."""
from __future__ import annotations

import hashlib
import json
from typing import Any, Optional

from sqlalchemy.ext.asyncio import AsyncSession

from .errors import MockError
from .models import IdempotencyRecord


def request_hash(operation: str, body: Any) -> str:
    canonical = json.dumps([operation, body], sort_keys=True, separators=(",", ":"), ensure_ascii=False)
    return hashlib.sha256(canonical.encode()).hexdigest()


async def find_replay(session: AsyncSession, key: str, digest: str) -> Optional[IdempotencyRecord]:
    record = await session.get(IdempotencyRecord, key)
    if record is None:
        return None
    if record.request_hash != digest:
        raise MockError(409, "IDEMPOTENCY_KEY_REUSED", "Idempotency-Key đã dùng cho nội dung khác")
    return record


def remember(session: AsyncSession, key: str, digest: str, status_code: int, response: dict) -> None:
    session.add(IdempotencyRecord(key=key, request_hash=digest, status_code=status_code, response=response))
