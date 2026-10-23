"""M4 - customers (ROADMAP 6.4, acceptance 1 and 5 + permissions, idempotency, isolation)."""
import uuid

import pytest
from httpx import AsyncClient

from app.core.ids import new_uuid7
from tests.helpers import db_execute, ready_staff, register_store, vn_phone

API = "/api/v1/customers"


async def mk(client, headers, **kw):
    body = {"name": f"KH {uuid.uuid4().hex[:6]}", **kw}
    res = await client.post(API, headers=headers, json=body)
    assert res.status_code in (200, 201), res.text
    return res.json()


async def insert_order(store_id, customer_id, status="PAID", net=100_000, voucher_id=None):
    """Dựng một hóa đơn M5 đã bán (PAID → COMPLETED) hoặc đã hủy (CANCELLED) bằng SQL."""
    invoice_status = "COMPLETED" if status == "PAID" else status
    await db_execute(
        "INSERT INTO invoices (id, store_id, invoice_code, created_by, customer_id, voucher_id, created_time, "
        "completed_at, total_amount, discount_amount, payment_amount, paid_amount, status, request_hash) "
        "VALUES (:id, :s, :code, (SELECT id FROM users WHERE store_id = :s LIMIT 1), :c, :v, now(), "
        "CASE WHEN CAST(:st AS text) = 'COMPLETED' THEN now() END, CAST(:n AS bigint), 0, CAST(:n AS bigint), "
        "CASE WHEN CAST(:st AS text) = 'COMPLETED' THEN CAST(:n AS bigint) ELSE 0 END, :st, 'test')",
        id=uuid.uuid4(), s=store_id, c=customer_id, v=voucher_id, code=f"T{uuid.uuid4().hex[:10]}",
        st=invoice_status, n=net)


# ------------------------------------------------------------------ create / validation
@pytest.mark.asyncio
async def test_create_customer_defaults(client: AsyncClient):
    o = await register_store(client)
    phone = vn_phone()
    c = await mk(client, o["headers"], name="  Nguyễn Văn A  ", phone=phone, email="A@Test.COM",
                 address="1 Hai Bà Trưng", note="khách quen")
    assert c["name"] == "Nguyễn Văn A" and c["phone"] == phone and c["email"] == "a@test.com"
    assert c["loyalty_points"] == 0 and c["status"] == "ACTIVE"
    assert c["store_id"] == o["store_id"] and uuid.UUID(c["id"]).version == 7


@pytest.mark.asyncio
async def test_create_customer_without_phone_is_allowed_many_times(client: AsyncClient):
    o = await register_store(client)
    a = await mk(client, o["headers"], name="Khách 1")
    b = await mk(client, o["headers"], name="Khách 2")
    assert a["phone"] is None and b["phone"] is None and a["id"] != b["id"]


@pytest.mark.asyncio
@pytest.mark.parametrize("body,field", [
    ({"name": "   "}, "name"),
    ({"name": "A", "phone": "12345"}, "phone"),
    ({"name": "A", "email": "khong-phai-email"}, "email"),
])
async def test_create_customer_validation(client: AsyncClient, body, field):
    o = await register_store(client)
    res = await client.post(API, headers=o["headers"], json=body)
    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"


@pytest.mark.asyncio
async def test_points_cannot_be_set_by_client(client: AsyncClient):
    o = await register_store(client)
    res = await client.post(API, headers=o["headers"], json={"name": "A", "loyalty_points": 500})
    assert res.status_code == 400
    c = await mk(client, o["headers"])
    res = await client.patch(f"{API}/{c['id']}", headers=o["headers"], json={"loyalty_points": 500})
    assert res.status_code == 400
    assert (await client.get(f"{API}/{c['id']}", headers=o["headers"])).json()["loyalty_points"] == 0


