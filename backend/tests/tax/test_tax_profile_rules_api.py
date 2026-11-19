"""Vòng sửa S4: gỡ hồ sơ bị ép, xung đột năm sau, khóa tuần tự, METHOD_CONFLICT, max(dữ liệu, nhập tay), ngày bắt đầu KD."""
import asyncio
from datetime import date

import pytest
from sqlalchemy import text
from sqlalchemy.ext.asyncio import create_async_engine
from sqlalchemy.pool import NullPool

import app.modules.tax.api.controller as tax_controller
from app.core.config import settings
from tests.helpers import db_execute, register_store
from tests.tax.declaration_helpers import PERCENT, PROFIT, insert_declaration
from tests.tax.source_helpers import make_category, make_product, sell_at, shop_with_cash, spend, vn

URL = "/api/v1/tax/profiles/{}"
SUMMARY = "/api/v1/tax/summary"
DOC = "/api/v1/tax/expenses/{}/document"
THREE_B = 3_000_000_000


@pytest.fixture(autouse=True)
def today(monkeypatch):
    monkeypatch.setattr(tax_controller, "_today", lambda: date(2026, 12, 15))


async def _put(client, headers, year: int, body: dict):
    return await client.put(URL.format(year), headers=headers, json=body)


async def _methods(store_id: str) -> dict[int, str]:
    rows = await db_execute("SELECT tax_year, pit_method FROM tax_profiles WHERE store_id = :s", s=store_id)
    return {year: method for year, method in rows}


@pytest.mark.usefixtures("profit_method_on")
async def test_forced_profile_can_be_released_after_correcting_prior_revenue(client):
    owner = await register_store(client)
    wrong = {"prior_year_revenue": 3_500_000_000}
    forced = await _put(client, owner["headers"], 2026, {**PROFIT, **wrong})
    assert forced.json()["method_source"] == "FORCED_OVER_3B"

    still_forced = await _put(client, owner["headers"], 2026, {**PERCENT, **wrong})
    corrected = await _put(client, owner["headers"], 2026, {**PERCENT, "prior_year_revenue": 2_000_000_000})

    assert still_forced.status_code == 422 and still_forced.json()["details"]["reason"] == "FORCED_OVER_3B"
    assert corrected.status_code == 200
    assert (corrected.json()["pit_method"], corrected.json()["method_source"],
            corrected.json()["method_locked_until_year"]) == ("REVENUE_PERCENT", "CHOSEN", None)


@pytest.mark.usefixtures("profit_method_on")
async def test_chosen_profit_keeps_chosen_source_and_lock_when_prior_revenue_over_three_billion(client):
    owner = await register_store(client)
    await _put(client, owner["headers"], 2026, PROFIT)                        # CHOSEN, khóa đến 2027

    res = await _put(client, owner["headers"], 2026, {**PROFIT, "prior_year_revenue": 3_500_000_000})

    assert (res.json()["method_source"], res.json()["method_locked_until_year"]) == ("CHOSEN", 2027)


@pytest.mark.usefixtures("profit_method_on")
async def test_profit_for_year_conflicts_with_existing_next_year_percent_profile(client):
    owner = await register_store(client)
    assert (await _put(client, owner["headers"], 2027, PERCENT)).status_code == 200

    conflict = await _put(client, owner["headers"], 2026, PROFIT)
    percent_ok = await _put(client, owner["headers"], 2026, PERCENT)

    assert conflict.status_code == 422 and conflict.json()["code"] == "TAX_METHOD_LOCKED"
    assert conflict.json()["details"] == {"required_method": "REVENUE_PERCENT", "reason": "NEXT_YEAR_CONFLICT",
                                          "locked_until_year": 2027, "conflicting_year": 2027}
    assert percent_ok.status_code == 200
    assert await _methods(owner["store_id"]) == {2026: "REVENUE_PERCENT", 2027: "REVENUE_PERCENT"}


