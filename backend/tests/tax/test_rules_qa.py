"""QA độc lập lát S2 M11: bảng luật HKD_2026_V1, seeder, loader, GET /tax/rule-sets/current, cờ tax.view.

Mọi kỳ vọng viết tay từ frontend/doc/specs/m11-spec.md (3.2, 3.7, 3.8, 4.1, 5.3, 6, 16 điểm 2, 14), không import
hằng số từ app.modules.tax.rules.hkd_2026_v1.
"""
from datetime import date, datetime, timedelta, timezone
from decimal import Decimal

import pytest
from httpx import AsyncClient
from sqlalchemy import select

from app.core.errors import AppError
from app.core.security import create_access_token
from app.db.models.tax import TaxIndustryRate, TaxReductionProgram, TaxRuleParameter, TaxRuleSet
from app.modules.tax.engine.compute import compute
from app.modules.tax.engine.types import InputsIn, ProfileIn, RevenueBucket
from app.modules.tax.rules.repository import find_active_rule_set, load_rule_set
from tests.helpers import ready_staff, register_store

D = Decimal
URL = "/api/v1/tax/rule-sets/current"
TR = 1_000_000

# Spec 3.2: (VAT, TNCN, supported_v1)
SPEC_RATES = {
    "DISTRIBUTION": (D("0.01"), D("0.005"), True),
    "SERVICE_NO_MATERIAL": (D("0.05"), D("0.02"), False),
    "LEASING": (None, D("0.05"), False),
    "MANUFACTURING": (D("0.03"), D("0.015"), False),
    "DIGITAL_CONTENT": (None, D("0.05"), False),
    "OTHER": (D("0.02"), D("0.01"), False),
}
# Spec 3.1, 3.6, 3.7, 6, 16 điểm 2: (value, unit)
SPEC_PARAMS = {
    "EXEMPT_THRESHOLD": (D(1_000_000_000), "VND"),
    "PCT_METHOD_MAX": (D(3_000_000_000), "VND"),
    "PIT_REDUCTION_MAX_REVENUE": (D(10_000_000_000), "VND"),
    "PROFIT_PIT_RATE": (D("0.15"), "RATE"),
    "SETTLEMENT_SMALL_EXEMPT": (D(50_000), "VND"),
    "NONCASH_PAYMENT_MIN": (D(5_000_000), "VND"),
    "EINVOICE_REGISTER_DAYS": (D(30), "DAYS"),
    "WARN_RATIO": (D("0.8"), "RATE"),
}
HKD = TaxRuleSet.code == "HKD_2026_V1"
TOP_KEYS = {"code", "effective_from", "effective_to", "status", "return_period_mode", "note",
            "industries", "parameters", "reduction_programs"}
IND_KEYS = {"industry_code", "name", "vat_rate", "pit_rate", "vat_source_ref", "pit_source_ref",
            "verification", "supported_v1"}
PAR_KEYS = {"code", "value", "unit", "source_ref", "verification"}
RED_KEYS = {"code", "rate", "valid_from", "valid_to", "enabled_default", "conditions", "source_ref",
            "verification"}


# ---------- Giá trị luật trong DB sau seed ----------

@pytest.mark.parametrize("code", sorted(SPEC_RATES))
async def test_qa_s2_spec_3_2_industry_rate_in_db(db_session, code):
    row = await db_session.scalar(
        select(TaxIndustryRate).join(TaxRuleSet).where(HKD, TaxIndustryRate.industry_code == code))
    assert row is not None
    assert (row.vat_rate, row.pit_rate, row.supported_v1) == SPEC_RATES[code]
    # "Chưa xác minh": vat_rate NULL thì không có nguồn VAT
    assert (row.vat_source_ref is None) == (row.vat_rate is None)


async def test_qa_s2_spec_3_2_exactly_six_industries_only_distribution_supported(db_session):
    rows = (await db_session.scalars(select(TaxIndustryRate).join(TaxRuleSet).where(HKD))).all()
    assert len(rows) == 6
    assert {r.industry_code for r in rows if r.supported_v1} == {"DISTRIBUTION"}


@pytest.mark.parametrize("code", sorted(SPEC_PARAMS))
async def test_qa_s2_spec_param_value_and_unit_in_db(db_session, code):
    row = await db_session.scalar(
        select(TaxRuleParameter).join(TaxRuleSet).where(HKD, TaxRuleParameter.code == code))
    assert row is not None
    assert (row.value, row.unit) == SPEC_PARAMS[code]
    assert row.source_ref and row.verification