# ------------------------------------------------------------------ acceptance 1
@pytest.mark.asyncio
async def test_duplicate_phone_rejected_and_other_store_allowed(client: AsyncClient):
    o1, o2 = await register_store(client), await register_store(client)
    phone = vn_phone()
    await mk(client, o1["headers"], phone=phone)
    dup = await client.post(API, headers=o1["headers"], json={"name": "Trùng", "phone": phone})
    assert dup.status_code == 409 and dup.json()["code"] == "CUSTOMER_PHONE_USED"
    # +84 form of the same number is the same number
    intl = "+84" + phone[1:]
    dup2 = await client.post(API, headers=o1["headers"], json={"name": "Trùng 2", "phone": intl})
    assert dup2.status_code in (400, 409)
    # another store may use it
    ok = await client.post(API, headers=o2["headers"], json={"name": "Cửa hàng khác", "phone": phone})
    assert ok.status_code == 201


@pytest.mark.asyncio
async def test_search_by_last_4_digits_and_name(client: AsyncClient):
    o = await register_store(client)
    a = await mk(client, o["headers"], name="Trần Thị Bưởi", phone="0912340001")
    await mk(client, o["headers"], name="Lê Văn Cam", phone="0912340002")
    res = await client.get(API, headers=o["headers"], params={"q": "0001"})
    assert [i["id"] for i in res.json()["items"]] == [a["id"]]
    res = await client.get(API, headers=o["headers"], params={"q": "bưởi"})
    assert [i["id"] for i in res.json()["items"]] == [a["id"]]
    # LIKE wildcards in the search text are literal characters
    res = await client.get(API, headers=o["headers"], params={"q": "%"})
    assert res.json()["items"] == []


@pytest.mark.asyncio
async def test_list_is_paginated_with_cursor(client: AsyncClient):
    o = await register_store(client)
    for i in range(3):
        await mk(client, o["headers"], name=f"Khách {i}")
    p1 = (await client.get(API, headers=o["headers"], params={"limit": 2})).json()
    assert len(p1["items"]) == 2 and p1["next_cursor"] and p1["total"] == 3
    p2 = (await client.get(API, headers=o["headers"], params={"limit": 2, "cursor": p1["next_cursor"]})).json()
    assert len(p2["items"]) == 1 and p2["next_cursor"] is None
    ids = [i["id"] for i in p1["items"] + p2["items"]]
    assert len(set(ids)) == 3


# ------------------------------------------------------------------ idempotency
@pytest.mark.asyncio
async def test_create_with_client_id_is_idempotent(client: AsyncClient):
    o = await register_store(client)
    cid = str(new_uuid7())
    body = {"id": cid, "name": "Gửi lại", "phone": vn_phone()}
    first = await client.post(API, headers=o["headers"], json=body)
    again = await client.post(API, headers=o["headers"], json=body)
    assert first.status_code == 201 and again.status_code == 200 and again.json()["id"] == cid
    changed = await client.post(API, headers=o["headers"], json={**body, "name": "Khác"})
    assert changed.status_code == 409 and changed.json()["code"] == "DUPLICATE_REQUEST"
    other = await register_store(client)
    stolen = await client.post(API, headers=other["headers"], json=body)
    assert stolen.status_code == 409 and stolen.json()["code"] == "DUPLICATE_REQUEST"


# ------------------------------------------------------------------ update
@pytest.mark.asyncio
async def test_update_customer(client: AsyncClient):
    o = await register_store(client)
    a = await mk(client, o["headers"], phone=vn_phone(), email="x@test.com")
    b = await mk(client, o["headers"], phone=vn_phone())
    res = await client.patch(f"{API}/{a['id']}", headers=o["headers"],
                             json={"name": "Tên mới", "email": None, "status": "INACTIVE"})
    assert res.status_code == 200
    body = res.json()
    assert body["name"] == "Tên mới" and body["email"] is None and body["status"] == "INACTIVE"
    clash = await client.patch(f"{API}/{a['id']}", headers=o["headers"], json={"phone": b["phone"]})
    assert clash.status_code == 409 and clash.json()["code"] == "CUSTOMER_PHONE_USED"
    same = await client.patch(f"{API}/{a['id']}", headers=o["headers"], json={"phone": a["phone"]})
    assert same.status_code == 200
    nameless = await client.patch(f"{API}/{a['id']}", headers=o["headers"], json={"name": None})
    assert nameless.status_code == 400
    inactive = (await client.get(API, headers=o["headers"], params={"status": "INACTIVE"})).json()
    assert [i["id"] for i in inactive["items"]] == [a["id"]]


