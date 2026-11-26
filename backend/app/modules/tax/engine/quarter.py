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


_NOT_COMPUTED = _Cumulative(None, None, None, None, None)


def exceeds_pct_max(rules: RuleSetIn, state: QuarterState) -> bool:
    return state.total > rules.params[ParamCode.PCT_METHOD_MAX]


def _period(current: int | None, previous: QuarterOut | None, attribute: str) -> int | None:
    """Số quý = lũy kế quý này trừ lũy kế quý trước (quý trước = 0 với Q1)."""
    before = 0 if previous is None else getattr(previous, attribute)
    return None if current is None or before is None else current - before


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


def _can_compute(rules: RuleSetIn, state: QuarterState, in_scope: bool) -> bool:
    """Ngành lạ không chặn cả quý: ngưỡng và khoản trừ xét trên toàn bộ doanh thu, số thuế chỉ cộng ngành hỗ trợ."""
    return in_scope and not exceeds_pct_max(rules, state)


def _is_partial(rules: RuleSetIn, state: QuarterState) -> bool:
    return bool(unsupported_industries(state.buckets, rules) or unverified_vat_industries(state.buckets, rules))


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


def compute_quarter(
    profile: ProfileIn,
    rules: RuleSetIn,
    state: QuarterState,
    previous: QuarterOut | None,
    in_scope: bool,
) -> QuarterOut:
    """`in_scope` False khi một quý trước đã vượt 3 tỷ: cả năm ngoài phạm vi, quý này không tính."""
    computed = _can_compute(rules, state, in_scope)
    cum = _cumulative_taxes(profile, rules, state) if computed else _NOT_COMPUTED
    lines = build_lines(state, profile, rules, () if previous is None else previous.lines, computed)
    return _quarter_out(state, previous, cum, lines, computed and _is_partial(rules, state))
