"""Owner decision: a cashier's return needs a manager's approval (store setting `return_staff_requires_approval`)."""
import pytest
from httpx import AsyncClient

from tests.pos import pos_helpers
from tests.returns.return_helpers import (
    RET, add_manager, balance_of, do_return, item, make_product, pay, rline, sell, set_settings, stock_of,
)


async def _shop_with_sale(client: AsyncClient):
    shop = await add_manager(client, await pos_helpers.new_shop(client))  # default settings: rule on
    product = await make_product(client, shop["admin"], price=200_000, stock="5")
    inv = await sell(client, shop["staff"], [item(product, "1")], [pay("CASH", shop["cash"], 200_000)])
    return shop, product, inv


@pytest.mark.asyncio
async def test_default_setting_is_on(client: AsyncClient):
    shop = await pos_helpers.new_shop(client)
    res = await client.get("/api/v1/store/settings", headers=shop["admin"])
    assert res.status_code == 200 and res.json()["return_staff_requires_approval"] is True


@pytest.mark.asyncio
async def test_cashier_return_waits_for_a_manager_and_moves_nothing(client: AsyncClient):
    shop, product, inv = await _shop_with_sale(client)
    cash_before = await balance_of(client, shop["admin"], shop["cash"])

    ret = await do_return(client, shop["staff"], inv, [rline(inv["lines"][0]["id"], "1")], shop["cash"])

    assert ret["status"] == "PENDING_APPROVAL"
    assert await stock_of(client, shop["admin"], product) == "4.000"       # stock untouched until approved
    assert await balance_of(client, shop["admin"], shop["cash"]) == cash_before

    approved = await client.post(f"{RET}/{ret['id']}/approve", headers=shop["manager"])
    assert approved.status_code == 200 and approved.json()["status"] == "COMPLETED"
    assert await stock_of(client, shop["admin"], product) == "5.000"
    assert await balance_of(client, shop["admin"], shop["cash"]) == cash_before - 200_000


@pytest.mark.asyncio
async def test_cashier_cannot_approve_their_own_return(client: AsyncClient):
    shop, _, inv = await _shop_with_sale(client)
    ret = await do_return(client, shop["staff"], inv, [rline(inv["lines"][0]["id"], "1")], shop["cash"])
    res = await client.post(f"{RET}/{ret['id']}/approve", headers=shop["staff"])
    assert res.status_code == 403


@pytest.mark.asyncio
async def test_manager_return_completes_at_once(client: AsyncClient):
    shop, product, inv = await _shop_with_sale(client)
    ret = await do_return(client, shop["manager"], inv, [rline(inv["lines"][0]["id"], "1")], shop["cash"])
    assert ret["status"] == "COMPLETED"
    assert await stock_of(client, shop["admin"], product) == "5.000"


@pytest.mark.asyncio
async def test_turning_the_setting_off_lets_cashiers_complete_returns(client: AsyncClient):
    shop, _, inv = await _shop_with_sale(client)
    await set_settings(client, shop, return_staff_requires_approval=False)
    ret = await do_return(client, shop["staff"], inv, [rline(inv["lines"][0]["id"], "1")], shop["cash"])
    assert ret["status"] == "COMPLETED"


@pytest.mark.asyncio
async def test_boolean_setting_rejects_other_types_and_numeric_keys_reject_booleans(client: AsyncClient):
    shop = await pos_helpers.new_shop(client)
    bad = await client.put("/api/v1/store/settings", headers=shop["admin"], json={"return_staff_requires_approval": 1})
    assert bad.status_code == 400
    bad = await client.put("/api/v1/store/settings", headers=shop["admin"], json={"refund_approval_threshold": True})
    assert bad.status_code == 400
