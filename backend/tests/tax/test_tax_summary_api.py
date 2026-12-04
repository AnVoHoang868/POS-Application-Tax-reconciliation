"""GET /api/v1/tax/summary?year= (S4): số khớp bảng spec 3.8 từ hóa đơn thật, ngưỡng 80%, 1 tỷ, 3 tỷ, hóa đơn điện tử
tính khi đọc, ngành lạ, cảnh báo của collector, quyền, EXPIRED, cách ly cửa hàng.

"Hôm nay" của máy chủ được cố định bằng fixture (mặc định 15/12/2026) để kết quả không phụ thuộc đồng hồ chạy test.
"""
from datetime import date
from decimal import Decimal

import pytest

import app.modules.tax.api.controller as tax_controller
from tests.helpers import db_execute, register_store
from tests.tax.source_helpers import (
    add_einvoice, make_category, make_product, return_at, sell_at, shop_with_cash, spend, vn, void_expense,
)
from tests.tax.declaration_helpers import PERCENT, PROFIT
from tests.pos.pos_helpers import make_combo

URL = "/api/v1/tax/summary"
PROFILE = "/api/v1/tax/profiles/{}"
UNIT = 100_000_000                    # giá một đơn vị hàng; doanh thu là bội của giá này


@pytest.fixture(autouse=True)
def today(monkeypatch):
    monkeypatch.setattr(tax_controller, "_today", lambda: date(2026, 12, 15))


async def _get(client, headers, year: int = 2026):
    res = await client.get(URL, params={"year": year}, headers=headers)
    assert res.status_code == 200, res.text
    return res.json()


async def _product(client, shop, stock: str = "40", **fields):
    return await make_product(client, shop["admin"], price=UNIT, stock=stock, **fields)


async def _sell_units(client, shop, product, month: int, units: int, day: int = 15):
    return await sell_at(client, shop, product, vn(month, day), quantity=str(units))


def _codes(body: dict) -> dict[str, dict]:
    return {w["code"]: w for w in body["warnings"]}


def _quarter_numbers(body: dict, field: str) -> list:
    return [q[field] for q in body["quarters"]]


async def test_golden_case_b_from_real_invoices(client):
    shop = await shop_with_cash(client)
    product = await _product(client, shop)
    for month, units in ((2, 4), (5, 5), (8, 6), (11, 5)):                  # 400, 500, 600, 500 triệu theo quý
        await _sell_units(client, shop, product, month, units)

    body = await _get(client, shop["admin"])

    assert (body["tax_year"], body["through_quarter"], body["rule_set_code"]) == (2026, 4, "HKD_2026_V1")
    assert _quarter_numbers(body, "revenue_cum") == [400_000_000, 900_000_000, 1_500_000_000, 2_000_000_000]
    assert _quarter_numbers(body, "vat_cum") == [0, 0, 15_000_000, 20_000_000]
    assert _quarter_numbers(body, "vat_period") == [0, 0, 15_000_000, 5_000_000]
    assert _quarter_numbers(body, "pit_before_reduction_cum") == [0, 0, 2_500_000, 5_000_000]
    assert _quarter_numbers(body, "pit_cum") == [0, 0, 1_750_000, 3_500_000]          # đã giảm 30%
    assert _quarter_numbers(body, "pit_period") == [0, 0, 1_750_000, 1_750_000]
    assert body["current_quarter"] == body["quarters"][3] and body["current_quarter"]["quarter"] == 4
    assert (body["revenue_cumulative"], body["revenue_group"], body["blocked"]) == (2_000_000_000, "ABOVE_EXEMPT", False)
    assert (body["exempt_threshold"], body["pct_method_max"]) == (1_000_000_000, 3_000_000_000)
    assert Decimal(str(body["exempt_ratio"])) == Decimal("2") and Decimal(str(body["pct_max_ratio"])) == Decimal("0.6667")
    warnings = {(w["quarter"], w["code"]) for w in body["warnings"]}
    assert {(2, "NEAR_EXEMPT_THRESHOLD"), (3, "EXEMPT_THRESHOLD_EXCEEDED")} <= warnings
    assert body["pit_method"] == "REVENUE_PERCENT" and body["profile_exists"] is False
    assert {"PROFILE_MISSING", "PRIOR_YEAR_REVENUE_MISSING"} <= set(_codes(body))


