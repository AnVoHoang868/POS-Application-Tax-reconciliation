"""M2 — products, combo, categories, images, catalog sync (ROADMAP 6.2, acceptance 1-8)."""
import io
import json
import os
import uuid

import pytest
from httpx import AsyncClient
from PIL import Image

from app.core.ids import new_uuid7
from tests.helpers import db_execute, ready_staff, register_store

API = "/api/v1/products"


def code(prefix: str) -> str:
    return f"{prefix}_{uuid.uuid4().hex[:8].upper()}"


async def mk(client, headers, **kw):
    body = {"name": f"SP {uuid.uuid4().hex[:6]}", "selling_price": 10000, **kw}
    res = await client.post(API, headers=headers, json=body)
    assert res.status_code in (200, 201), res.text
    return res.json()


async def set_stock(product_id, store_id, qty, cost=0):
    """Put stock on a product the way a document would: a ledger row plus the cached total."""
    await db_execute(
        "INSERT INTO stock_movements (id, store_id, product_id, movement_type, quantity, balance_after, "
        "unit_cost, ref_type, occurred_at) VALUES (gen_random_uuid(), :s, :p, 'ADJUST_IN', :q, :q, :c, 'TEST', now())",
        s=store_id, p=product_id, q=qty, c=cost)
    await db_execute("UPDATE products SET stock_quantity = :q WHERE id = :p", q=qty, p=product_id)


def png_bytes(size=(64, 64), color=(200, 30, 30)) -> bytes:
    buf = io.BytesIO()
    Image.new("RGB", size, color).save(buf, "PNG")
    return buf.getvalue()


@pytest.mark.asyncio
async def test_selling_price_must_be_positive(client: AsyncClient):
    o = await register_store(client)
    res = await client.post(API, headers=o["headers"], json={"name": "Giá 0", "selling_price": 0})
    assert res.status_code in (400, 422), res.text
    p = await mk(client, o["headers"])
    res = await client.patch(f"{API}/{p['id']}", headers=o["headers"], json={"selling_price": 0})
    assert res.status_code in (400, 422), res.text


# ------------------------------------------------------------------ acceptance 1, 2
@pytest.mark.asyncio
async def test_create_goods_defaults_stock_zero_and_no_tax_rate_on_product(client: AsyncClient):
    o = await register_store(client)
    p = await mk(client, o["headers"], name="Chuột không dây", selling_price=150_000, purchase_price=90_000,
                 tax_category_code="DISTRIBUTION_GOODS", barcode=code("893"))
    assert p["product_type"] == "GOODS" and p["is_inventory_tracked"] is True
    assert p["selling_price"] == 150_000 and p["purchase_price"] == 90_000 and p["average_cost"] == 90_000
    assert p["stock_quantity"] == "0.000" and isinstance(p["stock_quantity"], str)
    assert p["tax_category_code"] == "DISTRIBUTION_GOODS" and p["tax_category"]["id"] == "DISTRIBUTION_GOODS"
    assert not {"vat_rate", "pit_rate", "vat_tax_rate", "status", "price", "cost_price"} & set(p)
    assert p["sku"].startswith("SP") and p["images"] == [] and p["components"] == []
    # stock cannot be typed in, on create or update
    bad = await client.post(API, headers=o["headers"], json={"name": "X", "selling_price": 1, "stock_quantity": 5})
    assert bad.status_code == 400 and bad.json()["code"] == "VALIDATION_FAILED"
    bad = await client.patch(f"{API}/{p['id']}", headers=o["headers"], json={"stock_quantity": 5})
    assert bad.status_code == 400
    # legacy field names are rejected instead of silently ignored
    legacy = await client.post(API, headers=o["headers"], json={"name": "X", "selling_price": 1, "price": 5})
    assert legacy.status_code == 400


@pytest.mark.asyncio
async def test_service_is_not_inventory_tracked_and_has_no_warranty_or_expiry(client: AsyncClient):
    o = await register_store(client)
    s = await mk(client, o["headers"], product_type="SERVICE", name="Công lắp đặt")
    assert s["is_inventory_tracked"] is False and s["product_type"] == "SERVICE"
    for flag in ("track_warranty", "track_expiry"):
        res = await client.post(API, headers=o["headers"], json={
            "name": "Dịch vụ lỗi", "selling_price": 1, "product_type": "SERVICE", flag: True})
        assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"


