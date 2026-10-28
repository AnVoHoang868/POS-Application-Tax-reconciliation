"""M5-OBS-01 (QA 2026-10-28, BR-PRD-08): combo có món con `STOP_SELLING` (hoặc đã xóa) không bán được; tồn và sổ cái
không đổi khi bị từ chối; mở bán lại món con thì combo bán được lại."""
import pytest
from httpx import AsyncClient

from tests.m3_helpers import error_code, error_details
from tests.pos.pos_helpers import (
    assert_pos_invariants, balance_of, checkout, checkout_body, item, make_combo, make_product, new_shop, pay, sell,
    stock_of,
)


@pytest.mark.asyncio
async def test_m5_obs01_combo_with_stop_selling_component_is_not_sellable(client: AsyncClient):
    shop = await new_shop(client)
    a = await make_product(client, shop["admin"], price=1_000, stock="5")
    b = await make_product(client, shop["admin"], price=1_000, stock="5")
    combo = await make_combo(client, shop["admin"], 1_500, [(a, "1"), (b, "1")])

    res = await client.patch(f"/api/v1/products/{b['id']}", headers=shop["admin"], json={"business_status": "STOP_SELLING"})
    assert res.status_code == 200, res.text
    cash_before = await balance_of(client, shop["admin"], shop["cash"])

    res = await checkout(client, shop["staff"], checkout_body([item(combo)], [pay("CASH", shop["cash"], 1_500)]))
    assert res.status_code == 422 and error_code(res) == "PRODUCT_NOT_SELLABLE"
    details = error_details(res)
    assert details["reason"] == "STOP_SELLING" and details["product_id"] == b["id"]
    # không trừ tồn món nào, không ghi sổ cái
    assert await stock_of(client, shop["admin"], a) == "5.000" and await stock_of(client, shop["admin"], b) == "5.000"
    assert await balance_of(client, shop["admin"], shop["cash"]) == cash_before

    # mở bán lại món con: combo bán được
    res = await client.patch(f"/api/v1/products/{b['id']}", headers=shop["admin"], json={"business_status": "ON_SALE"})
    assert res.status_code == 200, res.text
    inv = await sell(client, shop["staff"], [item(combo)], [pay("CASH", shop["cash"], 1_500)])
    assert inv["status"] == "COMPLETED"
    assert await stock_of(client, shop["admin"], a) == "4.000" and await stock_of(client, shop["admin"], b) == "4.000"
    await assert_pos_invariants(shop["store_id"])


@pytest.mark.asyncio
async def test_m5_obs01_every_stop_selling_component_blocks_and_combo_itself_stop_selling_still_blocks(client: AsyncClient):
    shop = await new_shop(client)
    a = await make_product(client, shop["admin"], price=1_000, stock="5")
    b = await make_product(client, shop["admin"], price=1_000, stock="5")
    combo = await make_combo(client, shop["admin"], 1_500, [(a, "1"), (b, "1")])
    for product in (a, b):
        await client.patch(f"/api/v1/products/{product['id']}", headers=shop["admin"],
                           json={"business_status": "STOP_SELLING"})
    res = await checkout(client, shop["staff"], checkout_body([item(combo)], [pay("CASH", shop["cash"], 1_500)]))
    assert res.status_code == 422 and error_details(res)["reason"] == "STOP_SELLING"
    # món con ON_SALE nhưng chính combo ngừng bán vẫn bị chặn như trước
    for product in (a, b):
        await client.patch(f"/api/v1/products/{product['id']}", headers=shop["admin"], json={"business_status": "ON_SALE"})
    await client.patch(f"/api/v1/products/{combo['id']}", headers=shop["admin"], json={"business_status": "STOP_SELLING"})
    res = await checkout(client, shop["staff"], checkout_body([item(combo)], [pay("CASH", shop["cash"], 1_500)]))
    assert res.status_code == 422 and error_details(res)["reason"] == "STOP_SELLING"
