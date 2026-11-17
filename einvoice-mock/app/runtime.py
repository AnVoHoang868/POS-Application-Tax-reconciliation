"""Injectable runtime of the app (clock, sleep, randomness, ids) so tests control time and chance."""
from __future__ import annotations

import asyncio
import random
import uuid
from dataclasses import dataclass, field
from datetime import datetime, timezone
from typing import Awaitable, Callable

from .db import Database, utc_iso


@dataclass
class Runtime:
    db: Database
    api_key: str
    clock: Callable[[], datetime] = lambda: datetime.now(timezone.utc)
    sleep: Callable[[float], Awaitable[None]] = asyncio.sleep
    rng: random.Random = field(default_factory=random.Random)

    def now(self) -> datetime:
        return self.clock()

    def now_iso(self) -> str:
        return utc_iso(self.clock())

    @staticmethod
    def new_ref() -> str:
        return "MOCK-" + uuid.uuid4().hex
