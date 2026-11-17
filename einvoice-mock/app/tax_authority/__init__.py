"""Role of the tax authority: issues the fake code (prefix MOCK-) and may be down (ND254 Dieu 14.2 simulation)."""
from __future__ import annotations

import hashlib
from datetime import datetime
from typing import Optional

from ..errors import MockError

CODE_PREFIX = "MOCK-"


def issue_code(provider_ref: str, store_tax_code: str, series: str, number: int, total_amount: int) -> str:
    digest = hashlib.sha256(f"{provider_ref}|{store_tax_code}|{series}|{number}|{total_amount}".encode())
    return CODE_PREFIX + digest.hexdigest()[:32].upper()


def series_of(moment: datetime) -> str:
    """Simplified series: MOCK-C<yy>MAA ("M" marks a cash-register invoice, TT78/TT91 style)."""
    return f"{CODE_PREFIX}C{moment.year % 100:02d}MAA"


def ensure_up(profile: dict, now_iso: str) -> None:
    window: Optional[dict] = profile.get("outage_window")
    in_window = bool(window) and window["start"] <= now_iso < window["end"]
    if profile.get("tax_system_down") or in_window:
        raise MockError(
            503, "TAX_SYSTEM_DOWN", "Hệ thống cấp mã của cơ quan thuế đang gián đoạn (MÔ PHỎNG)",
            scope=profile.get("tax_system_scope") or "TOÀN HỆ THỐNG",
            expected_recovery_at=profile.get("expected_recovery_at") or (window or {}).get("end"))
