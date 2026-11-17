"""Fault profile (spec 8A.5): latency, random 5xx, silent timeout, data rejection, tax-system outage."""
from __future__ import annotations

from typing import Any

from sqlalchemy.ext.asyncio import AsyncSession

from .errors import MockError
from .models import FaultProfileRow
from .tax_authority import ensure_up

DEFAULT_PROFILE: dict[str, Any] = {
    "latency_ms": 0,                # fixed delay before processing
    "latency_jitter_ms": 0,         # extra random delay in [0, jitter]
    "error_rate": 0.0,              # share of calls answered with 5xx before any processing
    "timeout_rate": 0.0,            # share of calls processed but answered only after `timeout_seconds`
    "timeout_seconds": 30.0,
    "reject_rate": 0.0,             # share of calls rejected as invalid data (422, cached by idempotency)
    "tax_system_down": False,       # 503 TAX_SYSTEM_DOWN while true
    "tax_system_scope": None,
    "expected_recovery_at": None,
    "outage_window": None,          # {"start": ISO, "end": ISO} in UTC
    "issue_mode": "INSTANT",        # INSTANT | END_OF_DAY (hold RECEIVED until POST /v1/batches/close-day)
    "force_majeure": False,         # marks accepted late invoices with a late_reason (ND254 Dieu 14.5, 14.6)
}
_RATES = ("error_rate", "timeout_rate", "reject_rate")
MAX_LATENCY_MS = 60_000      # one request never sleeps longer than this, so a bad profile cannot hold the workers forever
MAX_TIMEOUT_SECONDS = 120


def _invalid(message: str) -> MockError:
    return MockError(422, "INVALID_FAULT_PROFILE", message)


def normalize_profile(data: dict) -> dict:
    """Full replacement: missing keys fall back to defaults, unknown keys and bad values are refused."""
    unknown = sorted(set(data) - set(DEFAULT_PROFILE))
    if unknown:
        raise _invalid(f"Trường không hợp lệ: {', '.join(unknown)}")
    profile = {**DEFAULT_PROFILE, **data}
    for key in _RATES:
        value = profile[key]
        if isinstance(value, bool) or not isinstance(value, (int, float)) or not 0 <= value <= 1:
            raise _invalid(f"{key} phải nằm trong [0, 1]")
        profile[key] = float(value)
    for key in ("latency_ms", "latency_jitter_ms"):
        value = profile[key]
        if isinstance(value, bool) or not isinstance(value, int) or not 0 <= value <= MAX_LATENCY_MS:
            raise _invalid(f"{key} phải là số nguyên trong [0, {MAX_LATENCY_MS}]")
    if isinstance(profile["timeout_seconds"], bool) or not isinstance(profile["timeout_seconds"], (int, float)) \
            or not 0 <= profile["timeout_seconds"] <= MAX_TIMEOUT_SECONDS:
        raise _invalid(f"timeout_seconds phải trong [0, {MAX_TIMEOUT_SECONDS}]")
    if profile["issue_mode"] not in ("INSTANT", "END_OF_DAY"):
        raise _invalid("issue_mode phải là INSTANT hoặc END_OF_DAY")
    for key in ("tax_system_down", "force_majeure"):
        if not isinstance(profile[key], bool):
            raise _invalid(f"{key} phải là boolean")
    window = profile["outage_window"]
    if window is not None and not (isinstance(window, dict) and isinstance(window.get("start"), str)
                                   and isinstance(window.get("end"), str) and window["start"] < window["end"]):
        raise _invalid("outage_window phải có start < end (ISO 8601 UTC, đuôi Z)")
    return profile


async def load_profile(session: AsyncSession) -> dict:
    row = await session.get(FaultProfileRow, 1)
    return {**DEFAULT_PROFILE, **(row.data if row else {})}


async def save_profile(session: AsyncSession, profile: dict) -> None:
    row = await session.get(FaultProfileRow, 1)
    if row is None:
        session.add(FaultProfileRow(id=1, data=profile))
    else:
        row.data = profile
    await session.commit()


async def apply_pre_faults(profile: dict, now_iso: str, rng, sleep) -> bool:
    """Run the faults that act before processing; return True when the answer must be delayed (silent timeout)."""
    delay_ms = profile["latency_ms"] + (rng.uniform(0, profile["latency_jitter_ms"])
                                        if profile["latency_jitter_ms"] else 0)
    if delay_ms:
        await sleep(delay_ms / 1000)
    ensure_up(profile, now_iso)
    if profile["error_rate"] and rng.random() < profile["error_rate"]:
        raise MockError(rng.choice([500, 502, 503]), "MOCK_INJECTED_ERROR", "Lỗi máy chủ giả lập (MÔ PHỎNG)")
    return bool(profile["timeout_rate"]) and rng.random() < profile["timeout_rate"]


def should_reject(profile: dict, rng) -> bool:
    return bool(profile["reject_rate"]) and rng.random() < profile["reject_rate"]
