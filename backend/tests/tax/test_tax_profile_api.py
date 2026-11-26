"""GET/PUT /api/v1/tax/profiles/{year} (S4): khóa phương pháp 2 năm, ép FORCED_OVER_3B, quyền, EXPIRED, cách ly cửa hàng."""
import asyncio

import pytest

from app.core.config import settings
from tests.helpers import db_execute, ready_staff, register_store
from tests.tax.declaration_helpers import PERCENT, PROFIT
from tests.tax.source_helpers import make_product, sell_at, shop_with_cash, vn

URL = "/api/v1/tax/profiles/{}"


async def _put(client, headers, year: int, body: dict):
    return await client.put(URL.format(year), headers=headers, json=body)


async def _rows(store_id: str) -> int:
    return (await db_execute("SELECT count(*) FROM tax_profiles WHERE store_id = :s", s=store_id))[0][0]


async def test_get_missing_profile_returns_defaults_and_writes_nothing(client):
    owner = await register_store(client)

    res = await client.get(URL.format(2026), headers=owner["headers"])

    assert res.status_code == 200, res.text
    body = res.json()
    assert body["exists"] is False and body["tax_year"] == 2026
    assert (body["pit_method"], body["method_source"], body["method_locked_until_year"]) == (
        "REVENUE_PERCENT", "CHOSEN", None)
    assert (body["provisional_mode"], body["vat_reduction_enabled"], body["pit_reduction_enabled"]) == (
        "INDUSTRY_RATE_ON_REVENUE", False, True)
    assert (body["einvoice_status"], body["einvoice_deadline"]) == ("NOT_REQUIRED", None)
    assert body["prior_year_revenue"] is None and body["prior_year_revenue_source"] == "NONE"
    assert await _rows(owner["store_id"]) == 0


async def test_put_creates_then_updates_and_audits_only_real_changes(client):
    owner = await register_store(client)
    body = {**PERCENT, "prior_year_revenue": 400_000_000, "business_start_date": "2020-05-01", "location_code": "HN-01",
            "provisional_mode": "PROFIT_RATE_ON_REVENUE", "vat_reduction_enabled": True, "pit_reduction_enabled": False}

    created = await _put(client, owner["headers"], 2026, body)
    again = await _put(client, owner["headers"], 2026, body)                    # cùng nội dung: không ghi audit thêm
    changed = await _put(client, owner["headers"], 2026, {**body, "location_code": "HCM-02"})
    read = await client.get(URL.format(2026), headers=owner["headers"])

    assert created.status_code == again.status_code == changed.status_code == 200
    assert created.json()["exists"] is True and created.json()["location_code"] == "HN-01"
    assert read.json() == changed.json() and read.json()["location_code"] == "HCM-02"
    assert read.json()["prior_year_revenue"] == 400_000_000 and read.json()["vat_reduction_enabled"] is True
    audits = await db_execute("SELECT action_type, function_module, (before_data IS NULL OR before_data = 'null'::jsonb) FROM audit_logs "
                              "WHERE store_id = :s AND function_module = 'TAX' ORDER BY id", s=owner["store_id"])
    assert audits == [("PROFILE_UPDATE", "TAX", True), ("PROFILE_UPDATE", "TAX", False)]
    assert await _rows(owner["store_id"]) == 1


async def test_put_omitted_fields_take_defaults(client):
    owner = await register_store(client)
    await _put(client, owner["headers"], 2026, {**PERCENT, "location_code": "X", "vat_reduction_enabled": True})

    res = await _put(client, owner["headers"], 2026, PERCENT)

    assert res.json()["location_code"] is None and res.json()["vat_reduction_enabled"] is False
    assert res.json()["pit_reduction_enabled"] is True


@pytest.mark.parametrize("body", [
    {},                                                                    # thiếu pit_method
    {"pit_method": "MAGIC"},
    {**PERCENT, "store_id": "11111111-1111-1111-1111-111111111111"},       # storeId không nhận từ thân
    {**PERCENT, "tax_year": 2027},
    {**PERCENT, "prior_year_revenue": -1},
    {**PERCENT, "prior_year_revenue": 1.5},
    {**PERCENT, "prior_year_revenue": "100"},
    {**PERCENT, "location_code": "x" * 21},
    {**PERCENT, "provisional_mode": "ALL"},
    {**PERCENT, "vat_reduction_enabled": "yes"},
    {**PERCENT, "business_start_date": "01/05/2020"},
])
async def test_put_rejects_invalid_body(client, body):
    owner = await register_store(client)

    res = await _put(client, owner["headers"], 2026, body)

    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"
    assert await _rows(owner["store_id"]) == 0


@pytest.mark.parametrize("year", [2025, 2101, 0])
async def test_year_outside_range_is_tax_period_invalid(client, year):
    owner = await register_store(client)

    for res in (await client.get(URL.format(year), headers=owner["headers"]),
                await _put(client, owner["headers"], year, PERCENT)):
        assert res.status_code == 400 and res.json()["code"] == "TAX_PERIOD_INVALID"
    assert await _rows(owner["store_id"]) == 0