@pytest.mark.asyncio
async def test_client_generated_id_is_honoured_replayed_and_validated(client: AsyncClient):
    o = await register_store(client)
    pid = str(new_uuid7())
    body = {"id": pid, "name": "Hàng offline", "selling_price": 5000}
    first = await client.post(API, headers=o["headers"], json=body)
    assert first.status_code == 201 and first.json()["id"] == pid
    replay = await client.post(API, headers=o["headers"], json=body)
    assert replay.status_code == 200 and replay.json()["id"] == pid
    clash = await client.post(API, headers=o["headers"], json={**body, "selling_price": 6000})
    assert clash.status_code == 409 and clash.json()["code"] == "DUPLICATE_REQUEST"
    other = await register_store(client)  # same id from another store must not leak or overwrite
    res = await client.post(API, headers=other["headers"], json=body)
    assert res.status_code == 409 and res.json()["code"] == "DUPLICATE_REQUEST"
    v4 = await client.post(API, headers=o["headers"], json={**body, "id": str(uuid.uuid4())})
    assert v4.status_code == 400
    # without id the server issues a UUIDv7
    auto = await mk(client, o["headers"])
    assert uuid.UUID(auto["id"]).version == 7


@pytest.mark.asyncio
async def test_sku_auto_generated_and_duplicates_use_specific_codes(client: AsyncClient):
    o = await register_store(client)
    a, b = await mk(client, o["headers"]), await mk(client, o["headers"])
    assert a["sku"] != b["sku"]
    sku, bar = code("SKU"), code("BAR")
    await mk(client, o["headers"], sku=sku, barcode=bar)
    dup_sku = await client.post(API, headers=o["headers"], json={"name": "x", "selling_price": 1, "sku": sku})
    assert dup_sku.status_code == 409 and dup_sku.json()["code"] == "SKU_ALREADY_USED"
    dup_bar = await client.post(API, headers=o["headers"], json={"name": "x", "selling_price": 1, "barcode": bar})
    assert dup_bar.status_code == 409 and dup_bar.json()["code"] == "BARCODE_ALREADY_USED"
    # another store may reuse both
    o2 = await register_store(client)
    ok = await client.post(API, headers=o2["headers"], json={"name": "x", "selling_price": 1, "sku": sku, "barcode": bar})
    assert ok.status_code == 201
    # update path
    c = await mk(client, o["headers"])
    res = await client.patch(f"{API}/{c['id']}", headers=o["headers"], json={"sku": sku})
    assert res.status_code == 409 and res.json()["code"] == "SKU_ALREADY_USED"
    res = await client.patch(f"{API}/{c['id']}", headers=o["headers"], json={"barcode": bar})
    assert res.status_code == 409 and res.json()["code"] == "BARCODE_ALREADY_USED"


@pytest.mark.asyncio
async def test_tax_category_unknown_and_store_default(client: AsyncClient):
    o = await register_store(client)
    res = await client.post(API, headers=o["headers"], json={
        "name": "x", "selling_price": 1, "tax_category_code": "NOPE"})
    assert res.status_code == 422 and res.json()["code"] == "TAX_CATEGORY_UNKNOWN"
    await db_execute("UPDATE stores SET default_tax_category_code = 'SERVICES_CONSTRUCTION' WHERE id = :i",
                     i=o["store_id"])
    p = await mk(client, o["headers"])
    assert p["tax_category_code"] == "SERVICES_CONSTRUCTION"  # M2-R8
    upd = await client.patch(f"{API}/{p['id']}", headers=o["headers"], json={"tax_category_code": "NOPE"})
    assert upd.status_code == 422 and upd.json()["code"] == "TAX_CATEGORY_UNKNOWN"


# ------------------------------------------------------------------ acceptance 6
@pytest.mark.asyncio
async def test_staff_sees_no_cost_fields_and_cannot_write(client: AsyncClient):
    o = await register_store(client)
    staff = await ready_staff(client, o["headers"], "STAFF", "cashier")
    bar = code("893")
    p = await mk(client, o["headers"], purchase_price=12_000, barcode=bar)
    h = staff["headers"]

    lst = (await client.get(API, headers=h)).json()
    assert lst["total"] == 1
    for view in (lst["items"][0], (await client.get(f"{API}/{p['id']}", headers=h)).json(),
                 (await client.get(f"{API}/by-barcode/{bar}", headers=h)).json()):
        assert "purchase_price" not in view and "average_cost" not in view
        assert view["selling_price"] == 10_000
    # the manager side sees them
    assert (await client.get(f"{API}/{p['id']}", headers=o["headers"])).json()["purchase_price"] == 12_000

    deny = await client.post(API, headers=h, json={"name": "x", "selling_price": 1})
    assert deny.status_code == 403 and deny.json()["code"] == "PERMISSION_DENIED"
    for call in (client.patch(f"{API}/{p['id']}", headers=h, json={"name": "y"}),
                 client.delete(f"{API}/{p['id']}", headers=h),
                 client.post(f"{API}/{p['id']}/restore", headers=h),
                 client.put(f"{API}/{p['id']}/combo", headers=h, json={"components": []}),
                 client.get(f"{API}/{p['id']}/stock-movements", headers=h)):
        assert (await call).status_code == 403
    # the batch list is readable with stock.count (staff default) because the count form needs it
    assert (await client.get(f"{API}/{p['id']}/batches", headers=h)).status_code == 200

    # a delegated product.write flag lifts the restriction (flags, not role names)
    deleg = await ready_staff(client, o["headers"], "STAFF", "deleg",
                              permissions={"grant": ["product.write"], "revoke": []})
    ok = await client.post(API, headers=deleg["headers"], json={"name": "x", "selling_price": 1, "purchase_price": 3})
    assert ok.status_code == 201 and ok.json()["purchase_price"] == 3


