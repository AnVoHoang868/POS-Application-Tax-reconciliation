"""Retry schedule of the outbox (ADR 9.3): min(30 s x 2^(attempt-1), 30 min) with +-20% jitter."""
from __future__ import annotations

import random
from datetime import timedelta

BASE_SECONDS = 30
MAX_SECONDS = 30 * 60
JITTER = 0.2


"""tính khoảng chờ trước khi gửi lại sau lỗi tạm: 30s, nhân đôi, tối đa 30 phút, lệch ±20%"""
def retry_delay(attempt: int, rng: random.Random | None = None) -> timedelta:
    """Delay after the `attempt`-th failed try (attempt >= 1)."""
    rng = rng or random
    exponent = min(max(attempt, 1) - 1, 16)  # 30 * 2^16 already far above the cap
    seconds = min(BASE_SECONDS * (2 ** exponent), MAX_SECONDS)
    return timedelta(seconds=seconds * (1 + rng.uniform(-JITTER, JITTER)))
