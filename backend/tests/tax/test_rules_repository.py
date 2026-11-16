"""Loader luật: đọc theo kỳ hiệu lực, dựng RuleSetIn, chạy engine ra ca vàng B bằng bộ luật nạp từ DB."""
from datetime import date
from decimal import Decimal

import pytest

import app.modules.tax.engine.codes as engine_codes
import app.modules.tax.rules.codes as rules_codes
from app.core.errors import AppError
from app.db.models.tax import TaxRuleSet
from app.modules.tax.engine.compute import compute
from app.modules.tax.engine.types import InputsIn, ProfileIn, RevenueBucket
from app.modules.tax.api.presenters import to_rule_set_view
from app.modules.tax.rules.repository import find_active_rule_set, load_rule_set

TR = 1_000_000
IN_2026 = date(2026, 12, 31)


def test_rules_codes_reuse_engine_codes():
    for name in ("ParamCode", "PeriodType", "PitMethod", "ProvisionalMode", "ReductionCode", "WarningCode"):
        assert getattr(rules_codes, name) is getattr(engine_codes, name)
    assert {c.value for c in rules_codes.IndustryCode} == {
        "DISTRIBUTION", "SERVICE_NO_MATERIAL", "LEASING", "MANUFACTURING", "DIGITAL_CONTENT", "OTHER"}


async def test_load_rule_set_builds_engine_input(db_session):
    rules = await load_rule_set(db_session, IN_2026)

    assert rules.code == "HKD_2026_V1"
    assert set(rules.rates) == {c.value for c in rules_codes.IndustryCode}
    distribution = rules.rates["DISTRIBUTION"]
    assert (distribution.vat_rate, distribution.pit_rate, distribution.supported_v1) == (
        Decimal("0.01"), Decimal("0.005"), True)
    assert rules.rates["LEASING"].vat_rate is None
    assert rules.params["EXEMPT_THRESHOLD"] == 1_000_000_000
    assert rules.params["PROFIT_PIT_RATE"] == Decimal("0.15")
    assert set(rules.reductions) == {"PIT_REDUCTION_30", "VAT_REDUCTION_20"}
    assert rules.reductions["VAT_REDUCTION_20"].valid_to == date(2026, 12, 31)


async def test_golden_case_b_with_rule_set_loaded_from_database(db_session):
    rules = await load_rule_set(db_session, IN_2026)
    buckets = tuple(
        RevenueBucket("DISTRIBUTION", quarter, False, Decimal(amount * TR))
        for quarter, amount in enumerate((400, 500, 600, 500), start=1)
    )
    profile = ProfileIn(2026, "REVENUE_PERCENT", "INDUSTRY_RATE_ON_REVENUE", False, True)

    result = compute(profile, rules, InputsIn(4, buckets))

    assert [q.revenue_cum for q in result.quarters] == [400 * TR, 900 * TR, 1500 * TR, 2000 * TR]
    assert [(q.vat_cum, q.vat_period) for q in result.quarters] == [
        (0, 0), (0, 0), (15_000_000, 15_000_000), (20_000_000, 5_000_000)]
    assert [(q.pit_cum, q.pit_period) for q in result.quarters] == [
        (0, 0), (0, 0), (2_500_000, 2_500_000), (5_000_000, 2_500_000)]
    assert [(q.pit_after_reduction_cum, q.pit_after_reduction_period) for q in result.quarters] == [
        (0, 0), (0, 0), (1_750_000, 1_750_000), (3_500_000, 1_750_000)]
    assert not result.blocked


async def test_no_active_rule_set_for_date_is_configuration_error(db_session):
    with pytest.raises(AppError) as err:
        await load_rule_set(db_session, date(2025, 12, 31))
    assert (err.value.code, err.value.status_code) == ("TAX_RULE_SET_MISSING", 500)
    assert err.value.details is None
    assert await find_active_rule_set(db_session, date(2025, 12, 31)) is None


async def test_two_active_rule_sets_for_one_date_is_configuration_error(db_session, caplog):
    db_session.add(TaxRuleSet(code="TEST_OVERLAP", effective_from=date(2026, 6, 1), status="ACTIVE"))
    with caplog.at_level("ERROR"), pytest.raises(AppError) as err:
        await load_rule_set(db_session, IN_2026)
    assert (err.value.code, err.value.status_code, err.value.details) == ("TAX_RULE_SET_AMBIGUOUS", 500, None)
    assert "2 ACTIVE rule sets" in caplog.text  # số bản trùng chỉ nằm trong log


async def test_rule_set_outside_range_or_not_active_is_ignored(db_session):
    db_session.add(TaxRuleSet(code="TEST_DRAFT", effective_from=date(2026, 6, 1), status="DRAFT"))
    db_session.add(TaxRuleSet(code="TEST_ENDED", effective_from=date(2026, 6, 1), effective_to=date(2026, 6, 30),
                              status="ACTIVE"))
    assert (await load_rule_set(db_session, IN_2026)).code == "HKD_2026_V1"


async def test_view_has_sources_and_integer_money(db_session):
    view = to_rule_set_view(await find_active_rule_set(db_session, IN_2026))

    assert len(view["industries"]) == 6 and len(view["parameters"]) == 8 and len(view["reduction_programs"]) == 2
    params = {p["code"]: p for p in view["parameters"]}
    assert params["EXEMPT_THRESHOLD"]["value"] == 1_000_000_000
    assert isinstance(params["EXEMPT_THRESHOLD"]["value"], int)
    assert params["WARN_RATIO"]["value"] == Decimal("0.8000") and params["WARN_RATIO"]["verification"] == "A"
    assert all(p["source_ref"] for p in view["parameters"])
    assert all(g["source_ref"] for g in view["reduction_programs"])