# ------------------------------------------------------------------ acceptance 3
@pytest.mark.asyncio
async def test_combo_availability_cost_and_validation(client: AsyncClient):
    o = await register_store(client)
    mouse = await mk(client, o["headers"], name="Chuột", purchase_price=100_000)
    keyboard = await mk(client, o["headers"], name="Bàn phím", purchase_price=250_000)
    install = await mk(client, o["headers"], name="Công cài đặt", product_type="SERVICE")
    await set_stock(mouse["id"], o["store_id"], 10, 100_000)
    await set_stock(keyboard["id"], o["store_id"], 7, 250_000)
    await db_execute("UPDATE products SET average_cost = 100000 WHERE id = :i", i=mouse["id"])
    await db_execute("UPDATE products SET average_cost = 250000 WHERE id = :i", i=keyboard["id"])

    combo = await mk(client, o["headers"], name="Bộ chuột + phím", product_type="COMBO", selling_price=400_000)
    assert combo["is_inventory_tracked"] is False and combo["available_quantity"] == "0"  # no components yet

    put = await client.put(f"{API}/{combo['id']}/combo", headers=o["headers"], json={"components": [
        {"product_id": mouse["id"], "quantity": "1"}, {"product_id": keyboard["id"], "quantity": "2"},
        {"product_id": install["id"], "quantity": "1"}]})
    assert put.status_code == 200, put.text
    c = put.json()
    assert len(c["components"]) == 3
    assert c["available_quantity"] == "3"          # min(10/1, floor(7/2)=3); the service does not limit
    assert c["average_cost"] == 100_000 + 2 * 250_000 and c["purchase_price"] == c["average_cost"]  # BR-PRD-06
    got = (await client.get(f"{API}/{combo['id']}", headers=o["headers"])).json()
    assert got["available_quantity"] == "3" and len(got["components"]) == 3
    staff = await ready_staff(client, o["headers"], "STAFF", "s")
    sv = (await client.get(f"{API}/{combo['id']}", headers=staff["headers"])).json()
    assert "average_cost" not in sv and sv["available_quantity"] == "3"

    # a component of a live combo cannot be deleted or turned into a combo
    d = await client.delete(f"{API}/{install['id']}", headers=o["headers"])
    assert d.status_code == 409 and d.json()["code"] == "STATE_CONFLICT"
    t = await client.patch(f"{API}/{install['id']}", headers=o["headers"], json={"product_type": "COMBO"})
    assert t.status_code == 409 and t.json()["code"] == "PRODUCT_TYPE_LOCKED"

    # replacing the list replaces everything
    again = await client.put(f"{API}/{combo['id']}/combo", headers=o["headers"],
                             json={"components": [{"product_id": mouse["id"], "quantity": "2"}]})
    assert again.status_code == 200 and again.json()["available_quantity"] == "5"
    assert len(again.json()["components"]) == 1

    other = await mk(client, o["headers"], name="Combo 2", product_type="COMBO")
    cases = {
        "nested": [{"product_id": combo["id"], "quantity": "1"}],
        "self": [{"product_id": other["id"], "quantity": "1"}],
        "duplicate": [{"product_id": mouse["id"], "quantity": "1"}, {"product_id": mouse["id"], "quantity": "2"}],
        "unknown": [{"product_id": str(new_uuid7()), "quantity": "1"}],
    }
    for name, comps in cases.items():
        res = await client.put(f"{API}/{other['id']}/combo", headers=o["headers"], json={"components": comps})
        assert res.status_code == 422 and res.json()["code"] == "COMBO_INVALID_COMPONENT", name
    bad_qty = await client.put(f"{API}/{other['id']}/combo", headers=o["headers"],
                               json={"components": [{"product_id": mouse["id"], "quantity": "0"}]})
    assert bad_qty.status_code == 400
    empty = await client.put(f"{API}/{other['id']}/combo", headers=o["headers"], json={"components": []})
    assert empty.status_code == 400
    not_combo = await client.put(f"{API}/{mouse['id']}/combo", headers=o["headers"],
                                 json={"components": [{"product_id": keyboard["id"], "quantity": "1"}]})
    assert not_combo.status_code == 409 and not_combo.json()["code"] == "STATE_CONFLICT"


