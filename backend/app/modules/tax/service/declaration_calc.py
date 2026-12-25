"""Compute one declaration period without writing (ADR-M11-0001 7.4, spec 5.2): the shared core of preview, DRAFT
save, finalize, amend and the `source_changed` check on read.

Quarter q is computed through quarter q. Annual notice and annual settlement are computed through quarter 4.
Everything comes from the collector, the rule set and the engine; no tax formula lives here.
"""
from __future__ import annotations

import hashlib
import json
import uuid
from dataclasses import dataclass
from datetime import date
from decimal import Decimal
from typing import Any, Optional

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError
from app.db.models.tax import TaxDeclaration, TaxRuleSet
from app.modules.tax.collector import collect_settlement, collect_source_digests
from app.modules.tax.collector.types import SettlementCollection, SettlementManual
from app.modules.tax.engine.codes import ParamCode, PeriodType, PitMethod
from app.modules.tax.engine.compute import compute
from app.modules.tax.engine.periods import QUARTERS_PER_YEAR, due_date, quarter_last_day
from app.modules.tax.engine.types import InputsIn, Severity, TaxResult, TaxWarning
from app.modules.tax.rules.codes import ServiceParamCode
from app.modules.tax.service.codes import TaxErrorCode
from app.modules.tax.service.declaration_result import FORM_CODES, lines_of, result_json, totals_of
from app.modules.tax.service.inputs import TaxContext, check_tax_year, load_context
from app.modules.tax.service.obligations import obligation_of
from app.modules.tax.service.scope import ensure_supported, profit_method_enabled, profit_unsupported
from app.modules.tax.service.warnings import (
    einvoice_warnings, method_warnings, profile_warnings, reconciliation_warnings, settlement_cross_warnings,
    source_warnings,
)


@dataclass(frozen=True, slots=True)
class DeclarationSpec:
    """One period plus the numbers the user types in (only the annual settlement reads them)."""

    tax_year: int
    period_type: PeriodType
    period_no: int
    pit_provisional_paid: Optional[int] = None
    disaster_reduction: int = 0

    @property
    def manual_inputs(self) -> dict[str, Optional[int]]:
        return {"pit_provisional_paid": self.pit_provisional_paid, "disaster_reduction": self.disaster_reduction}

    @property
    def through_quarter(self) -> int:
        return self.period_no if self.period_type == PeriodType.QUARTER else QUARTERS_PER_YEAR

    @property
    def period_last_day(self) -> date:
        """Last calendar day of the period; it can be finalized only after this day (VN time)."""
        if self.period_type == PeriodType.QUARTER:
            return quarter_last_day(self.tax_year, self.period_no)
        return date(self.tax_year, 12, 31)


@dataclass(frozen=True, slots=True)
class Evaluation:
    spec: DeclarationSpec
    ctx: TaxContext
    result: TaxResult
    warnings: list[TaxWarning]
    blocked: bool
    inputs_hash: str
    result_json: dict[str, Any]
    totals: dict[str, Any]
    lines: list[dict[str, Any]]
    rule_set_id: uuid.UUID
    form_code: str
    due_date: date


# Kiểm tra kỳ: quý từ 1 đến 4; thông báo năm và quyết toán có số kỳ bằng 0.
def validate_spec(spec: DeclarationSpec) -> None:
    check_tax_year(spec.tax_year)
    if spec.period_type == PeriodType.QUARTER:
        valid = 1 <= spec.period_no <= QUARTERS_PER_YEAR
    else:
        valid = spec.period_no == 0
    if not valid:
        raise AppError(TaxErrorCode.TAX_PERIOD_INVALID, "Số kỳ không hợp lệ", 400,
                       {"period_type": spec.period_type.value, "period_no": spec.period_no})


# Đổi Decimal sang chuỗi cố định để mã băm không phụ thuộc cách viết số.
def _number(value: Decimal) -> str:
    return format(value.normalize(), "f")


# Gom mọi thứ ảnh hưởng đến kết quả (kỳ, bộ luật, hồ sơ, bucket, dấu vân tay nguồn) để băm.
def _hash_payload(spec: DeclarationSpec, ctx: TaxContext, result: TaxResult, digests: dict[str, str],
                  inputs: InputsIn) -> dict[str, Any]:
    settlement = inputs.settlement
    return {
        "tax_year": spec.tax_year, "period_type": spec.period_type.value, "period_no": spec.period_no,
        "rule_set_code": result.rule_set_code, "engine_version": result.engine_version,
        "profile": {"pit_method": ctx.profile.pit_method, "provisional_mode": ctx.profile.provisional_mode,
                    "vat_reduction_enabled": ctx.profile.vat_reduction_enabled,
                    "pit_reduction_enabled": ctx.profile.pit_reduction_enabled},
        "manual_inputs": spec.manual_inputs, "through_quarter": spec.through_quarter, "digests": digests,
        "buckets": [[b.industry_code, b.quarter, b.is_vat_reduced_20, _number(b.revenue)] for b in inputs.revenue],
        "settlement": None if settlement is None else {
            "cogs": _number(settlement.cogs),
            "groups": {code: _number(amount) for code, amount in sorted(settlement.expense_groups.items())}},
    }


