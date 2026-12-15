"""M5 - tồn bán được cho bảng chọn hàng (GET /pos/stock): thu ngân thấy hết hàng trước khi chốt đơn."""
import uuid

from httpx import AsyncClient

from tests.m3_helpers import register_admin
from tests.pos.pos_helpers import (
    API, checkout, checkout_body, code_of, item, make_batched_product, make_combo, make_product, new_shop, pay,
)
from tests.pos.test_qa_m5_gaps import age_batch


async def levels(client: AsyncClient, headers: dict, *products) -> dict:
    res = await client.get(f"{API}/stock", headers=headers,
                           params=[("product_ids", p["id"] if isinstance(p, dict) else p) for p in products])
    assert res.status_code == 200, res.text
    return {row["product_id"]: row["sellable_quantity"] for row in res.json()}


async def test_stock_shows_what_the_checkout_would_accept(client: AsyncClient):
    shop = await new_shop(client)
    admin = shop["admin"]
    in_stock = await make_product(client, admin, stock="5")
    sold_out = await make_product(client, admin, stock=None)
    service = await make_product(client, admin, product_type="SERVICE", stock=None)
    a = await make_product(client, admin, stock="5")
    b = await make_product(client, admin, stock="1")
    combo = await make_combo(client, admin, 50_000, [(a, "2"), (b, "1"), (service, "1")])
    dated = await make_batched_product(client, admin, [("OLD", "5", 10), ("NEW", "2", 20)])
    await age_batch(dated["id"], "OLD", 1)  # 7 in stock, only 2 not expired

    got = await levels(client, shop["staff"], in_stock, sold_out, service, combo, dated)  # STAFF has sale.create
    assert got == {in_stock["id"]: "5.000", sold_out["id"]: "0.000", service["id"]: None,
                   combo["id"]: "1.000", dated["id"]: "2.000"}

    # the picker number agrees with the checkout: one more than shown is refused
    res = await checkout(client, shop["staff"], checkout_body([item(dated, "3")], [pay("CASH", shop["cash"], 150_000)]))
    assert res.status_code == 422


async def test_unsellable_products_and_components_count_as_zero(client: AsyncClient):
    shop = await new_shop(client, with_staff=False)
    admin = shop["admin"]
    a = await make_product(client, admin, stock="5")
    b = await make_product(client, admin, stock="5")
    combo = await make_combo(client, admin, 50_000, [(a, "1"), (b, "1")])
    only_services = await make_combo(
        client, admin, 50_000, [(await make_product(client, admin, product_type="SERVICE", stock=None), "1")])
    stopped = await make_product(client, admin, stock="3")
    for product in (b, stopped):
        res = await client.patch(f"/api/v1/products/{product['id']}", headers=admin,
                                 json={"business_status": "STOP_SELLING"})
        assert res.status_code == 200, res.text

    got = await levels(client, admin, combo, only_services, stopped, a)
    assert got == {combo["id"]: "0.000", only_services["id"]: None, stopped["id"]: "0.000", a["id"]: "5.000"}


async def test_ids_of_other_stores_are_left_out_and_order_is_kept(client: AsyncClient):
    shop = await new_shop(client, with_staff=False)
    first = await make_product(client, shop["admin"], stock="1")
    second = await make_product(client, shop["admin"], stock="2")
    stranger = await register_admin(client)

    res = await client.get(f"{API}/stock", headers=shop["admin"], params=[
        ("product_ids", second["id"]), ("product_ids", str(uuid.uuid4())), ("product_ids", first["id"]),
        ("product_ids", second["id"])])
    assert [row["product_id"] for row in res.json()] == [second["id"], first["id"]]
    assert await levels(client, stranger["headers"], first) == {}


async def test_stock_request_limits(client: AsyncClient):
    shop = await new_shop(client, with_staff=False)
    assert (await client.get(f"{API}/stock", headers=shop["admin"])).status_code == 400
    too_many = [("product_ids", str(uuid.uuid4())) for _ in range(101)]
    res = await client.get(f"{API}/stock", headers=shop["admin"], params=too_many)
    assert res.status_code == 400 and code_of(res) == "VALIDATION_FAILED"
    assert (await client.get(f"{API}/stock", params=[("product_ids", str(uuid.uuid4()))])).status_code == 401