async def test_qa_s2_spec_4_1_parameter_count_is_eight(db_session):
    rows = (await db_session.scalars(select(TaxRuleParameter).join(TaxRuleSet).where(HKD))).all()
    assert len(rows) == 8


async def test_qa_s2_spec_3_7_pit_reduction_30_program(db_session):
    row = await db_session.scalar(
        select(TaxReductionProgram).join(TaxRuleSet).where(HKD, TaxReductionProgram.code == "PIT_REDUCTION_30"))
    assert (row.rate, row.valid_from, row.valid_to, row.enabled_default) == (
        D("0.3"), date(2026, 10, 29), date(2027, 12, 31), True)
    assert row.source_ref


async def test_qa_s2_spec_3_4_vat_reduction_20_program_default_off(db_session):
    row = await db_session.scalar(
        select(TaxReductionProgram).join(TaxRuleSet).where(HKD, TaxReductionProgram.code == "VAT_REDUCTION_20"))
    assert (row.rate, row.valid_from, row.valid_to, row.enabled_default) == (
        D("0.2"), date(2025, 7, 1), date(2026, 12, 31), False)
    assert row.source_ref


async def test_qa_s2_spec_4_1_rule_set_code_and_status(db_session):
    rows = (await db_session.scalars(select(TaxRuleSet).where(HKD))).all()
    assert len(rows) == 1
    assert rows[0].status == "ACTIVE"
    assert rows[0].effective_from == date(2026, 1, 1)


# ---------- Endpoint: nội dung ----------

def _check_body_matches_spec(body):
    assert body["code"] == "HKD_2026_V1" and body["status"] == "ACTIVE"
    inds = {i["industry_code"]: i for i in body["industries"]}
    assert set(inds) == set(SPEC_RATES)
    for code, (vat, pit, supported) in SPEC_RATES.items():
        i = inds[code]
        assert (None if i["vat_rate"] is None else D(str(i["vat_rate"]))) == vat, code
        assert D(str(i["pit_rate"])) == pit, code
        assert i["supported_v1"] is supported, code
    params = {p["code"]: p for p in body["parameters"]}
    assert set(params) == set(SPEC_PARAMS)
    for code, (value, unit) in SPEC_PARAMS.items():
        assert D(str(params[code]["value"])) == value, code
        assert params[code]["unit"] == unit, code
    progs = {g["code"]: g for g in body["reduction_programs"]}
    assert set(progs) == {"PIT_REDUCTION_30", "VAT_REDUCTION_20"}
    p30, v20 = progs["PIT_REDUCTION_30"], progs["VAT_REDUCTION_20"]
    assert (D(str(p30["rate"])), p30["valid_from"], p30["valid_to"], p30["enabled_default"]) == (
        D("0.3"), "2026-10-29", "2027-12-31", True)
    assert (D(str(v20["rate"])), v20["valid_from"], v20["valid_to"], v20["enabled_default"]) == (
        D("0.2"), "2025-07-01", "2026-12-31", False)


async def test_qa_s2_admin_endpoint_body_matches_spec_values(client: AsyncClient):
    owner = await register_store(client)
    res = await client.get(URL, headers=owner["headers"])
    assert res.status_code == 200, res.text
    _check_body_matches_spec(res.json())


async def test_qa_s2_money_and_days_are_json_integers(client: AsyncClient):
    owner = await register_store(client)
    body = (await client.get(URL, headers=owner["headers"])).json()
    for p in body["parameters"]:
        if p["unit"] in ("VND", "DAYS"):
            assert isinstance(p["value"], int) and not isinstance(p["value"], bool), p


async def test_qa_s2_response_has_no_extra_fields(client: AsyncClient):
    owner = await register_store(client)
    body = (await client.get(URL, headers=owner["headers"])).json()
    assert set(body) == TOP_KEYS
    assert all(set(i) == IND_KEYS for i in body["industries"])
    assert all(set(p) == PAR_KEYS for p in body["parameters"])
    assert all(set(g) == RED_KEYS for g in body["reduction_programs"])
    text = str(body).lower()
    assert "store_id" not in text and "created_at" not in text and "updated_at" not in text


