"""Truy vấn bộ luật từ CSDL và dựng đầu vào cho engine (ADR-M11-0001 3.1, 5.1).

Chỉ đọc và ánh xạ sang kiểu của engine, không có nghiệp vụ; dạng trả cho API nằm ở `api/presenters.py`.
Engine không import file này.
"""
from __future__ import annotations

import logging
from datetime import date

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.orm import selectinload

from app.core.errors import AppError
from app.db.models.tax import TaxRuleSet
from app.modules.tax.engine.types import IndustryRateIn, ReductionIn, RuleSetIn
from app.modules.tax.rules.codes import RuleSetStatus

logger = logging.getLogger(__name__)


async def find_active_rule_set(db: AsyncSession, on_date: date) -> TaxRuleSet | None:
    """Bản ACTIVE có khoảng hiệu lực chứa `on_date`; None nếu không có. Từ 2 bản trở lên là lỗi cấu hình (500)."""
    stmt = (
        select(TaxRuleSet)
        .where(
            TaxRuleSet.status == RuleSetStatus.ACTIVE.value,
            TaxRuleSet.effective_from <= on_date,
            (TaxRuleSet.effective_to.is_(None)) | (TaxRuleSet.effective_to >= on_date),
        )
        .options(
            selectinload(TaxRuleSet.industry_rates),
            selectinload(TaxRuleSet.parameters),
            selectinload(TaxRuleSet.reduction_programs),
        )
    )
    rows = list((await db.scalars(stmt)).all())
    if len(rows) > 1:
        logger.error("tax rule sets overlap: %d ACTIVE rule sets contain %s", len(rows), on_date.isoformat())
        raise AppError("TAX_RULE_SET_AMBIGUOUS", "Cấu hình bộ luật thuế không hợp lệ", 500)
    return rows[0] if rows else None


def to_rule_set_in(rule_set: TaxRuleSet) -> RuleSetIn:
    return RuleSetIn(
        code=rule_set.code,
        rates={
            r.industry_code: IndustryRateIn(r.industry_code, r.vat_rate, r.pit_rate, r.supported_v1)
            for r in rule_set.industry_rates
        },
        params={p.code: p.value for p in rule_set.parameters},
        reductions={
            g.code: ReductionIn(g.code, g.rate, g.valid_from, g.valid_to) for g in rule_set.reduction_programs
        },
    )


async def load_rule_set(db: AsyncSession, on_date: date) -> RuleSetIn:
    """Cho service nội bộ (ngày do hệ thống tính): không có bộ luật là lỗi cấu hình, 500 `TAX_RULE_SET_MISSING`."""
    rule_set = await find_active_rule_set(db, on_date)
    if rule_set is None:
        logger.error("no ACTIVE tax rule set contains %s", on_date.isoformat())
        raise AppError("TAX_RULE_SET_MISSING", "Cấu hình bộ luật thuế không hợp lệ", 500)
    return to_rule_set_in(rule_set)
