"""Schema M11 (snake_case; tiền là số nguyên)."""
from __future__ import annotations

import uuid
from datetime import date, datetime
from decimal import Decimal
from typing import Annotated, Any, Optional

from pydantic import AfterValidator, AwareDatetime, BaseModel, ConfigDict, Field, StrictBool, StrictInt

from app.core.errors import validation_error
from app.core.limits import MAX_MONEY_VND
from app.core.text import clean_text
from app.db.enum import DeclarationStatus
from app.modules.tax.engine.codes import PeriodType, PitMethod, ProvisionalMode
from app.modules.tax.service.codes import (
    EinvoiceObligation, MethodSource, PriorRevenueSource, RevenueGroup, ScopeReason, ScopeStatus,
)
from app.modules.tax.service.declaration_calc import DeclarationSpec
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


class ScopeFields(BaseModel):
    """Scope of the year while PROFIT_BASED is off; shared by the profile and summary views."""

    scope_status: ScopeStatus
    scope_reason: Optional[ScopeReason]  # set when out of scope (FORCED_OVER_3B, LOCKED, STORED_PROFIT_BASED)
    available_types: list[PeriodType]  # declaration types the client may offer (settlement hidden while PROFIT_BASED is off)


class ProfileOut(ScopeFields):
    tax_year: int
    exists: bool
    pit_method: PitMethod
    method_locked_until_year: Optional[int]
    method_source: MethodSource
    prior_year_revenue: Optional[int]
    prior_year_revenue_effective: Optional[int]
    prior_year_revenue_source: PriorRevenueSource
    prior_year_revenue_system: Optional[int] = None  # the system's own figure; the amount in use is the larger of it and the manual one
    business_start_date: Optional[date]
    location_code: Optional[str]
    provisional_mode: ProvisionalMode
    vat_reduction_enabled: bool
    pit_reduction_enabled: bool
    einvoice_status: EinvoiceObligation
    einvoice_deadline: Optional[date]
    warnings: list[WarningOut]
    profit_method_enabled: bool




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
    total_cum: Optional[int]  # vat_cum + pit_cum; null when neither is computed
    total_period: Optional[int]  # vat_period + pit_period; null when neither is computed


class UnsupportedProductOut(BaseModel):
    product_id: uuid.UUID
    name: str
    industry_code: str


class SummaryOut(ScopeFields):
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
    profit_method_enabled: bool
    current_quarter: QuarterEstimateOut
    quarters: list[QuarterEstimateOut]
    einvoice_status: EinvoiceObligation
    einvoice_deadline: Optional[date]
    blocked: bool
    warnings: list[WarningOut]
    unsupported_products: list[UnsupportedProductOut]


# ---------------------------------------------------------------------------
# S5: declarations (preview, DRAFT, finalize, amend, submitted)
# ---------------------------------------------------------------------------
INPUTS_HASH_PATTERN = r"^[0-9a-f]{64}$"
SUBMISSION_REF_MAX = 100


def _submission_ref(value: str) -> str:
    out = clean_text(value)
    if out is None or len(out) > SUBMISSION_REF_MAX:
        raise ValueError(f"1 to {SUBMISSION_REF_MAX} characters")
    return out


class ManualInputsIn(BaseModel):
    """Numbers typed in by the user: only the annual settlement reads them ([15] already paid, [16] disaster relief)."""
    model_config = ConfigDict(extra="forbid")

    pit_provisional_paid: Optional[Annotated[StrictInt, Field(ge=0, le=MAX_MONEY_VND)]] = None
    disaster_reduction: Annotated[StrictInt, Field(ge=0, le=MAX_MONEY_VND)] = 0


class DeclarationRequest(BaseModel):
    """Body of preview and of create/recompute DRAFT. `store_id` is never accepted (extra=forbid)."""
    model_config = ConfigDict(extra="forbid")

    tax_year: StrictInt
    period_type: PeriodType
    period_no: StrictInt = 0
    manual_inputs: Optional[ManualInputsIn] = None

    def to_spec(self) -> DeclarationSpec:
        manual = self.manual_inputs or ManualInputsIn()
        if self.period_type != PeriodType.ANNUAL_SETTLEMENT and (
                manual.pit_provisional_paid is not None or manual.disaster_reduction != 0):
            raise validation_error("manual_inputs", "only ANNUAL_SETTLEMENT accepts manual inputs")
        return DeclarationSpec(self.tax_year, self.period_type, self.period_no, manual.pit_provisional_paid,
                               manual.disaster_reduction)


class FinalizeRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    inputs_hash: Annotated[str, Field(pattern=INPUTS_HASH_PATTERN)]


class SubmittedRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    submitted_at: AwareDatetime
    submission_ref: Annotated[str, AfterValidator(_submission_ref)]


class ManualInputsOut(BaseModel):
    pit_provisional_paid: Optional[int]
    disaster_reduction: int


class DeclarationLineOut(BaseModel):
    line_kind: str
    industry_code: Optional[str]
    is_vat_reduced_20: Optional[bool]
    revenue_cum: Optional[int]
    revenue_period: Optional[int]
    vat_cum: Optional[int]
    vat_period: Optional[int]
    pit_taxable_revenue: Optional[int]
    pit_cum: Optional[int]
    pit_period: Optional[int]
    expense_group: Optional[str]
    expense_amount: Optional[int]


class DeclarationItemOut(BaseModel):
    id: Optional[uuid.UUID]
    tax_year: int
    period_type: PeriodType
    period_no: int
    form_code: str
    amendment_no: Optional[int]
    supersedes_id: Optional[uuid.UUID]
    status: Optional[DeclarationStatus]
    due_date: date
    finalized_at: Optional[datetime]
    submitted_at: Optional[datetime]
    submission_ref: Optional[str]
    inputs_hash: str
    revenue_total: int
    vat_payable: int
    pit_payable: int
    total_payable: Optional[int]  # vat_payable + pit_payable (VND); null when `payable_known` is false
    payable_known: bool = True  # false: the quarter is partial or not computed, so the payable figures are not a total
    pit_reduction_amount: int
    deductible_total: Optional[int]
    pit_provisional_suggested: Optional[int]
    pit_provisional_paid: Optional[int]
    pit_overpaid: Optional[int]
    is_latest: Optional[bool] = None   # highest amendment_no of the period; null in a preview
    is_overdue: Optional[bool] = None  # latest version, not SUBMITTED and past due_date (Vietnam time); null in a preview


class DeclarationOut(DeclarationItemOut):
    """Detail, and also the preview (then `id`, `status`, `amendment_no` are null and `period_ended` is set).
    `result` holds `quarters` (engine `QuarterOut`, money as int) and `settlement` (engine `SettlementOut`, `l12` as
    text); `source_changed` is only set for FINALIZED and SUBMITTED."""
    rule_set_code: str
    engine_version: str
    pit_method: PitMethod
    provisional_mode: ProvisionalMode
    through_quarter: int
    manual_inputs: ManualInputsOut
    blocked: bool
    warnings: list[WarningOut]
    result: dict[str, Any]
    lines: list[DeclarationLineOut]
    source_changed: Optional[bool]
    period_ended: Optional[bool]


class DeclarationPage(BaseModel):
    items: list[DeclarationItemOut]
    next_cursor: Optional[str]
