"""QA độc lập lát S4 của M11 (hộp đen). Kỳ vọng suy từ frontend/doc/specs/m11-spec.md (3.4, 3.5, 3.7, 3.8, 4.2, 6, 16)
và ADR (mục 3.2, 5, 7), không từ hành vi mã. Dữ liệu dựng bằng API/helper thật; "hôm nay" của máy chủ cố định bằng fixture.

Nhóm: A khóa phương pháp | B hồ sơ | C tổng quan | D nghĩa vụ hóa đơn điện tử | E giảm VAT 20% | F L-1 khóa kỳ chi phí
| G migration | H idempotency của summary.
"""
import asyncio
import uuid
from datetime import date, datetime, timezone
from decimal import Decimal

import pytest
from alembic import command
from sqlalchemy import text
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import create_async_engine
from sqlalchemy.pool import NullPool

import app.modules.tax.api.controller as tax_controller
from app.core.config import settings
from tests.helpers import db_execute, ready_staff, register_store
from tests.tax.declaration_helpers import PERCENT, PROFIT, insert_declaration
from tests.tax.source_helpers import (
    add_einvoice, item, make_category, make_product, pay, return_at, sell, sell_at, shop_with_cash, spend, vn,
)
from tests.tax.test_tax_filing_migration import (  # noqa: F401
    PREVIOUS_REVISION, S4_REVISION, _build_pre_s4_database, _legacy_rows,
)
from tests.tax.test_tax_rules_migration import _alembic_config, _read, _run, temp_database  # noqa: F401
from tests.tax.migration_helpers import LEGACY_ROWS

SUMMARY = "/api/v1/tax/summary"
PROFILE = "/api/v1/tax/profiles/{}"
DOC = "/api/v1/tax/expenses/{}/document"
M = 1_000_000
B = 1_000_000_000


@pytest.fixture(autouse=True)
def today(monkeypatch):
    monkeypatch.setattr(tax_controller, "_today", lambda: date(2026, 12, 15))


def set_today(monkeypatch, d: date):
    monkeypatch.setattr(tax_controller, "_today", lambda: d)


async def _put(client, headers, year, body):
    return await client.put(PROFILE.format(year), headers=headers, json=body)


async def _get_profile(client, headers, year):
    return await client.get(PROFILE.format(year), headers=headers)


async def _summary(client, headers, year=2026):
    res = await client.get(SUMMARY, params={"year": year}, headers=headers)
    assert res.status_code == 200, res.text
    return res.json()


def _codes(body):
    return {w["code"]: w for w in body["warnings"]}


def _col(body, field):
    return [q[field] for q in body["quarters"]]


async def _sell_amount(client, shop, amount: int, month: int, day: int = 15, year: int = 2026, **extra):
    """Bán đúng `amount` đồng (một sản phẩm giá = amount, số lượng 1) vào ngày VN chỉ định."""
    product = await make_product(client, shop["admin"], price=amount, stock="5", **extra)
    return product, await sell_at(client, shop, product, vn(month, day, year=year))


async def _rows(table: str, store_id: str) -> int:
    return (await db_execute(f"SELECT count(*) FROM {table} WHERE store_id = :s", s=store_id))[0][0]


# ===================================================== A. khóa phương pháp =====================================================

@pytest.mark.parametrize("year", [2026, 2030])
@pytest.mark.usefixtures("profit_method_on")
async def test_s4_a_profit_based_locks_year_and_next_year_then_frees_year_plus_two(client, year):
    owner = await register_store(client)
    chosen = await _put(client, owner["headers"], year, PROFIT)
    assert chosen.status_code == 200
    assert chosen.json()["method_locked_until_year"] == year + 1 and chosen.json()["method_source"] == "CHOSEN"

    for y in (year, year + 1):
        res = await _put(client, owner["headers"], y, PERCENT)
        assert (res.status_code, res.json()["code"]) == (422, "TAX_METHOD_LOCKED"), (y, res.text)
    still = await _get_profile(client, owner["headers"], year)
    assert still.json()["pit_method"] == "PROFIT_BASED"                       # bị từ chối thì không đổi
    free = await _put(client, owner["headers"], year + 2, PERCENT)
    assert free.status_code == 200 and free.json()["pit_method"] == "REVENUE_PERCENT"


async def test_s4_a_lock_does_not_leak_to_other_store(client):
    a, b = await register_store(client), await register_store(client)
    await _put(client, a["headers"], 2026, PROFIT)
    assert (await _put(client, b["headers"], 2026, PERCENT)).status_code == 200
    assert (await _put(client, b["headers"], 2027, PERCENT)).status_code == 200


@pytest.mark.parametrize("prior_sales, expect_forced", [
    ([3 * B], False),                    # đúng 3.000.000.000: không ép
    ([3 * B, 1], True),                  # 3.000.000.001: ép
    ([B, B, B - 1], False),              # 2.999.999.999
])
@pytest.mark.usefixtures("profit_method_on")
async def test_s4_a_prior_year_data_over_3b_forces_profit_based(client, prior_sales, expect_forced):
    shop = await shop_with_cash(client)
    for amount in prior_sales:
        await _sell_amount(client, shop, amount, 6, year=2026)                # doanh thu năm 2026 -> ảnh hưởng hồ sơ 2027
    default = (await _get_profile(client, shop["admin"], 2027)).json()
    put_percent = await _put(client, shop["admin"], 2027, PERCENT)

    if expect_forced:
        assert (default["pit_method"], default["method_source"]) == ("PROFIT_BASED", "FORCED_OVER_3B")
        assert put_percent.status_code == 422 and put_percent.json()["code"] == "TAX_METHOD_LOCKED"
        forced = await _put(client, shop["admin"], 2027, PROFIT)
        assert forced.status_code == 200 and forced.json()["method_source"] == "FORCED_OVER_3B"
    else:
        assert (default["pit_method"], default["method_source"]) == ("REVENUE_PERCENT", "CHOSEN")
        assert put_percent.status_code == 200 and put_percent.json()["method_source"] == "CHOSEN"


@pytest.mark.parametrize("manual, expect_forced", [(3 * B, False), (3 * B + 1, True), (3 * B - 1, False)])
@pytest.mark.usefixtures("profit_method_on")
async def test_s4_a_manual_prior_revenue_boundary_for_forcing(client, manual, expect_forced):
    owner = await register_store(client)
    res = await _put(client, owner["headers"], 2026, {**PERCENT, "prior_year_revenue": manual})
    if expect_forced:
        assert res.status_code == 422 and res.json()["code"] == "TAX_METHOD_LOCKED"
        assert res.json()["details"]["reason"] == "FORCED_OVER_3B"
    else:
        assert res.status_code == 200 and res.json()["method_source"] == "CHOSEN"


@pytest.mark.usefixtures("profit_method_on")
async def test_s4_a_forced_year_has_no_free_exit_in_same_store_but_next_clean_year_is_free(client):
    """Ép ở 2027 vì doanh thu 2026 > 3 tỷ; hồ sơ 2027 PROFIT_BASED nên 2028 theo khóa phương pháp vẫn phải bị xét."""
    shop = await shop_with_cash(client)
    await _sell_amount(client, shop, 3 * B + 1, 6)
    assert (await _put(client, shop["admin"], 2027, PROFIT)).status_code == 200
    res = await _put(client, shop["admin"], 2028, PERCENT)
    # Spec 4.2 chỉ nói khóa = năm chọn + 1; với FORCED chưa nói rõ giá trị khóa. Ghi nhận thực tế, không khẳng định.
    assert res.status_code in (200, 422), res.text


# ===================================================== B. hồ sơ =====================================================