@pytest.mark.usefixtures("profit_method_on")
async def test_profit_for_year_is_fine_when_next_year_is_already_profit(client):
    owner = await register_store(client)
    assert (await _put(client, owner["headers"], 2027, PROFIT)).status_code == 200

    assert (await _put(client, owner["headers"], 2026, PROFIT)).status_code == 200


@pytest.mark.usefixtures("profit_method_on")
async def test_forced_year_does_not_conflict_with_next_year_percent(client):
    owner = await register_store(client)
    await _put(client, owner["headers"], 2027, PERCENT)

    forced = await _put(client, owner["headers"], 2026, {**PROFIT, "prior_year_revenue": 3_500_000_000})

    assert forced.status_code == 200 and forced.json()["method_locked_until_year"] == 2026


@pytest.mark.usefixtures("profit_method_on")
async def test_concurrent_puts_of_adjacent_years_are_serialized_and_consistent(client):
    for _ in range(3):
        owner = await register_store(client)

        first, second = await asyncio.gather(_put(client, owner["headers"], 2026, PROFIT),
                                             _put(client, owner["headers"], 2027, PERCENT))

        assert sorted([first.status_code, second.status_code]) == [200, 422]
        loser = first if first.status_code == 422 else second
        assert loser.json()["code"] == "TAX_METHOD_LOCKED"
        methods = await _methods(owner["store_id"])
        assert not (methods.get(2026) == "PROFIT_BASED" and methods.get(2027) == "REVENUE_PERCENT")


async def test_get_profile_and_summary_warn_method_conflict_without_changing_the_profile(client):
    shop = await shop_with_cash(client)
    assert (await _put(client, shop["admin"], 2026, PERCENT)).status_code == 200
    product = await make_product(client, shop["admin"], price=100_000_000, stock="40")
    await sell_at(client, shop, product, vn(6, 6, year=2025), quantity="31")   # doanh thu 2025 tăng vượt 3 tỷ sau khi lưu

    profile = (await client.get(URL.format(2026), headers=shop["admin"])).json()
    summary = (await client.get(SUMMARY, params={"year": 2026}, headers=shop["admin"])).json()

    for warnings in (profile["warnings"], summary["warnings"]):
        (conflict,) = [w for w in warnings if w["code"] == "METHOD_CONFLICT"]
        assert conflict["severity"] == "WARNING" and conflict["quarter"] is None
        assert conflict["params"] == {"stored_method": "REVENUE_PERCENT", "required_method": "PROFIT_BASED",
                                      "reason": "FORCED_OVER_3B"}
    assert profile["pit_method"] == "REVENUE_PERCENT"                          # không tự sửa
    assert await _methods(shop["store_id"]) == {2026: "REVENUE_PERCENT"}


async def test_no_method_conflict_warning_for_consistent_or_missing_profiles(client):
    owner = await register_store(client)
    assert (await client.get(URL.format(2026), headers=owner["headers"])).json()["warnings"] == []
    await _put(client, owner["headers"], 2026, PROFIT)

    body = (await client.get(URL.format(2026), headers=owner["headers"])).json()
    summary = (await client.get(SUMMARY, params={"year": 2026}, headers=owner["headers"])).json()

    assert body["warnings"] == [] and "METHOD_CONFLICT" not in {w["code"] for w in summary["warnings"]}


@pytest.mark.parametrize("data_amount, manual, expected_effective, source", [
    (500_000_000, 2_000_000_000, 2_000_000_000, "MANUAL"),   # nhập tay 2 tỷ > dữ liệu 500tr: lấy nhập tay
    (1_200_000_000, 0, 1_200_000_000, "DATA"),               # dữ liệu 1,2 tỷ > nhập tay 0: lấy dữ liệu
    (0, 700_000_000, 700_000_000, "MANUAL"),                 # không có dữ liệu: dùng nhập tay
])
async def test_prior_year_revenue_is_max_of_data_and_manual(client, data_amount, manual, expected_effective, source):
    shop = await shop_with_cash(client)
    if data_amount:
        product = await make_product(client, shop["admin"], price=data_amount, stock="2")
        await sell_at(client, shop, product, vn(6, 6, year=2025))

    res = await _put(client, shop["admin"], 2026, {**PERCENT, "prior_year_revenue": manual})

    assert res.status_code == 200
    assert res.json()["prior_year_revenue_effective"] == expected_effective
    assert res.json()["prior_year_revenue_source"] == source
    required = res.json()["einvoice_status"] == "REQUIRED_PENDING_REGISTRATION"
    assert required is (expected_effective > 1_000_000_000)


