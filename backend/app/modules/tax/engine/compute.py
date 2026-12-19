"""Điểm vào của engine: `compute(profile, rules, inputs) -> TaxResult` (ADR-M11-0001 mục 5).

Hàm thuần, tất định, không đọc giờ hệ thống; ngày hiệu lực chương trình giảm thuế
nằm trong `rules.reductions`."""

from dataclasses import replace
from decimal import localcontext

from app.modules.tax.engine.codes import ParamCode, PitMethod, ProvisionalMode, WarningCode
from app.modules.tax.engine.periods import QUARTERS_PER_YEAR, check_quarter
from app.modules.tax.engine.pit import reduction_applies
from app.modules.tax.engine.quarter import compute_quarter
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

ENGINE_VERSION = "m11-engine/3"  # /3: quarters above 3 billion are computed (OVER_PCT_MAX only warns)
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
    """Only with settlement data, a computed last quarter and a year that ends within the revenue method (3 billion)."""
    if inputs.settlement is None or not last.computed or last_state.total > rules.params[ParamCode.PCT_METHOD_MAX]:
        return None, ()
    applies = reduction_applies(profile, rules, last_state.total)
    return compute_settlement(rules, inputs.settlement, last_state.total, applies)


def _compute_quarters(
    profile: ProfileIn, rules: RuleSetIn, inputs: InputsIn
) -> tuple[list[QuarterState], list[QuarterOut]]:
    states: list[QuarterState] = []
    quarters: list[QuarterOut] = []
    for quarter in range(1, inputs.through_quarter + 1):
        state = build_state(rules, inputs.revenue, quarter)
        previous = quarters[-1] if quarters else None
        quarters.append(compute_quarter(profile, rules, state, previous))
        states.append(state)
    return states, quarters


def _compute(profile: ProfileIn, rules: RuleSetIn, inputs: InputsIn) -> TaxResult:
    _validate(profile, rules, inputs)
    states, quarters = _compute_quarters(profile, rules, inputs)
    settlement, settlement_warnings = _settlement(profile, rules, inputs, states[-1], quarters[-1])
    warnings = collect_warnings(profile, rules, states, quarters, settlement_warnings)
    if inputs.settlement is not None and states[-1].total > rules.params[ParamCode.PCT_METHOD_MAX]:
        # The year-end settlement is out of scope above 3 billion: the same warning now blocks it.
        warnings = tuple(
            replace(w, severity=Severity.BLOCKING) if w.code == WarningCode.OVER_PCT_MAX else w for w in warnings
        )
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
