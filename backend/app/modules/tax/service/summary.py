"""Tổng quan thuế của một năm (`GET /tax/summary`, ADR 7.3): doanh thu lũy kế, tỷ lệ so mốc 1 tỷ và 3 tỷ, thuế ước
tính từng quý theo engine, nhóm hiện tại, nghĩa vụ hóa đơn điện tử và cảnh báo.

Chỉ đọc; mọi truy vấn lọc theo `store_id`. Quý nào không tính được (vượt 3 tỷ, ngành ngoài phạm vi) thì số thuế là
None, không đoán số. Ngành ngoài DISTRIBUTION vẫn ra tổng quan nháp kèm cảnh báo BLOCKING và danh sách sản phẩm.
"""
from __future__ import annotations

import uuid
from datetime import date
from decimal import Decimal
from typing import Any, Optional

from sqlalchemy.ext.asyncio import AsyncSession

from app.modules.tax.collector import collect_products_in_industries
from app.modules.tax.engine.codes import ParamCode, PitMethod, WarningCode
from app.modules.tax.engine.compute import compute
from app.modules.tax.engine.types import QuarterOut, TaxResult
from app.modules.tax.service.codes import RevenueGroup
from app.modules.tax.service.inputs import TaxContext, load_context
from app.modules.tax.service.method_check import method_requirement
from app.modules.tax.service.obligations import obligation_of
from app.modules.tax.service.scope import profit_method_enabled, scope_of
from app.modules.tax.service.warnings import (
    einvoice_warnings, method_warnings, profile_warnings, source_warnings, warning_view,
)

_RATIO_STEP = Decimal("0.0001")


def _ratio(amount: int, threshold: Decimal) -> Decimal:
    return (Decimal(amount) / threshold).quantize(_RATIO_STEP)


def _group(revenue: int, exempt: Decimal, pct_max: Decimal) -> RevenueGroup:
    if revenue > pct_max:
        return RevenueGroup.OVER_PCT_MAX
    return RevenueGroup.ABOVE_EXEMPT if revenue > exempt else RevenueGroup.UP_TO_EXEMPT


def _sum(vat: Optional[int], pit: Optional[int]) -> Optional[int]:
    return None if vat is None and pit is None else (vat or 0) + (pit or 0)


def _quarter_view(quarter: QuarterOut, method: str) -> dict[str, Any]:
    """`pit_*` là ước tính SAU giảm của phương pháp đang dùng (tạm nộp khi PROFIT_BASED); `total_*` = VAT + TNCN."""
    percent = method == PitMethod.REVENUE_PERCENT
    view = {
        "quarter": quarter.quarter, "computed": quarter.computed, "partial": quarter.partial,
        "revenue_cum": quarter.revenue_cum, "revenue_period": quarter.revenue_period,
        "vat_cum": quarter.vat_cum, "vat_period": quarter.vat_period,
        "pit_before_reduction_cum": quarter.pit_cum if percent else quarter.provisional_cum,
        "pit_cum": quarter.pit_after_reduction_cum if percent else quarter.provisional_after_reduction_cum,
        "pit_period": quarter.pit_after_reduction_period if percent else quarter.provisional_after_reduction_period,
    }
    view["total_cum"] = _sum(view["vat_cum"], view["pit_cum"])
    view["total_period"] = _sum(view["vat_period"], view["pit_period"])
    return view


async def unsupported_products_of(
    db: AsyncSession, store_id: uuid.UUID, ctx: TaxContext, result: TaxResult,
) -> list[dict[str, Any]]:
    industries = {w.params["industry_code"] for w in result.warnings if w.code == WarningCode.UNSUPPORTED_INDUSTRY}
    products = await collect_products_in_industries(db, store_id, ctx.tax_year, ctx.through_quarter, industries)
    return [{"product_id": p.product_id, "name": p.name, "industry_code": p.industry_code} for p in products]


def _headline(ctx: TaxContext, result: TaxResult) -> dict[str, Any]:
    exempt, pct_max = ctx.rules.params[ParamCode.EXEMPT_THRESHOLD], ctx.rules.params[ParamCode.PCT_METHOD_MAX]
    revenue = result.quarters[-1].revenue_cum
    return {
        "revenue_cumulative": revenue,
        "exempt_threshold": int(exempt), "pct_method_max": int(pct_max),
        "exempt_ratio": _ratio(revenue, exempt), "pct_max_ratio": _ratio(revenue, pct_max),
        "revenue_group": _group(revenue, exempt, pct_max),
    }


async def build_summary(db: AsyncSession, store_id: uuid.UUID, year: int, today: date) -> dict[str, Any]:
    ctx = await load_context(db, store_id, year, today)
    result = compute(ctx.profile, ctx.rules, ctx.inputs)
    obligation = obligation_of(ctx, result, today)
    warnings = [*result.warnings, *profile_warnings(ctx), *einvoice_warnings(obligation),
                *await method_warnings(db, store_id, ctx), *await source_warnings(db, store_id, ctx)]
    quarters = [_quarter_view(q, ctx.profile.pit_method) for q in result.quarters]
    return {
        "tax_year": year, "as_of_date": today, "through_quarter": ctx.through_quarter,
        "rule_set_code": result.rule_set_code, "engine_version": result.engine_version,
        **_headline(ctx, result),
        "pit_method": ctx.profile.pit_method, "profile_exists": ctx.profile_row is not None,
        "profit_method_enabled": profit_method_enabled(),
        **scope_of(ctx.profile_row, await method_requirement(db, store_id, year, ctx.profile_row, ctx.prior.amount)),
        "current_quarter": quarters[-1], "quarters": quarters,
        "einvoice_status": obligation.status, "einvoice_deadline": obligation.deadline,
        "blocked": result.blocked, "warnings": [warning_view(w) for w in warnings],
        "unsupported_products": await unsupported_products_of(db, store_id, ctx, result),
    }