# ------------------------------------------------------------------ acceptance 4
@pytest.mark.asyncio
async def test_barcode_lookup_and_clearing(client: AsyncClient):
    o = await register_store(client)
    bar = code("893")
    p = await mk(client, o["headers"], barcode=bar)
    res = await client.get(f"{API}/by-barcode/{bar}", headers=o["headers"])
    assert res.status_code == 200 and res.json()["id"] == p["id"]
    assert (await client.get(f"{API}/barcode/{bar}", headers=o["headers"])).status_code == 200  # legacy alias
    miss = await client.get(f"{API}/by-barcode/NOPE", headers=o["headers"])
    assert miss.status_code == 404 and miss.json()["code"] == "NOT_FOUND"
    other = await register_store(client)
    assert (await client.get(f"{API}/by-barcode/{bar}", headers=other["headers"])).status_code == 404
    cleared = await client.patch(f"{API}/{p['id']}", headers=o["headers"], json={"barcode": None})
    assert cleared.status_code == 200 and cleared.json()["barcode"] is None
    assert (await client.get(f"{API}/by-barcode/{bar}", headers=o["headers"])).status_code == 404


# ------------------------------------------------------------------ acceptance 5
@pytest.mark.asyncio
async def test_price_change_is_logged_and_purchase_price_keeps_average_cost(client: AsyncClient):
    o = await register_store(client)
    p = await mk(client, o["headers"], selling_price=150_000, purchase_price=100_000)
    await db_execute("UPDATE products SET average_cost = 95000 WHERE id = :i", i=p["id"])
    res = await client.patch(f"{API}/{p['id']}", headers=o["headers"],
                             json={"selling_price": 160_000, "purchase_price": 110_000})
    assert res.status_code == 200
    body = res.json()
    assert body["selling_price"] == 160_000 and body["purchase_price"] == 110_000 and body["average_cost"] == 95_000
    rows = await db_execute(
        "SELECT changes_summary FROM audit_logs WHERE target_entity='Product' AND target_id=:i "
        "AND action_type='UPDATE' ORDER BY id", i=p["id"])
    changes = [json.loads(r[0]) for r in rows]
    assert {"field": "selling_price", "before": 150_000, "after": 160_000} in changes
    assert {"field": "purchase_price", "before": 100_000, "after": 110_000} in changes
    # an unchanged price writes no new row
    await client.patch(f"{API}/{p['id']}", headers=o["headers"], json={"selling_price": 160_000, "name": "Đổi tên"})
    rows2 = await db_execute(
        "SELECT count(*) FROM audit_logs WHERE target_entity='Product' AND target_id=:i AND action_type='UPDATE'",
        i=p["id"])
    assert rows2[0][0] == 2


# ------------------------------------------------------------------ type / expiry / delete rules
@pytest.mark.asyncio
async def test_product_type_locked_after_stock_history_and_expiry_rule(client: AsyncClient):
    o = await register_store(client)
    fresh = await mk(client, o["headers"], track_warranty=True, warranty_days=365)
    res = await client.patch(f"{API}/{fresh['id']}", headers=o["headers"], json={"product_type": "SERVICE"})
    assert res.status_code == 200
    svc = res.json()
    assert svc["product_type"] == "SERVICE" and svc["is_inventory_tracked"] is False
    assert svc["track_warranty"] is False and svc["warranty_days"] == 0

    p = await mk(client, o["headers"])
    await set_stock(p["id"], o["store_id"], 5)
    locked = await client.patch(f"{API}/{p['id']}", headers=o["headers"], json={"product_type": "SERVICE"})
    assert locked.status_code == 409 and locked.json()["code"] == "PRODUCT_TYPE_LOCKED"
    same = await client.patch(f"{API}/{p['id']}", headers=o["headers"], json={"product_type": "GOODS"})
    assert same.status_code == 200  # no actual change
    expiry = await client.patch(f"{API}/{p['id']}", headers=o["headers"], json={"track_expiry": True})
    assert expiry.status_code == 409 and expiry.json()["code"] == "STATE_CONFLICT"  # M2-R4: stock > 0
    zero = await mk(client, o["headers"])
    on = await client.patch(f"{API}/{zero['id']}", headers=o["headers"], json={"track_expiry": True})
    assert on.status_code == 200 and on.json()["track_expiry"] is True