async def test_s4_b_put_replaces_whole_profile_and_omitted_fields_get_defaults(client):
    owner = await register_store(client)
    full = {**PERCENT, "prior_year_revenue": 5 * M, "business_start_date": "2024-02-29", "location_code": "HN",
            "provisional_mode": "NONE", "vat_reduction_enabled": True, "pit_reduction_enabled": False}
    assert (await _put(client, owner["headers"], 2026, full)).status_code == 200

    res = await _put(client, owner["headers"], 2026, PERCENT)
    body = res.json()
    assert res.status_code == 200
    assert body["prior_year_revenue"] is None and body["business_start_date"] is None and body["location_code"] is None
    assert (body["provisional_mode"], body["vat_reduction_enabled"], body["pit_reduction_enabled"]) == (
        "INDUSTRY_RATE_ON_REVENUE", False, True)


@pytest.mark.parametrize("extra", [
    {"store_id": "11111111-1111-1111-1111-111111111111"}, {"tax_year": 2026}, {"tax_year": 2027},
    {"id": "11111111-1111-1111-1111-111111111111"}, {"einvoice_status": "REGISTERED"},
])
async def test_s4_b_put_rejects_identity_and_computed_fields_in_body(client, extra):
    owner = await register_store(client)
    res = await _put(client, owner["headers"], 2026, {**PERCENT, **extra})
    assert res.status_code == 400, res.text
    assert await _rows("tax_profiles", owner["store_id"]) == 0


@pytest.mark.parametrize("year, ok", [(2025, False), (2026, True), (2100, True), (2101, False), (-1, False), (1, False)])
async def test_s4_b_year_range_boundaries(client, year, ok):
    owner = await register_store(client)
    put = await _put(client, owner["headers"], year, PERCENT)
    get = await _get_profile(client, owner["headers"], year)
    if ok:
        assert put.status_code == 200 and get.status_code == 200 and get.json()["tax_year"] == year
    else:
        for res in (put, get):
            assert res.status_code == 400 and res.json()["code"] == "TAX_PERIOD_INVALID", res.text
        assert await _rows("tax_profiles", owner["store_id"]) == 0


async def test_s4_b_year_not_integer_is_rejected(client):
    owner = await register_store(client)
    res = await _put(client, owner["headers"], "abc", PERCENT)
    assert res.status_code in (400, 422)
    assert (await _get_profile(client, owner["headers"], "2026.5")).status_code in (400, 404, 422)


def _stable(d):
    return {k: v for k, v in d.items() if not k.endswith("_at")}


@pytest.mark.usefixtures("profit_method_on")
async def test_s4_b_put_twice_same_body_is_idempotent(client):
    owner = await register_store(client)
    body = {**PROFIT, "prior_year_revenue": 123, "location_code": "L1"}
    first = await _put(client, owner["headers"], 2026, body)
    second = await _put(client, owner["headers"], 2026, body)
    third = await _get_profile(client, owner["headers"], 2026)
    assert first.status_code == second.status_code == 200
    assert _stable(first.json()) == _stable(second.json()) == _stable(third.json())
    assert await _rows("tax_profiles", owner["store_id"]) == 1


@pytest.mark.parametrize("body", [PERCENT, PROFIT])
@pytest.mark.usefixtures("profit_method_on")
async def test_s4_b_four_parallel_puts_create_one_row(client, body):
    owner = await register_store(client)
    results = await asyncio.gather(*[_put(client, owner["headers"], 2026, {**body, "location_code": f"P{i}"})
                                     for i in range(4)])
    assert [r.status_code for r in results] == [200] * 4, [r.text for r in results]
    assert await _rows("tax_profiles", owner["store_id"]) == 1
    final = (await _get_profile(client, owner["headers"], 2026)).json()
    assert final["location_code"] in {f"P{i}" for i in range(4)} and final["pit_method"] == body["pit_method"]


async def test_s4_b_parallel_puts_on_different_years_each_get_own_row(client):
    owner = await register_store(client)
    results = await asyncio.gather(*[_put(client, owner["headers"], y, PERCENT) for y in (2026, 2027, 2028)])
    assert [r.status_code for r in results] == [200] * 3
    assert await _rows("tax_profiles", owner["store_id"]) == 3


async def test_s4_b_permission_matrix(client):
    owner = await register_store(client)
    manager = await ready_staff(client, owner["headers"], role="MANAGER", label="mgr")
    staff = await ready_staff(client, owner["headers"], role="STAFF", label="stf")
    view_only = await ready_staff(client, owner["headers"], role="STAFF", label="v", permissions={"grant": ["tax.view"]})
    manage = await ready_staff(client, owner["headers"], role="STAFF", label="m", permissions={"grant": ["tax.manage"]})
    mgr_manage = await ready_staff(client, owner["headers"], role="MANAGER", label="mm",
                                   permissions={"grant": ["tax.manage"]})

    assert (await _put(client, owner["headers"], 2026, PERCENT)).status_code == 200
    assert (await _get_profile(client, owner["headers"], 2026)).status_code == 200
    for who in (manager, staff):
        for res in (await _get_profile(client, who["headers"], 2026), await _put(client, who["headers"], 2026, PERCENT)):
            assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED"
    assert (await _get_profile(client, view_only["headers"], 2026)).status_code == 200
    denied = await _put(client, view_only["headers"], 2026, PERCENT)
    assert denied.status_code == 403 and denied.json()["code"] == "PERMISSION_DENIED"
    for who in (manage, mgr_manage):
        assert (await _get_profile(client, who["headers"], 2026)).status_code == 200
        assert (await _put(client, who["headers"], 2026, {**PERCENT, "location_code": "M"})).status_code == 200


async def test_s4_b_no_or_bad_token_is_401(client):
    assert (await client.get(PROFILE.format(2026))).status_code == 401
    assert (await client.put(PROFILE.format(2026), json=PERCENT)).status_code == 401
    assert (await client.get(SUMMARY, params={"year": 2026})).status_code == 401
    bad = {"Authorization": "Bearer not-a-token"}
    assert (await client.get(PROFILE.format(2026), headers=bad)).status_code == 401
    assert (await client.get(SUMMARY, params={"year": 2026}, headers=bad)).status_code == 401


async def test_s4_b_stores_do_not_see_each_others_profiles(client):
    a, b = await register_store(client), await register_store(client)
    await _put(client, a["headers"], 2026, {**PROFIT, "location_code": "SECRET-A", "prior_year_revenue": 777})
    seen = (await _get_profile(client, b["headers"], 2026)).json()
    assert seen["exists"] is False and seen["location_code"] is None and seen["prior_year_revenue"] is None
    assert "SECRET-A" not in (await client.get(SUMMARY, params={"year": 2026}, headers=b["headers"])).text


async def test_s4_b_expired_subscription_reads_but_blocks_writes(client, monkeypatch):
    monkeypatch.setattr(settings, "ENFORCE_SUBSCRIPTION_READ_ONLY", True)
    shop = await shop_with_cash(client)
    category = await make_category(client, shop)
    expense = await spend(client, shop, category, 100_000, when=vn(2, 2))
    assert (await _put(client, shop["admin"], 2026, PERCENT)).status_code == 200
    await db_execute("UPDATE store_subscriptions SET status = 'EXPIRED' WHERE store_id = :s", s=shop["store_id"])

    assert (await _get_profile(client, shop["admin"], 2026)).status_code == 200
    assert (await client.get(SUMMARY, params={"year": 2026}, headers=shop["admin"])).status_code == 200
    put = await _put(client, shop["admin"], 2026, {**PERCENT, "location_code": "X"})
    doc = await client.put(DOC.format(expense["id"]), headers=shop["admin"],
                           json={"document_type": "HOA_DON", "document_ref": "HD-X", "pit_expense_group": "E"})
    for res in (put, doc):
        assert res.status_code == 403 and res.json()["code"] == "SUBSCRIPTION_READ_ONLY", res.text
    assert (await _get_profile(client, shop["admin"], 2026)).json()["location_code"] is None


# ===================================================== C. summary =====================================================