# Mã băm SHA-256 của đầu vào; dữ liệu đổi thì mã đổi, dùng để phát hiện bản nháp đã cũ.
def inputs_hash_of(payload: dict[str, Any]) -> str:
    """SHA-256 (hex, 64 chars) of the canonical JSON: sorted keys, no spaces, Decimal already written as text."""
    canonical = json.dumps(payload, sort_keys=True, separators=(",", ":"), ensure_ascii=False)
    return hashlib.sha256(canonical.encode("utf-8")).hexdigest()


def _not_applicable(reason: str, **details: Any) -> AppError:
    return AppError(TaxErrorCode.TAX_DECLARATION_NOT_APPLICABLE, "Loại tờ khai này không áp dụng cho kỳ hoặc hồ sơ",
                    422, {"reason": reason, **details})


# Dựng lại DeclarationSpec (kỳ và số người dùng nhập) từ tờ khai đã lưu.
def spec_of(row: TaxDeclaration) -> DeclarationSpec:
    """Period and typed-in numbers of a stored declaration (a replay needs the same manual inputs)."""
    manual = (row.result_json or {}).get("manual_inputs") or {}
    return DeclarationSpec(row.tax_year, PeriodType(row.period_type), row.period_no,
                           manual.get("pit_provisional_paid"), manual.get("disaster_reduction") or 0)


async def half_year_notice_revenue(db: AsyncSession, store_id: uuid.UUID, year: int, half: int, today: date) -> list[dict[str, Any]]:
    """Revenue per industry of the first (half 1) or the last (half 2) six months of the year, in the INDUSTRY line
    shape of a declaration. A new household notifies each half separately (Nghị định 68 Điều 9 khoản 1)."""
    ctx = await load_context(db, store_id, year, today, QUARTERS_PER_YEAR)
    result = compute(ctx.profile, ctx.rules, ctx.inputs)

    def cumulative(quarter_index: int) -> dict[str, int]:
        return {line.industry_code: line.revenue_cum or 0 for line in result.quarters[quarter_index].lines}

    first = cumulative(1)                                  # up to the end of June
    last = cumulative(QUARTERS_PER_YEAR - 1)
    revenue = first if half == 1 else {code: last.get(code, 0) - first.get(code, 0) for code in last}
    return [{"line_kind": "INDUSTRY", "industry_code": code, "revenue_cum": value}
            for code, value in revenue.items() if value]


# Cả năm trên 1 tỷ nhưng thuế đã nộp các quý lớn hơn thuế cả năm (nộp thừa) hay không; có thì vẫn được lập
# thông báo năm để đề nghị hoàn.
async def _has_year_surplus(db: AsyncSession, store_id: uuid.UUID, tax_year: int, result: TaxResult) -> bool:
    """True when the submitted quarters of the year paid more than the tax of the whole year. A household above the
    threshold all year may then still file 01/TKN-CNKD to ask for the surplus back (Thông tư 18 Điều 5 khoản 1)."""
    from app.modules.tax.service.declaration_queries import paid_in_quarters   # lazy: that module imports this one
    last = result.quarters[-1]
    paid_vat, paid_pit = await paid_in_quarters(db, store_id, tax_year)
    return paid_vat > (last.vat_cum or 0) or paid_pit > (last.pit_after_reduction_cum or 0)


# Gộp cảnh báo của engine với cảnh báo của service (hồ sơ, hóa đơn điện tử, nguồn dữ liệu, đối soát).
async def _all_warnings(db: AsyncSession, store_id: uuid.UUID, ctx: TaxContext, result: TaxResult,
                        today: date, collected: Optional[SettlementCollection]) -> list[TaxWarning]:
    """Expense warnings exist for the annual settlement only; they reuse the expenses it already collected."""
    obligation = obligation_of(ctx, result, today)
    sources = await source_warnings(db, store_id, ctx, with_expenses=collected is not None, collected=collected)
    return [*result.warnings, *profile_warnings(ctx), *einvoice_warnings(obligation),
            *await method_warnings(db, store_id, ctx), *sources, *settlement_cross_warnings(result, collected),
            *await reconciliation_warnings(db, store_id, ctx, today)]


