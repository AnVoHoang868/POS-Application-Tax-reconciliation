"""M6 trên dữ liệu bán thật qua POS và trả hàng M8 (AC-M6-26, 29, 10, 17, 52)."""
import asyncio

from app.core.ids import new_uuid7

import pytest

from tests.returns.return_helpers import (
    RET, add_manager, do_return, item, make_product, new_shop, pay, post_return, return_body, rline, sell, set_settings,
)
from tests.warranty.w_helpers import API, SEARCH

pytestmark = pytest.mark.asyncio


async def serial_row(client, headers, serial):
    res = await client.get(SEARCH, params={"q": serial}, headers=headers)
    assert res.status_code == 200, res.text
    return res.json()["items"]


async def test_sale_to_warranty_record_and_return_makes_it_returned(client):
    shop = await new_shop(client)
    phone = await make_product(client, shop["admin"], price=379_000, stock="3", track_warranty=True, warranty_days=400)
    inv = await sell(client, shop["staff"], [item(phone, serial="SN-889922")], [pay("CASH", shop["cash"], 379_000)])
    did = inv["lines"][0]["id"]

    items = await serial_row(client, shop["staff"], "sn-889922")
    assert len(items) == 1 and items[0]["invoice_detail_id"] == did and items[0]["invoice_code"] == inv["invoice_code"]
    assert items[0]["status"] == "ACTIVE" and items[0]["match_type"] == "SERIAL"
    assert items[0]["days_remaining"] in (399, 400)  # hạn = cuối ngày bán + 400 ngày (qua nửa đêm khi chạy thì lệch 1)
    assert items[0]["warranty_days"] == 400 and items[0]["warranty_end_date"].endswith("16:59:59Z")

    await do_return(client, shop["staff"], inv, [rline(did, "1", serial="SN-889922")], shop["cash"])
    for res in (await serial_row(client, shop["admin"], "SN-889922"),
                [(await client.get(f"{API}/{did}", headers=shop["admin"])).json()],
                (await client.get(API, params={"status": "RETURNED"}, headers=shop["admin"])).json()["items"]):
        assert [(i["status"], i["days_remaining"], i["returned_quantity"]) for i in res] == [("RETURNED", None, "1.000")]
    for status in ("ACTIVE", "EXPIRING", "EXPIRED", "NO_WARRANTY"):
        assert (await client.get(API, params={"status": status}, headers=shop["admin"])).json()["items"] == []


async def test_sold_returned_sold_again_same_serial_two_records(client):
    shop = await new_shop(client)
    phone = await make_product(client, shop["admin"], price=100_000, stock="3", track_warranty=True, warranty_days=400)
    first = await sell(client, shop["staff"], [item(phone, serial="SN-R1")], [pay("CASH", shop["cash"], 100_000)])
    await do_return(client, shop["staff"], first, [rline(first["lines"][0]["id"], "1", serial="SN-R1")], shop["cash"])
    second = await sell(client, shop["staff"], [item(phone, serial="SN-R1")], [pay("CASH", shop["cash"], 100_000)])
    items = await serial_row(client, shop["staff"], "SN-R1")
    assert [i["invoice_detail_id"] for i in items] == [second["lines"][0]["id"], first["lines"][0]["id"]]
    assert [i["status"] for i in items] == ["ACTIVE", "RETURNED"]


async def test_pending_approval_return_keeps_old_status_until_approved_and_reject_keeps_it(client):
    shop = await add_manager(client, await new_shop(client))
    await set_settings(client, shop, refund_approval_threshold=100_000)
    phone = await make_product(client, shop["admin"], price=600_000, stock="5", track_warranty=True, warranty_days=400)
    inv = await sell(client, shop["staff"], [item(phone, serial="SN-PA")], [pay("CASH", shop["cash"], 600_000)])
    did = inv["lines"][0]["id"]
    ret = await do_return(client, shop["staff"], inv, [rline(did, "1", serial="SN-PA")], shop["cash"])
    assert ret["status"] == "PENDING_APPROVAL"
    assert (await client.get(f"{API}/{did}", headers=shop["staff"])).json()["status"] == "ACTIVE"
    rejected = await client.post(f"{RET}/{ret['id']}/reject", headers=shop["manager"], json={"reason": "không hợp lệ"})
    assert rejected.status_code == 200, rejected.text
    assert (await client.get(f"{API}/{did}", headers=shop["staff"])).json()["status"] == "ACTIVE"
    ret2 = await do_return(client, shop["staff"], inv, [rline(did, "1", serial="SN-PA")], shop["cash"])
    approved = await client.post(f"{RET}/{ret2['id']}/approve", headers=shop["manager"])
    assert approved.status_code == 200, approved.text
    assert (await client.get(f"{API}/{did}", headers=shop["staff"])).json()["status"] == "RETURNED"


async def test_pending_payment_invoice_serial_not_visible_until_completed(client):
    shop = await new_shop(client)
    phone = await make_product(client, shop["admin"], price=100_000, stock="3", track_warranty=True, warranty_days=30)
    res = await client.post("/api/v1/pos/checkout", headers=shop["staff"], json={
        "id": str(new_uuid7()),
        "items": [item(phone, serial="SN-WAIT")], "payments": [pay("VIETQR", shop["bank"], 100_000)]})
    assert res.status_code == 201 and res.json()["status"] == "PENDING_PAYMENT"
    assert await serial_row(client, shop["staff"], "SN-WAIT") == []
    assert (await client.get(f"{API}/{res.json()['lines'][0]['id']}", headers=shop["staff"])).status_code == 404
    assert (await client.get(API, headers=shop["staff"])).json()["total"] == 0


async def test_reading_while_return_is_written_never_errors(client):
    """AC-M6-52: tra cứu song song với phiếu trả; sau khi xong cả hai thấy RETURNED, không 5xx."""
    shop = await new_shop(client)
    phone = await make_product(client, shop["admin"], price=100_000, stock="3", track_warranty=True, warranty_days=400)
    inv = await sell(client, shop["staff"], [item(phone, serial="SN-RACE")], [pay("CASH", shop["cash"], 100_000)])
    did = inv["lines"][0]["id"]

    async def reader():
        out = []
        for _ in range(8):
            out.append((await client.get(SEARCH, params={"q": "SN-RACE"}, headers=shop["admin"])).status_code)
            out.append((await client.get(f"{API}/{did}", headers=shop["staff"])).status_code)
        return out

    results = await asyncio.gather(
        reader(), reader(), post_return(client, shop["staff"],
                                        return_body(inv, [rline(did, "1", serial="SN-RACE")], shop["cash"])))
    assert all(code == 200 for r in results[:2] for code in r)
    assert results[2].status_code == 201
    for headers in (shop["admin"], shop["staff"]):
        assert (await client.get(f"{API}/{did}", headers=headers)).json()["status"] == "RETURNED"