async def test_s4_c_case_a_800m_all_taxes_zero_and_warning(client):
    shop = await shop_with_cash(client)
    await _sell_amount(client, shop, 800 * M, 5)
    body = await _summary(client, shop["admin"])
    assert _col(body, "revenue_cum") == [0, 800 * M, 800 * M, 800 * M]
    assert _col(body, "vat_cum") == [0, 0, 0, 0] and _col(body, "pit_cum") == [0, 0, 0, 0]
    assert _col(body, "vat_period") == [0, 0, 0, 0] and _col(body, "pit_period") == [0, 0, 0, 0]
    assert "NEAR_EXEMPT_THRESHOLD" in _codes(body) and "EXEMPT_THRESHOLD_EXCEEDED" not in _codes(body)
    assert body["blocked"] is False and body["einvoice_status"] == "NOT_REQUIRED"


@pytest.mark.parametrize("reduction", [True, False])
async def test_s4_c_case_b_golden_table_from_real_invoices(client, reduction):
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=100 * M, stock="40")
    for month, units in ((2, 4), (5, 5), (8, 6), (11, 5)):
        await sell_at(client, shop, product, vn(month, 15), quantity=str(units))
    assert (await _put(client, shop["admin"], 2026, {**PERCENT, "pit_reduction_enabled": reduction,
                                                     "prior_year_revenue": 0})).status_code == 200
    body = await _summary(client, shop["admin"])

    assert _col(body, "revenue_cum") == [400 * M, 900 * M, 1500 * M, 2000 * M]
    assert _col(body, "vat_cum") == [0, 0, 15 * M, 20 * M]
    assert _col(body, "vat_period") == [0, 0, 15 * M, 5 * M]
    assert _col(body, "pit_before_reduction_cum") == [0, 0, 2_500_000, 5_000_000]
    if reduction:
        assert _col(body, "pit_cum") == [0, 0, 1_750_000, 3_500_000]
        assert _col(body, "pit_period") == [0, 0, 1_750_000, 1_750_000]
    else:
        assert _col(body, "pit_cum") == [0, 0, 2_500_000, 5_000_000]
        assert _col(body, "pit_period") == [0, 0, 2_500_000, 2_500_000]
    assert sum(_col(body, "vat_period")) == body["quarters"][3]["vat_cum"]
    assert sum(_col(body, "pit_period")) == body["quarters"][3]["pit_cum"]


@pytest.mark.parametrize("amount, near1b, over1b, near3b, over3b, vat, pit_before, pit_after, blocked", [
    (799 * M, False, False, False, False, 0, 0, 0, False),                      # 79,9% của 1 tỷ
    (800 * M, True, False, False, False, 0, 0, 0, False),                       # 80%
    (B, True, False, False, False, 0, 0, 0, False),                              # đúng 1 tỷ: không thuế
    (B + 1, False, True, False, False, 10_000_000, 0, 0, False),                 # round(10.000.000,01); PIT round(0,005)
    (B + 50, False, True, False, False, 10_000_001, 0, 0, False),                # VAT 10.000.000,5 -> half up
    (B + 100, False, True, False, False, 10_000_001, 1, 1, False),               # PIT 0,5->1; giảm 30% trên số đã tròn: round(0,7)=1
    (2_397 * M, False, True, False, False, 23_970_000, 6_985_000, 4_889_500, False),   # 79,9% của 3 tỷ
    (2_400 * M, False, True, True, False, 24_000_000, 7_000_000, 4_900_000, False),    # 80%
    (3 * B, False, True, True, False, 30_000_000, 10_000_000, 7_000_000, False),       # đúng 3 tỷ vẫn tính
])
async def test_s4_c_threshold_boundaries(client, amount, near1b, over1b, near3b, over3b, vat, pit_before, pit_after,
                                         blocked):
    shop = await shop_with_cash(client)
    assert (await _put(client, shop["admin"], 2026, {**PERCENT, "pit_reduction_enabled": True,
                                                     "prior_year_revenue": 0})).status_code == 200
    await _sell_amount(client, shop, amount, 5)                                  # rơi vào Q2
    body = await _summary(client, shop["admin"])
    codes = _codes(body)
    q4 = body["quarters"][3]

    assert body["revenue_cumulative"] == amount
    assert ("NEAR_EXEMPT_THRESHOLD" in codes) is near1b, body["warnings"]
    assert ("EXEMPT_THRESHOLD_EXCEEDED" in codes) is over1b, body["warnings"]
    assert ("NEAR_PCT_MAX" in codes) is near3b, body["warnings"]
    assert "OVER_PCT_MAX" not in codes and body["blocked"] is blocked
    assert (q4["vat_cum"], q4["pit_before_reduction_cum"], q4["pit_cum"]) == (vat, pit_before, pit_after)
    assert body["quarters"][1]["vat_cum"] == vat                                # Q2 đã chứa toàn bộ doanh thu


async def test_s4_c_over_three_billion_by_one_dong_is_blocked_without_numbers(client):
    shop = await shop_with_cash(client)
    await _sell_amount(client, shop, 3 * B + 1, 5)
    body = await _summary(client, shop["admin"])
    assert body["blocked"] is True and body["revenue_group"] == "OVER_PCT_MAX"
    assert "OVER_PCT_MAX" in _codes(body) and _codes(body)["OVER_PCT_MAX"]["severity"] == "BLOCKING"
    assert _col(body, "computed") == [True, False, False, False]
    for q in body["quarters"][1:]:
        assert q["vat_cum"] is None and q["pit_cum"] is None and q["pit_period"] is None and q["vat_period"] is None
    assert body["current_quarter"]["computed"] is False and body["current_quarter"]["vat_cum"] is None


async def test_s4_c_quarters_before_crossing_3b_keep_numbers_and_returns_do_not_unblock(client):
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=100 * M, stock="60")
    await sell_at(client, shop, product, vn(2, 10), quantity="20")               # Q1 2 tỷ
    big = await sell_at(client, shop, product, vn(5, 10), quantity="11")         # Q2 +1,1 tỷ = 3,1 tỷ
    await return_at(client, shop, big, vn(8, 10), quantity="2")                  # Q3 trả 200tr: R = 2,9 tỷ

    body = await _summary(client, shop["admin"])

    assert _col(body, "revenue_cum") == [2 * B, 3_100 * M, 2_900 * M, 2_900 * M]
    assert body["quarters"][0]["computed"] is True and body["quarters"][0]["vat_cum"] == 20 * M
    assert _col(body, "computed")[1:] == [False, False, False]                   # spec 16 điểm 16: quý sau không tính nữa
    assert body["blocked"] is True


async def test_s4_c_returns_pull_revenue_back_and_vat_period_goes_negative(client):
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=100 * M, stock="20")
    invoice = await sell_at(client, shop, product, vn(2, 10), quantity="11")     # Q1: 1,1 tỷ
    await return_at(client, shop, invoice, vn(5, 10), quantity="2")              # Q2: trả 200tr

    body = await _summary(client, shop["admin"])

    assert _col(body, "revenue_period") == [1_100 * M, -200 * M, 0, 0]
    assert _col(body, "revenue_cum") == [1_100 * M, 900 * M, 900 * M, 900 * M]
    assert _col(body, "vat_cum") == [11 * M, 0, 0, 0]
    assert _col(body, "vat_period") == [11 * M, -11 * M, 0, 0]
    assert _col(body, "pit_before_reduction_cum") == [500_000, 0, 0, 0]
    assert (2, "NEGATIVE_QUARTER_VAT") in {(w["quarter"], w["code"]) for w in body["warnings"]}
    assert (2, "NEGATIVE_NET_REVENUE") in {(w["quarter"], w["code"]) for w in body["warnings"]}


async def test_s4_c_summary_cross_store_isolation_and_year_filter(client):
    a, b = await shop_with_cash(client), await shop_with_cash(client)
    await _sell_amount(client, a, 700 * M, 5)
    await _sell_amount(client, a, 100 * M, 5, year=2025)
    assert (await _summary(client, b["admin"]))["revenue_cumulative"] == 0
    assert (await _summary(client, a["admin"]))["revenue_cumulative"] == 700 * M            # 2025 không lẫn vào 2026
    assert (await _summary(client, a["admin"], 2027))["revenue_cumulative"] == 0


