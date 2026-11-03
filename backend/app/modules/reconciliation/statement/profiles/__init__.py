"""Profile registry. PROFILES is the recognition order; GENERIC is the fallback and is never recognised by signature."""
from __future__ import annotations

from typing import Optional

from app.modules.reconciliation.statement.profiles.base import BankProfile
from app.modules.reconciliation.statement.profiles.generic import GENERIC
from app.modules.reconciliation.statement.profiles.mb import MB
from app.modules.reconciliation.statement.profiles.vietinbank import VIETINBANK

PROFILES: tuple[BankProfile, ...] = (MB, VIETINBANK)
ALL_PROFILES: tuple[BankProfile, ...] = PROFILES + (GENERIC,)


def get(code: str) -> Optional[BankProfile]:
    return next((p for p in ALL_PROFILES if p.code == code), None)


__all__ = ["PROFILES", "ALL_PROFILES", "GENERIC", "MB", "VIETINBANK", "get"]