async def test_up_to_one_billion_has_no_tax_and_warns_at_eighty_percent(client):
    shop = await shop_with_cash(client)
    product = await _product(client, shop)
    for month in (2, 5, 8, 11):
        await _sell_units(client, shop, product, month, 2)                  # 200 triệu mỗi quý

    body = await _get(client, shop["admin"])

    assert _quarter_numbers(body, "revenue_cum") == [200_000_000, 400_000_000, 600_000_000, 800_000_000]
    assert _quarter_numbers(body, "vat_cum") == [0, 0, 0, 0] and _quarter_numbers(body, "pit_cum") == [0, 0, 0, 0]
    assert [(w["quarter"], w["severity"]) for w in body["warnings"] if w["code"] == "NEAR_EXEMPT_THRESHOLD"] == [
        (4, "WARNING")]
    assert body["revenue_group"] == "UP_TO_EXEMPT" and Decimal(str(body["exempt_ratio"])) == Decimal("0.8")
    assert (body["einvoice_status"], body["einvoice_deadline"], body["blocked"]) == ("NOT_REQUIRED", None, False)
    assert not {"EINVOICE_REGISTRATION_REQUIRED", "EINVOICE_REGISTRATION_OVERDUE"} & set(_codes(body))


async def test_exactly_one_billion_is_still_exempt(client):
    shop = await shop_with_cash(client)
    await _sell_units(client, shop, await _product(client, shop), 3, 10)

    body = await _get(client, shop["admin"])

    assert body["revenue_cumulative"] == 1_000_000_000 and body["revenue_group"] == "UP_TO_EXEMPT"
    assert body["current_quarter"]["vat_cum"] == 0 and body["einvoice_status"] == "NOT_REQUIRED"


async def test_crossing_one_billion_requires_einvoice_with_deadline_quarter_end_plus_30_days(client):
    shop = await shop_with_cash(client)
    product = await _product(client, shop)
    await _sell_units(client, shop, product, 11, 11)                        # Q4: 1,1 tỷ

    body = await _get(client, shop["admin"])

    assert body["einvoice_status"] == "REQUIRED_PENDING_REGISTRATION"
    assert body["einvoice_deadline"] == "2027-01-30"                       # 31/12/2026 + 30 ngày
    warning = _codes(body)["EINVOICE_REGISTRATION_REQUIRED"]
    assert warning["severity"] == "WARNING" and warning["params"] == {"deadline": "2027-01-30"}


async def test_einvoice_registration_overdue_is_critical(client):
    shop = await shop_with_cash(client)
    await _sell_units(client, shop, await _product(client, shop), 2, 11)    # Q1: hạn 30/4/2026, hôm nay 15/12

    body = await _get(client, shop["admin"])

    assert (body["einvoice_status"], body["einvoice_deadline"]) == ("REQUIRED_PENDING_REGISTRATION", "2026-04-30")
    assert _codes(body)["EINVOICE_REGISTRATION_OVERDUE"]["severity"] == "CRITICAL"
    assert "EINVOICE_REGISTRATION_REQUIRED" not in _codes(body)


async def test_registered_store_is_registered_without_einvoice_warning(client):
    shop = await shop_with_cash(client)
    await _sell_units(client, shop, await _product(client, shop), 2, 11)
    await db_execute("INSERT INTO einvoice_provider_configs (store_id, registration_status, registered_at) "
                     "VALUES (:s, 'ACCEPTED', now())", s=shop["store_id"])

    body = await _get(client, shop["admin"])

    assert (body["einvoice_status"], body["einvoice_deadline"]) == ("REGISTERED", None)
    assert not {"EINVOICE_REGISTRATION_REQUIRED", "EINVOICE_REGISTRATION_OVERDUE"} & set(_codes(body))


async def test_prior_year_over_one_billion_is_required_from_start_of_year(client):
    owner = await register_store(client)
    await client.put(PROFILE.format(2026), headers=owner["headers"], json={**PERCENT, "prior_year_revenue": 1_500_000_000})

    body = await _get(client, owner["headers"])

    assert (body["einvoice_status"], body["einvoice_deadline"]) == ("REQUIRED_PENDING_REGISTRATION", "2026-01-31")
    assert _codes(body)["EINVOICE_REGISTRATION_OVERDUE"]["params"] == {"deadline": "2026-01-31"}
    assert "PRIOR_YEAR_REVENUE_MISSING" not in _codes(body) and "PROFILE_MISSING" not in _codes(body)
    assert body["profile_exists"] is True


