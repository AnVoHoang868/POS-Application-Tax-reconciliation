"""Bộ luật HKD_2026_V1 khớp từng giá trị bảng 3.2, 3.7 của spec m11 và ADR 3.1 (bảng tra viết tay ở rule_expectations)."""
import importlib.util
import uuid
from datetime import date
from decimal import Decimal
from pathlib import Path

import pytest
from sqlalchemy import select

from app.db.models.tax import TaxCategory, TaxIndustryRate, TaxReductionProgram, TaxRuleParameter, TaxRuleSet
from app.db.seeders.tax_rules import seed_tax_rule_sets
from app.modules.tax.api.presenters import to_rule_set_view
from app.modules.tax.rules import hkd_2026_v1 as seed
from app.modules.tax.rules.repository import find_active_rule_set
from tests.tax.rule_expectations import (
    CATEGORY_INDUSTRY, EXPECTED_REFS, PIT_SOURCE_REF, PROGRAM_REFS, RULE_SET_ID, SPEC_PARAMS, SPEC_RATES,
    refs_of_view,
)

D = Decimal
HKD = TaxRuleSet.code == "HKD_2026_V1"
MIGRATION = Path(__file__).resolve().parents[2] / "migrations" / "versions" / "m7c9e1a3b5d7_m11_tax_rules.py"


def test_seed_constants_match_spec_table_3_2():
    assert {r.industry_code: (r.vat_rate, r.pit_rate, r.supported_v1) for r in seed.RATES} == SPEC_RATES
    assert all(r.verification == "N" and r.pit_source_ref == PIT_SOURCE_REF for r in seed.RATES)
    assert all((r.vat_source_ref is None) == (r.vat_rate is None) for r in seed.RATES)


def test_seed_constants_match_thresholds_and_programs():
    assert {p.code: (p.value, p.unit) for p in seed.PARAMS} == SPEC_PARAMS
    assert {p.code for p in seed.PARAMS if p.verification == "A"} == {"WARN_RATIO"}
    programs = {p.code: p for p in seed.PROGRAMS}
    pit, vat = programs["PIT_REDUCTION_30"], programs["VAT_REDUCTION_20"]
    assert (pit.rate, pit.valid_from, pit.valid_to, pit.enabled_default) == (
        D("0.30"), date(2026, 10, 29), date(2027, 12, 31), True)
    assert (vat.rate, vat.valid_from, vat.valid_to, vat.enabled_default) == (
        D("0.20"), date(2025, 7, 1), date(2026, 12, 31), False)


def test_seed_constants_match_source_refs_and_conditions():
    assert {r.industry_code: r.vat_source_ref for r in seed.RATES} == EXPECTED_REFS[0]
    assert {r.industry_code: r.pit_source_ref for r in seed.RATES} == EXPECTED_REFS[1]
    assert {p.code: p.source_ref for p in seed.PARAMS} == EXPECTED_REFS[2]
    assert {g.code: (g.source_ref, g.conditions) for g in seed.PROGRAMS} == PROGRAM_REFS


def test_rule_set_id_is_the_same_in_seed_and_migration():
    spec = importlib.util.spec_from_file_location("m7c9e1a3b5d7_for_test", MIGRATION)
    migration = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(migration)
    assert seed.RULE_SET_ID == uuid.UUID(migration.RULE_SET_ID) == uuid.UUID(RULE_SET_ID)


async def test_seeded_rule_set_header(db_session):
    rule_set = await db_session.scalar(select(TaxRuleSet).where(HKD))
    assert rule_set.id == uuid.UUID(RULE_SET_ID)
    assert (rule_set.effective_from, rule_set.effective_to) == (date(2026, 1, 1), None)
    assert (rule_set.status, rule_set.return_period_mode) == ("ACTIVE", "RETURN_DATE")


async def test_seeded_industry_rates_match_spec(db_session):
    rows = (await db_session.scalars(select(TaxIndustryRate).join(TaxRuleSet).where(HKD))).all()
    assert {r.industry_code: (r.vat_rate, r.pit_rate, r.supported_v1) for r in rows} == SPEC_RATES
    assert all(r.pit_source_ref == PIT_SOURCE_REF and r.verification == "N" for r in rows)


async def test_seeded_parameters_match_spec(db_session):
    rows = (await db_session.scalars(select(TaxRuleParameter).join(TaxRuleSet).where(HKD))).all()
    assert {r.code: (r.value, r.unit) for r in rows} == SPEC_PARAMS


async def test_seeded_reduction_programs_match_spec(db_session):
    rows = (await db_session.scalars(select(TaxReductionProgram).join(TaxRuleSet).where(HKD))).all()
    by_code = {r.code: r for r in rows}
    assert set(by_code) == {"PIT_REDUCTION_30", "VAT_REDUCTION_20"}
    pit, vat = by_code["PIT_REDUCTION_30"], by_code["VAT_REDUCTION_20"]
    assert (pit.rate, pit.valid_from, pit.valid_to, pit.enabled_default) == (
        D("0.3000"), date(2026, 10, 29), date(2027, 12, 31), True)
    assert (vat.rate, vat.valid_from, vat.valid_to, vat.enabled_default) == (
        D("0.2000"), date(2025, 7, 1), date(2026, 12, 31), False)


async def test_seeded_source_refs_and_conditions_match_adr_table(db_session):
    view = to_rule_set_view(await find_active_rule_set(db_session, date(2026, 12, 31)))
    assert refs_of_view(view) == EXPECTED_REFS


async def test_seed_is_idempotent(db_session):
    await seed_tax_rule_sets(db_session)
    rows = (await db_session.scalars(select(TaxRuleSet).where(HKD))).all()
    assert len(rows) == 1


@pytest.mark.parametrize("category_id,industry", sorted(CATEGORY_INDUSTRY.items()))
async def test_tax_categories_map_to_industries(db_session, category_id, industry):
    category = await db_session.get(TaxCategory, category_id)
    assert (category.industry_code, category.rule_version) == (industry, "HKD_2026_V1")