# ------------------------------------------------------------------ permissions, delete, isolation
@pytest.mark.asyncio
async def test_staff_can_create_and_edit_but_not_delete(client: AsyncClient):
    o = await register_store(client)
    staff = await ready_staff(client, o["headers"], "STAFF")
    manager = await ready_staff(client, o["headers"], "MANAGER", label="mgr")
    c = await mk(client, staff["headers"], name="Do nhân viên tạo")
    assert (await client.patch(f"{API}/{c['id']}", headers=staff["headers"], json={"note": "ok"})).status_code == 200
    denied = await client.delete(f"{API}/{c['id']}", headers=staff["headers"])
    assert denied.status_code == 403 and denied.json()["code"] == "PERMISSION_DENIED"
    assert (await client.delete(f"{API}/{c['id']}", headers=manager["headers"])).status_code == 204


@pytest.mark.asyncio
async def test_soft_delete_hides_customer_and_frees_phone(client: AsyncClient):
    o = await register_store(client)
    phone = vn_phone()
    c = await mk(client, o["headers"], phone=phone)
    assert (await client.delete(f"{API}/{c['id']}", headers=o["headers"])).status_code == 204
    assert (await client.get(f"{API}/{c['id']}", headers=o["headers"])).status_code == 404
    assert (await client.get(API, headers=o["headers"])).json()["items"] == []
    again = await client.post(API, headers=o["headers"], json={"name": "Dùng lại SĐT", "phone": phone})
    assert again.status_code == 201
    row = await db_execute("SELECT is_deleted FROM customers WHERE id = :i", i=c["id"])
    assert row[0][0] is True  # row still there: old invoices keep the link (M4-R6)
    log = await db_execute("SELECT count(*) FROM audit_logs WHERE function_module='CUSTOMER' AND action_type='DELETE' "
                           "AND target_id = :i", i=c["id"])
    assert log[0][0] == 1


@pytest.mark.asyncio
async def test_customers_are_isolated_between_stores(client: AsyncClient):
    o1, o2 = await register_store(client), await register_store(client)
    c = await mk(client, o1["headers"])
    assert (await client.get(f"{API}/{c['id']}", headers=o2["headers"])).status_code == 404
    assert (await client.patch(f"{API}/{c['id']}", headers=o2["headers"], json={"note": "x"})).status_code == 404
    assert (await client.delete(f"{API}/{c['id']}", headers=o2["headers"])).status_code == 404
    assert (await client.get(API, headers=o2["headers"])).json()["items"] == []


@pytest.mark.asyncio
async def test_customers_require_login(client: AsyncClient):
    assert (await client.get(API)).status_code == 401
    assert (await client.post(API, json={"name": "A"})).status_code == 401


# ------------------------------------------------------------------ detail and history
@pytest.mark.asyncio
async def test_detail_shows_points_orders_and_total(client: AsyncClient):
    o = await register_store(client)
    c = await mk(client, o["headers"])
    await insert_order(o["store_id"], c["id"], "PAID", 300_000)
    await insert_order(o["store_id"], c["id"], "PAID", 200_000)
    await insert_order(o["store_id"], c["id"], "CANCELLED", 999_000)
    d = (await client.get(f"{API}/{c['id']}", headers=o["headers"])).json()
    assert d["order_count"] == 2 and d["total_spent"] == 500_000 and d["loyalty_points"] == 0
    inv = (await client.get(f"{API}/{c['id']}/invoices", headers=o["headers"])).json()
    assert inv["total"] == 3 and len(inv["items"]) == 3
    assert {i["status"] for i in inv["items"]} == {"COMPLETED", "CANCELLED"}
    fresh = await mk(client, o["headers"])
    d2 = (await client.get(f"{API}/{fresh['id']}", headers=o["headers"])).json()
    assert d2["order_count"] == 0 and d2["total_spent"] == 0