async def test_prior_year_revenue_missing_asks_for_input_unless_new_business(client):
    owner = await register_store(client)
    empty = await _get(client, owner["headers"])
    assert _codes(empty)["PRIOR_YEAR_REVENUE_MISSING"]["severity"] == "WARNING"
    assert empty["einvoice_status"] == "NOT_REQUIRED"

    await client.put(PROFILE.format(2026), headers=owner["headers"], json={**PERCENT, "business_start_date": "2026-03-01"})
    new_business = await _get(client, owner["headers"])
    assert "PRIOR_YEAR_REVENUE_MISSING" not in _codes(new_business)

    await client.put(PROFILE.format(2026), headers=owner["headers"], json={**PERCENT, "prior_year_revenue": 0})
    assert "PRIOR_YEAR_REVENUE_MISSING" not in _codes(await _get(client, owner["headers"]))


async def test_prior_year_revenue_from_data_needs_no_manual_input(client):
    shop = await shop_with_cash(client)
    product = await _product(client, shop)
    await sell_at(client, shop, product, vn(6, 6, year=2025), quantity="12")   # 2025: 1,2 tỷ
    await sell_at(client, shop, product, vn(2, 2), quantity="1")

    body = await _get(client, shop["admin"])

    assert "PRIOR_YEAR_REVENUE_MISSING" not in _codes(body)
    assert (body["einvoice_status"], body["einvoice_deadline"]) == ("REQUIRED_PENDING_REGISTRATION", "2026-01-31")


async def test_near_three_billion_warns_and_exactly_three_billion_is_computed(client):
    shop = await shop_with_cash(client)
    product = await _product(client, shop)
    await _sell_units(client, shop, product, 2, 24)

    near = await _get(client, shop["admin"])

    assert [(w["quarter"], w["code"]) for w in near["warnings"] if w["code"] == "NEAR_PCT_MAX"] == [(1, "NEAR_PCT_MAX")]
    assert near["blocked"] is False and Decimal(str(near["pct_max_ratio"])) == Decimal("0.8")
    await _sell_units(client, shop, product, 3, 6)                          # tổng đúng 3 tỷ
    exact = await _get(client, shop["admin"])
    assert exact["revenue_cumulative"] == 3_000_000_000 and exact["blocked"] is False
    assert exact["current_quarter"]["computed"] is True and exact["revenue_group"] == "ABOVE_EXEMPT"


async def test_over_three_billion_is_blocked_with_no_numbers_for_that_and_later_quarters(client):
    shop = await shop_with_cash(client)
    product = await _product(client, shop)
    await _sell_units(client, shop, product, 5, 30)
    await _sell_units(client, shop, product, 5, 1, day=16)                  # 3,1 tỷ ở Q2

    body = await _get(client, shop["admin"])

    assert body["blocked"] is True and body["revenue_group"] == "OVER_PCT_MAX"
    (over,) = [w for w in body["warnings"] if w["code"] == "OVER_PCT_MAX"]          # đúng MỘT cảnh báo, ở quý đầu tiên vượt
    assert (over["severity"], over["quarter"], over["params"]) == ("BLOCKING", 2, {"method_forced_next_year": "true"})
    assert _quarter_numbers(body, "computed") == [True, False, False, False]
    for quarter in body["quarters"][1:]:
        assert quarter["vat_cum"] is None and quarter["pit_cum"] is None and quarter["pit_period"] is None
    assert body["current_quarter"]["computed"] is False and body["revenue_cumulative"] == 3_100_000_000


