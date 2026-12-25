"""Tính một quý: lũy kế VAT, TNCN, tạm nộp và số quý = hiệu hai lũy kế (spec 3.4-3.7, ADR 5.2)."""

from typing import NamedTuple

from app.modules.tax.engine.codes import ParamCode, PitMethod
from app.modules.tax.engine.industries import unsupported_industries, unverified_vat_industries
from app.modules.tax.engine.lines import build_lines
from app.modules.tax.engine.pit import (
    pit_exact_percent,
    provisional_exact,
    reduction_applies,
    round_with_reduction,
)
from app.modules.tax.engine.rounding import round_half_up
from app.modules.tax.engine.state import QuarterState
from app.modules.tax.engine.types import IndustryLineOut, ProfileIn, QuarterOut, RuleSetIn
from app.modules.tax.engine.vat import vat_exact


class _Cumulative(NamedTuple):
    vat: int | None
    pit: int | None
    pit_after: int | None
    provisional: int | None
    provisional_after: int | None


# Số của riêng quý = lũy kế quý này trừ lũy kế quý trước (quý 1 trừ 0). Thiếu số liệu thì trả None.
def _period(current: int | None, previous: QuarterOut | None, attribute: str) -> int | None:
    """Số quý = lũy kế quý này trừ lũy kế quý trước (quý trước = 0 với Q1)."""
    before = 0 if previous is None else getattr(previous, attribute)
    return None if current is None or before is None else current - before


# Tính GTGT và TNCN lũy kế đến hết quý: GTGT chỉ tính khi doanh thu lũy kế vượt 1 tỷ; TNCN theo % doanh thu
# rồi giảm 30% nếu đủ điều kiện. Kết quả đã làm tròn về đồng.
def _cumulative_taxes(profile: ProfileIn, rules: RuleSetIn, state: QuarterState) -> _Cumulative:
    over_exempt = state.total > rules.params[ParamCode.EXEMPT_THRESHOLD]
    vat = round_half_up(vat_exact(state.buckets, profile, rules)) if over_exempt else 0
    applies = reduction_applies(profile, rules, state.total)
    if profile.pit_method == PitMethod.REVENUE_PERCENT:
        pit, pit_after = round_with_reduction(pit_exact_percent(state.taxable, rules), applies, rules)
        return _Cumulative(vat, pit, pit_after, None, None)
    exact = provisional_exact(state.by_industry, rules, profile.provisional_mode, state.total)
    if exact is None:
        return _Cumulative(vat, None, None, None, None)
    provisional, provisional_after = round_with_reduction(exact, applies, rules)
    return _Cumulative(vat, None, None, provisional, provisional_after)


# Có doanh thu ngành chưa hỗ trợ hoặc chưa có tỷ lệ GTGT không; nếu có thì số thuế chỉ gồm các ngành đã hỗ
# trợ.
def _is_partial(rules: RuleSetIn, state: QuarterState) -> bool:
    return bool(unsupported_industries(state.buckets, rules) or unverified_vat_industries(state.buckets, rules))


# Đóng gói số liệu một quý thành QuarterOut: doanh thu, thuế lũy kế và thuế của riêng quý.
def _quarter_out(
    state: QuarterState, previous: QuarterOut | None, cum: _Cumulative, lines: tuple[IndustryLineOut, ...],
    partial: bool,
) -> QuarterOut:
    revenue_cum = round_half_up(state.total)
    return QuarterOut(
        quarter=state.quarter,
        computed=cum.vat is not None,
        revenue_cum=revenue_cum,
        revenue_period=revenue_cum - (0 if previous is None else previous.revenue_cum),
        vat_cum=cum.vat,
        vat_period=_period(cum.vat, previous, "vat_cum"),
        pit_cum=cum.pit,
        pit_period=_period(cum.pit, previous, "pit_cum"),
        pit_after_reduction_cum=cum.pit_after,
        pit_after_reduction_period=_period(cum.pit_after, previous, "pit_after_reduction_cum"),
        provisional_cum=cum.provisional,
        provisional_period=_period(cum.provisional, previous, "provisional_cum"),
        provisional_after_reduction_cum=cum.provisional_after,
        provisional_after_reduction_period=_period(
            cum.provisional_after, previous, "provisional_after_reduction_cum"
        ),
        lines=lines,
        partial=partial,
    )


# Tính một quý: thuế lũy kế, các dòng chi tiết theo ngành, rồi quy ra số của riêng quý. Luôn tính theo
# phương pháp doanh thu, kể cả khi vượt ngưỡng giữa năm.
def compute_quarter(
    profile: ProfileIn,
    rules: RuleSetIn,
    state: QuarterState,
    previous: QuarterOut | None,
) -> QuarterOut:
    """Every quarter is computed by the revenue method, whatever the cumulative revenue is.

    Passing 3 billion during the year does not stop the quarters: ND68 Điều 4.5.d moves a household to the profit
    method only from the NEXT year, and only if the year-end revenue is above 3 billion (returns can bring it back).
    The warning OVER_PCT_MAX tells the user about that; the next year is handled by the method policy of the profile.
    A foreign industry does not stop a quarter either: thresholds and deductions use the whole revenue, only the tax
    sums the supported industries (`partial`)."""
    cum = _cumulative_taxes(profile, rules, state)
    lines = build_lines(state, profile, rules, () if previous is None else previous.lines, True)
    return _quarter_out(state, previous, cum, lines, _is_partial(rules, state))
