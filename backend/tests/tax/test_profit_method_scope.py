"""M11 scope decision (spec 16 point 51): PIT on revenue only while TAX_PROFIT_METHOD_ENABLED is False."""
import pytest

from app.core.config import settings
from tests.tax.declaration_api_helpers import DECL, JAN_10, body, create, finalize, freeze_clock, preview, quarter
from tests.tax.declaration_helpers import PERCENT, PROFIT
from tests.tax.source_helpers import shop_with_cash

PROFILE = "/api/v1/tax/profiles/{}"
SUMMARY = "/api/v1/tax/summary"
OVER_3B = 3_500_000_000


def _flag(monkeypatch, value: bool) -> None:
    monkeypatch.setattr(settings, "TAX_PROFIT_METHOD_ENABLED", value)


async def _put(client, shop, payload, year=2026):
    return await client.put(PROFILE.format(year), headers=shop["admin"], json=payload)


async def _stored_profit_profile(client, monkeypatch, shop) -> None:
    """A PROFIT_BASED profile that exists in the DB, then the flag goes off (the legacy-row case)."""
    _flag(monkeypatch, True)
    res = await _put(client, shop, {**PROFIT, "prior_year_revenue": 0})
    assert res.status_code == 200, res.text
    _flag(monkeypatch, False)


def test_flag_defaults_to_false():
    assert settings.TAX_PROFIT_METHOD_ENABLED is False


async def test_put_profit_based_rejected_when_flag_off(client):
    shop = await shop_with_cash(client)

    res = await _put(client, shop, PROFIT)

    assert res.status_code == 422, res.text
    assert res.json()["code"] == "TAX_PROFIT_METHOD_UNSUPPORTED"
    assert (await client.get(PROFILE.format(2026), headers=shop["admin"])).json()["exists"] is False


async def test_new_profile_defaults_to_revenue_percent_and_in_scope(client):
    shop = await shop_with_cash(client)

    got = (await client.get(PROFILE.format(2026), headers=shop["admin"])).json()
    saved = await _put(client, shop, PERCENT)

    assert (got["pit_method"], got["scope_status"], got["scope_reason"], got["profit_method_enabled"]) == (
        "REVENUE_PERCENT", "IN_SCOPE", None, False)
    assert saved.status_code == 200 and saved.json()["scope_status"] == "IN_SCOPE"


async def test_put_profit_based_allowed_when_flag_on(client, profit_method_on):
    shop = await shop_with_cash(client)

    res = await _put(client, shop, {**PROFIT, "prior_year_revenue": 0})

    assert res.status_code == 200, res.text
    assert res.json()["pit_method"] == "PROFIT_BASED" and res.json()["scope_status"] == "IN_SCOPE"


async def test_prior_revenue_over_3b_is_not_forced_and_reports_out_of_scope(client):
    shop = await shop_with_cash(client)

    res = await _put(client, shop, {**PERCENT, "prior_year_revenue": OVER_3B})
    summary = await client.get(SUMMARY, headers=shop["admin"], params={"year": 2026})

    assert res.status_code == 200, res.text
    assert res.json()["pit_method"] == "REVENUE_PERCENT"
    assert (res.json()["scope_status"], res.json()["scope_reason"]) == ("OUT_OF_SCOPE", "FORCED_OVER_3B")
    assert (summary.json()["scope_status"], summary.json()["scope_reason"]) == ("OUT_OF_SCOPE", "FORCED_OVER_3B")
    assert summary.json()["pit_method"] == "REVENUE_PERCENT"


async def test_over_3b_blocks_declaration_preview_create_with_out_of_scope(client):
    shop = await shop_with_cash(client)
    await _put(client, shop, {**PERCENT, "prior_year_revenue": OVER_3B})

    for call in (preview, create):
        res = await call(client, shop["admin"], quarter(1))
        assert res.status_code == 422, res.text
        assert res.json()["code"] == "TAX_OUT_OF_SCOPE"
        assert res.json()["details"]["reason"] == "FORCED_OVER_3B"