@pytest.mark.usefixtures("profit_method_on")
async def test_profit_based_shows_provisional_estimate(client):
    shop = await shop_with_cash(client)
    product = await _product(client, shop)
    await client.put(PROFILE.format(2026), headers=shop["admin"], json={**PROFIT, "prior_year_revenue": 0})
    await _sell_units(client, shop, product, 2, 9)
    await _sell_units(client, shop, product, 5, 7)

    body = await _get(client, shop["admin"], 2026)

    assert body["pit_method"] == "PROFIT_BASED" and body["profile_exists"] is True
    assert _quarter_numbers(body, "revenue_cum")[:2] == [900_000_000, 1_600_000_000]
    assert body["quarters"][1]["pit_before_reduction_cum"] == 8_000_000 and body["quarters"][1]["pit_cum"] == 5_600_000
    assert body["quarters"][1]["vat_cum"] == 16_000_000
    assert "PROVISIONAL_IS_SUGGESTION" in _codes(body)


async def test_vat_reduction_needs_enabled_profile_and_issued_noted_einvoice(client):
    shop = await shop_with_cash(client)
    product = await _product(client, shop)
    assert (await client.patch(f"/api/v1/products/{product['id']}", headers=shop["admin"],
                               json={"vat_reduction_status": "ELIGIBLE"})).status_code == 200
    await client.put(PROFILE.format(2026), headers=shop["admin"],
                     json={**PERCENT, "vat_reduction_enabled": True, "prior_year_revenue": 0})
    invoice = await _sell_units(client, shop, product, 11, 20)              # Q4: 2 tỷ, trong hiệu lực giảm VAT

    without = await _get(client, shop["admin"])
    await add_einvoice(shop, invoice, status="PENDING", noted=True)
    pending = await _get(client, shop["admin"])
    await db_execute("UPDATE invoice_einvoices SET status = 'ISSUED', issued_at = now(), provider_ref = 'R1', "
                     "tax_authority_code = 'C1' WHERE invoice_id = :i", i=invoice["id"])
    issued = await _get(client, shop["admin"])

    assert without["current_quarter"]["vat_cum"] == 20_000_000 and pending["current_quarter"]["vat_cum"] == 20_000_000
    assert issued["current_quarter"]["vat_cum"] == 16_000_000                # 2 tỷ x 1% x 0,8
    assert "VAT_REDUCTION_NOT_APPLIED" not in _codes(without) and "VAT_REDUCTION_NOT_APPLIED" not in _codes(issued)


async def test_unsupported_industry_still_returns_draft_with_blocking_warning_and_products(client):
    shop = await shop_with_cash(client)
    goods = await make_product(client, shop["admin"], price=1_200_000_000, stock="5")
    service = await make_product(client, shop["admin"], price=600_000_000, stock="5",
                                 tax_category_code="SERVICES_CONSTRUCTION")
    await sell_at(client, shop, goods, vn(2, 2))
    await sell_at(client, shop, service, vn(2, 3))

    body = await _get(client, shop["admin"])

    assert body["blocked"] is True and body["revenue_cumulative"] == 1_800_000_000
    warning = _codes(body)["UNSUPPORTED_INDUSTRY"]
    assert warning["severity"] == "BLOCKING" and warning["params"]["industry_code"] == "SERVICE_NO_MATERIAL"
    assert [(p["product_id"], p["industry_code"]) for p in body["unsupported_products"]] == [
        (service["id"], "SERVICE_NO_MATERIAL")]
    q1 = body["quarters"][0]                    # ngưỡng và khoản trừ 1 tỷ xét trên TỔNG 1,8 tỷ; thuế chỉ phần DISTRIBUTION
    assert (q1["computed"], q1["partial"]) == (True, True)
    # revenue of the unsupported industry has no tax in it, so no figure is shown rather than a figure that is too low
    assert all(q1[name] is None for name in (
        "vat_cum", "vat_period", "pit_before_reduction_cum", "pit_cum", "pit_period", "total_cum", "total_period"))


async def test_returns_reduce_the_quarter_of_the_return(client):
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=100_000, stock="9")
    invoice = await sell_at(client, shop, product, vn(2, 10), quantity="3")
    await return_at(client, shop, invoice, vn(5, 10), quantity="1")

    body = await _get(client, shop["admin"])

    assert _quarter_numbers(body, "revenue_period")[:2] == [300_000, -100_000]
    assert _quarter_numbers(body, "revenue_cum")[:3] == [300_000, 200_000, 200_000]
    assert (2, "NEGATIVE_NET_REVENUE") in {(w["quarter"], w["code"]) for w in body["warnings"]}