async def _collect_settlement_inputs(
    db: AsyncSession, store_id: uuid.UUID, spec: DeclarationSpec, ctx: TaxContext,
) -> tuple[InputsIn, SettlementCollection]:
    if ctx.profile.pit_method != PitMethod.PROFIT_BASED:
        raise _not_applicable("NOT_PROFIT_BASED", pit_method=ctx.profile.pit_method)
    paid = None if spec.pit_provisional_paid is None else Decimal(spec.pit_provisional_paid)
    collected = await collect_settlement(
        db, store_id, spec.tax_year, ctx.rules.params[ServiceParamCode.NONCASH_PAYMENT_MIN],
        SettlementManual(paid, Decimal(spec.disaster_reduction)))
    inputs = InputsIn(through_quarter=ctx.inputs.through_quarter, revenue=ctx.inputs.revenue,
                      settlement=collected.settlement)
    return inputs, collected


# Tìm id bộ luật theo mã để lưu vào tờ khai.
async def _rule_set_id(db: AsyncSession, code: str) -> uuid.UUID:
    rule_set_id = await db.scalar(select(TaxRuleSet.id).where(TaxRuleSet.code == code))
    if rule_set_id is None:  # the engine named a rule set that is not stored: a server data problem, never a client one
        raise AppError(TaxErrorCode.TAX_RULE_SET_MISSING, "Không tìm thấy bộ luật thuế đã dùng để tính", 500,
                       {"rule_set_code": code})
    return rule_set_id


# Tính một tờ khai nhưng chưa ghi gì: gom đầu vào, gọi engine, gộp cảnh báo, tính mã băm và đổi kết quả
# thành số tờ khai. Dùng cho xem trước, và là bước đầu của save_draft và finalize.
async def evaluate(db: AsyncSession, store_id: uuid.UUID, spec: DeclarationSpec, today: date) -> Evaluation:
    """Read-only. 422 TAX_DECLARATION_NOT_APPLICABLE when the form does not fit the profile or the revenue."""
    validate_spec(spec)
    if spec.period_type == PeriodType.ANNUAL_SETTLEMENT and not profit_method_enabled():
        raise profit_unsupported(spec.tax_year)  # the 02/CNKD-TNCN-QTT settlement exists only for PROFIT_BASED
    ctx = await load_context(db, store_id, spec.tax_year, today, spec.through_quarter)
    await ensure_supported(db, store_id, ctx)
    inputs, collected = ctx.inputs, None
    if spec.period_type == PeriodType.ANNUAL_SETTLEMENT:
        inputs, collected = await _collect_settlement_inputs(db, store_id, spec, ctx)
    result = compute(ctx.profile, ctx.rules, inputs)
    exempt = ctx.rules.params[ParamCode.EXEMPT_THRESHOLD]
    if (spec.period_type == PeriodType.ANNUAL_NOTICE and result.quarters[-1].revenue_cum > exempt
            and not await _has_year_surplus(db, store_id, spec.tax_year, result)):
        raise _not_applicable("REVENUE_ABOVE_EXEMPT", revenue=result.quarters[-1].revenue_cum, threshold=int(exempt))
    warnings = await _all_warnings(db, store_id, ctx, result, today, collected)
    blocked = any(w.severity == Severity.BLOCKING for w in warnings)
    digests = await collect_source_digests(
        db, store_id, spec.tax_year, spec.through_quarter,
        with_expenses=spec.period_type == PeriodType.ANNUAL_SETTLEMENT,
        with_einvoices=ctx.profile.vat_reduction_enabled)
    return Evaluation(
        spec=spec, ctx=ctx, result=result, warnings=warnings, blocked=blocked,
        inputs_hash=inputs_hash_of(_hash_payload(spec, ctx, result, digests, inputs)),
        result_json=result_json(result, warnings, pit_method=ctx.profile.pit_method,
                                provisional_mode=ctx.profile.provisional_mode, through_quarter=spec.through_quarter,
                                manual_inputs=spec.manual_inputs, blocked=blocked),
        totals=totals_of(result, spec.period_type, ctx.profile.pit_method), lines=lines_of(result, spec.period_type),
        rule_set_id=await _rule_set_id(db, result.rule_set_code), form_code=FORM_CODES[spec.period_type],
        due_date=due_date(spec.tax_year, spec.period_type, spec.period_no))