async def test_qa_s2_two_calls_same_result(client: AsyncClient):
    owner = await register_store(client)
    first = await client.get(URL, params={"date": "2026-06-30"}, headers=owner["headers"])
    second = await client.get(URL, params={"date": "2026-06-30"}, headers=owner["headers"])
    assert first.status_code == second.status_code == 200
    assert first.json() == second.json()


async def test_qa_s2_missing_date_defaults_to_current_rule_set(client: AsyncClient):
    owner = await register_store(client)
    res = await client.get(URL, headers=owner["headers"])
    assert res.status_code == 200 and res.json()["code"] == "HKD_2026_V1"


# ---------- Endpoint: quyền ----------

async def test_qa_s2_manager_default_is_denied(client: AsyncClient):
    owner = await register_store(client)
    mgr = await ready_staff(client, owner["headers"], role="MANAGER")
    res = await client.get(URL, headers=mgr["headers"])
    assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED"


async def test_qa_s2_manager_granted_tax_view_is_allowed(client: AsyncClient):
    owner = await register_store(client)
    mgr = await ready_staff(client, owner["headers"], role="MANAGER", permissions={"grant": ["tax.view"]})
    res = await client.get(URL, headers=mgr["headers"])
    assert res.status_code == 200, res.text
    _check_body_matches_spec(res.json())


async def test_qa_s2_staff_default_is_denied(client: AsyncClient):
    owner = await register_store(client)
    staff = await ready_staff(client, owner["headers"], role="STAFF")
    res = await client.get(URL, headers=staff["headers"])
    assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED"


async def test_qa_s2_staff_granted_tax_view_is_allowed(client: AsyncClient):
    # Spec 16 điểm 14: ADMIN ủy quyền được cho MANAGER; STAFF "không có" mặc định.
    owner = await register_store(client)
    staff = await ready_staff(client, owner["headers"], role="STAFF", permissions={"grant": ["tax.view"]})
    res = await client.get(URL, headers=staff["headers"])
    assert res.status_code == 200, res.text  # cờ quyền, không phải vai trò: STAFF được cấp cờ vẫn đọc được


async def test_qa_s2_manager_with_unrelated_grant_still_denied(client: AsyncClient):
    owner = await register_store(client)
    mgr = await ready_staff(client, owner["headers"], role="MANAGER", permissions={"grant": ["import.create"]})
    res = await client.get(URL, headers=mgr["headers"])
    assert res.status_code == 403


async def test_qa_s2_no_token_is_401(client: AsyncClient):
    assert (await client.get(URL)).status_code == 401


async def test_qa_s2_garbage_and_wrong_signature_tokens_are_401(client: AsyncClient):
    owner = await register_store(client)
    for token in ("abc.def.ghi", "x", owner["token"][:-4] + "AAAA"):
        res = await client.get(URL, headers={"Authorization": f"Bearer {token}"})
        assert res.status_code == 401, token


async def test_qa_s2_expired_token_is_401(client: AsyncClient):
    owner = await register_store(client)
    u = owner["user"]
    token = create_access_token({"sub": str(u["id"]), "store_id": str(owner["store_id"]), "role": "ADMIN",
                                 "tv": 0}, expires_delta=timedelta(minutes=-5))
    res = await client.get(URL, headers={"Authorization": f"Bearer {token}"})
    assert res.status_code == 401


# ---------- Endpoint: tham số date ----------

@pytest.mark.parametrize("on_date", ["2026-01-01", "2026-12-31", "2027-01-01"])
async def test_qa_s2_date_within_2026_2027_returns_rule_set(client: AsyncClient, on_date):
    # Spec 3.7: giảm TNCN áp dụng kỳ 2026 và 2027 => bộ luật phải phủ cả 2027-01-01.
    owner = await register_store(client)
    res = await client.get(URL, params={"date": on_date}, headers=owner["headers"])
    assert res.status_code == 200, (on_date, res.status_code, res.text)
    assert res.json()["code"] == "HKD_2026_V1"


async def test_qa_s2_date_before_effective_from_is_not_200(client: AsyncClient):
    owner = await register_store(client)
    res = await client.get(URL, params={"date": "2025-12-31"}, headers=owner["headers"])
    assert res.status_code == 404 and res.json()["code"] == "TAX_RULE_SET_NOT_FOUND"
    assert res.json()["details"] == {"date": "2025-12-31"}


