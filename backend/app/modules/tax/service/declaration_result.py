"""Turn an engine `TaxResult` into what a declaration stores: `result_json`, the total columns and the detail lines.

Pure functions (no DB, no clock). Money stays an int; the only Decimal in a result is the profit rate `l12`, written
as a string so JSONB never holds a float.
"""
from __future__ import annotations

from dataclasses import asdict
from decimal import Decimal
from typing import Any, Optional

from app.db.enum import DeclarationStatus
from app.modules.tax.engine.codes import PeriodType, PitMethod
from app.modules.tax.engine.types import QuarterOut, TaxResult, TaxWarning

# Statuses that freeze the figures of a period (a closed declaration cannot be edited, only amended).
CLOSED_STATUSES = (DeclarationStatus.FINALIZED.value, DeclarationStatus.SUBMITTED.value)
# Names of the money total columns of `tax_declarations`, shared by the writer and the reader.
TOTAL_COLUMNS = ("revenue_total", "vat_payable", "pit_payable", "pit_reduction_amount", "deductible_total",
                 "pit_provisional_suggested", "pit_provisional_paid", "pit_overpaid")


# Tổng thuế phải nộp = GTGT + TNCN; None khi chưa biết cả hai.
def payable_total(vat: Optional[int], pit: Optional[int]) -> Optional[int]:
    """VAT + PIT payable in VND; None only when neither is known (a quarter that could not be computed)."""
    return None if vat is None and pit is None else (vat or 0) + (pit or 0)


FORM_CODES = {
    PeriodType.QUARTER: "01/CNKD",
    PeriodType.ANNUAL_NOTICE: "01/TKN-CNKD",
    PeriodType.ANNUAL_SETTLEMENT: "02/CNKD-TNCN-QTT",
}


# Đổi Decimal sang chuỗi để lưu JSON không mất chữ số.
def _jsonable(value: Any) -> Any:
    if isinstance(value, Decimal):
        return str(value)
    if isinstance(value, dict):
        return {key: _jsonable(item) for key, item in value.items()}
    if isinstance(value, (list, tuple)):
        return [_jsonable(item) for item in value]
    return value


# Đổi một cảnh báo sang dạng JSON.
def warning_json(warning: TaxWarning) -> dict[str, Any]:
    return {"code": str(warning.code), "severity": str(warning.severity), "quarter": warning.quarter,
            "params": dict(warning.params)}


# Toàn bộ kết quả của engine ở dạng JSON, kèm ngữ cảnh để dựng lại tờ khai sau này.
def result_json(
    result: TaxResult, warnings: list[TaxWarning], *, pit_method: str, provisional_mode: str, through_quarter: int,
    manual_inputs: dict[str, Optional[int]], blocked: bool,
) -> dict[str, Any]:
    """Whole result plus the context needed to replay it (ADR 3.3 `result_json`)."""
    return {
        "engine_version": result.engine_version, "rule_set_code": result.rule_set_code,
        "through_quarter": through_quarter, "pit_method": str(pit_method), "provisional_mode": str(provisional_mode),
        "manual_inputs": manual_inputs, "blocked": blocked,
        "quarters": _jsonable([asdict(q) for q in result.quarters]),
        "settlement": None if result.settlement is None else _jsonable(asdict(result.settlement)),
        "warnings": [warning_json(w) for w in warnings],
    }


# Số thuế đã được giảm 30% tính lũy kế (số trước giảm trừ số sau giảm).
def _reduction_cum(quarter: Optional[QuarterOut], percent: bool) -> int:
    """Cumulative amount removed by the 30% reduction (0 when not computed)."""
    if quarter is None:
        return 0
    before, after = ((quarter.pit_cum, quarter.pit_after_reduction_cum) if percent
                     else (quarter.provisional_cum, quarter.provisional_after_reduction_cum))
    return 0 if before is None or after is None else before - after


# Các cột tổng của tờ khai quý: số của riêng quý đó (lấy từ số kỳ, không phải lũy kế).
def _quarter_totals(result: TaxResult, pit_method: str) -> dict[str, Any]:
    """QUARTER: this quarter's own figures (ADR 3.3); a quarter that cannot be computed stores 0."""
    last = result.quarters[-1]
    previous = result.quarters[-2] if len(result.quarters) > 1 else None
    percent = pit_method == PitMethod.REVENUE_PERCENT
    pit_period = last.pit_after_reduction_period if percent else last.provisional_after_reduction_period
    return {
        "revenue_total": last.revenue_period, "vat_payable": last.vat_period or 0, "pit_payable": pit_period or 0,
        "pit_reduction_amount": _reduction_cum(last, percent) - _reduction_cum(previous, percent),
        "pit_provisional_suggested": None if percent else last.provisional_after_reduction_period,
    }


# Giá trị các cột tổng của TaxDeclaration theo loại kỳ.
def totals_of(result: TaxResult, period_type: PeriodType, pit_method: str) -> dict[str, Any]:
    """Values of the `tax_declarations` total columns (the keys are the column names)."""
    base: dict[str, Any] = {
        "revenue_total": 0, "vat_payable": 0, "pit_payable": 0, "pit_reduction_amount": 0, "deductible_total": None,
        "pit_provisional_suggested": None, "pit_provisional_paid": None, "pit_overpaid": None,
    }
    if period_type == PeriodType.QUARTER:
        return {**base, **_quarter_totals(result, pit_method)}
    last = result.quarters[-1]
    base["revenue_total"] = last.revenue_cum
    if period_type == PeriodType.ANNUAL_NOTICE and pit_method == PitMethod.REVENUE_PERCENT:
        # Tax of the whole year (zero while the year stays within the exempt threshold): section A of the notice needs
        # it when a household above the threshold asks for the surplus of its quarterly payments back.
        base["vat_payable"], base["pit_payable"] = last.vat_cum or 0, last.pit_after_reduction_cum or 0
    settlement = result.settlement
    if period_type == PeriodType.ANNUAL_SETTLEMENT and settlement is not None:
        base.update(revenue_total=settlement.l09, pit_payable=settlement.l19 or 0, deductible_total=settlement.l10,
                    pit_reduction_amount=settlement.l13a, pit_provisional_paid=settlement.l15,
                    pit_overpaid=settlement.l20)
    return base


# Các dòng chi tiết theo ngành của quý cuối; khi lưu trở thành TaxDeclarationLine.
def lines_of(result: TaxResult, period_type: PeriodType) -> list[dict[str, Any]]:
    """Detail rows: industry lines of the last quarter, plus the six expense groups of an annual settlement."""
    rows: list[dict[str, Any]] = [
        {"line_kind": "INDUSTRY", "industry_code": line.industry_code, "is_vat_reduced_20": line.is_vat_reduced_20,
         "revenue_cum": line.revenue_cum, "revenue_period": line.revenue_period, "vat_cum": line.vat_cum,
         "vat_period": line.vat_period, "pit_taxable_revenue": line.pit_taxable_revenue, "pit_cum": line.pit_cum,
         "pit_period": line.pit_period}
        for line in result.quarters[-1].lines
    ]
    if period_type == PeriodType.ANNUAL_SETTLEMENT and result.settlement is not None:
        rows += [{"line_kind": "EXPENSE_GROUP", "expense_group": group, "expense_amount": amount}
                 for group, amount in result.settlement.l10_groups.items()]
    return rows
