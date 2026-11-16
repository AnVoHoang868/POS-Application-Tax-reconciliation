"""Nạp bộ luật HKD_2026_V1 từ hằng số (ADR-M11-0001 4.2). Chỉ dùng cho test và cài mới từ models.

Môi trường nâng cấp bằng migration `m7c9e1a3b5d7` đã có dữ liệu này; hàm bỏ qua nếu `code` đã tồn tại.
"""
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.db.models.tax import TaxIndustryRate, TaxReductionProgram, TaxRuleParameter, TaxRuleSet
from app.modules.tax.rules import hkd_2026_v1 as seed


async def seed_tax_rule_sets(db: AsyncSession) -> None:
    existing = await db.scalar(select(TaxRuleSet.id).where(TaxRuleSet.code == seed.RULE_SET_CODE))
    if existing is not None:
        return
    rule_set = TaxRuleSet(
        id=seed.RULE_SET_ID, code=seed.RULE_SET_CODE, effective_from=seed.EFFECTIVE_FROM, effective_to=seed.EFFECTIVE_TO,
        status=str(seed.STATUS), return_period_mode=str(seed.RETURN_PERIOD_MODE), note=seed.NOTE,
        industry_rates=[
            TaxIndustryRate(
                industry_code=str(r.industry_code), name=r.name, vat_rate=r.vat_rate, pit_rate=r.pit_rate,
                vat_source_ref=r.vat_source_ref, pit_source_ref=r.pit_source_ref,
                verification=str(r.verification), supported_v1=r.supported_v1,
            )
            for r in seed.RATES
        ],
        parameters=[
            TaxRuleParameter(code=str(p.code), value=p.value, unit=str(p.unit),
                             source_ref=p.source_ref, verification=str(p.verification))
            for p in seed.PARAMS
        ],
        reduction_programs=[
            TaxReductionProgram(
                code=str(g.code), rate=g.rate, valid_from=g.valid_from, valid_to=g.valid_to,
                enabled_default=g.enabled_default, conditions_json=dict(g.conditions),
                source_ref=g.source_ref, verification=str(g.verification),
            )
            for g in seed.PROGRAMS
        ],
    )
    db.add(rule_set)
    await db.commit()
