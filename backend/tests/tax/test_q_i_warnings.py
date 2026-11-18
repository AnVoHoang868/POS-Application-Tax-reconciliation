"""Q-I (spec 16): EXPENSE_EXCEEDS_REVENUE and DEDUCTION_OVERLAP_COGS are warnings only, never blocking."""
from tests.tax.declaration_api_helpers import (
    JAN_10, PROFIT, body, clock, freeze_clock, preview, put_profile, seed_case_d,
)
from tests.m3_helpers import create_account
from tests.tax.source_helpers import make_category, make_product, sell_at, shop_with_cash, spend, vn

__all__ = ["clock"]
DOC = "/api/v1/tax/expenses/{}/document"
MIL = 1_000_000


def _codes(declaration: dict) -> dict:
    return {w["code"]: w for w in declaration["warnings"]}


async def _profit_shop(client, monkeypatch):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PROFIT)
    freeze_clock(monkeypatch, JAN_10)
    bank = await create_account(client, shop["admin"], account_type="BANK", opening_balance=600 * MIL)
    return shop, bank, await make_category(client, shop)


async def test_expense_above_revenue_warns_keeps_l13_zero_and_does_not_block(client, monkeypatch):
    shop, bank, category = await _profit_shop(client, monkeypatch)
    product = await make_product(client, shop["admin"], price=100 * MIL, stock="5")
    await sell_at(client, shop, product, vn(5, 5))
    await spend(client, shop, category, 300 * MIL, account=bank, when=vn(6, 1), group="D")

    res = await preview(client, shop["admin"], body("ANNUAL_SETTLEMENT"))
    declaration = res.json()
    settlement = declaration["result"]["settlement"]
    warning = _codes(declaration)["EXPENSE_EXCEEDS_REVENUE"]

    assert (settlement["l09"], settlement["l10"], settlement["l11"], settlement["l13"]) == (100 * MIL, 300 * MIL, -200 * MIL, 0)
    assert warning["severity"] == "WARNING" and warning["params"] == {"revenue": str(100 * MIL), "expenses": str(300 * MIL)}
    assert declaration["blocked"] is False
    assert "DEDUCTION_OVERLAP_COGS" not in _codes(declaration)


async def test_no_warning_when_expense_is_below_revenue(client, monkeypatch):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PROFIT)
    await seed_case_d(client, shop)
    freeze_clock(monkeypatch, JAN_10)

    declaration = (await preview(client, shop["admin"], body("ANNUAL_SETTLEMENT", pit_provisional_paid=0))).json()

    assert "EXPENSE_EXCEEDS_REVENUE" not in _codes(declaration)
    assert "DEDUCTION_OVERLAP_COGS" not in _codes(declaration)  # case D has group D, not group A, expenses


async def test_group_a_expense_with_cogs_warns_in_settlement_and_in_document_response(client, monkeypatch):
    shop, bank, category = await _profit_shop(client, monkeypatch)
    product = await make_product(client, shop["admin"], price=100 * MIL, stock="5", purchase_price=60 * MIL)
    await sell_at(client, shop, product, vn(5, 5), quantity="2")  # COGS 120M
    expense = await spend(client, shop, category, 10 * MIL, account=bank, when=vn(6, 1), group="A")

    declaration = (await preview(client, shop["admin"], body("ANNUAL_SETTLEMENT"))).json()
    res = await client.put(DOC.format(expense["id"]), headers=shop["admin"], json={
        "document_type": "HOA_DON", "document_ref": expense["document_ref"], "pit_expense_group": "A"})

    overlap = _codes(declaration)["DEDUCTION_OVERLAP_COGS"]
    assert overlap["severity"] == "WARNING"
    assert overlap["params"] == {"expense_group_a": str(10 * MIL), "cogs": str(120 * MIL)}
    assert res.status_code == 200 and res.json()["id"] == expense["id"]
    assert [w["code"] for w in res.json()["warnings"]] == ["DEDUCTION_OVERLAP_COGS"]


async def test_document_response_has_no_warning_for_other_groups_or_without_cogs(client, monkeypatch):
    shop, bank, category = await _profit_shop(client, monkeypatch)
    expense = await spend(client, shop, category, 10 * MIL, account=bank, when=vn(6, 1), group="A")
    payload = {"document_type": "HOA_DON", "document_ref": expense["document_ref"]}

    without_cogs = await client.put(DOC.format(expense["id"]), headers=shop["admin"], json={**payload, "pit_expense_group": "A"})
    product = await make_product(client, shop["admin"], price=100 * MIL, stock="5", purchase_price=60 * MIL)
    await sell_at(client, shop, product, vn(5, 5))
    changed = await client.put(DOC.format(expense["id"]), headers=shop["admin"], json={**payload, "pit_expense_group": "D"})

    assert without_cogs.status_code == changed.status_code == 200
    assert without_cogs.json()["warnings"] == [] and changed.json()["warnings"] == []
    assert changed.json()["pit_expense_group"] == "D"


# Legacy PROFIT_BASED coverage: the method is off by default (spec 16 point 51), these tests need it on.
import pytest as _pytest  # noqa: E402

pytestmark = _pytest.mark.usefixtures("profit_method_on")