@pytest.mark.usefixtures("profit_method_on")
async def test_manual_prior_over_three_billion_forces_even_when_data_is_small(client):
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=100_000, stock="5")
    await sell_at(client, shop, product, vn(6, 6, year=2025))

    refused = await _put(client, shop["admin"], 2026, {**PERCENT, "prior_year_revenue": THREE_B + 1})

    assert refused.status_code == 422 and refused.json()["details"]["reason"] == "FORCED_OVER_3B"


@pytest.mark.parametrize("start, ok", [
    ("1899-12-31", False), ("1900-01-01", True), ("2026-12-31", True), ("2027-01-01", False),
])
async def test_business_start_date_must_be_between_1900_and_tax_year(client, start, ok):
    owner = await register_store(client)

    res = await _put(client, owner["headers"], 2026, {**PERCENT, "business_start_date": start})

    assert (res.status_code == 200) is ok
    if not ok:
        assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"
        assert res.json()["details"]["fields"][0]["field"] == "business_start_date"
        assert await _methods(owner["store_id"]) == {}


async def test_document_update_waits_for_profile_lock_then_sees_the_finalized_period(client):
    shop = await shop_with_cash(client)
    category = await make_category(client, shop)
    expense = await spend(client, shop, category, 100_000, when=vn(2, 10))
    assert (await _put(client, shop["admin"], 2026, PERCENT)).status_code == 200
    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    holder = await engine.connect()
    try:
        await holder.execute(text("SELECT id FROM tax_profiles WHERE store_id = :s FOR UPDATE"),
                             {"s": shop["store_id"]})                          # như finalize S5: khóa hồ sơ trước
        body = {"document_type": "HOA_DON", "document_ref": "HD-NEW", "pit_expense_group": "E"}
        task = asyncio.create_task(client.put(DOC.format(expense["id"]), headers=shop["admin"], json=body))
        await asyncio.sleep(0.7)
        assert not task.done()                                                  # chờ khóa chia sẻ dòng hồ sơ
        await insert_declaration(shop, status="FINALIZED", period_no=1)
        await holder.commit()
        res = await asyncio.wait_for(task, 15)
    finally:
        await holder.close()
        await engine.dispose()

    assert res.status_code == 409 and res.json()["code"] == "TAX_PERIOD_FINALIZED"
    assert (await db_execute("SELECT pit_expense_group FROM expenses WHERE id = :i", i=expense["id"]))[0][0] == "D"


async def test_unchanged_document_in_closed_period_is_a_noop_200_without_audit(client):
    shop = await shop_with_cash(client)
    category = await make_category(client, shop)
    expense = await spend(client, shop, category, 100_000, when=vn(2, 10), document=("HOA_DON", "HD-7"), group="D")
    await insert_declaration(shop, status="FINALIZED", period_no=1)
    same = {"document_type": "HOA_DON", "document_ref": "HD-7", "pit_expense_group": "D"}

    unchanged = await client.put(DOC.format(expense["id"]), headers=shop["admin"], json=same)
    changed = await client.put(DOC.format(expense["id"]), headers=shop["admin"], json={**same, "pit_expense_group": "E"})

    assert unchanged.status_code == 200 and unchanged.json()["pit_expense_group"] == "D"
    assert changed.status_code == 409 and changed.json()["code"] == "TAX_PERIOD_FINALIZED"
    audits = await db_execute("SELECT count(*) FROM audit_logs WHERE target_id = :i AND action_type = "
                              "'SET_TAX_DOCUMENT'", i=expense["id"])
    assert audits[0][0] == 0
