"""Tax of a book period, taken from the same engine as the declarations (so a book and a declaration never disagree).

The engine computes CUMULATIVE tax from 1 January, with the 1 billion exemption and deduction and the 30% PIT cut. The
tax of a period is therefore the cumulative figure at its last day minus the cumulative figure the day before it
starts, exactly how a quarter is derived from two cumulative quarters. A period that crosses a year end has no single
tax year, so it gets no figures.
"""
from __future__ import annotations

import uuid
from dataclasses import dataclass
from datetime import date, timedelta
from typing import Optional

from sqlalchemy.ext.asyncio import AsyncSession

from app.modules.tax.books.common import vn_window
from app.modules.tax.collector.revenue import collect_revenue_buckets_between
from app.modules.tax.engine.codes import PitMethod
from app.modules.tax.engine.compute import compute
from app.modules.tax.engine.periods import quarter_of
from app.modules.tax.engine.types import InputsIn, QuarterOut, RuleSetIn
from app.modules.tax.service.inputs import find_profile, profile_in


@dataclass(frozen=True, slots=True)
class PeriodTax:
    """Tax of one book period in VND. `vat` and `pit` are per industry, `pit` before the 30% cut; the totals are what
    the declaration calls payable. A None amount means the engine has no figure (unknown industry, profit method)."""

    vat: dict[str, Optional[int]]
    pit: dict[str, Optional[int]]
    vat_total: Optional[int]
    pit_total: Optional[int]
    pit_reduction: int


def _by_industry(quarter: Optional[QuarterOut], attribute: str) -> dict[str, Optional[int]]:
    out: dict[str, Optional[int]] = {}
    for line in () if quarter is None else quarter.lines:
        value = getattr(line, attribute)
        before = out.get(line.industry_code, 0)
        out[line.industry_code] = None if value is None or before is None else before + value
    return out


def _minus(last: Optional[int], first: Optional[int]) -> Optional[int]:
    return None if last is None else last - (first or 0)


def _minus_by_industry(last: dict[str, Optional[int]], first: dict[str, Optional[int]]) -> dict[str, Optional[int]]:
    return {code: _minus(value, first.get(code)) for code, value in last.items()}


async def _cumulative(db: AsyncSession, store_id: uuid.UUID, profile, rules: RuleSetIn, day: date) -> QuarterOut:
    start, end = vn_window(date(day.year, 1, 1), day)
    buckets = await collect_revenue_buckets_between(db, store_id, start, end)
    return compute(profile, rules, InputsIn(through_quarter=quarter_of(day), revenue=buckets)).quarters[-1]


async def load_period_tax(
    db: AsyncSession, store_id: uuid.UUID, start: date, end: date, rules: Optional[RuleSetIn],
) -> Optional[PeriodTax]:
    """None when the engine cannot price the period: no rule set, two tax years, an industry outside the rule set,
    or a year already past the 3 billion limit of the percentage method."""
    if rules is None or start.year != end.year:
        return None
    profile = profile_in(await find_profile(db, store_id, end.year), end.year)
    try:
        last = await _cumulative(db, store_id, profile, rules, end)
        first = None if start == date(start.year, 1, 1) else await _cumulative(
            db, store_id, profile, rules, start - timedelta(days=1))
    except ValueError:
        return None
    if not last.computed or (first is not None and not first.computed):
        return None
    percent = profile.pit_method == PitMethod.REVENUE_PERCENT
    cut = _minus((last.pit_cum or 0) - (last.pit_after_reduction_cum or 0),
                 None if first is None else (first.pit_cum or 0) - (first.pit_after_reduction_cum or 0))
    return PeriodTax(
        vat=_minus_by_industry(_by_industry(last, "vat_cum"), _by_industry(first, "vat_cum")),
        pit=_minus_by_industry(_by_industry(last, "pit_cum"), _by_industry(first, "pit_cum")) if percent else {},
        vat_total=_minus(last.vat_cum, None if first is None else first.vat_cum),
        pit_total=_minus(last.pit_after_reduction_cum, None if first is None else first.pit_after_reduction_cum)
        if percent else None,
        pit_reduction=(cut or 0) if percent else 0)