@pytest.mark.asyncio
async def test_delete_needs_zero_stock_and_restore_checks_uniqueness(client: AsyncClient):
    o = await register_store(client)
    p = await mk(client, o["headers"])
    await set_stock(p["id"], o["store_id"], 3)
    res = await client.delete(f"{API}/{p['id']}", headers=o["headers"])
    assert res.status_code == 422 and res.json()["code"] == "PRODUCT_HAS_STOCK"
    stop = await client.patch(f"{API}/{p['id']}", headers=o["headers"], json={"business_status": "STOP_SELLING"})
    assert stop.status_code == 200 and stop.json()["business_status"] == "STOP_SELLING"

    q = await mk(client, o["headers"], sku="KEEP-1")
    assert (await client.delete(f"{API}/{q['id']}", headers=o["headers"])).status_code == 204
    again = await mk(client, o["headers"], sku="KEEP-1")  # sku is free again once deleted
    assert again["sku"] == "KEEP-1"
    back = await client.post(f"{API}/{q['id']}/restore", headers=o["headers"])
    assert back.status_code == 409 and back.json()["code"] == "SKU_ALREADY_USED"
    # deleted products are hidden unless asked for
    ids = [i["id"] for i in (await client.get(API, headers=o["headers"])).json()["items"]]
    assert q["id"] not in ids
    inc = (await client.get(f"{API}?include_deleted=true", headers=o["headers"])).json()["items"]
    assert q["id"] in [i["id"] for i in inc]


# ------------------------------------------------------------------ list filters
@pytest.mark.asyncio
async def test_list_filters_pagination_and_isolation(client: AsyncClient):
    o = await register_store(client)
    cat = (await client.post("/api/v1/categories", headers=o["headers"], json={"name": "Đồ uống"})).json()
    a = await mk(client, o["headers"], name="Bia Tiger", category_id=cat["id"], min_stock_alert=5)
    b = await mk(client, o["headers"], name="Công sửa chữa", product_type="SERVICE")
    c = await mk(client, o["headers"], name="Combo quà", product_type="COMBO")
    d = await mk(client, o["headers"], name="Nước 100%_x", business_status="STOP_SELLING")
    await set_stock(a["id"], o["store_id"], 3)  # 3 <= 5 -> low stock

    def names(res):
        return {i["name"] for i in res.json()["items"]}

    assert names(await client.get(f"{API}?product_type=SERVICE", headers=o["headers"])) == {"Công sửa chữa"}
    assert names(await client.get(f"{API}?product_type=COMBO", headers=o["headers"])) == {"Combo quà"}
    assert names(await client.get(f"{API}?category_id={cat['id']}", headers=o["headers"])) == {"Bia Tiger"}
    assert names(await client.get(f"{API}?business_status=STOP_SELLING", headers=o["headers"])) == {"Nước 100%_x"}
    # only products that hold stock can be low on stock (services and combos never are); BR-PRD-10: stock <= alert
    assert names(await client.get(f"{API}?low_stock=true", headers=o["headers"])) == {"Bia Tiger", "Nước 100%_x"}
    # % and _ are literal in search
    assert names(await client.get(f"{API}?q=100%25_x", headers=o["headers"])) == {"Nước 100%_x"}
    assert (await client.get(f"{API}?q=100%25_y", headers=o["headers"])).json()["total"] == 0
    assert (await client.get(f"{API}?product_type=BAD", headers=o["headers"])).status_code == 400

    page1 = (await client.get(f"{API}?limit=3", headers=o["headers"])).json()
    assert len(page1["items"]) == 3 and page1["total"] == 4 and page1["next_cursor"]
    page2 = (await client.get(f"{API}?limit=3&cursor={page1['next_cursor']}", headers=o["headers"])).json()
    assert len(page2["items"]) == 1 and page2["next_cursor"] is None
    seen = {i["id"] for i in page1["items"]} | {i["id"] for i in page2["items"]}
    assert seen == {a["id"], b["id"], c["id"], d["id"]}

    other = await register_store(client)
    assert (await client.get(API, headers=other["headers"])).json()["total"] == 0
    for call in (client.get(f"{API}/{a['id']}", headers=other["headers"]),
                 client.patch(f"{API}/{a['id']}", headers=other["headers"], json={"name": "z"}),
                 client.delete(f"{API}/{a['id']}", headers=other["headers"]),
                 client.get(f"{API}/{a['id']}/stock-movements", headers=other["headers"]),
                 client.get(f"{API}/{a['id']}/batches", headers=other["headers"])):
        assert (await call).status_code == 404


