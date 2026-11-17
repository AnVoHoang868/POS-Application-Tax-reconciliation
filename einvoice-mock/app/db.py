"""Async SQLite engine. Tables are created lazily on first use (the mock owns its private database)."""
from __future__ import annotations

import asyncio
from datetime import datetime, timezone

from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker, create_async_engine

from .models import Base


def utc_iso(moment: datetime) -> str:
    return moment.astimezone(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


class Database:
    def __init__(self, path: str):
        self.engine = create_async_engine(f"sqlite+aiosqlite:///{path}")
        self.session_factory = async_sessionmaker(self.engine, class_=AsyncSession, expire_on_commit=False)
        self._ready = False
        self._init_lock = asyncio.Lock()
        # Single process: one write at a time keeps numbering and idempotency simple.
        self.write_lock = asyncio.Lock()

    async def ensure_created(self) -> None:
        if self._ready:
            return
        async with self._init_lock:
            if not self._ready:
                async with self.engine.begin() as conn:
                    await conn.run_sync(Base.metadata.create_all)
                self._ready = True

    async def dispose(self) -> None:
        await self.engine.dispose()