async def test_qa_s2_far_future_date_observed(client: AsyncClient):
    # Spec không nêu hạn kết thúc bộ luật. Chỉ yêu cầu phản hồi có cấu trúc, không sập.
    owner = await register_store(client)
    res = await client.get(URL, params={"date": "2099-01-01"}, headers=owner["headers"])
    assert res.status_code == 200 or "code" in res.json()


@pytest.mark.parametrize("bad", ["abc", "2026-13-01", "2026-02-30", "01/01/2026", "20260101", "2026-1-1x"])
async def test_qa_s2_malformed_date_is_validation_error(client: AsyncClient, bad):
    owner = await register_store(client)
    res = await client.get(URL, params={"date": bad}, headers=owner["headers"])
    assert res.status_code in (400, 422), (bad, res.status_code, res.text)


async def test_qa_s2_leap_day_2028_does_not_crash(client: AsyncClient):
    owner = await register_store(client)
    res = await client.get(URL, params={"date": "2028-02-29"}, headers=owner["headers"])
    assert res.status_code == 200, res.text


async def test_qa_s2_permission_checked_before_date_validation(client: AsyncClient):
    owner = await register_store(client)
    staff = await ready_staff(client, owner["headers"], role="STAFF")
    res = await client.get(URL, params={"date": "not-a-date"}, headers=staff["headers"])
    assert res.status_code == 403


# ---------- Route /tax/* cũ không còn ----------

@pytest.mark.parametrize("method,path", [
    ("GET", "/api/v1/tax/categories"),
    ("GET", "/api/v1/tax/calculate?period=2026-Q3"),
    ("GET", "/api/v1/tax/declarations"),
    ("POST", "/api/v1/tax/declarations"),
    ("GET", "/api/v1/tax/declarations/00000000-0000-0000-0000-000000000000"),
    ("GET", "/api/v1/tax/declarations/00000000-0000-0000-0000-000000000000/xml"),
])
async def test_qa_s2_legacy_routes_dead_even_with_admin_token(client: AsyncClient, method, path):
    owner = await register_store(client)
    res = await client.request(method, path, headers=owner["headers"], json={} if method == "POST" else None)
    assert res.status_code == 404, (method, path, res.status_code, res.text[:200])


# ---------- Loader + engine ----------

async def test_qa_s2_loader_rule_set_matches_spec(db_session):
    rules = await load_rule_set(db_session, date(2026, 11, 16))
    assert rules.code == "HKD_2026_V1"
    for code, (vat, pit, supported) in SPEC_RATES.items():
        r = rules.rates[code]
        assert (r.vat_rate, r.pit_rate, r.supported_v1) == (vat, pit, supported), code
    for code in ("EXEMPT_THRESHOLD", "PCT_METHOD_MAX", "PIT_REDUCTION_MAX_REVENUE", "PROFIT_PIT_RATE", "WARN_RATIO"):
        assert rules.params[code] == SPEC_PARAMS[code][0], code


def _buckets(per_quarter):
    return tuple(RevenueBucket("DISTRIBUTION", q, False, D(a * TR)) for q, a in enumerate(per_quarter, 1))


async def test_qa_s2_golden_case_b_exact_from_db_rules(db_session):
    rules = await load_rule_set(db_session, date(2026, 12, 31))
    # cum 400, 900, 1500, 2000 triệu => net theo quý 400, 500, 600, 500
    res = compute(ProfileIn(2026, "REVENUE_PERCENT", "INDUSTRY_RATE_ON_REVENUE", False, True), rules,
                  InputsIn(4, _buckets((400, 500, 600, 500))))
    q = res.quarters
    assert [x.revenue_cum for x in q] == [400 * TR, 900 * TR, 1500 * TR, 2000 * TR]
    assert [x.vat_cum for x in q] == [0, 0, 15_000_000, 20_000_000]
    assert [x.vat_period for x in q] == [0, 0, 15_000_000, 5_000_000]
    assert [x.pit_cum for x in q] == [0, 0, 2_500_000, 5_000_000]
    assert [x.pit_period for x in q] == [0, 0, 2_500_000, 2_500_000]
    assert [x.pit_after_reduction_cum for x in q] == [0, 0, 1_750_000, 3_500_000]
    assert [x.pit_after_reduction_period for x in q] == [0, 0, 1_750_000, 1_750_000]
    assert not res.blocked