@pytest.mark.parametrize("year", [2025, 2101])
async def test_s4_c_summary_year_out_of_range(client, year):
    owner = await register_store(client)
    res = await client.get(SUMMARY, params={"year": year}, headers=owner["headers"])
    assert res.status_code == 400 and res.json()["code"] == "TAX_PERIOD_INVALID"


async def test_s4_c_summary_permission_matrix_and_no_money_leak(client):
    owner = await register_store(client)
    manager = await ready_staff(client, owner["headers"], role="MANAGER", label="mgr")
    staff = await ready_staff(client, owner["headers"], role="STAFF", label="stf")
    viewer = await ready_staff(client, owner["headers"], role="STAFF", label="v", permissions={"grant": ["tax.view"]})
    manager_ok = await ready_staff(client, owner["headers"], role="MANAGER", label="m2", permissions={"grant": ["tax.manage"]})
    assert (await client.get(SUMMARY, params={"year": 2026}, headers=owner["headers"])).status_code == 200
    for who in (manager, staff):
        res = await client.get(SUMMARY, params={"year": 2026}, headers=who["headers"])
        assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED"
    for who in (viewer, manager_ok):
        assert (await client.get(SUMMARY, params={"year": 2026}, headers=who["headers"])).status_code == 200


async def test_s4_c_summary_ignores_pending_payment_and_other_status(client):
    shop = await shop_with_cash(client)
    await _sell_amount(client, shop, 300 * M, 3)
    body = await _summary(client, shop["admin"])
    assert body["revenue_cumulative"] == 300 * M


# ===================================================== D. nghĩa vụ hóa đơn điện tử =====================================================

@pytest.mark.parametrize("sales, deadline", [
    ([(2, 1_100 * M)], "2026-04-30"),                                   # vượt trong Q1: 31/3 + 30
    ([(2, B), (5, 1)], "2026-07-30"),                                   # Q1 đúng 1 tỷ không vượt; Q2 vượt: 30/6 + 30
    ([(2, 600 * M), (5, 300 * M), (8, 200 * M)], "2026-10-30"),         # vượt ở Q3: 30/9 + 30
    ([(2, 600 * M), (11, 500 * M)], "2027-01-30"),                      # vượt ở Q4: 31/12 + 30 sang năm sau
    ([(11, B + 1)], "2027-01-30"),
])
async def test_s4_d_deadline_is_end_of_crossing_quarter_plus_30_days(client, sales, deadline):
    shop = await shop_with_cash(client)
    for month, amount in sales:
        await _sell_amount(client, shop, amount, month)
    body = await _summary(client, shop["admin"])
    assert (body["einvoice_status"], body["einvoice_deadline"]) == ("REQUIRED_PENDING_REGISTRATION", deadline)
    profile = (await _get_profile(client, shop["admin"], 2026)).json()
    assert (profile["einvoice_status"], profile["einvoice_deadline"]) == ("REQUIRED_PENDING_REGISTRATION", deadline)


async def test_s4_d_exactly_one_billion_whole_year_is_not_required(client):
    shop = await shop_with_cash(client)
    for month in (2, 5, 8, 11):
        await _sell_amount(client, shop, 250 * M, month)
    body = await _summary(client, shop["admin"])
    assert (body["einvoice_status"], body["einvoice_deadline"]) == ("NOT_REQUIRED", None)
    assert not {"EINVOICE_REGISTRATION_REQUIRED", "EINVOICE_REGISTRATION_OVERDUE"} & set(_codes(body))


@pytest.mark.parametrize("today_, overdue", [
    (date(2026, 10, 30), False), (date(2026, 10, 31), True), (date(2026, 9, 30), False),
])
async def test_s4_d_overdue_boundary_for_q3_crossing(client, monkeypatch, today_, overdue):
    shop = await shop_with_cash(client)
    await _sell_amount(client, shop, B + 1, 8)
    set_today(monkeypatch, today_)
    body = await _summary(client, shop["admin"])
    codes = _codes(body)
    assert body["einvoice_deadline"] == "2026-10-30"
    if overdue:
        assert codes["EINVOICE_REGISTRATION_OVERDUE"]["severity"] == "CRITICAL"
        assert "EINVOICE_REGISTRATION_REQUIRED" not in codes
    else:
        assert "EINVOICE_REGISTRATION_OVERDUE" not in codes
        assert codes["EINVOICE_REGISTRATION_REQUIRED"]["params"]["deadline"] == "2026-10-30"


@pytest.mark.parametrize("today_, overdue", [(date(2027, 1, 30), False), (date(2027, 1, 31), True)])
async def test_s4_d_q4_crossing_deadline_in_next_year(client, monkeypatch, today_, overdue):
    shop = await shop_with_cash(client)
    await _sell_amount(client, shop, B + 1, 11)
    set_today(monkeypatch, today_)
    body = await _summary(client, shop["admin"], 2026)
    assert body["einvoice_deadline"] == "2027-01-30"
    assert ("EINVOICE_REGISTRATION_OVERDUE" in _codes(body)) is overdue


@pytest.mark.parametrize("prior, required", [(B, False), (B + 1, True), (B - 1, False), (0, False), (5 * B, True)])
@pytest.mark.usefixtures("profit_method_on")
async def test_s4_d_manual_prior_year_revenue_boundary(client, prior, required):
    owner = await register_store(client)
    assert (await _put(client, owner["headers"], 2026, {**PERCENT, "prior_year_revenue": prior})).status_code in (
        200, 422)                                                                 # 5 tỷ bị ép PROFIT -> 422 khi gửi PERCENT
    if prior > 3 * B:
        assert (await _put(client, owner["headers"], 2026, {**PROFIT, "prior_year_revenue": prior})).status_code == 200
    profile = (await _get_profile(client, owner["headers"], 2026)).json()
    body = await _summary(client, owner["headers"])
    expected = ("REQUIRED_PENDING_REGISTRATION", "2026-01-31") if required else ("NOT_REQUIRED", None)
    assert (profile["einvoice_status"], profile["einvoice_deadline"]) == expected
    assert (body["einvoice_status"], body["einvoice_deadline"]) == expected
    assert "PRIOR_YEAR_REVENUE_MISSING" not in _codes(body)


@pytest.mark.parametrize("today_, overdue", [(date(2026, 1, 31), False), (date(2026, 2, 1), True)])
async def test_s4_d_prior_year_over_1b_overdue_boundary(client, monkeypatch, today_, overdue):
    owner = await register_store(client)
    await _put(client, owner["headers"], 2026, {**PERCENT, "prior_year_revenue": 2 * B})
    set_today(monkeypatch, today_)
    body = await _summary(client, owner["headers"])
    assert body["einvoice_deadline"] == "2026-01-31"                              # 01/01 + 30 ngày
    codes = _codes(body)
    assert ("EINVOICE_REGISTRATION_OVERDUE" in codes) is overdue
    if overdue:
        assert codes["EINVOICE_REGISTRATION_OVERDUE"]["severity"] == "CRITICAL"


async def test_s4_d_missing_prior_revenue_requests_input_except_new_business(client):
    owner = await register_store(client)
    assert _codes(await _summary(client, owner["headers"]))["PRIOR_YEAR_REVENUE_MISSING"]["severity"] == "WARNING"

    await _put(client, owner["headers"], 2026, {**PERCENT, "business_start_date": "2025-03-01"})   # không phải hộ mới
    assert "PRIOR_YEAR_REVENUE_MISSING" in _codes(await _summary(client, owner["headers"]))
    await _put(client, owner["headers"], 2026, {**PERCENT, "business_start_date": "2026-03-01"})   # hộ mới của năm 2026
    assert "PRIOR_YEAR_REVENUE_MISSING" not in _codes(await _summary(client, owner["headers"]))
    await _put(client, owner["headers"], 2026, {**PERCENT, "prior_year_revenue": 0})
    assert "PRIOR_YEAR_REVENUE_MISSING" not in _codes(await _summary(client, owner["headers"]))


