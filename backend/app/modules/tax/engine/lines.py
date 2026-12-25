"""Dòng hiển thị theo (ngành, cờ giảm VAT) cho từng quý (ADR 5.1 IndustryLineOut)."""

from collections.abc import Iterable
from decimal import Decimal

from app.modules.tax.engine.codes import ParamCode, PitMethod
from app.modules.tax.engine.decimals import ZERO
from app.modules.tax.engine.industries import is_computable
from app.modules.tax.engine.revenue import Cell
from app.modules.tax.engine.rounding import round_half_up
from app.modules.tax.engine.state import QuarterState
from app.modules.tax.engine.types import IndustryLineOut, ProfileIn, RuleSetIn
from app.modules.tax.engine.vat import bucket_vat_exact


# GTGT chưa làm tròn của từng ô (ngành, cờ giảm 20%) để hiển thị theo dòng.
def _vat_by_cell(state: QuarterState, profile: ProfileIn, rules: RuleSetIn) -> dict[Cell, Decimal]:
    totals: dict[Cell, Decimal] = {}
    for bucket in state.buckets:
        if is_computable(rules.rates[bucket.industry_code]):
            key = (bucket.industry_code, bucket.is_vat_reduced_20)
            totals[key] = totals.get(key, ZERO) + bucket_vat_exact(bucket, profile, rules)
    return totals


# (Doanh thu chịu TNCN, TNCN lũy kế trước giảm 30%) của cả ngành; chỉ đặt ở ô (ngành, không giảm), ô giảm
# 20% trả 0.
def _pit_figures(cell: Cell, state: QuarterState, rules: RuleSetIn, enabled: bool) -> tuple[int, int]:
    """(doanh thu tính TNCN, TNCN lũy kế) của cả ngành, chỉ đặt ở dòng (ngành, False)."""
    code, reduced = cell
    if not enabled or reduced:
        return 0, 0
    taxable = state.taxable[code]
    return round_half_up(taxable), round_half_up(rules.rates[code].pit_rate * taxable)


# Số của kỳ = lũy kế hiện tại trừ lũy kế kỳ trước; None nếu chưa có số.
def _diff(current: int | None, old: int | None) -> int | None:
    return None if current is None else current - (old or 0)


# Dựng các dòng chi tiết theo (ngành, cờ giảm 20%): doanh thu, GTGT, TNCN lũy kế và của kỳ. Khi lưu trở
# thành TaxDeclarationLine.
def build_lines(
    state: QuarterState,
    profile: ProfileIn,
    rules: RuleSetIn,
    previous: Iterable[IndustryLineOut],
    computed: bool,
) -> tuple[IndustryLineOut, ...]:
    """Số thuế của dòng là 0 khi quý không tính được và None với dòng ngành chưa có thuế (ngành lạ);
    TNCN % chỉ có với REVENUE_PERCENT."""
    over_exempt = state.total > rules.params[ParamCode.EXEMPT_THRESHOLD]
    vat_exact = _vat_by_cell(state, profile, rules) if computed and over_exempt else {}
    pit_enabled = computed and profile.pit_method == PitMethod.REVENUE_PERCENT
    before = {(line.industry_code, line.is_vat_reduced_20): line for line in previous}
    lines = []
    for cell in sorted(state.cells):
        old = before.get(cell)
        revenue_cum = round_half_up(state.cells[cell])
        known = is_computable(rules.rates[cell[0]])
        vat_cum = round_half_up(vat_exact.get(cell, ZERO)) if known else None
        taxable, pit_cum = _pit_figures(cell, state, rules, pit_enabled) if known else (None, None)
        lines.append(
            IndustryLineOut(
                industry_code=cell[0],
                is_vat_reduced_20=cell[1],
                revenue_cum=revenue_cum,
                revenue_period=revenue_cum - (old.revenue_cum if old else 0),
                vat_cum=vat_cum,
                vat_period=_diff(vat_cum, old and old.vat_cum),
                pit_taxable_revenue=taxable,
                pit_cum=pit_cum,
                pit_period=_diff(pit_cum, old and old.pit_cum),
            )
        )
    return tuple(lines)