async def test_qa_s2_golden_case_b_without_reduction_flag(db_session):
    rules = await load_rule_set(db_session, date(2026, 12, 31))
    res = compute(ProfileIn(2026, "REVENUE_PERCENT", "INDUSTRY_RATE_ON_REVENUE", False, False), rules,
                  InputsIn(4, _buckets((400, 500, 600, 500))))
    assert [x.pit_cum for x in res.quarters] == [0, 0, 2_500_000, 5_000_000]
    assert [x.vat_cum for x in res.quarters] == [0, 0, 15_000_000, 20_000_000]


async def test_qa_s2_golden_case_a_800m_all_zero(db_session):
    rules = await load_rule_set(db_session, date(2026, 12, 31))
    res = compute(ProfileIn(2026, "REVENUE_PERCENT", "INDUSTRY_RATE_ON_REVENUE", False, True), rules,
                  InputsIn(4, _buckets((200, 200, 200, 200))))
    for x in res.quarters:
        assert (x.vat_cum, x.vat_period, x.pit_cum, x.pit_period) == (0, 0, 0, 0), x.quarter
        assert (x.pit_after_reduction_cum or 0) == 0
    assert res.quarters[3].revenue_cum == 800 * TR
    assert not res.blocked


async def test_qa_s2_exactly_one_billion_is_still_exempt(db_session):
    # Spec 3.8 + 6: miễn khi doanh thu năm <= 1 tỷ; biên 1.000.000.000 vẫn 0, +1 đồng bắt đầu tính.
    rules = await load_rule_set(db_session, date(2026, 12, 31))
    prof = ProfileIn(2026, "REVENUE_PERCENT", "INDUSTRY_RATE_ON_REVENUE", False, False)
    at = compute(prof, rules, InputsIn(1, (RevenueBucket("DISTRIBUTION", 1, False, D(1_000_000_000)),)))
    assert (at.quarters[0].vat_cum, at.quarters[0].pit_cum) == (0, 0)
    over = compute(prof, rules, InputsIn(1, (RevenueBucket("DISTRIBUTION", 1, False, D(1_000_000_200)),)))
    assert over.quarters[0].vat_cum == 10_000_002  # 1.000.000.200 x 1%
    assert over.quarters[0].pit_cum == 1  # (1.000.000.200 - 1 tỷ) x 0,5% = 1 (spec 3.5 trừ 1 tỷ)


# ---------- Nạp bộ luật: lỗi cấu hình ----------

async def test_qa_s2_two_overlapping_active_sets_raise_error(db_session):
    db_session.add(TaxRuleSet(code="QA_OVERLAP", effective_from=date(2026, 6, 1), effective_to=date(2026, 12, 31),
                              status="ACTIVE"))
    with pytest.raises(AppError) as err:
        await load_rule_set(db_session, date(2026, 7, 1))
    assert err.value.code == "TAX_RULE_SET_AMBIGUOUS" and err.value.status_code == 500
    assert err.value.details is None  # số bản trùng chỉ ghi log, không đưa vào phản hồi


async def test_qa_s2_overlap_error_also_surfaces_through_view(db_session):
    db_session.add(TaxRuleSet(code="QA_OVERLAP2", effective_from=date(2026, 1, 1), status="ACTIVE"))
    with pytest.raises(AppError):
        await find_active_rule_set(db_session, date(2026, 5, 5))


async def test_qa_s2_adjacent_non_overlapping_active_sets_are_fine(db_session):
    hkd = await db_session.scalar(select(TaxRuleSet).where(HKD))
    hkd.effective_to = date(2026, 12, 31)
    db_session.add(TaxRuleSet(code="QA_NEXT", effective_from=date(2027, 1, 1), status="ACTIVE"))
    assert (await load_rule_set(db_session, date(2026, 12, 31))).code == "HKD_2026_V1"
    assert (await load_rule_set(db_session, date(2027, 1, 1))).code == "QA_NEXT"


@pytest.mark.parametrize("status", ["DRAFT", "RETIRED"])
async def test_qa_s2_no_active_rule_set_raises_error(db_session, status):
    hkd = await db_session.scalar(select(TaxRuleSet).where(HKD))
    hkd.status = status
    with pytest.raises(AppError) as err:
        await load_rule_set(db_session, date(2026, 6, 1))
    assert err.value.code == "TAX_RULE_SET_MISSING" and err.value.status_code == 500
    assert err.value.details is None
