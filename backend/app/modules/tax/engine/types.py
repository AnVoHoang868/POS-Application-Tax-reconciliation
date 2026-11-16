"""Dataclass vào/ra của engine (ADR-M11-0001 mục 5.1)."""

from collections.abc import Mapping
from dataclasses import dataclass, field
from datetime import date
from decimal import Decimal
from enum import StrEnum

Money = Decimal


class Severity(StrEnum):
    INFO = "INFO"
    WARNING = "WARNING"
    CRITICAL = "CRITICAL"
    BLOCKING = "BLOCKING"


@dataclass(frozen=True, slots=True)
class IndustryRateIn:
    industry_code: str
    vat_rate: Decimal | None
    pit_rate: Decimal
    supported_v1: bool


@dataclass(frozen=True, slots=True)
class ReductionIn:
    code: str
    rate: Decimal
    valid_from: date
    valid_to: date


@dataclass(frozen=True, slots=True)
class RuleSetIn:
    code: str
    rates: Mapping[str, IndustryRateIn]
    params: Mapping[str, Decimal]
    reductions: Mapping[str, ReductionIn]


@dataclass(frozen=True, slots=True)
class ProfileIn:
    tax_year: int
    pit_method: str
    provisional_mode: str
    vat_reduction_enabled: bool
    pit_reduction_enabled: bool


@dataclass(frozen=True, slots=True)
class RevenueBucket:
    """Doanh thu RÒNG phát sinh trong quý (bán trừ trả), có thể âm."""

    industry_code: str
    quarter: int
    is_vat_reduced_20: bool
    revenue: Money


@dataclass(frozen=True, slots=True)
class SettlementIn:
    cogs: Money
    expense_groups: Mapping[str, Money]
    pit_provisional_paid: Money | None
    disaster_reduction: Money = Decimal(0)


@dataclass(frozen=True, slots=True)
class InputsIn:
    through_quarter: int
    revenue: tuple[RevenueBucket, ...]
    settlement: SettlementIn | None = None


@dataclass(frozen=True, slots=True)
class TaxWarning:
    code: str
    severity: Severity
    quarter: int | None
    params: Mapping[str, str] = field(default_factory=dict)


@dataclass(frozen=True, slots=True)
class IndustryLineOut:
    """Dòng hiển thị theo (ngành, cờ giảm VAT). Số TNCN của cả ngành nằm ở dòng đầu
    của ngành (cờ False trước), các dòng còn lại là 0. Số thuế là 0 khi quý không tính được và None với
    dòng ngành lạ (chưa hỗ trợ hoặc thiếu thuế suất GTGT)."""

    industry_code: str
    is_vat_reduced_20: bool
    revenue_cum: int
    revenue_period: int
    vat_cum: int | None
    vat_period: int | None
    pit_taxable_revenue: int | None
    pit_cum: int | None
    pit_period: int | None


@dataclass(frozen=True, slots=True)
class QuarterOut:
    quarter: int
    computed: bool
    revenue_cum: int
    revenue_period: int
    vat_cum: int | None
    vat_period: int | None
    pit_cum: int | None
    pit_period: int | None
    pit_after_reduction_cum: int | None
    pit_after_reduction_period: int | None
    provisional_cum: int | None
    provisional_period: int | None
    provisional_after_reduction_cum: int | None
    provisional_after_reduction_period: int | None
    lines: tuple[IndustryLineOut, ...]
    partial: bool = False  # có doanh thu ngành chưa có số thuế (ngành lạ): số thuế chỉ gồm ngành hỗ trợ


@dataclass(frozen=True, slots=True)
class SettlementOut:
    l09: int
    l10: int
    l10_groups: Mapping[str, int]
    l11: int
    l12: Decimal
    l13: int
    l13a: int
    l14: int
    l15: int | None
    l16: int
    l17: int | None
    l18: int | None
    l19: int | None
    l20: int | None


@dataclass(frozen=True, slots=True)
class TaxResult:
    engine_version: str
    rule_set_code: str
    quarters: tuple[QuarterOut, ...]
    settlement: SettlementOut | None
    warnings: tuple[TaxWarning, ...]
    blocked: bool