async def test_stored_profit_profile_still_readable_but_out_of_scope(client, monkeypatch):
    shop = await shop_with_cash(client)
    await _stored_profit_profile(client, monkeypatch, shop)

    profile = await client.get(PROFILE.format(2026), headers=shop["admin"])
    summary = await client.get(SUMMARY, headers=shop["admin"], params={"year": 2026})

    assert profile.status_code == summary.status_code == 200
    assert profile.json()["pit_method"] == "PROFIT_BASED"
    assert (profile.json()["scope_status"], profile.json()["scope_reason"]) == ("OUT_OF_SCOPE", "LOCKED")  # CHOSEN profit profile is 2-year locked
    assert summary.json()["scope_status"] == "OUT_OF_SCOPE"


async def test_stored_profit_profile_blocks_preview_create_and_annual_settlement(client, monkeypatch):
    shop = await shop_with_cash(client)
    await _stored_profit_profile(client, monkeypatch, shop)

    for payload in (quarter(1), body("ANNUAL_SETTLEMENT", 0)):
        for call in (preview, create):
            res = await call(client, shop["admin"], payload)
            assert res.status_code == 422, res.text
            assert res.json()["code"] == "TAX_PROFIT_METHOD_UNSUPPORTED"


async def test_stored_profit_profile_can_switch_back_to_percent_ignoring_lock(client, monkeypatch):
    shop = await shop_with_cash(client)
    await _stored_profit_profile(client, monkeypatch, shop)

    res = await _put(client, shop, {**PERCENT, "prior_year_revenue": 0})

    assert res.status_code == 200, res.text
    assert res.json()["pit_method"] == "REVENUE_PERCENT" and res.json()["scope_status"] == "IN_SCOPE"


async def test_existing_draft_cannot_be_recomputed_or_finalized_after_switch_off(client, monkeypatch):
    """A PROFIT_BASED draft created while the flag was on: stored draft readable, finalize blocked when off."""
    shop = await shop_with_cash(client)
    _flag(monkeypatch, True)
    await _put(client, shop, {**PROFIT, "prior_year_revenue": 0})
    made = await create(client, shop["admin"], quarter(1))
    assert made.status_code in (200, 201), made.text
    declaration = made.json()
    _flag(monkeypatch, False)
    freeze_clock(monkeypatch, JAN_10)

    read = await client.get(f"{DECL}/{declaration['id']}", headers=shop["admin"])
    done = await finalize(client, shop["admin"], declaration["id"], declaration["inputs_hash"])
    again = await create(client, shop["admin"], quarter(1))

    assert read.status_code == 200
    assert done.status_code == again.status_code == 422
    assert done.json()["code"] == again.json()["code"] == "TAX_PROFIT_METHOD_UNSUPPORTED"


async def test_percent_declaration_unaffected_when_flag_off(client):
    shop = await shop_with_cash(client)
    await _put(client, shop, {**PERCENT, "prior_year_revenue": 0})

    res = await preview(client, shop["admin"], quarter(1))

    assert res.status_code == 200, res.text


async def test_annual_settlement_blocked_for_percent_profile_and_hidden_in_available_types(client):
    shop = await shop_with_cash(client)
    saved = (await _put(client, shop, {**PERCENT, "prior_year_revenue": 0})).json()
    summary = (await client.get(SUMMARY, headers=shop["admin"], params={"year": 2026})).json()

    for call in (preview, create):
        res = await call(client, shop["admin"], body("ANNUAL_SETTLEMENT", 0))
        assert res.status_code == 422, res.text
        assert res.json()["code"] == "TAX_PROFIT_METHOD_UNSUPPORTED"

    assert saved["available_types"] == summary["available_types"] == ["QUARTER", "ANNUAL_NOTICE"]


async def test_available_types_include_settlement_when_flag_on_and_empty_when_out_of_scope(client, monkeypatch):
    shop = await shop_with_cash(client)
    _flag(monkeypatch, True)
    on = (await _put(client, shop, {**PERCENT, "prior_year_revenue": 0})).json()
    _flag(monkeypatch, False)
    other = await shop_with_cash(client)
    over = (await _put(client, other, {**PERCENT, "prior_year_revenue": OVER_3B})).json()

    assert on["available_types"] == ["QUARTER", "ANNUAL_NOTICE", "ANNUAL_SETTLEMENT"]
    assert over["available_types"] == []
