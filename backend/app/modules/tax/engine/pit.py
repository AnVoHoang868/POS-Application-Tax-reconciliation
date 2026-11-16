"""TNCN theo % doanh thu, tạm nộp và giảm 30% (spec 3.5, 3.6.1, 3.7; ADR 5.2 bước 3-5)."""

from collections.abc import Mapping
from decimal import Decimal

from app.modules.tax.engine.allocation import allocate_deduction
from app.modules.tax.engine.codes import ParamCode, ProvisionalMode, ReductionCode
from app.modules.tax.engine.decimals import ONE, ZERO
from app.modules.tax.engine.industries import is_computable
from app.modules.tax.engine.rounding import round_half_up
from app.modules.tax.engine.types import ProfileIn, RuleSetIn


def taxable_revenue_by_industry(
    by_industry: Mapping[str, Decimal], rules: RuleSetIn, total: Decimal
) -> dict[str, Decimal]:
    """Doanh thu tính TNCN sau khi trừ min(T, R) một lần trong tổng; 0 khi R <= T."""
    threshold = rules.params[ParamCode.EXEMPT_THRESHOLD]
    if total <= threshold:
        return {code: ZERO for code in by_industry}
    pit_rates = {code: rules.rates[code].pit_rate for code in by_industry}
    deductions = allocate_deduction(by_industry, pit_rates, min(threshold, total))
    return {code: max(ZERO, by_industry[code] - deductions[code]) for code in by_industry}


def pit_exact_percent(taxable_by_industry: Mapping[str, Decimal], rules: RuleSetIn) -> Decimal:
    return sum((rules.rates[code].pit_rate * rev for code, rev in taxable_by_industry.items()
                if is_computable(rules.rates[code])), ZERO)


def provisional_exact(
    by_industry: Mapping[str, Decimal], rules: RuleSetIn, mode: str, total: Decimal
) -> Decimal | None:
    """Tạm nộp lũy kế chưa làm tròn, không trừ 1 tỷ; None khi mode NONE."""
    if mode == ProvisionalMode.NONE:
        return None
    if total <= rules.params[ParamCode.EXEMPT_THRESHOLD]:
        return ZERO
    taxable = {code: rev for code, rev in by_industry.items() if is_computable(rules.rates[code])}
    if mode == ProvisionalMode.PROFIT_RATE_ON_REVENUE:
        return rules.params[ParamCode.PROFIT_PIT_RATE] * sum(taxable.values(), ZERO)
    return sum((rules.rates[code].pit_rate * rev for code, rev in taxable.items()), ZERO)


def reduction_applies(profile: ProfileIn, rules: RuleSetIn, total: Decimal) -> bool:
    """Giảm 30% theo kỳ tính thuế (năm) và trần doanh thu (spec 3.7, ADR 5.2 bước 4).

    Cố ý chỉ xét NĂM: chương trình áp cho kỳ tính thuế 2026 và 2027 (ND398), nên chỉ so năm của `valid_from`,
    `valid_to`; ngày cụ thể của `valid_from` (2026-10-29) không dùng để lọc theo ngày.
    """
    program = rules.reductions.get(ReductionCode.PIT_REDUCTION_30)
    if not profile.pit_reduction_enabled or program is None:
        return False
    in_period = program.valid_from.year <= profile.tax_year <= program.valid_to.year
    return in_period and total <= rules.params[ParamCode.PIT_REDUCTION_MAX_REVENUE]


def round_with_reduction(exact: Decimal, applies: bool, rules: RuleSetIn) -> tuple[int, int]:
    """(số trước giảm, số sau giảm).

    Số sau giảm = round(số lũy kế ĐÃ làm tròn x (1 - tỷ lệ giảm)), theo spec 3.7. Đây là lệch có chủ ý
    so với ADR 5.2 bước 4 (nhân trên số chưa làm tròn); khi hai tài liệu khác nhau thì spec thắng."""
    before = round_half_up(exact)
    if not applies:
        return before, before
    rate = rules.reductions[ReductionCode.PIT_REDUCTION_30].rate
    return before, round_half_up(Decimal(before) * (ONE - rate))