@pytest.mark.usefixtures("profit_method_on")
async def test_profit_based_locks_this_and_next_year(client):
    owner = await register_store(client)
    chosen = await _put(client, owner["headers"], 2026, PROFIT)
    assert (chosen.json()["pit_method"], chosen.json()["method_locked_until_year"], chosen.json()["method_source"]) == (
        "PROFIT_BASED", 2027, "CHOSEN")

    same_year = await _put(client, owner["headers"], 2026, PERCENT)           # chính hồ sơ 2026 đã khóa
    next_year = await _put(client, owner["headers"], 2027, PERCENT)
    default_next = await client.get(URL.format(2027), headers=owner["headers"])
    ok_next = await _put(client, owner["headers"], 2027, PROFIT)
    after_lock = await _put(client, owner["headers"], 2028, PERCENT)

    for res in (same_year, next_year):
        assert res.status_code == 422 and res.json()["code"] == "TAX_METHOD_LOCKED"
        assert res.json()["details"] == {"required_method": "PROFIT_BASED", "reason": "LOCKED",
                                         "locked_until_year": 2027}
    assert default_next.json()["exists"] is False and default_next.json()["pit_method"] == "PROFIT_BASED"
    assert ok_next.status_code == 200 and ok_next.json()["method_locked_until_year"] == 2027
    assert after_lock.status_code == 200 and after_lock.json()["pit_method"] == "REVENUE_PERCENT"
    assert await _rows(owner["store_id"]) == 3                                # 2027 bị từ chối không để lại dòng rỗng


@pytest.mark.usefixtures("profit_method_on")
async def test_percent_year_can_be_resaved_and_profit_keeps_first_lock(client):
    owner = await register_store(client)
    assert (await _put(client, owner["headers"], 2026, PERCENT)).status_code == 200
    assert (await _put(client, owner["headers"], 2026, PERCENT)).status_code == 200      # lặp lại vẫn được
    assert (await _put(client, owner["headers"], 2026, PROFIT)).json()["method_locked_until_year"] == 2027
    assert (await _put(client, owner["headers"], 2026, PROFIT)).json()["method_locked_until_year"] == 2027


@pytest.mark.usefixtures("profit_method_on")
async def test_manual_prior_revenue_over_3b_forces_profit_based(client):
    owner = await register_store(client)
    manual = {"prior_year_revenue": 3_500_000_000}

    refused = await _put(client, owner["headers"], 2026, {**PERCENT, **manual})
    forced = await _put(client, owner["headers"], 2026, {**PROFIT, **manual})
    at_limit = await _put(client, owner["headers"], 2027, {**PERCENT, "prior_year_revenue": 3_000_000_000})

    assert refused.status_code == 422 and refused.json()["code"] == "TAX_METHOD_LOCKED"
    assert refused.json()["details"]["reason"] == "FORCED_OVER_3B"
    assert forced.status_code == 200
    assert (forced.json()["method_source"], forced.json()["method_locked_until_year"]) == ("FORCED_OVER_3B", 2026)
    assert at_limit.status_code == 200                                         # đúng 3 tỷ không bị ép


@pytest.mark.usefixtures("profit_method_on")
async def test_prior_year_revenue_from_invoices_over_3b_forces_next_year(client):
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=100_000_000, stock="40")
    await sell_at(client, shop, product, vn(5, 5), quantity="31")             # 3,1 tỷ trong năm 2026

    default_next = await client.get(URL.format(2027), headers=shop["admin"])
    refused = await _put(client, shop["admin"], 2027, PERCENT)
    forced = await _put(client, shop["admin"], 2027, PROFIT)
    still_free = await _put(client, shop["admin"], 2026, PERCENT)              # 2026 không bị ép bởi chính doanh thu 2026

    assert default_next.json()["pit_method"] == "PROFIT_BASED"
    assert default_next.json()["method_source"] == "FORCED_OVER_3B"
    assert default_next.json()["prior_year_revenue_effective"] == 3_100_000_000
    assert default_next.json()["prior_year_revenue_source"] == "DATA"
    assert refused.status_code == 422 and refused.json()["details"]["reason"] == "FORCED_OVER_3B"
    assert forced.status_code == 200 and forced.json()["method_source"] == "FORCED_OVER_3B"
    assert still_free.status_code == 200


@pytest.mark.usefixtures("profit_method_on")
async def test_manual_prior_revenue_wins_when_larger_than_previous_year_data(client):
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=100_000, stock="5")
    await sell_at(client, shop, product, vn(5, 5))

    res = await _put(client, shop["admin"], 2027, {**PROFIT, "prior_year_revenue": 5_000_000_000})

    assert res.status_code == 200                                              # max(100.000 từ dữ liệu, 5 tỷ nhập tay)
    assert res.json()["prior_year_revenue"] == 5_000_000_000
    assert res.json()["prior_year_revenue_effective"] == 5_000_000_000 and res.json()["prior_year_revenue_source"] == "MANUAL"
    assert res.json()["method_source"] == "FORCED_OVER_3B"


