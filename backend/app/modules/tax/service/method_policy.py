"""Chọn phương pháp TNCN của năm Y: khóa 2 năm và ép theo lợi nhuận khi doanh thu năm trước trên 3 tỷ.

Spec 4.2 và ADR 3.2 (spec thắng ADR):
- chọn PROFIT_BASED thì khóa đến năm Y + 1 (`method_locked_until_year`), không đổi về REVENUE_PERCENT khi
  `method_locked_until_year >= Y`, kể cả với chính hồ sơ năm Y đã chọn. Chỉ lựa chọn CHOSEN mới khóa: hồ sơ bị ép
  (FORCED_OVER_3B) gỡ được khi doanh thu năm trước thực tế không còn trên 3 tỷ;
- doanh thu năm Y-1 trên `PCT_METHOD_MAX` thì năm Y luôn là PROFIT_BASED, không phụ thuộc phương pháp năm trước.
  `method_source = FORCED_OVER_3B`, trừ khi hồ sơ năm Y đang là lựa chọn CHOSEN còn khóa phủ năm Y (giữ CHOSEN);
  `method_locked_until_year = max(Y, khóa hiện có)`.
Hàm thuần: chỉ đọc các cột của hồ sơ, không truy cập CSDL.
"""
from __future__ import annotations

from decimal import Decimal
from enum import StrEnum
from typing import NamedTuple, Optional

from app.db.models.tax import TaxProfile
from app.modules.tax.engine.codes import PitMethod
from app.modules.tax.service.codes import MethodSource


class LockReason(StrEnum):
    FORCED_OVER_3B = "FORCED_OVER_3B"
    LOCKED = "LOCKED"
    NEXT_YEAR_CONFLICT = "NEXT_YEAR_CONFLICT"


class MethodDecision(NamedTuple):
    method: PitMethod
    locked_until_year: Optional[int]
    source: MethodSource
    reason: Optional[LockReason] = None


def chosen_lock_until(profile: Optional[TaxProfile], year: int) -> Optional[int]:
    """Năm khóa của lựa chọn CHOSEN PROFIT_BASED còn phủ `year`; None nếu không có."""
    if (profile is not None and profile.pit_method == PitMethod.PROFIT_BASED
            and profile.method_source == MethodSource.CHOSEN
            and profile.method_locked_until_year is not None and profile.method_locked_until_year >= year):
        return profile.method_locked_until_year
    return None


def required_method(
    year: int, existing: Optional[TaxProfile], previous: Optional[TaxProfile], prior_revenue: Decimal | None,
    pct_max: Decimal,
) -> Optional[MethodDecision]:
    """Phương pháp bắt buộc của năm; None nếu được chọn tự do."""
    own, inherited = chosen_lock_until(existing, year), chosen_lock_until(previous, year)
    held = max(own or 0, inherited or 0) or None
    if prior_revenue is not None and prior_revenue > pct_max:
        source = MethodSource.CHOSEN if own else MethodSource.FORCED_OVER_3B
        return MethodDecision(PitMethod.PROFIT_BASED, max(year, held or 0), source, LockReason.FORCED_OVER_3B)
    if held is not None:
        return MethodDecision(PitMethod.PROFIT_BASED, held, MethodSource.CHOSEN, LockReason.LOCKED)
    return None


def free_decision(year: int, requested: PitMethod) -> MethodDecision:
    """Chọn tự do: PROFIT_BASED lần đầu khóa đến năm sau."""
    locked_until = year + 1 if requested == PitMethod.PROFIT_BASED else None
    return MethodDecision(requested, locked_until, MethodSource.CHOSEN)


def conflicts_with_next_year(decision: MethodDecision, year: int, following: Optional[TaxProfile]) -> bool:
    """Quyết định khóa phủ năm Y+1 nhưng hồ sơ Y+1 đã lưu theo REVENUE_PERCENT."""
    covers_next = decision.locked_until_year is not None and decision.locked_until_year > year
    return (decision.method == PitMethod.PROFIT_BASED and covers_next and following is not None
            and following.pit_method == PitMethod.REVENUE_PERCENT)
