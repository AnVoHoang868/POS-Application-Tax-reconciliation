"""M2: quyết định của chủ dự án ngày 2026-10-27 sau kết quả QA (B-01, B-02, O-04).

- B-01: cờ `product.write` quyết định xem giá nhập, giá vốn, lô và sổ kho (STAFF được ủy quyền thì thấy).
- B-02: SKU và barcode không phân biệt hoa thường (BR-PRD-04).
- O-04: `by-barcode` trả sản phẩm `STOP_SELLING` kèm `business_status`; sản phẩm đã xóa thì 404.
"""
import asyncio
import uuid

import pytest
from httpx import AsyncClient

from tests.helpers import db_execute, ready_staff, register_store

API = "/api/v1/products"


async def mk(client, headers, **kw):
    body = {"name": f"SP {uuid.uuid4().hex[:6]}", "selling_price": 10000, **kw}
    res = await client.post(API, headers=headers, json=body)
    assert res.status_code in (200, 201), res.text
    return res.json()


@pytest.mark.asyncio
async def test_m2_b01_delegated_staff_sees_cost_and_ledger_but_plain_staff_does_not(client: AsyncClient):
    o = await register_store(client)
    p = await mk(client, o["headers"], purchase_price=12_000)
    plain = await ready_staff(client, o["headers"], "STAFF", "plain")
    deleg = await ready_staff(client, o["headers"], "STAFF", "deleg",
                              permissions={"grant": ["product.write"], "revoke": []})

    view = (await client.get(f"{API}/{p['id']}", headers=deleg["headers"])).json()
    assert view["purchase_price"] == 12_000 and "average_cost" in view
    assert (await client.get(f"{API}/{p['id']}/stock-movements", headers=deleg["headers"])).status_code == 200
    assert (await client.get(f"{API}/{p['id']}/batches", headers=deleg["headers"])).status_code == 200

    plain_view = (await client.get(f"{API}/{p['id']}", headers=plain["headers"])).json()
    assert "purchase_price" not in plain_view and "average_cost" not in plain_view
    assert (await client.get(f"{API}/{p['id']}/stock-movements", headers=plain["headers"])).status_code == 403
    # batch list has no cost and the stock-count form needs it: stock.count (staff default) is enough
    assert (await client.get(f"{API}/{p['id']}/batches", headers=plain["headers"])).status_code == 200


@pytest.mark.asyncio
async def test_m2_b02_sku_and_barcode_unique_case_insensitively_on_create(client: AsyncClient):
    o = await register_store(client)
    h = o["headers"]
    await mk(client, h, sku="ABC-1", barcode="XyZ-9")
    r = await client.post(API, headers=h, json={"name": "dup sku", "selling_price": 1, "sku": "abc-1"})
    assert r.status_code == 409 and r.json()["code"] == "SKU_ALREADY_USED"
    r = await client.post(API, headers=h, json={"name": "dup bar", "selling_price": 1, "barcode": "xyz-9"})
    assert r.status_code == 409 and r.json()["code"] == "BARCODE_ALREADY_USED"


@pytest.mark.asyncio
async def test_m2_b02_case_insensitive_on_patch_and_other_store_unaffected(client: AsyncClient):
    o = await register_store(client)
    h = o["headers"]
    a = await mk(client, h, sku="Code-A", barcode="Bar-A")
    b = await mk(client, h, sku="Code-B", barcode="Bar-B")
    r = await client.patch(f"{API}/{b['id']}", headers=h, json={"sku": "CODE-a"})
    assert r.status_code == 409 and r.json()["code"] == "SKU_ALREADY_USED"
    r = await client.patch(f"{API}/{b['id']}", headers=h, json={"barcode": "BAR-A"})
    assert r.status_code == 409 and r.json()["code"] == "BARCODE_ALREADY_USED"
    # giữ nguyên cách người dùng nhập, và chính sản phẩm đó đổi hoa/thường của mã của mình thì được
    r = await client.patch(f"{API}/{a['id']}", headers=h, json={"sku": "code-a"})
    assert r.status_code == 200 and r.json()["sku"] == "code-a"
    # cửa hàng khác dùng được cùng mã (duy nhất theo cửa hàng)
    other = await register_store(client)
    r = await client.post(API, headers=other["headers"], json={"name": "x", "selling_price": 1, "sku": "CODE-A"})
    assert r.status_code == 201


@pytest.mark.asyncio
async def test_m2_b02_by_barcode_lookup_is_case_insensitive(client: AsyncClient):
    o = await register_store(client)
    h = o["headers"]
    p = await mk(client, h, barcode="Scan-Me-1")
    r = await client.get(f"{API}/by-barcode/scan-me-1", headers=h)
    assert r.status_code == 200 and r.json()["id"] == p["id"]
    r = await client.get(f"{API}/by-barcode/SCAN-ME-1", headers=h)
    assert r.status_code == 200 and r.json()["id"] == p["id"]