async def test_manual_prior_over_1b_requires_einvoice_from_start_of_year(client):
    owner = await register_store(client)
    await _put(client, owner["headers"], 2026, {**PERCENT, "prior_year_revenue": 1_200_000_000})

    body = (await client.get(URL.format(2026), headers=owner["headers"])).json()

    assert body["einvoice_status"] == "REQUIRED_PENDING_REGISTRATION" and body["einvoice_deadline"] == "2026-01-31"


async def test_registered_store_shows_registered(client):
    owner = await register_store(client)
    await _put(client, owner["headers"], 2026, {**PERCENT, "prior_year_revenue": 1_200_000_000})
    await db_execute("INSERT INTO einvoice_provider_configs (store_id, registration_status, registered_at) "
                     "VALUES (:s, 'ACCEPTED', now())", s=owner["store_id"])

    body = (await client.get(URL.format(2026), headers=owner["headers"])).json()

    assert body["einvoice_status"] == "REGISTERED" and body["einvoice_deadline"] is None


async def test_concurrent_first_puts_leave_one_row(client):
    owner = await register_store(client)

    results = await asyncio.gather(*[_put(client, owner["headers"], 2026, {**PERCENT, "location_code": f"L{i}"})
                                     for i in range(4)])

    assert [r.status_code for r in results] == [200] * 4
    assert await _rows(owner["store_id"]) == 1


@pytest.mark.usefixtures("profit_method_on")
async def test_profiles_are_isolated_between_stores(client):
    a, b = await register_store(client), await register_store(client)
    await _put(client, a["headers"], 2026, {**PROFIT, "location_code": "A-ONLY"})

    seen_by_b = await client.get(URL.format(2026), headers=b["headers"])
    b_put = await _put(client, b["headers"], 2026, PERCENT)
    a_again = await client.get(URL.format(2026), headers=a["headers"])
    b_next = await client.get(URL.format(2027), headers=b["headers"])

    assert seen_by_b.json()["exists"] is False and seen_by_b.json()["location_code"] is None
    assert b_put.status_code == 200 and b_put.json()["pit_method"] == "REVENUE_PERCENT"   # khóa của A không áp cho B
    assert a_again.json()["pit_method"] == "PROFIT_BASED" and a_again.json()["location_code"] == "A-ONLY"
    assert b_next.json()["pit_method"] == "REVENUE_PERCENT"


@pytest.mark.parametrize("role", ["MANAGER", "STAFF"])
async def test_role_without_flag_is_denied(client, role):
    owner = await register_store(client)
    staff = await ready_staff(client, owner["headers"], role=role)

    read = await client.get(URL.format(2026), headers=staff["headers"])
    write = await _put(client, staff["headers"], 2026, PERCENT)

    for res in (read, write):
        assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED"
    assert await _rows(owner["store_id"]) == 0


async def test_flags_are_delegable_to_any_user_view_reads_manage_writes(client):
    owner = await register_store(client)
    viewer = await ready_staff(client, owner["headers"], role="STAFF", permissions={"grant": ["tax.view"]})
    manager = await ready_staff(client, owner["headers"], role="STAFF", permissions={"grant": ["tax.manage"]})

    assert (await client.get(URL.format(2026), headers=viewer["headers"])).status_code == 200
    denied = await _put(client, viewer["headers"], 2026, PERCENT)
    assert denied.status_code == 403 and denied.json()["code"] == "PERMISSION_DENIED"
    assert (await client.get(URL.format(2026), headers=manager["headers"])).status_code == 200   # manage cũng đọc được
    assert (await _put(client, manager["headers"], 2026, PERCENT)).status_code == 200


async def test_missing_token_is_401(client):
    assert (await client.get(URL.format(2026))).status_code == 401
    assert (await client.put(URL.format(2026), json=PERCENT)).status_code == 401


async def test_expired_subscription_reads_but_cannot_write(client, monkeypatch):
    monkeypatch.setattr(settings, "ENFORCE_SUBSCRIPTION_READ_ONLY", True)
    owner = await register_store(client)
    assert (await _put(client, owner["headers"], 2026, PERCENT)).status_code == 200
    await db_execute("UPDATE store_subscriptions SET status = 'EXPIRED' WHERE store_id = :s", s=owner["store_id"])

    read = await client.get(URL.format(2026), headers=owner["headers"])
    write = await _put(client, owner["headers"], 2026, {**PERCENT, "location_code": "NEW"})
    invalid = await _put(client, owner["headers"], 2026, {})                      # 403 gói thắng 400 thân

    assert read.status_code == 200 and read.json()["location_code"] is None
    for res in (write, invalid):
        assert res.status_code == 403 and res.json()["code"] == "SUBSCRIPTION_READ_ONLY"