@pytest.mark.asyncio
async def test_near_expiry_filter_uses_store_setting(client: AsyncClient):
    o = await register_store(client)
    soon = await mk(client, o["headers"], name="Sữa sắp hết hạn", track_expiry=True)
    later = await mk(client, o["headers"], name="Sữa còn lâu", track_expiry=True)
    empty = await mk(client, o["headers"], name="Sữa hết lô", track_expiry=True)
    for p, days, qty in ((soon, 10, 5), (later, 200, 5), (empty, 3, 0)):
        await db_execute(
            "INSERT INTO inventory_batches (id, store_id, product_id, batch_code, expiry_date, quantity) "
            "VALUES (gen_random_uuid(), :s, :p, :b, current_date + CAST(:d AS integer), :q)",
            s=o["store_id"], p=p["id"], b=code("LOT"), d=days, q=qty)
    got = (await client.get(f"{API}?near_expiry=true", headers=o["headers"])).json()["items"]
    assert [i["name"] for i in got] == ["Sữa sắp hết hạn"]  # default window 30 days; empty batch ignored
    await client.put("/api/v1/store/settings", headers=o["headers"], json={"near_expiry_days": 365})
    got = (await client.get(f"{API}?near_expiry=true", headers=o["headers"])).json()["items"]
    assert {i["name"] for i in got} == {"Sữa sắp hết hạn", "Sữa còn lâu"}
    batches = (await client.get(f"{API}/{soon['id']}/batches", headers=o["headers"])).json()
    assert len(batches) == 1 and batches[0]["quantity"] == "5.000"
    assert (await client.get(f"{API}/{empty['id']}/batches", headers=o["headers"])).json() == []
    assert len((await client.get(f"{API}/{empty['id']}/batches?only_available=false",
                                 headers=o["headers"])).json()) == 1


@pytest.mark.asyncio
async def test_stock_movements_filters(client: AsyncClient):
    o = await register_store(client)
    p = await mk(client, o["headers"])
    await set_stock(p["id"], o["store_id"], 4)
    await db_execute(
        "INSERT INTO stock_movements (id, store_id, product_id, movement_type, quantity, balance_after, unit_cost, "
        "occurred_at) VALUES (gen_random_uuid(), :s, :p, 'SALE_OUT', -1, 3, 0, now() - interval '10 days')",
        s=o["store_id"], p=p["id"])
    allm = (await client.get(f"{API}/{p['id']}/stock-movements", headers=o["headers"])).json()
    assert allm["total"] == 2 and allm["items"][0]["movement_type"] == "ADJUST_IN"  # newest first
    only = (await client.get(f"{API}/{p['id']}/stock-movements?movement_type=SALE_OUT",
                             headers=o["headers"])).json()
    assert only["total"] == 1 and only["items"][0]["balance_after"] == "3.000"
    today = (await db_execute("SELECT (now() AT TIME ZONE 'Asia/Ho_Chi_Minh')::date"))[0][0].isoformat()
    day = (await client.get(f"{API}/{p['id']}/stock-movements?from={today}&to={today}", headers=o["headers"])).json()
    assert day["total"] == 1 and day["items"][0]["movement_type"] == "ADJUST_IN"
    bad = await client.get(f"{API}/{p['id']}/stock-movements?from=2026-02-02&to=2026-01-01", headers=o["headers"])
    assert bad.status_code == 400


# ------------------------------------------------------------------ quota
@pytest.mark.asyncio
async def test_product_quota_is_enforced_through_entitlements(client: AsyncClient, monkeypatch):
    o = await register_store(client)

    async def limited(db, store_id):
        return {"max_products": 2}

    monkeypatch.setattr("app.services.quota.get_entitlements", limited)
    await mk(client, o["headers"])
    await mk(client, o["headers"])
    res = await client.post(API, headers=o["headers"], json={"name": "thứ ba", "selling_price": 1})
    assert res.status_code == 403 and res.json()["code"] == "QUOTA_EXCEEDED"
    assert res.json()["details"] == {"quota": "max_products", "limit": 2, "usage": 2}


