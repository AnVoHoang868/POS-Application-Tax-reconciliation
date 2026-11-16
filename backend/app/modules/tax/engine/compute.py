"""Điểm vào của engine: `compute(profile, rules, inputs) -> TaxResult` (ADR-M11-0001 mục 5).

Hàm thuần, tất định, không đọc giờ hệ thống; ngày hiệu lực chương trình giảm thuế
nằm trong `rules.reductions`."""

from decimal import localcontext

from app.modules.tax.engine.codes import ParamCode, PitMethod, ProvisionalMode
from app.modules.tax.engine.periods import QUARTERS_PER_YEAR, check_quarter
from app.modules.tax.engine.pit import reduction_applies
from app.modules.tax.engine.quarter import compute_quarter, exceeds_pct_max
from app.modules.tax.engine.settlement import compute_settlement, validate_settlement
from app.modules.tax.engine.state import QuarterState, build_state
from app.modules.tax.engine.types import (
    InputsIn,
    ProfileIn,
    QuarterOut,
    RuleSetIn,
    SettlementOut,
    Severity,
    TaxResult,
    TaxWarning,
)
from app.modules.tax.engine.warnings import collect_warnings

ENGINE_VERSION = "m11-engine/1"
DECIMAL_PRECISION = 40


def _validate_profile_and_rules(profile: ProfileIn, rules: RuleSetIn) -> None:
    PitMethod(profile.pit_method)  # giá trị lạ -> ValueError
    ProvisionalMode(profile.provisional_mode)
    missing = sorted(code.value for code in ParamCode if code not in rules.params)
    if missing:
        raise ValueError(f"bộ luật {rules.code} thiếu tham số: {missing}")


def _validate(profile: ProfileIn, rules: RuleSetIn, inputs: InputsIn) -> None:
    _validate_profile_and_rules(profile, rules)
    check_quarter(inputs.through_quarter)
    for bucket in inputs.revenue:
        if not 1 <= bucket.quarter <= inputs.through_quarter:
            raise ValueError(f"bucket.quarter ngoài 1..{inputs.through_quarter}: {bucket.quarter}")
        if bucket.industry_code not in rules.rates:
            raise ValueError(f"ngành không có trong bộ luật: {bucket.industry_code}")
    if inputs.settlement is None:
        return
    if inputs.through_quarter != QUARTERS_PER_YEAR:
        raise ValueError("quyết toán năm cần through_quarter = 4")
    if profile.pit_method != PitMethod.PROFIT_BASED:
        raise ValueError("quyết toán 02/CNKD-TNCN-QTT chỉ dành cho pit_method = PROFIT_BASED")
    validate_settlement(inputs.settlement)


def _settlement(
    profile: ProfileIn, rules: RuleSetIn, inputs: InputsIn, last_state: QuarterState, last: QuarterOut
) -> tuple[SettlementOut | None, tuple[TaxWarning, ...]]:
    """Chỉ tính khi có dữ liệu quyết toán và quý 4 tính được."""
    if inputs.settlement is None or not last.computed:
        return None, ()
    applies = reduction_applies(profile, rules, last_state.total)
    return compute_settlement(rules, inputs.settlement, last_state.total, applies)


def _compute_quarters(
    profile: ProfileIn, rules: RuleSetIn, inputs: InputsIn
) -> tuple[list[QuarterState], list[QuarterOut]]:
    states: list[QuarterState] = []
    quarters: list[QuarterOut] = []
    in_scope = True
    for quarter in range(1, inputs.through_quarter + 1):
        state = build_state(rules, inputs.revenue, quarter)
        previous = quarters[-1] if quarters else None
        quarters.append(compute_quarter(profile, rules, state, previous, in_scope))
        states.append(state)
        in_scope = in_scope and not exceeds_pct_max(rules, state)  # vượt 3 tỷ: cả năm ngoài phạm vi
    return states, quarters


def _compute(profile: ProfileIn, rules: RuleSetIn, inputs: InputsIn) -> TaxResult:
    _validate(profile, rules, inputs)
    states, quarters = _compute_quarters(profile, rules, inputs)
    settlement, settlement_warnings = _settlement(profile, rules, inputs, states[-1], quarters[-1])
    warnings = collect_warnings(profile, rules, states, quarters, settlement_warnings)
    return TaxResult(
        engine_version=ENGINE_VERSION,
        rule_set_code=rules.code,
        quarters=tuple(quarters),
        settlement=settlement,
        warnings=warnings,
        blocked=any(w.severity == Severity.BLOCKING for w in warnings),
    )


def compute(profile: ProfileIn, rules: RuleSetIn, inputs: InputsIn) -> TaxResult:
    """Tính VAT, TNCN, tạm nộp và quyết toán; ném ValueError khi đầu vào sai cấu trúc."""
    with localcontext() as context:
        context.prec = DECIMAL_PRECISION
        return _compute(profile, rules, inputs)
