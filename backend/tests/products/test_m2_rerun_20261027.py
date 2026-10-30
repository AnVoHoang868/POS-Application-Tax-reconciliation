"""M2 chạy lại 2026-10-27: các khoảng trống sau khi áp dụng B-01, B-02, O-04 (QA bổ sung, chỉ thêm case)."""
import asyncio
import uuid

import pytest
from httpx import AsyncClient

from tests.helpers import register_store

API = "/api/v1/products"


async def mk(client, headers, **kw):
    body = {"name": f"SP {uuid.uuid4().hex[:6]}", "selling_price": 10000, **kw}
    res = await client.post(API, headers=headers, json=body)
    assert res.status_code in (200, 201), res.text
    return res.json()


@pytest.mark.asyncio
async def test_m2_b02_restore_blocked_when_code_reused_with_other_case_then_allowed(client: AsyncClient):
    h = (await register_store(client))["headers"]
    a = await mk(client, h, sku="Rest-1", barcode="Rb-1")
    assert (await client.delete(f"{API}/{a['id']}", headers=h)).status_code in (200, 204)
    # mã của sản phẩm đã xóa dùng lại được (khác hoa thường)
    b = await mk(client, h, sku="rest-1", barcode="RB-1")
    r = await client.post(f"{API}/{a['id']}/restore", headers=h)
    assert r.status_code == 409 and r.json()["code"] in ("SKU_ALREADY_USED", "BARCODE_ALREADY_USED")
    assert (await client.delete(f"{API}/{b['id']}", headers=h)).status_code in (200, 204)
    r = await client.post(f"{API}/{a['id']}/restore", headers=h)
    assert r.status_code == 200 and r.json()["sku"] == "Rest-1"
    # khôi phục sản phẩm chưa xóa: idempotent
    assert (await client.post(f"{API}/{a['id']}/restore", headers=h)).status_code == 200


@pytest.mark.asyncio
async def test_m2_b02_vietnamese_diacritics_case_and_special_chars(client: AsyncClient):
    h = (await register_store(client))["headers"]
    p = await mk(client, h, sku="ĐƯỜNG-1", barcode="ĂN-1")
    r = await client.post(API, headers=h, json={"name": "x", "selling_price": 1, "sku": "đường-1"})
    assert r.status_code == 409 and r.json()["code"] == "SKU_ALREADY_USED"
    r = await client.post(API, headers=h, json={"name": "x", "selling_price": 1, "barcode": "ăn-1"})
    assert r.status_code == 409 and r.json()["code"] == "BARCODE_ALREADY_USED"
    # không dấu và mã chỉ khác ký tự đặc biệt là mã khác
    for i, sku in enumerate(["DUONG-1", "ĐƯỜNG_1", "ĐƯỜNG.1", "ĐƯỜNG 1", "ĐƯỜNG-1-"]):
        assert (await client.post(API, headers=h, json={"name": "x", "selling_price": 1, "sku": sku})).status_code == 201
    r = await client.get(f"{API}/by-barcode/ăn-1", headers=h)
    assert r.status_code == 200 and r.json()["id"] == p["id"] and r.json()["barcode"] == "ĂN-1"
    assert (await client.get(f"{API}/by-barcode/ĂN_1", headers=h)).status_code == 404


@pytest.mark.asyncio
async def test_m2_b02_replay_same_id_same_body_returns_existing_even_with_padded_codes(client: AsyncClient):
    h = (await register_store(client))["headers"]
    pid = str(uuid.uuid4())  # UUIDv7 bắt buộc: dùng sinh từ helper nếu có
    from app.core.ids import new_uuid7  # type: ignore
    pid = str(new_uuid7())
    body = {"id": pid, "name": "Replay", "selling_price": 5000, "sku": "Rp-1", "barcode": "RpB-1"}
    assert (await client.post(API, headers=h, json=body)).status_code == 201
    r = await client.post(API, headers=h, json=body)
    assert r.status_code == 200 and r.json()["id"] == pid
    padded = {**body, "sku": "  Rp-1 ", "barcode": " RpB-1"}
    assert (await client.post(API, headers=h, json=padded)).status_code == 200
    other_case = {**body, "sku": "rp-1"}
    r = await client.post(API, headers=h, json=other_case)
    assert r.status_code == 409 and r.json()["code"] == "DUPLICATE_REQUEST"


@pytest.mark.asyncio
async def test_m2_b02_concurrent_create_with_case_variant_sku_creates_only_one(client: AsyncClient):
    """QA-M2-RR-01 (đã sửa bằng chỉ mục unique theo lower(sku), migration h2c4e6a8b0d1): trước đây xfail strict."""
    h = (await register_store(client))["headers"]
    wins = 0
    for i in range(12):
        a, b = await asyncio.gather(
            client.post(API, headers=h, json={"name": "a", "selling_price": 1, "sku": f"Race-{i}"}),
            client.post(API, headers=h, json={"name": "b", "selling_price": 1, "sku": f"rACE-{i}"}))
        if a.status_code == 201 and b.status_code == 201:
            wins += 1
    assert wins == 0