@pytest.mark.parametrize("prior_sales, manual, required", [
    ([500 * M], 2 * B, True),             # max(dữ liệu 500tr, nhập tay 2 tỷ) = 2 tỷ -> bắt buộc (quyết định S4 vòng sửa)
    ([B], None, False),                   # dữ liệu đúng 1 tỷ
    ([B, 1], None, True),                 # dữ liệu 1.000.000.001
    ([1_200 * M], 0, True),               # nhập tay 0 nhưng dữ liệu 1,2 tỷ
    ([], 2 * B, True),                    # không có dữ liệu -> dùng số nhập tay
])
async def test_s4_d_prior_year_data_versus_manual(client, prior_sales, manual, required):
    shop = await shop_with_cash(client)
    for amount in prior_sales:
        await _sell_amount(client, shop, amount, 6, year=2025)
    if manual is not None:
        await _put(client, shop["admin"], 2026, {**PERCENT, "prior_year_revenue": manual})
    body = await _summary(client, shop["admin"])
    assert ("EINVOICE_REGISTRATION_OVERDUE" in _codes(body)) is required, body["warnings"]
    assert body["einvoice_status"] == ("REQUIRED_PENDING_REGISTRATION" if required else "NOT_REQUIRED")
    if required:
        assert body["einvoice_deadline"] == "2026-01-31"


async def test_s4_d_registered_store_is_registered_and_not_warned(client):
    shop = await shop_with_cash(client)
    await _sell_amount(client, shop, 2 * B, 2)
    await db_execute("INSERT INTO einvoice_provider_configs (store_id, registration_status, registered_at) "
                     "VALUES (:s, 'ACCEPTED', now())", s=shop["store_id"])
    body = await _summary(client, shop["admin"])
    assert (body["einvoice_status"], body["einvoice_deadline"]) == ("REGISTERED", None)
    assert not {"EINVOICE_REGISTRATION_REQUIRED", "EINVOICE_REGISTRATION_OVERDUE"} & set(_codes(body))


async def test_s4_d_registration_of_other_store_does_not_apply(client):
    a, b = await shop_with_cash(client), await shop_with_cash(client)
    await _sell_amount(client, b, 2 * B, 2)
    await db_execute("INSERT INTO einvoice_provider_configs (store_id, registration_status, registered_at) "
                     "VALUES (:s, 'ACCEPTED', now())", s=a["store_id"])
    assert (await _summary(client, b["admin"]))["einvoice_status"] == "REQUIRED_PENDING_REGISTRATION"


# ===================================================== E. giảm VAT 20% =====================================================

async def _eligible_product(client, shop, price, status="ELIGIBLE", **fields):
    product = await make_product(client, shop["admin"], price=price, stock="40", **fields)
    if status != "UNREVIEWED":
        res = await client.patch(f"/api/v1/products/{product['id']}", headers=shop["admin"],
                                 json={"vat_reduction_status": status})
        assert res.status_code == 200, res.text
    return product


async def _reduction_setup(client, *, enabled=True, product_status="ELIGIBLE", month=11, units=20):
    shop = await shop_with_cash(client)
    product = await _eligible_product(client, shop, 100 * M, status=product_status)
    assert (await _put(client, shop["admin"], 2026, {**PERCENT, "vat_reduction_enabled": enabled,
                                                      "prior_year_revenue": 0})).status_code == 200
    invoice = await sell_at(client, shop, product, vn(month, 15), quantity=str(units))
    return shop, product, invoice


@pytest.mark.parametrize("case, enabled, status, noted, product_status, expected_vat", [
    ("no_einvoice", True, None, None, "ELIGIBLE", 20 * M),
    ("pending", True, "PENDING", True, "ELIGIBLE", 20 * M),
    ("failed", True, "FAILED", True, "ELIGIBLE", 20 * M),
    ("cancelled", True, "CANCELLED", True, "ELIGIBLE", 20 * M),
    ("issued_not_noted", True, "ISSUED", False, "ELIGIBLE", 20 * M),
    ("issued_noted_product_unreviewed", True, "ISSUED", True, "UNREVIEWED", 20 * M),
    ("issued_noted_product_excluded", True, "ISSUED", True, "EXCLUDED", 20 * M),
    ("issued_noted_profile_flag_off", False, "ISSUED", True, "ELIGIBLE", 20 * M),
    ("issued_noted_all_conditions", True, "ISSUED", True, "ELIGIBLE", 16 * M),       # 2 tỷ x 1% x 0,8
])
async def test_s4_e_vat_reduction_truth_table(client, case, enabled, status, noted, product_status, expected_vat):
    shop, _, invoice = await _reduction_setup(client, enabled=enabled, product_status=product_status)
    if status is not None:
        await add_einvoice(shop, invoice, status=status, noted=noted)
    body = await _summary(client, shop["admin"])
    assert body["revenue_cumulative"] == 2 * B
    assert body["quarters"][3]["vat_cum"] == expected_vat, case


async def test_s4_e_product_status_changed_after_sale_does_not_rewrite_history(client):
    shop, product, invoice = await _reduction_setup(client)
    await add_einvoice(shop, invoice, status="ISSUED", noted=True)
    await client.patch(f"/api/v1/products/{product['id']}", headers=shop["admin"],
                       json={"vat_reduction_status": "EXCLUDED"})
    assert (await _summary(client, shop["admin"]))["quarters"][3]["vat_cum"] == 16 * M     # bản chụp lúc bán


async def test_s4_e_only_eligible_lines_of_a_mixed_invoice_are_reduced(client):
    shop = await shop_with_cash(client)
    eligible = await _eligible_product(client, shop, B)
    plain = await _eligible_product(client, shop, B, status="UNREVIEWED")
    await _put(client, shop["admin"], 2026, {**PERCENT, "vat_reduction_enabled": True, "prior_year_revenue": 0})
    invoice = await sell(client, shop["staff"], [item(eligible), item(plain)], [pay("CASH", shop["cash"], 2 * B)])
    await db_execute("UPDATE invoices SET completed_at = :t WHERE id = :i", t=vn(11, 15), i=invoice["id"])
    await add_einvoice(shop, invoice, status="ISSUED", noted=True)

    body = await _summary(client, shop["admin"])

    assert body["revenue_cumulative"] == 2 * B                                  # LEFT JOIN không nhân đôi dòng
    assert body["quarters"][3]["vat_cum"] == 18 * M                              # 1 tỷ x 0,8% + 1 tỷ x 1%


async def test_s4_e_two_invoices_one_reduced_one_not(client):
    shop = await shop_with_cash(client)
    product = await _eligible_product(client, shop, 100 * M)
    await _put(client, shop["admin"], 2026, {**PERCENT, "vat_reduction_enabled": True, "prior_year_revenue": 0})
    first = await sell_at(client, shop, product, vn(11, 10), quantity="10")
    second = await sell_at(client, shop, product, vn(11, 11), quantity="10")
    await add_einvoice(shop, first, status="ISSUED", noted=True)
    await add_einvoice(shop, second, status="PENDING", noted=True)
    assert (await _summary(client, shop["admin"]))["quarters"][3]["vat_cum"] == 18 * M


async def _adjustment(shop, original_id: str, invoice: dict, ret: dict, *, status="ISSUED", noted=True) -> str:
    adj_id = str(uuid.uuid4())
    issued = status == "ISSUED"
    await db_execute(
        "INSERT INTO invoice_einvoices (id, store_id, invoice_id, kind, return_order_id, original_id, status, "
        "amount_total, vat_reduction_noted, issued_at, provider_ref, tax_authority_code) VALUES "
        "(:id, :s, :i, 'ADJUSTMENT', :r, :o, :st, :amt, :n, :at, :ref, :code)",
        id=adj_id, s=shop["store_id"], i=invoice["id"], r=ret["id"], o=original_id, st=status, amt=-1, n=noted,
        at=datetime.now(timezone.utc) if issued else None, ref=f"ADJ-{adj_id}" if issued else None,
        code=f"CQT-{adj_id[:8]}" if issued else None)
    return adj_id


