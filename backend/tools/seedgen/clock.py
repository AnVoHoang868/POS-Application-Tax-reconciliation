"""Single simulated clock (spec 2.1).

Every API call runs inside `time_machine.travel(t, tick=False)`, which patches datetime.now,
time.time and time.time_ns for the whole process: utcnow(), column defaults, UUIDv7 and JWT expiry
all see the same simulated instant. Simulated time never goes backwards.
"""
from __future__ import annotations

from contextlib import contextmanager
from datetime import datetime, timedelta, timezone
from typing import Iterator, Optional

import time_machine

VN_TZ = timezone(timedelta(hours=7))
MIN_STEP = timedelta(seconds=1)


class SimClock:
    def __init__(self) -> None:
        self.last: Optional[datetime] = None

    def reserve(self, wanted: datetime) -> datetime:
        """Return the instant an event will actually run at: `wanted`, or 1 s after the previous event."""
        if wanted.tzinfo is None:
            raise ValueError("simulated time must be timezone-aware")
        t = wanted.astimezone(timezone.utc).replace(microsecond=0)
        if self.last is not None and t < self.last + MIN_STEP:
            t = self.last + MIN_STEP
        self.last = t
        return t

    def peek(self, wanted: datetime) -> datetime:
        """The instant `reserve(wanted)` would return, without reserving it (for client-side UUIDv7)."""
        t = wanted.astimezone(timezone.utc).replace(microsecond=0)
        if self.last is not None and t < self.last + MIN_STEP:
            t = self.last + MIN_STEP
        return t

    @contextmanager
    def at(self, wanted: datetime) -> Iterator[datetime]:
        t = self.reserve(wanted)
        with time_machine.travel(t, tick=False):
            yield t


def vn(year: int, month: int, day: int, hour: int = 0, minute: int = 0, second: int = 0) -> datetime:
    return datetime(year, month, day, hour, minute, second, tzinfo=VN_TZ)


def vn_date(moment: datetime):
    return moment.astimezone(VN_TZ).date()
