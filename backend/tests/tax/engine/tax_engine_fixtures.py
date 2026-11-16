"""Bộ luật và hàm dựng đầu vào dùng chung cho test engine thuế (dữ liệu theo ADR-M11-0001 mục 3.1)."""

from dataclasses import replace
from datetime import date
from decimal import Decimal

from app.modules.tax.engine.types import (
    IndustryRateIn,
    InputsIn,
    ProfileIn,
    ReductionIn,
    RevenueBucket,
    RuleSetIn,
    SettlementIn,
)

D = Decimal
DISTRIBUTION = "DISTRIBUTION"
SERVICE = "SERVICE_NO_MATERIAL"
LEASING = "LEASING"
TY = 1_000_000_000
TR = 1_000_000

_RATES = {
    DISTRIBUTION: IndustryRateIn(DISTRIBUTION, D("0.0100"), D("0.0050"), True),
    SERVICE: IndustryRateIn(SERVICE, D("0.0500"), D("0.0200"), False),
    LEASING: IndustryRateIn(LEASING, None, D("0.0500"), False),
}
_PARAMS = {
    "EXEMPT_THRESHOLD": D(1_000_000_000),
    "PCT_METHOD_MAX": D(3_000_000_000),
    "PIT_REDUCTION_MAX_REVENUE": D(10_000_000_000),
    "PROFIT_PIT_RATE": D("0.15"),
    "SETTLEMENT_SMALL_EXEMPT": D(50_000),
    "WARN_RATIO": D("0.8"),
}
_REDUCTIONS = {
    "PIT_REDUCTION_30": ReductionIn("PIT_REDUCTION_30", D("0.30"), date(2026, 1, 1), date(2027, 12, 31)),
    "VAT_REDUCTION_20": ReductionIn("VAT_REDUCTION_20", D("0.20"), date(2025, 7, 1), date(2026, 12, 31)),
}


def hkd_rules() -> RuleSetIn:
    """HKD_2026_V1: chỉ DISTRIBUTION được hỗ trợ."""
    return RuleSetIn("HKD_2026_V1", dict(_RATES), dict(_PARAMS), dict(_REDUCTIONS))


def multi_industry_rules() -> RuleSetIn:
    """Bộ luật test của ca C: SERVICE_NO_MATERIAL được hỗ trợ."""
    rates = dict(_RATES)
    rates[SERVICE] = replace(rates[SERVICE], supported_v1=True)
    return replace(hkd_rules(), rates=rates)


def profile(
    *,
    method: str = "REVENUE_PERCENT",
    mode: str = "INDUSTRY_RATE_ON_REVENUE",
    year: int = 2026,
    vat_reduction: bool = False,
    pit_reduction: bool = False,
) -> ProfileIn:
    return ProfileIn(year, method, mode, vat_reduction, pit_reduction)


def quarterly(*net_revenue: int, industry: str = DISTRIBUTION, reduced: bool = False) -> tuple[RevenueBucket, ...]:
    """Doanh thu ròng từng quý Q1.. của một ngành."""
    return tuple(
        RevenueBucket(industry, quarter, reduced, D(amount)) for quarter, amount in enumerate(net_revenue, start=1)
    )


def inputs(buckets: tuple[RevenueBucket, ...], through: int = 4, settlement: SettlementIn | None = None) -> InputsIn:
    return InputsIn(through, buckets, settlement)


def warning_codes(result, quarter: int | None = None) -> list[str]:
    return [w.code for w in result.warnings if quarter is None or w.quarter == quarter]