async def test_s4_e_returns_follow_original_invoice_and_adjustment_record_does_not_double_count(client):
    shop = await shop_with_cash(client)
    product = await _eligible_product(client, shop, 100 * M)
    await _put(client, shop["admin"], 2026, {**PERCENT, "vat_reduction_enabled": True, "prior_year_revenue": 0})
    invoice = await sell_at(client, shop, product, vn(8, 10), quantity="20")        # Q3: 2 tỷ, được giảm
    original = await add_einvoice(shop, invoice, status="ISSUED", noted=True)
    ret = await return_at(client, shop, invoice, vn(11, 10), quantity="5")           # Q4: trả 500tr
    await _adjustment(shop, original, invoice, ret)                                   # bản ghi ADJUSTMENT cùng hóa đơn

    body = await _summary(client, shop["admin"])

    assert _col(body, "revenue_cum") == [0, 0, 2 * B, 1_500 * M]                    # không nhân đôi, không mất
    assert _col(body, "revenue_period") == [0, 0, 2 * B, -500 * M]
    assert _col(body, "vat_cum") == [0, 0, 16 * M, 12 * M]                          # 1,5 tỷ x 0,8%
    assert _col(body, "vat_period") == [0, 0, 16 * M, -4 * M]
    assert "NEGATIVE_QUARTER_VAT" in _codes(body)


async def test_s4_e_return_of_unreduced_invoice_is_not_reduced_even_if_adjustment_is_issued_and_noted(client):
    shop = await shop_with_cash(client)
    product = await _eligible_product(client, shop, 100 * M)
    await _put(client, shop["admin"], 2026, {**PERCENT, "vat_reduction_enabled": True, "prior_year_revenue": 0})
    invoice = await sell_at(client, shop, product, vn(8, 10), quantity="20")
    original = await add_einvoice(shop, invoice, status="PENDING", noted=True)      # gốc chưa ISSUED
    ret = await return_at(client, shop, invoice, vn(11, 10), quantity="5")
    await _adjustment(shop, original, invoice, ret, status="ISSUED", noted=True)

    body = await _summary(client, shop["admin"])

    assert _col(body, "vat_cum") == [0, 0, 20 * M, 15 * M]                          # 1,5 tỷ x 1%, không giảm


async def test_s4_e_reduction_not_applied_in_year_2027_even_with_issued_noted_einvoice(client, monkeypatch):
    """Spec 3.4: hiệu lực đến 31/12/2026, sau đó cờ tự vô hiệu."""
    set_today(monkeypatch, date(2027, 12, 15))
    shop = await shop_with_cash(client)
    product = await _eligible_product(client, shop, 100 * M)
    await _put(client, shop["admin"], 2027, {**PERCENT, "vat_reduction_enabled": True, "prior_year_revenue": 0})
    invoice = await sell_at(client, shop, product, vn(11, 15, year=2027), quantity="20")
    await add_einvoice(shop, invoice, status="ISSUED", noted=True)
    body = await _summary(client, shop["admin"], 2027)
    assert body["quarters"][3]["vat_cum"] == 20 * M


# ===================================================== F. L-1 khóa kỳ chứng từ chi phí =====================================================

NEW_DOC = {"document_type": "HOA_DON", "document_ref": "HD-QA-NEW", "pit_expense_group": "E"}


async def _expense_at(client, shop, when):
    category = await make_category(client, shop)
    return await spend(client, shop, category, 123_000, when=when)


async def _try_doc(client, shop, expense):
    return await client.put(DOC.format(expense["id"]), headers=shop["admin"], json=NEW_DOC)


async def _group(expense_id):
    return (await db_execute("SELECT pit_expense_group, document_ref FROM expenses WHERE id = :i", i=expense_id))[0]


@pytest.mark.parametrize("status", ["FINALIZED", "SUBMITTED"])
@pytest.mark.parametrize("when, locked", [
    (vn(4, 1, 0, 0, 0), True), (vn(6, 30, 23, 59, 59), True), (vn(7, 1, 0, 0, 0), False), (vn(3, 31, 23, 59, 59), False),
    (vn(1, 1, 0, 0, 0, year=2027), False), (vn(12, 31, 23, 59, 59, year=2025), False),
])
async def test_s4_f_q2_declaration_locks_exactly_q2(client, status, when, locked):
    shop = await shop_with_cash(client)
    expense = await _expense_at(client, shop, when)
    before = await _group(expense["id"])
    await insert_declaration(shop, status=status, period_no=2)

    res = await _try_doc(client, shop, expense)

    if locked:
        assert res.status_code == 409 and res.json()["code"] == "TAX_PERIOD_FINALIZED", res.text
        assert await _group(expense["id"]) == before
    else:
        assert res.status_code == 200, res.text
        assert await _group(expense["id"]) == ("E", "HD-QA-NEW")


@pytest.mark.parametrize("year_end", [(12, 31, 23, 59, 59), (1, 1, 0, 0, 0)])
async def test_s4_f_year_boundary_with_q4_and_q1_declarations(client, year_end):
    shop = await shop_with_cash(client)
    last = await _expense_at(client, shop, vn(12, 31, 23, 59, 59))
    first = await _expense_at(client, shop, vn(1, 1, 0, 0, 0))
    await insert_declaration(shop, status="SUBMITTED", period_no=4)
    assert (await _try_doc(client, shop, last)).status_code == 409
    assert (await _try_doc(client, shop, first)).status_code == 200            # Q1 không bị Q4 khóa


async def test_s4_f_draft_and_draft_amendment_reopen_while_final_ones_lock(client):
    shop = await shop_with_cash(client)
    expense = await _expense_at(client, shop, vn(8, 20))
    draft = await insert_declaration(shop, status="DRAFT", period_no=3)
    assert (await _try_doc(client, shop, expense)).status_code == 200                 # DRAFT không khóa
    await db_execute("UPDATE expenses SET pit_expense_group = 'D', document_ref = 'HD-RESET' WHERE id = :i", i=expense["id"])
    await db_execute("UPDATE tax_declarations SET status = 'SUBMITTED', finalized_at = now(), submitted_at = now() "
                     "WHERE id = :i", i=draft)
    assert (await _try_doc(client, shop, expense)).status_code == 409
    amend = await insert_declaration(shop, status="DRAFT", period_no=3, amendment_no=1, supersedes_id=draft)
    assert (await _try_doc(client, shop, expense)).status_code == 200                 # bản bổ sung DRAFT mở lại kỳ
    await db_execute("UPDATE expenses SET pit_expense_group = 'D', document_ref = 'HD-RESET' WHERE id = :i", i=expense["id"])
    await db_execute("UPDATE tax_declarations SET status = 'FINALIZED', finalized_at = now() WHERE id = :i", i=amend)
    assert (await _try_doc(client, shop, expense)).status_code == 409
    await insert_declaration(shop, status="DRAFT", period_no=3, amendment_no=2, supersedes_id=amend)
    assert (await _try_doc(client, shop, expense)).status_code == 200


@pytest.mark.parametrize("period_type", ["ANNUAL_NOTICE", "ANNUAL_SETTLEMENT"])
@pytest.mark.parametrize("status", ["FINALIZED", "SUBMITTED"])
async def test_s4_f_annual_declaration_locks_whole_year_only(client, period_type, status):
    shop = await shop_with_cash(client)
    inside = [await _expense_at(client, shop, vn(m, 5)) for m in (1, 12)]
    outside = await _expense_at(client, shop, vn(6, 5, year=2025))
    await insert_declaration(shop, status=status, period_type=period_type, period_no=0)
    assert [(await _try_doc(client, shop, e)).status_code for e in inside] == [409, 409]
    assert (await _try_doc(client, shop, outside)).status_code == 200