async def test_quarter_boundary_uses_vietnam_time(client):
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=100_000, stock="9")
    await sell_at(client, shop, product, vn(3, 31, 23, 59, 59))
    await sell_at(client, shop, product, vn(4, 1, 0, 0, 1), quantity="2")

    body = await _get(client, shop["admin"])

    assert _quarter_numbers(body, "revenue_period")[:2] == [100_000, 200_000]


async def test_combo_parent_is_not_counted_twice(client):
    shop = await shop_with_cash(client)
    a = await make_product(client, shop["admin"], price=200_000, stock="5")
    b = await make_product(client, shop["admin"], price=100_000, stock="5")
    combo = await make_combo(client, shop["admin"], 300_000, [(a, "1"), (b, "1")])
    await sell_at(client, shop, combo, vn(2, 2))

    assert (await _get(client, shop["admin"]))["revenue_cumulative"] == 300_000


async def test_today_selects_current_quarter_and_future_year_is_empty(client, monkeypatch):
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=100_000, stock="9")
    await sell_at(client, shop, product, vn(2, 2))
    await sell_at(client, shop, product, vn(8, 8))
    monkeypatch.setattr(tax_controller, "_today", lambda: date(2026, 5, 10))

    mid_year = await _get(client, shop["admin"])
    future = await _get(client, shop["admin"], 2027)

    assert (mid_year["through_quarter"], mid_year["revenue_cumulative"], len(mid_year["quarters"])) == (2, 100_000, 2)
    assert mid_year["as_of_date"] == "2026-05-10"
    assert (future["through_quarter"], future["revenue_cumulative"]) == (1, 0)


async def test_summaries_are_isolated_between_stores(client):
    a, b = await shop_with_cash(client), await shop_with_cash(client)
    await _sell_units(client, a, await _product(client, a), 2, 3)
    category = await make_category(client, a)
    await spend(client, a, category, 100_000, when=vn(3, 3), document=("NONE", None))

    seen_by_b = await _get(client, b["admin"])

    assert seen_by_b["revenue_cumulative"] == 0 and seen_by_b["unsupported_products"] == []
    assert "EXPENSES_EXCLUDED" not in _codes(seen_by_b)
    assert (await _get(client, a["admin"]))["revenue_cumulative"] == 300_000_000


async def test_summary_does_not_write_a_profile(client):
    shop = await shop_with_cash(client)

    await _get(client, shop["admin"])

    assert (await db_execute("SELECT count(*) FROM tax_profiles WHERE store_id = :s", s=shop["store_id"]))[0][0] == 0


async def test_collector_warnings_duplicates_excluded_expenses_and_snapshot_mismatch(client):
    shop = await shop_with_cash(client)
    category = await make_category(client, shop)
    ref = ("HOA_DON", "HD-001")
    await spend(client, shop, category, 100_000, when=vn(2, 1), document=ref)
    await spend(client, shop, category, 200_000, when=vn(2, 2), document=("HOA_DON", " hd-001 "))   # trùng số (không phân biệt hoa thường)
    await spend(client, shop, category, 300_000, when=vn(2, 3), document=("NONE", None))
    voided = await spend(client, shop, category, 400_000, when=vn(2, 4))
    await void_expense(client, shop, voided)
    product = await make_product(client, shop["admin"], price=100_000, stock="9")
    drifted = await sell_at(client, shop, product, vn(3, 3))
    await db_execute("UPDATE invoice_details SET vat_rate_snapshot = 0.0200 WHERE invoice_id = :i", i=drifted["id"])

    body = await _get(client, shop["admin"])

    duplicate = _codes(body)["DUPLICATE_DOCUMENT_REF"]
    assert duplicate["severity"] == "WARNING"
    assert duplicate["params"] == {"document_type": "HOA_DON", "document_ref": "hd-001", "count": "2",
                                   "total_amount": "300000"}
    excluded = _codes(body)["EXPENSES_EXCLUDED"]
    assert excluded["severity"] == "INFO"
    assert excluded["params"] == {"count": "2", "NO_DOCUMENT": "1", "VOIDED": "1"}
    assert _codes(body)["SNAPSHOT_RATE_MISMATCH"]["params"] == {"count": "1"}