# ------------------------------------------------------------------ categories (D17)
@pytest.mark.asyncio
async def test_category_rules(client: AsyncClient):
    o = await register_store(client)
    h = o["headers"]
    c = await client.post("/api/v1/categories", headers=h, json={"name": "Đồ uống"})
    assert c.status_code == 201
    cid = c.json()["id"]
    dup = await client.post("/api/v1/categories", headers=h, json={"name": "  đồ UỐNG "})
    assert dup.status_code == 409 and dup.json()["code"] == "CATEGORY_NAME_ALREADY_USED"
    other = (await client.post("/api/v1/categories", headers=h, json={"name": "Bánh"})).json()
    clash = await client.patch(f"/api/v1/categories/{other['id']}", headers=h, json={"name": "Đồ uống"})
    assert clash.status_code == 409
    assert (await client.patch(f"/api/v1/categories/{other['id']}", headers=h, json={"name": "Bánh kẹo"})).status_code == 200

    p = await mk(client, h, category_id=cid)
    assert p["category_id"] == cid
    no = await client.post(API, headers=h, json={"name": "x", "selling_price": 1, "category_id": str(new_uuid7())})
    assert no.status_code == 400 and no.json()["details"]["fields"][0]["field"] == "category_id"
    notempty = await client.delete(f"/api/v1/categories/{cid}", headers=h)
    assert notempty.status_code == 422 and notempty.json()["code"] == "CATEGORY_NOT_EMPTY"
    # null clears the category; omitting the field leaves it alone
    keep = await client.patch(f"{API}/{p['id']}", headers=h, json={"name": "Đổi tên"})
    assert keep.json()["category_id"] == cid
    cleared = await client.patch(f"{API}/{p['id']}", headers=h, json={"category_id": None})
    assert cleared.json()["category_id"] is None
    assert (await client.delete(f"/api/v1/categories/{cid}", headers=h)).status_code == 204
    # the name is free again after deletion
    assert (await client.post("/api/v1/categories", headers=h, json={"name": "Đồ uống"})).status_code == 201

    staff = await ready_staff(client, h, "STAFF", "s")
    assert (await client.get("/api/v1/categories", headers=staff["headers"])).status_code == 200
    assert (await client.post("/api/v1/categories", headers=staff["headers"], json={"name": "z"})).status_code == 403


# ------------------------------------------------------------------ acceptance 8
@pytest.mark.asyncio
async def test_catalog_sync_delta_deleted_and_masking(client: AsyncClient):
    o = await register_store(client)
    h = o["headers"]
    cat_keep = (await client.post("/api/v1/categories", headers=h, json={"name": "Giữ"})).json()
    cat_gone = (await client.post("/api/v1/categories", headers=h, json={"name": "Xóa"})).json()
    old = await mk(client, h, name="Hàng cũ", purchase_price=5000)
    stopped = await mk(client, h, name="Hàng ngừng bán")
    gone = await mk(client, h, name="Hàng đã xóa")
    mouse = await mk(client, h, name="Chuột")
    combo = await mk(client, h, name="Combo", product_type="COMBO")
    await client.put(f"{API}/{combo['id']}/combo", headers=h,
                     json={"components": [{"product_id": mouse["id"], "quantity": "2"}]})

    full = (await client.get("/api/v1/sync/catalog", headers=h)).json()
    assert {p["name"] for p in full["products"]} == {"Hàng cũ", "Hàng ngừng bán", "Hàng đã xóa", "Chuột", "Combo"}
    assert {c["name"] for c in full["categories"]} == {"Giữ", "Xóa"}
    row = next(p for p in full["products"] if p["name"] == "Combo")
    assert row["components"] == [{"product_id": mouse["id"], "quantity": "2.000"}]
    for p in full["products"]:  # cost and stock never travel in the cache
        assert not {"purchase_price", "average_cost", "stock_quantity", "available_quantity"} & set(p)

    cutoff = (await client.get("/api/v1/sync/catalog", headers=h)).json()["server_time"]
    await db_execute("UPDATE products SET updated_at = now() - interval '1 day' WHERE store_id = :s", s=o["store_id"])
    await db_execute("UPDATE categories SET updated_at = now() - interval '1 day' WHERE store_id = :s", s=o["store_id"])
    cutoff = (await client.get("/api/v1/sync/catalog", headers=h)).json()["server_time"]
    quiet = (await client.get("/api/v1/sync/catalog", headers=h, params={"updated_since": cutoff})).json()
    assert quiet["products"] == [] and quiet["deleted_product_ids"] == [] and quiet["categories"] == []

    await client.patch(f"{API}/{old['id']}", headers=h, json={"selling_price": 12_000})
    await client.patch(f"{API}/{stopped['id']}", headers=h, json={"business_status": "STOP_SELLING"})
    assert (await client.delete(f"{API}/{gone['id']}", headers=h)).status_code == 204
    assert (await client.delete(f"/api/v1/categories/{cat_gone['id']}", headers=h)).status_code == 204
    delta = (await client.get("/api/v1/sync/catalog", headers=h, params={"updated_since": cutoff})).json()
    assert [p["id"] for p in delta["products"]] == [old["id"]] and delta["products"][0]["selling_price"] == 12_000
    assert set(delta["deleted_product_ids"]) == {stopped["id"], gone["id"]}
    assert delta["deleted_category_ids"] == [cat_gone["id"]] and delta["categories"] == []
    assert delta["server_time"] >= cutoff
    # staff get the same masked cache
    staff = await ready_staff(client, h, "STAFF", "s")
    assert (await client.get("/api/v1/sync/catalog", headers=staff["headers"])).status_code == 200