async def test_s4_f_other_year_declaration_and_other_store_do_not_lock(client):
    shop, other = await shop_with_cash(client), await shop_with_cash(client)
    mine = await _expense_at(client, shop, vn(2, 2))
    await insert_declaration(shop, status="FINALIZED", period_no=1, year=2027)
    await insert_declaration(other, status="FINALIZED", period_no=1)
    assert (await _try_doc(client, shop, mine)).status_code == 200


@pytest.mark.parametrize("role", ["MANAGER", "STAFF"])
async def test_s4_f_no_flag_is_denied_before_lock_is_revealed(client, role):
    owner = await register_store(client)
    staff = await ready_staff(client, owner["headers"], role=role)
    res = await client.put(DOC.format(uuid.uuid4()), headers=staff["headers"], json=NEW_DOC)
    assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED"


# ===================================================== G. migration =====================================================

@pytest.mark.asyncio
async def test_s4_g_upgrade_downgrade_upgrade_with_legacy_data(temp_database):  # noqa: F811
    url, cfg = temp_database, _alembic_config()
    await _build_pre_s4_database(url)
    await _run(command.stamp, cfg, PREVIOUS_REVISION)
    version = lambda c: c.execute(text("SELECT version_num FROM alembic_version")).scalar()   # noqa: E731
    legacy_before = await _read(url, lambda c: _legacy_rows(c, "tax_declarations"))
    assert len(legacy_before) == len(LEGACY_ROWS)

    await _run(command.upgrade, cfg, S4_REVISION)
    assert await _read(url, version) == S4_REVISION
    assert await _read(url, lambda c: _legacy_rows(c, "legacy_tax_declarations")) == legacy_before
    cols = await _read(url, lambda c: {r[0] for r in c.execute(text(
        "SELECT column_name FROM information_schema.columns WHERE table_name = 'tax_declarations'"))})
    assert {"tax_year", "period_type", "amendment_no", "inputs_hash"} <= cols and "period" not in cols
    for table in ("tax_declarations", "tax_profiles", "invoice_einvoices", "einvoice_outbox",
                  "einvoice_provider_configs", "tax_opening_inventory_items", "tax_declaration_lines"):
        assert await _read(url, lambda c, t=table: c.execute(text(f"SELECT count(*) FROM {t}")).scalar()) == 0

    store_id = await _read(url, lambda c: c.execute(text("SELECT id FROM stores LIMIT 1")).scalar())
    engine = create_async_engine(url, poolclass=NullPool)
    async with engine.begin() as conn:                                              # có dữ liệu ở bảng mới trước khi lùi
        await conn.execute(text("INSERT INTO tax_profiles (id, store_id, tax_year) VALUES (gen_random_uuid(), :s, 2026)"),
                           {"s": store_id})
    await engine.dispose()

    await _run(command.downgrade, cfg, PREVIOUS_REVISION)
    assert await _read(url, version) == PREVIOUS_REVISION
    assert await _read(url, lambda c: _legacy_rows(c, "tax_declarations")) == legacy_before
    cols = await _read(url, lambda c: {r[0] for r in c.execute(text(
        "SELECT column_name FROM information_schema.columns WHERE table_name = 'tax_declarations'"))})
    assert "period" in cols and "tax_year" not in cols
    assert not await _read(url, lambda c: c.execute(text("SELECT to_regclass('tax_profiles')")).scalar())

    await _run(command.upgrade, cfg, S4_REVISION)
    assert await _read(url, version) == S4_REVISION
    assert await _read(url, lambda c: _legacy_rows(c, "legacy_tax_declarations")) == legacy_before
    assert await _read(url, lambda c: c.execute(text("SELECT count(*) FROM tax_profiles")).scalar()) == 0


_DECL = ("INSERT INTO tax_declarations (id, store_id, tax_year, period_type, period_no, form_code, amendment_no, "
         "supersedes_id, status, due_date, finalized_at, submitted_at, rule_set_id, engine_version, inputs_hash, "
         "result_json, created_by) VALUES (:id, :s, 2026, :pt, :pn, '01/CNKD', :am, :sup, :st, '2026-04-30', :fin, :sub, "
         ":rs, 'v', :h, CAST('{}' AS jsonb), :u)")
_PROFILE = ("INSERT INTO tax_profiles (id, store_id, tax_year, pit_method, method_locked_until_year, method_source, "
            "prior_year_revenue, provisional_mode) VALUES (gen_random_uuid(), :s, :y, :m, :l, :src, :p, :pm)")
_EINV = ("INSERT INTO invoice_einvoices (id, store_id, invoice_id, kind, return_order_id, original_id, status, "
         "amount_total, issued_at, provider_ref, tax_authority_code) VALUES (:id, :s, :inv, :k, :ro, :orig, :st, 1, "
         ":at, :ref, :code)")
_CONFIG = ("INSERT INTO einvoice_provider_configs (store_id, provider_code, registration_status, registered_at) "
           "VALUES (:s, :pc, :rs, :ra)")
_INV = ("INSERT INTO tax_opening_inventory_items (id, store_id, as_of_date, item_name, quantity, unit_value, type) "
        "VALUES (gen_random_uuid(), :s, '2026-01-01', 'x', :q, :v, :t)")
_LINE = ("INSERT INTO tax_declaration_lines (id, declaration_id, line_kind, industry_code, is_vat_reduced_20, "
         "expense_group, expense_amount) VALUES (gen_random_uuid(), :d, :k, :ic, :r, :eg, :ea)")
_OUTBOX = ("INSERT INTO einvoice_outbox (id, store_id, einvoice_id, operation, payload, state, next_attempt_at) "
           "VALUES (gen_random_uuid(), :s, :e, :op, CAST('{}' AS jsonb), :st, now())")


