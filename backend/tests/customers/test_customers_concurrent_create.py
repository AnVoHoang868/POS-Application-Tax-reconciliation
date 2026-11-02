"""M4-BUG-01 (QA 2026-10-27): tạo khách song song cùng `id` và cùng nội dung có SĐT phải trả 201 một lần
và 200 (bản cũ) cho các yêu cầu còn lại, không trả 409 CUSTOMER_PHONE_USED (SYSTEM_SPECIFICATION mục 4.7)."""
import asyncio
import uuid

import pytest
from httpx import AsyncClient

from app.core.ids import new_uuid7
from tests.helpers import register_store, vn_phone

API = "/api/v1/customers"


@pytest.mark.asyncio
async def test_m4_bug01_concurrent_same_id_same_body_returns_200_replay(client: AsyncClient):
    o = await register_store(client)
    h = o["headers"]
    for _ in range(5):
        cid = str(new_uuid7())
        body = {"id": cid, "name": "Song song", "phone": vn_phone()}
        results = await asyncio.gather(*[client.post(API, headers=h, json=body) for _ in range(6)])
        codes = sorted(r.status_code for r in results)
        assert codes.count(201) == 1 and all(c in (200, 201) for c in codes), codes
        assert {r.json()["id"] for r in results} == {cid}
    listing = await client.get(API, headers=h)
    assert listing.status_code == 200


@pytest.mark.asyncio
async def test_m4_bug01_concurrent_same_phone_different_ids_still_one_winner(client: AsyncClient):
    """Hai yêu cầu khác `id` cùng SĐT vẫn là xung đột thật: đúng một thành công, còn lại 409 CUSTOMER_PHONE_USED."""
    o = await register_store(client)
    h = o["headers"]
    phone = vn_phone()
    results = await asyncio.gather(*[
        client.post(API, headers=h, json={"id": str(new_uuid7()), "name": f"KH {i}", "phone": phone})
        for i in range(5)])
    codes = sorted(r.status_code for r in results)
    assert codes.count(201) == 1 and codes.count(409) == 4, codes
    assert all(r.json()["code"] == "CUSTOMER_PHONE_USED" for r in results if r.status_code == 409)


@pytest.mark.asyncio
async def test_m4_bug01_same_id_different_body_after_race_is_duplicate_request(client: AsyncClient):
    o = await register_store(client)
    h = o["headers"]
    cid = str(new_uuid7())
    phone = vn_phone()
    first = await client.post(API, headers=h, json={"id": cid, "name": "Một", "phone": phone})
    assert first.status_code == 201
    # cùng id, cùng SĐT nhưng khác tên: không phải replay
    other = await client.post(API, headers=h, json={"id": cid, "name": "Hai", "phone": phone})
    assert other.status_code == 409 and other.json()["code"] == "DUPLICATE_REQUEST"
    # id khác, cùng SĐT: xung đột SĐT thật
    clash = await client.post(API, headers=h, json={"id": str(new_uuid7()), "name": "Ba", "phone": phone})
    assert clash.status_code == 409 and clash.json()["code"] == "CUSTOMER_PHONE_USED"
    assert uuid.UUID(first.json()["id"]) == uuid.UUID(cid)