# ------------------------------------------------------------------ images (M2-R10)
@pytest.mark.asyncio
async def test_product_images_limit_primary_and_files(client: AsyncClient):
    o = await register_store(client)
    h = o["headers"]
    p = await mk(client, h)
    ids, urls = [], []
    for i in range(5):
        res = await client.post(f"{API}/{p['id']}/images", headers=h,
                                files={"file": (f"a{i}.png", png_bytes(color=(i * 40, 10, 10)), "image/png")})
        assert res.status_code == 201, res.text
        ids.append(res.json()["image_id"])
        urls.append(res.json()["url"])
        assert res.json()["is_primary"] is (i == 0)
    assert all(u.endswith(".webp") for u in urls)
    assert os.path.exists(os.path.join("media", urls[0].split("/media/")[1]))
    served = await client.get(urls[0])
    assert served.status_code == 200
    detail = (await client.get(f"{API}/{p['id']}", headers=h)).json()
    assert [i["id"] for i in detail["images"]] == ids or {i["id"] for i in detail["images"]} == set(ids)
    assert sum(i["is_primary"] for i in detail["images"]) == 1

    sixth = await client.post(f"{API}/{p['id']}/images", headers=h,
                              files={"file": ("x.png", png_bytes(), "image/png")})
    assert sixth.status_code == 422 and sixth.json()["code"] == "IMAGE_LIMIT_EXCEEDED"

    junk = await client.post(f"{API}/{(await mk(client, h))['id']}/images", headers=h,
                             files={"file": ("x.png", b"not an image", "image/png")})
    assert junk.status_code == 422 and junk.json()["code"] == "IMAGE_INVALID"

    # deleting the primary promotes another image
    assert (await client.delete(f"{API}/{p['id']}/images/{ids[0]}", headers=h)).status_code == 204
    assert not os.path.exists(os.path.join("media", urls[0].split("/media/")[1]))
    detail = (await client.get(f"{API}/{p['id']}", headers=h)).json()
    assert len(detail["images"]) == 4 and sum(i["is_primary"] for i in detail["images"]) == 1
    assert (await client.delete(f"{API}/{p['id']}/images/{ids[0]}", headers=h)).status_code == 404

    # the catalog cache carries the primary image url
    row = next(r for r in (await client.get("/api/v1/sync/catalog", headers=h)).json()["products"] if r["id"] == p["id"])
    assert row["image_url"] in urls[1:]

    other = await register_store(client)
    foreign = await client.post(f"{API}/{p['id']}/images", headers=other["headers"],
                                files={"file": ("x.png", png_bytes(), "image/png")})
    assert foreign.status_code == 404
    staff = await ready_staff(client, h, "STAFF", "s")
    deny = await client.post(f"{API}/{p['id']}/images", headers=staff["headers"],
                             files={"file": ("x.png", png_bytes(), "image/png")})
    assert deny.status_code == 403
    for img_id in ids[1:]:  # clean up the files
        await client.delete(f"{API}/{p['id']}/images/{img_id}", headers=h)


@pytest.mark.asyncio
async def test_large_image_is_compressed_below_limit(client: AsyncClient):
    o = await register_store(client)
    p = await mk(client, o["headers"])
    import random
    noisy = Image.frombytes("RGB", (1800, 1800), random.randbytes(1800 * 1800 * 3))
    buf = io.BytesIO()
    noisy.save(buf, "PNG")
    assert len(buf.getvalue()) > 2 * 1024 * 1024
    res = await client.post(f"{API}/{p['id']}/images", headers=o["headers"],
                            files={"file": ("big.png", buf.getvalue(), "image/png")})
    assert res.status_code == 201
    path = os.path.join("media", res.json()["url"].split("/media/")[1])
    assert os.path.getsize(path) <= 2 * 1024 * 1024
    assert max(Image.open(path).size) <= 1600
    await client.delete(f"{API}/{p['id']}/images/{res.json()['image_id']}", headers=o["headers"])