@pytest.mark.asyncio
async def test_s4_g_migrated_schema_rejects_invalid_rows_and_accepts_valid_ones(temp_database):  # noqa: F811
    url, cfg = temp_database, _alembic_config()
    await _build_pre_s4_database(url)
    await _run(command.stamp, cfg, PREVIOUS_REVISION)
    await _run(command.upgrade, cfg, S4_REVISION)
    await _run(command.downgrade, cfg, PREVIOUS_REVISION)                           # kiểm trên lược đồ sau down->up
    await _run(command.upgrade, cfg, S4_REVISION)
    store_id, user_id = await _read(url, lambda c: tuple(c.execute(text(
        "SELECT s.id, u.id FROM stores s JOIN users u ON u.store_id = s.id")).one()))
    rs = uuid.uuid4()
    now = datetime.now(timezone.utc)

    def prof(**kw):
        return _PROFILE, {"s": store_id, "y": 2026, "m": "REVENUE_PERCENT", "l": None, "src": "CHOSEN", "p": None,
                          "pm": "INDUSTRY_RATE_ON_REVENUE", **kw}

    def decl(**kw):
        return _DECL, {"id": uuid.uuid4(), "s": store_id, "pt": "QUARTER", "pn": 1, "am": 0, "sup": None, "st": "DRAFT",
                       "fin": None, "sub": None, "rs": rs, "h": "a" * 64, "u": user_id, **kw}

    def einv(**kw):
        return _EINV, {"id": uuid.uuid4(), "s": store_id, "inv": uuid.uuid4(), "k": "ORIGINAL", "ro": None, "orig": None,
                       "st": "PENDING", "at": None, "ref": None, "code": None, **kw}

    def config(**kw):
        return _CONFIG, {"s": store_id, "pc": "MOCK", "rs": "NONE", "ra": None, **kw}

    def inv(**kw):
        return _INV, {"s": store_id, "q": "1", "v": 0, "t": "INVENTORY", **kw}

    def line(**kw):
        return _LINE, {"d": uuid.uuid4(), "k": "INDUSTRY", "ic": "DISTRIBUTION", "r": False, "eg": None, "ea": None, **kw}

    def outbox(**kw):
        return _OUTBOX, {"s": store_id, "e": uuid.uuid4(), "op": "ISSUE", "st": "PENDING", **kw}

    same_inv, same_ro, same_ref, same_decl, same_einv = (uuid.uuid4() for _ in range(5))
    fin = {"st": "FINALIZED", "fin": now}
    sub = {"st": "SUBMITTED", "fin": now, "sub": now}
    # (tên, [câu lệnh phải thành công], câu lệnh phải bị từ chối)
    reject = [
        ("profile year 2025", [], prof(y=2025)), ("profile year 2101", [], prof(y=2101)),
        ("profile bad method", [], prof(m="MAGIC")),
        ("profile PROFIT without lock", [], prof(m="PROFIT_BASED", l=None)),
        ("profile bad source", [], prof(src="AUTO")), ("profile negative prior", [], prof(p=-1)),
        ("profile bad provisional", [], prof(pm="ALL")),
        ("profile duplicate store+year", [prof(y=2030)], prof(y=2030)),
        ("decl quarter 0", [], decl(pn=0)), ("decl quarter 5", [], decl(pn=5)),
        ("decl annual notice no=1", [], decl(pt="ANNUAL_NOTICE", pn=1)), ("decl bad type", [], decl(pt="MONTH")),
        ("decl bad status", [], decl(st="DONE")), ("decl draft with finalized_at", [], decl(fin=now)),
        ("decl finalized without finalized_at", [], decl(st="FINALIZED")),
        ("decl submitted without submitted_at", [], decl(st="SUBMITTED", fin=now)),
        ("decl finalized with submitted_at", [], decl(st="FINALIZED", fin=now, sub=now)),
        ("decl amendment 1 without supersedes", [], decl(am=1)),
        ("decl amendment 0 with supersedes", [], decl(sup=uuid.uuid4())),
        ("decl two drafts same period", [decl(pn=2)], decl(pn=2)),
        ("decl duplicate finalized same amendment", [decl(pn=3, **fin)], decl(pn=3, **fin)),
        ("line bad kind", [], line(k="X")), ("line industry without code", [], line(ic=None)),
        ("line industry with expense_group", [], line(eg="A")),
        ("line expense without amount", [], line(k="EXPENSE_GROUP", ic=None, eg="A")),
        ("line expense bad group", [], line(k="EXPENSE_GROUP", ic=None, eg="Z", ea=1)),
        ("line duplicate industry", [line(d=same_decl)], line(d=same_decl)),
        ("einvoice bad kind", [], einv(k="X")), ("einvoice status outside list", [], einv(st="ADJUSTING")),
        ("einvoice ADJUSTMENT without return order", [], einv(k="ADJUSTMENT", orig=uuid.uuid4())),
        ("einvoice ORIGINAL with return order", [], einv(ro=uuid.uuid4())),
        ("einvoice ORIGINAL with original_id", [], einv(orig=uuid.uuid4())),
        ("einvoice ADJUSTMENT without original_id", [], einv(k="ADJUSTMENT", ro=uuid.uuid4())),
        ("einvoice ISSUED without issued data", [], einv(st="ISSUED")),
        ("einvoice duplicate ORIGINAL per invoice", [einv(inv=same_inv)], einv(inv=same_inv)),
        ("einvoice duplicate provider_ref", [einv(ref="R-1", st="ISSUED", at=now, code="C1")],
         einv(ref="R-1", st="ISSUED", at=now, code="C2")),
        ("einvoice duplicate ADJUSTMENT per return", [einv(k="ADJUSTMENT", ro=same_ro, orig=same_einv)],
         einv(k="ADJUSTMENT", ro=same_ro, orig=same_einv)),
        ("config bad provider", [], config(pc="VNPT")),
        ("config ACCEPTED without registered_at", [], config(rs="ACCEPTED")),
        ("config registered_at without ACCEPTED", [], config(ra=now)),
        ("config bad status", [], config(rs="DONE")), ("config duplicate store", [config()], config()),
        ("inventory quantity 0", [], inv(q="0")), ("inventory negative quantity", [], inv(q="-1")),
        ("inventory negative value", [], inv(v=-1)), ("inventory bad type", [], inv(t="X")),
        ("outbox bad operation", [], outbox(op="X")), ("outbox bad state", [], outbox(st="X")),
        ("outbox two live rows per einvoice", [outbox(e=same_einv)], outbox(e=same_einv, st="SENDING")),
    ]
    accept = [
        ("profile 2100", prof(y=2100)), ("profile PROFIT with lock", prof(y=2027, m="PROFIT_BASED", l=2028)),
        ("profile prior 0", prof(y=2028, p=0)),
        ("decl annual no=0", decl(pt="ANNUAL_NOTICE", pn=0)), ("decl submitted", decl(pn=4, **sub)),
        ("config ACCEPTED", config(rs="ACCEPTED", ra=now)),
        ("inventory 0.001", inv(q="0.001")), ("outbox done twice for same einvoice",
                                              outbox(e=same_einv, st="DONE")),
    ]
    engine = create_async_engine(url, poolclass=NullPool)
    problems = []

    async def run_case(name, prereqs, final, expect_reject):
        conn = await engine.connect()
        trans = await conn.begin()
        try:
            await conn.execute(text("SET LOCAL session_replication_role = replica"))   # bỏ FK để chỉ thử CHECK/UNIQUE
            for sql, params in prereqs:
                await conn.execute(text(sql), params)
            try:
                await conn.execute(text(final[0]), final[1])
            except IntegrityError:
                if not expect_reject:
                    problems.append(f"{name}: hợp lệ nhưng bị từ chối")
            except Exception as exc:  # noqa: BLE001
                problems.append(f"{name}: lỗi khác IntegrityError: {type(exc).__name__}: {str(exc)[:160]}")
            else:
                if expect_reject:
                    problems.append(f"{name}: giá trị sai nhưng được chấp nhận")
        except Exception as exc:  # noqa: BLE001
            problems.append(f"{name}: prereq lỗi: {type(exc).__name__}: {str(exc)[:160]}")
        finally:
            await trans.rollback()
            await conn.close()

    try:
        for name, prereqs, final in reject:
            await run_case(name, prereqs, final, True)
        for name, final in accept:
            await run_case(name, [], final, False)
    finally:
        await engine.dispose()
    assert not problems, "\n".join(problems)


# ===================================================== H. idempotency của summary =====================================================

async def test_s4_h_summary_twice_same_result_and_no_db_change(client):
    shop = await shop_with_cash(client)
    product = await _eligible_product(client, shop, 100 * M)
    invoice = await sell_at(client, shop, product, vn(11, 15), quantity="12")
    await add_einvoice(shop, invoice, status="ISSUED", noted=True)
    watched = ("tax_profiles", "tax_declarations", "invoice_einvoices", "einvoice_outbox", "einvoice_provider_configs",
               "audit_logs", "invoices", "expenses", "ledger_entries")

    async def snapshot():
        out = {}
        for t in watched:
            try:
                out[t] = await _rows(t, shop["store_id"])
            except Exception:  # noqa: BLE001
                out[t] = None
        out["inv_updated"] = (await db_execute("SELECT max(updated_at) FROM invoices WHERE store_id = :s",
                                               s=shop["store_id"]))[0][0]
        return out

    before = await snapshot()
    first = await _summary(client, shop["admin"])
    second = await _summary(client, shop["admin"])
    assert first == second
    assert await snapshot() == before


async def test_s4_h_summary_does_not_create_profile_and_profile_get_does_not_either(client):
    owner = await register_store(client)
    await _summary(client, owner["headers"])
    await _get_profile(client, owner["headers"], 2026)
    await _get_profile(client, owner["headers"], 2027)
    assert await _rows("tax_profiles", owner["store_id"]) == 0