@pytest.mark.asyncio
async def test_m2_b02_race_case_variant_barcode_and_sku_only_one_wins_with_proper_error(client: AsyncClient):
    """QA-M2-RR-01: chỉ mục unique theo lower() chặn tạo trùng khác hoa thường chạy song song, và bên thua nhận 409."""
    o = await register_store(client)
    h = o["headers"]
    for i in range(10):
        bc = f"Race-Bc-{i}-{uuid.uuid4().hex[:4]}"
        # SKU rõ ràng và khác nhau để chỉ còn xung đột barcode (SKU tự sinh là một đường đua riêng, xem ghi chú cuối file)
        a, b = await asyncio.gather(
            client.post(API, headers=h, json={"name": "a", "selling_price": 1, "barcode": bc, "sku": f"BA-{uuid.uuid4().hex}"}),
            client.post(API, headers=h, json={"name": "b", "selling_price": 1, "barcode": bc.swapcase(),
                                              "sku": f"BB-{uuid.uuid4().hex}"}))
        assert sorted([a.status_code, b.status_code]) == [201, 409], (a.text, b.text)
        loser = a if a.status_code == 409 else b
        assert loser.json()["code"] == "BARCODE_ALREADY_USED"
    for i in range(10):
        sku = f"Race-Sku-{i}-{uuid.uuid4().hex[:4]}"
        a, b = await asyncio.gather(
            client.post(API, headers=h, json={"name": "a", "selling_price": 1, "sku": sku}),
            client.post(API, headers=h, json={"name": "b", "selling_price": 1, "sku": sku.swapcase()}))
        assert sorted([a.status_code, b.status_code]) == [201, 409], (a.text, b.text)
        loser = a if a.status_code == 409 else b
        assert loser.json()["code"] == "SKU_ALREADY_USED"


@pytest.mark.asyncio
async def test_m2_b02_database_rejects_case_variant_even_if_application_check_is_bypassed(client: AsyncClient):
    """Chỉ mục unique theo lower(sku) / lower(barcode) là chốt chặn cuối ở tầng DB (không dựa vào kiểm tra ứng dụng)."""
    o = await register_store(client)
    h = o["headers"]
    await mk(client, h, sku="Db-Guard-1", barcode="Db-Bar-1")
    b = await mk(client, h, sku="Db-Guard-2", barcode="Db-Bar-2")
    with pytest.raises(Exception) as sku_err:
        await db_execute("UPDATE products SET sku = :v WHERE id = :id", v="DB-GUARD-1", id=b["id"])
    assert "uq_products_store_sku_ci" in str(sku_err.value)
    with pytest.raises(Exception) as bar_err:
        await db_execute("UPDATE products SET barcode = :v WHERE id = :id", v="db-bar-1", id=b["id"])
    assert "uq_products_store_barcode_ci" in str(bar_err.value)


@pytest.mark.asyncio
async def test_m2_o04_by_barcode_returns_stop_selling_with_status_but_not_deleted(client: AsyncClient):
    o = await register_store(client)
    h = o["headers"]
    p = await mk(client, h, barcode="STOP-1")
    r = await client.patch(f"{API}/{p['id']}", headers=h, json={"business_status": "STOP_SELLING"})
    assert r.status_code == 200
    r = await client.get(f"{API}/by-barcode/STOP-1", headers=h)
    assert r.status_code == 200 and r.json()["business_status"] == "STOP_SELLING"
    assert (await client.delete(f"{API}/{p['id']}", headers=h)).status_code in (200, 204)
    assert (await client.get(f"{API}/by-barcode/STOP-1", headers=h)).status_code == 404


@pytest.mark.asyncio
async def test_m2_auto_sku_concurrent_creates_both_succeed(client: AsyncClient):
    """Lỗi có từ trước (phát hiện khi sửa QA-M2-RR-01), đã sửa: SKU tự sinh `SPxxxxxx` lấy theo số đếm nên hai POST
    song song không nhập SKU từng sinh cùng mã và một bên nhận 409 SKU_ALREADY_USED sai. Nay tự thử lại mã kế tiếp."""
    h = (await register_store(client))["headers"]
    failures = 0
    for _ in range(8):
        a, b = await asyncio.gather(
            client.post(API, headers=h, json={"name": "a", "selling_price": 1}),
            client.post(API, headers=h, json={"name": "b", "selling_price": 1}))
        failures += sum(1 for r in (a, b) if r.status_code != 201)
    assert failures == 0


@pytest.mark.asyncio
async def test_m2_auto_sku_concurrent_creates_get_distinct_codes_and_typed_sku_still_conflicts(client: AsyncClient):
    h = (await register_store(client))["headers"]
    results = await asyncio.gather(*[
        client.post(API, headers=h, json={"name": f"p{i}", "selling_price": 1}) for i in range(4)])
    assert [r.status_code for r in results] == [201] * 4, [r.text for r in results]
    skus = [r.json()["sku"] for r in results]
    assert len({s.lower() for s in skus}) == 4 and all(s.startswith("SP") for s in skus)
    # SKU do người dùng nhập KHÔNG được thử lại: trùng vẫn là 409 SKU_ALREADY_USED
    r = await client.post(API, headers=h, json={"name": "typed", "selling_price": 1, "sku": skus[0].lower()})
    assert r.status_code == 409 and r.json()["code"] == "SKU_ALREADY_USED"
