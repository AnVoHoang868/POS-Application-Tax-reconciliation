"""Schema M11 (snake_case; tiền là số nguyên)."""
from __future__ import annotations

import uuid
from datetime import date
from decimal import Decimal
from typing import Annotated, Any, Optional

from pydantic import AfterValidator, BaseModel, ConfigDict, Field, StrictBool, StrictInt

from app.core.limits import MAX_MONEY_VND
from app.core.text import clean_text
from app.modules.tax.engine.codes import PitMethod, ProvisionalMode
from app.modules.tax.service.codes import EinvoiceObligation, MethodSource, PriorRevenueSource, RevenueGroup
from app.modules.tax.service.defaults import (
    DEFAULT_PIT_REDUCTION_ENABLED, DEFAULT_PROVISIONAL_MODE, DEFAULT_VAT_REDUCTION_ENABLED,
)

LOCATION_CODE_MAX = 20


def _location_code(value: Optional[str]) -> Optional[str]:
    out = clean_text(value)
    if out is not None and len(out) > LOCATION_CODE_MAX:
        raise ValueError(f"max {LOCATION_CODE_MAX} characters")
    return out


class IndustryRateOut(BaseModel):
    industry_code: str
    name: str
    vat_rate: Optional[Decimal]
    pit_rate: Decimal
    vat_source_ref: Optional[str]
    pit_source_ref: Optional[str]
    verification: str
    supported_v1: bool


class RuleParameterOut(BaseModel):
    code: str
    value: int | Decimal
    unit: str
    source_ref: str
    verification: str


class ReductionProgramOut(BaseModel):
    code: str
    rate: Decimal
    valid_from: date
    valid_to: date
    enabled_default: bool
    conditions: dict[str, Any]
    source_ref: str
    verification: str


class RuleSetOut(BaseModel):
    code: str
    effective_from: date
    effective_to: Optional[date]
    status: str
    return_period_mode: str
    note: Optional[str]
    industries: list[IndustryRateOut]
    parameters: list[RuleParameterOut]
    reduction_programs: list[ReductionProgramOut]


# ---------------------------------------------------------------------------
# S4: hồ sơ thuế theo năm và tổng quan năm
# ---------------------------------------------------------------------------
class ProfileUpdateRequest(BaseModel):
    """PUT hồ sơ: thay toàn bộ, trường vắng nhận mặc định. `store_id`, `tax_year` không nhận từ thân (extra=forbid)."""
    model_config = ConfigDict(extra="forbid")

    pit_method: PitMethod
    prior_year_revenue: Optional[Annotated[StrictInt, Field(ge=0, le=MAX_MONEY_VND)]] = None
    business_start_date: Optional[date] = None
    location_code: Annotated[Optional[str], AfterValidator(_location_code)] = None
    provisional_mode: ProvisionalMode = DEFAULT_PROVISIONAL_MODE
    vat_reduction_enabled: StrictBool = DEFAULT_VAT_REDUCTION_ENABLED
    pit_reduction_enabled: StrictBool = DEFAULT_PIT_REDUCTION_ENABLED


class WarningOut(BaseModel):
    code: str
    severity: str
    quarter: Optional[int]
    params: dict[str, str]


class ProfileOut(BaseModel):
    tax_year: int
    exists: bool
    pit_method: PitMethod
    method_locked_until_year: Optional[int]
    method_source: MethodSource
    prior_year_revenue: Optional[int]
    prior_year_revenue_effective: Optional[int]
    prior_year_revenue_source: PriorRevenueSource
    business_start_date: Optional[date]
    location_code: Optional[str]
    provisional_mode: ProvisionalMode
    vat_reduction_enabled: bool
    pit_reduction_enabled: bool
    einvoice_status: EinvoiceObligation
    einvoice_deadline: Optional[date]
    warnings: list[WarningOut]




class QuarterEstimateOut(BaseModel):
    quarter: int
    computed: bool
    partial: bool
    revenue_cum: int
    revenue_period: int
    vat_cum: Optional[int]
    vat_period: Optional[int]
    pit_before_reduction_cum: Optional[int]
    pit_cum: Optional[int]
    pit_period: Optional[int]


class UnsupportedProductOut(BaseModel):
    product_id: uuid.UUID
    name: str
    industry_code: str


class SummaryOut(BaseModel):
    tax_year: int
    as_of_date: date
    through_quarter: int
    rule_set_code: str
    engine_version: str
    revenue_cumulative: int
    exempt_threshold: int
    pct_method_max: int
    exempt_ratio: Decimal
    pct_max_ratio: Decimal
    revenue_group: RevenueGroup
    pit_method: PitMethod
    profile_exists: bool
    current_quarter: QuarterEstimateOut
    quarters: list[QuarterEstimateOut]
    einvoice_status: EinvoiceObligation
    einvoice_deadline: Optional[date]
    blocked: bool
    warnings: list[WarningOut]
    unsupported_products: list[UnsupportedProductOut]
