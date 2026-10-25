"""M4 - vouchers and validate (ROADMAP 6.4, acceptance 2, 3, 4)."""
import asyncio
import uuid
from datetime import datetime, timedelta, timezone

import pytest
from httpx import AsyncClient
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker, create_async_engine
from sqlalchemy.pool import NullPool

from app.core.config import settings
from app.core.errors import AppError
from app.services.vouchers import compute_discount, consume_voucher, effective_status, release_voucher
from tests.customers.test_customers import insert_order
from tests.helpers import db_execute, ready_staff, register_store

API = "/api/v1/vouchers"


def iso(delta_days: float) -> str:
    return (datetime.now(timezone.utc) + timedelta(days=delta_days)).isoformat()


def uniq(prefix="KM") -> str:
    return f"{prefix}{uuid.uuid4().hex[:8]}"


async def mk(client, headers, **kw):
    body = {"code": uniq(), "name": "Voucher thử", "discount_type": "PERCENT", "discount_value": 10,
            "start_date": iso(-1), "end_date": iso(30), **kw}
    res = await client.post(API, headers=headers, json=body)
    assert res.status_code == 201, res.text
    return res.json()


async def validate(client, headers, code, amount, customer_id=None):
    body = {"code": code, "order_amount": amount}
    if customer_id:
        body["customer_id"] = customer_id
    res = await client.post(f"{API}/validate", headers=headers, json=body)
    assert res.status_code == 200, res.text
    return res.json()


async def mk_customer(client, headers):
    res = await client.post("/api/v1/customers", headers=headers, json={"name": f"KH {uuid.uuid4().hex[:5]}"})
    assert res.status_code == 201
    return res.json()["id"]


# ------------------------------------------------------------------ create
@pytest.mark.asyncio
async def test_create_voucher_normalises_code_and_is_active(client: AsyncClient):
    o = await register_store(client)
    v = await mk(client, o["headers"], code="giam10_abc", max_discount_amount=50_000, min_order_amount=200_000)
    assert v["code"] == "GIAM10_ABC" and v["status"] == "ACTIVE" and v["used_count"] == 0
    assert v["max_discount_amount"] == 50_000 and v["min_order_amount"] == 200_000
    assert uuid.UUID(v["id"]).version == 7


@pytest.mark.asyncio
async def test_duplicate_code_is_case_insensitive_per_store(client: AsyncClient):
    o1, o2 = await register_store(client), await register_store(client)
    code = uniq("Sale")
    await mk(client, o1["headers"], code=code)
    dup = await client.post(API, headers=o1["headers"], json={
        "code": code.lower(), "discount_type": "PERCENT", "discount_value": 5,
        "start_date": iso(-1), "end_date": iso(5)})
    assert dup.status_code == 409 and dup.json()["code"] == "VOUCHER_CODE_USED"
    await mk(client, o2["headers"], code=code)  # another store may reuse it


@pytest.mark.asyncio
@pytest.mark.parametrize("extra", [
    {"discount_value": 0},
    {"discount_value": 101},
    {"discount_type": "FIXED_AMOUNT", "discount_value": 50_000, "max_discount_amount": 10_000},
    {"usage_limit": 0},
    {"end_date": iso(-5)},
    {"code": "co dau cach"},
    {"unknown_field": 1},
])
async def test_create_voucher_validation(client: AsyncClient, extra):
    o = await register_store(client)
    body = {"code": uniq(), "discount_type": "PERCENT", "discount_value": 10,
            "start_date": iso(-1), "end_date": iso(30), **extra}
    res = await client.post(API, headers=o["headers"], json=body)
    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"


# ------------------------------------------------------------------ permissions
@pytest.mark.asyncio
async def test_voucher_management_needs_discount_manual_but_validate_needs_only_sale(client: AsyncClient):
    o = await register_store(client)
    staff = await ready_staff(client, o["headers"], "STAFF")
    manager = await ready_staff(client, o["headers"], "MANAGER", label="mgr")
    v = await mk(client, manager["headers"])  # MANAGER has discount.manual
    for method, url, body in [("get", API, None), ("post", API, {"code": "X"}),
                              ("get", f"{API}/{v['id']}", None), ("patch", f"{API}/{v['id']}", {"name": "x"})]:
        res = await client.request(method.upper(), url, headers=staff["headers"], json=body)
        assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED", (method, url)
    ok = await validate(client, staff["headers"], v["code"], 100_000)
    assert ok["valid"] is True
    assert (await client.get(API)).status_code == 401


# ------------------------------------------------------------------ acceptance 2
@pytest.mark.asyncio
async def test_percent_voucher_with_cap_and_minimum(client: AsyncClient):
    o = await register_store(client)
    v = await mk(client, o["headers"], discount_value=10, max_discount_amount=50_000, min_order_amount=200_000)
    low = await validate(client, o["headers"], v["code"], 150_000)
    assert low["valid"] is False and low["reason"] == "VOUCHER_MIN_ORDER_NOT_MET" and low["discount_amount"] == 0
    assert low["message"]
    mid = await validate(client, o["headers"], v["code"], 400_000)
    assert mid["valid"] is True and mid["discount_amount"] == 40_000 and mid["reason"] is None
    big = await validate(client, o["headers"], v["code"], 1_000_000)
    assert big["valid"] is True and big["discount_amount"] == 50_000  # capped
    # lower-case input finds the same voucher
    again = await validate(client, o["headers"], v["code"].lower(), 400_000)
    assert again["valid"] and again["voucher_id"] == v["id"]


@pytest.mark.asyncio
async def test_fixed_amount_voucher_never_exceeds_order(client: AsyncClient):
    o = await register_store(client)
    v = await mk(client, o["headers"], discount_type="FIXED_AMOUNT", discount_value=100_000)
    assert (await validate(client, o["headers"], v["code"], 500_000))["discount_amount"] == 100_000
    assert (await validate(client, o["headers"], v["code"], 60_000))["discount_amount"] == 60_000


def test_discount_math_is_integer():
    class V:  # minimal stand-in for the model
        discount_type = "PERCENT"; discount_value = 15; max_discount_amount = None
    assert compute_discount(V, 10_001) == 1_500  # floor, no float drift
    V.discount_value = 100
    assert compute_discount(V, 777) == 777


# ------------------------------------------------------------------ acceptance 4 and other reasons
@pytest.mark.asyncio
async def test_not_started_expired_inactive_and_unknown(client: AsyncClient):
    o = await register_store(client)
    future = await mk(client, o["headers"], start_date=iso(2), end_date=iso(10))
    r = await validate(client, o["headers"], future["code"], 100_000)
    assert r["valid"] is False and r["reason"] == "VOUCHER_NOT_STARTED"

    old = await mk(client, o["headers"])
    await db_execute("UPDATE vouchers SET start_date = now() - interval '10 days', "
                     "end_date = now() - interval '1 day' WHERE id = :i", i=old["id"])
    r = await validate(client, o["headers"], old["code"], 100_000)
    assert r["valid"] is False and r["reason"] == "VOUCHER_EXPIRED"

    off = await mk(client, o["headers"])
    assert (await client.patch(f"{API}/{off['id']}", headers=o["headers"], json={"status": "INACTIVE"})).status_code == 200
    r = await validate(client, o["headers"], off["code"], 100_000)
    assert r["valid"] is False and r["reason"] == "VOUCHER_INACTIVE"

    r = await validate(client, o["headers"], "KHONGCO", 100_000)
    assert r["valid"] is False and r["reason"] == "VOUCHER_NOT_FOUND" and r["voucher_id"] is None


@pytest.mark.asyncio
async def test_voucher_of_another_store_is_not_found(client: AsyncClient):
    o1, o2 = await register_store(client), await register_store(client)
    v = await mk(client, o1["headers"])
    r = await validate(client, o2["headers"], v["code"], 100_000)
    assert r["valid"] is False and r["reason"] == "VOUCHER_NOT_FOUND"
    assert (await client.get(f"{API}/{v['id']}", headers=o2["headers"])).status_code == 404


@pytest.mark.asyncio
async def test_usage_limit_reached(client: AsyncClient):
    o = await register_store(client)
    v = await mk(client, o["headers"], usage_limit=2)
    await db_execute("UPDATE vouchers SET used_count = 2 WHERE id = :i", i=v["id"])
    r = await validate(client, o["headers"], v["code"], 100_000)
    assert r["valid"] is False and r["reason"] == "VOUCHER_USAGE_EXCEEDED"


@pytest.mark.asyncio
async def test_per_customer_limit(client: AsyncClient):
    o = await register_store(client)
    v = await mk(client, o["headers"], per_customer_limit=1)
    a, b = await mk_customer(client, o["headers"]), await mk_customer(client, o["headers"])
    assert (await validate(client, o["headers"], v["code"], 100_000, a))["valid"] is True
    await insert_order(o["store_id"], a, "CANCELLED", 100_000, voucher_id=v["id"])
    assert (await validate(client, o["headers"], v["code"], 100_000, a))["valid"] is True  # cancelled does not count
    await insert_order(o["store_id"], a, "PAID", 100_000, voucher_id=v["id"])
    r = await validate(client, o["headers"], v["code"], 100_000, a)
    assert r["valid"] is False and r["reason"] == "VOUCHER_CUSTOMER_LIMIT_EXCEEDED"
    assert (await validate(client, o["headers"], v["code"], 100_000, b))["valid"] is True
    assert (await validate(client, o["headers"], v["code"], 100_000))["valid"] is True  # anonymous sale


@pytest.mark.asyncio
async def test_validate_does_not_consume_and_rejects_unknown_customer(client: AsyncClient):
    o = await register_store(client)
    v = await mk(client, o["headers"], usage_limit=1)
    for _ in range(3):
        assert (await validate(client, o["headers"], v["code"], 100_000))["valid"] is True
    assert (await client.get(f"{API}/{v['id']}", headers=o["headers"])).json()["used_count"] == 0
    res = await client.post(f"{API}/validate", headers=o["headers"],
                            json={"code": v["code"], "order_amount": 1000, "customer_id": str(uuid.uuid4())})
    assert res.status_code == 404 and res.json()["code"] == "NOT_FOUND"
    bad = await client.post(f"{API}/validate", headers=o["headers"], json={"code": v["code"], "order_amount": -1})
    assert bad.status_code == 400


# ------------------------------------------------------------------ update (M4-R5) and listing
@pytest.mark.asyncio
async def test_update_rules_for_used_voucher(client: AsyncClient):
    o = await register_store(client)
    v = await mk(client, o["headers"], usage_limit=10)
    free = await client.patch(f"{API}/{v['id']}", headers=o["headers"],
                              json={"code": "moi123", "discount_type": "FIXED_AMOUNT", "discount_value": 20_000})
    assert free.status_code == 200 and free.json()["code"] == "MOI123" and free.json()["discount_type"] == "FIXED_AMOUNT"
    await db_execute("UPDATE vouchers SET used_count = 3 WHERE id = :i", i=v["id"])
    locked = await client.patch(f"{API}/{v['id']}", headers=o["headers"], json={"code": "KHAC"})
    assert locked.status_code == 409 and locked.json()["code"] == "VOUCHER_FIELD_LOCKED"
    locked = await client.patch(f"{API}/{v['id']}", headers=o["headers"], json={"discount_type": "PERCENT"})
    assert locked.status_code == 409
    value = await client.patch(f"{API}/{v['id']}", headers=o["headers"], json={"discount_value": 30_000})
    assert value.status_code == 200 and value.json()["discount_value"] == 30_000
    below = await client.patch(f"{API}/{v['id']}", headers=o["headers"], json={"usage_limit": 2})
    assert below.status_code == 400 and below.json()["code"] == "VALIDATION_FAILED"
    clear = await client.patch(f"{API}/{v['id']}", headers=o["headers"], json={"usage_limit": None})
    assert clear.status_code == 200 and clear.json()["usage_limit"] is None
    other = await mk(client, o["headers"], code="TRUNG1")
    clash = await client.patch(f"{API}/{other['id']}", headers=o["headers"], json={"code": "moi123"})
    assert clash.status_code == 409 and clash.json()["code"] == "VOUCHER_CODE_USED"
    log = await db_execute("SELECT count(*) FROM audit_logs WHERE function_module='VOUCHER' AND target_id = :i", i=v["id"])
    assert log[0][0] >= 4


@pytest.mark.asyncio
async def test_expired_status_is_computed_and_extending_reactivates(client: AsyncClient):
    o = await register_store(client)
    v = await mk(client, o["headers"])
    await db_execute("UPDATE vouchers SET start_date = now() - interval '10 days', "
                     "end_date = now() - interval '1 day' WHERE id = :i", i=v["id"])
    assert (await client.get(f"{API}/{v['id']}", headers=o["headers"])).json()["status"] == "EXPIRED"
    listed = lambda s: client.get(API, headers=o["headers"], params={"status": s})
    assert [i["id"] for i in (await listed("EXPIRED")).json()["items"]] == [v["id"]]
    assert (await listed("ACTIVE")).json()["items"] == []
    stored = await db_execute("SELECT status FROM vouchers WHERE id = :i", i=v["id"])
    assert stored[0][0] == "ACTIVE"  # EXPIRED is never written
    ext = await client.patch(f"{API}/{v['id']}", headers=o["headers"], json={"end_date": iso(20)})
    assert ext.status_code == 200 and ext.json()["status"] == "ACTIVE"
    bad = await client.patch(f"{API}/{v['id']}", headers=o["headers"], json={"end_date": iso(-50)})
    assert bad.status_code == 400


@pytest.mark.asyncio
async def test_list_filter_search_and_pagination(client: AsyncClient):
    o = await register_store(client)
    a = await mk(client, o["headers"], code="SUMMER10", name="Khuyến mãi hè")
    await mk(client, o["headers"], code="WINTER20", name="Khuyến mãi đông")
    off = await mk(client, o["headers"], code="OFF30")
    await client.patch(f"{API}/{off['id']}", headers=o["headers"], json={"status": "INACTIVE"})
    assert (await client.get(API, headers=o["headers"])).json()["total"] == 3
    res = (await client.get(API, headers=o["headers"], params={"q": "summer"})).json()
    assert [i["id"] for i in res["items"]] == [a["id"]]
    res = (await client.get(API, headers=o["headers"], params={"status": "INACTIVE"})).json()
    assert [i["id"] for i in res["items"]] == [off["id"]]
    p1 = (await client.get(API, headers=o["headers"], params={"limit": 2})).json()
    assert len(p1["items"]) == 2 and p1["next_cursor"]
    p2 = (await client.get(API, headers=o["headers"], params={"limit": 2, "cursor": p1["next_cursor"]})).json()
    assert len(p2["items"]) == 1


# ------------------------------------------------------------------ acceptance 3: concurrency
def _sessions():
    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    return engine, async_sessionmaker(bind=engine, class_=AsyncSession, expire_on_commit=False)


@pytest.mark.asyncio
async def test_last_use_goes_to_exactly_one_of_two_concurrent_checkouts(client: AsyncClient):
    o = await register_store(client)
    v = await mk(client, o["headers"], usage_limit=1)
    store_id, voucher_id = uuid.UUID(o["store_id"]), uuid.UUID(v["id"])
    engine, factory = _sessions()

    async def checkout():
        async with factory() as s:
            try:
                await consume_voucher(s, store_id, voucher_id)
                await asyncio.sleep(0.3)  # keep the transaction open so the other one must wait
                await s.commit()
                return "ok"
            except AppError as e:
                await s.rollback()
                return e.code

    results = await asyncio.gather(checkout(), checkout())
    await engine.dispose()
    assert sorted(results) == ["VOUCHER_USAGE_EXCEEDED", "ok"]
    assert (await client.get(f"{API}/{v['id']}", headers=o["headers"])).json()["used_count"] == 1


@pytest.mark.asyncio
async def test_consume_and_release(client: AsyncClient):
    o = await register_store(client)
    unlimited = await mk(client, o["headers"])
    store_id = uuid.UUID(o["store_id"])
    engine, factory = _sessions()
    async with factory() as s:
        for _ in range(3):
            await consume_voucher(s, store_id, uuid.UUID(unlimited["id"]))
        await s.commit()
        await release_voucher(s, store_id, uuid.UUID(unlimited["id"]))
        await s.commit()
        with pytest.raises(AppError) as e:
            await consume_voucher(s, store_id, uuid.uuid4())
        assert e.value.code == "VOUCHER_NOT_FOUND"
        await s.rollback()
        with pytest.raises(AppError) as e:  # another store's voucher id
            await consume_voucher(s, uuid.uuid4(), uuid.UUID(unlimited["id"]))
        assert e.value.code == "VOUCHER_NOT_FOUND"
    await engine.dispose()
    assert (await client.get(f"{API}/{unlimited['id']}", headers=o["headers"])).json()["used_count"] == 2
    # release never goes below zero
    zero = await mk(client, o["headers"])
    engine, factory = _sessions()
    async with factory() as s:
        await release_voucher(s, store_id, uuid.UUID(zero["id"]))
        await s.commit()
    await engine.dispose()
    assert (await client.get(f"{API}/{zero['id']}", headers=o["headers"])).json()["used_count"] == 0


def test_effective_status_helper():
    class V:
        status = "ACTIVE"; end_date = datetime.now(timezone.utc) - timedelta(seconds=1)
    assert effective_status(V) == "EXPIRED"
    V.status = "INACTIVE"
    assert effective_status(V) == "INACTIVE"
    V.status = "ACTIVE"; V.end_date = None
    assert effective_status(V) == "ACTIVE"


# ------------------------------------------------------------------ delete
@pytest.mark.asyncio
async def test_delete_unused_voucher_frees_the_code(client: AsyncClient):
    o = await register_store(client)
    v = await mk(client, o["headers"], code="THANG1O")
    res = await client.delete(f"{API}/{v['id']}", headers=o["headers"])
    assert res.status_code == 204
    assert (await client.get(f"{API}/{v['id']}", headers=o["headers"])).status_code == 404
    again = await client.post(API, headers=o["headers"], json={
        "code": "THANG10", "discount_type": "PERCENT", "discount_value": 10,
        "start_date": iso(-1), "end_date": iso(30)})
    assert again.status_code == 201
    await mk(client, o["headers"], code="THANG1O")  # mã đã xóa dùng lại được


@pytest.mark.asyncio
async def test_cannot_delete_used_voucher_and_needs_permission(client: AsyncClient):
    o = await register_store(client)
    v = await mk(client, o["headers"])
    await db_execute("UPDATE vouchers SET used_count = 1 WHERE id = :i", i=v["id"])
    res = await client.delete(f"{API}/{v['id']}", headers=o["headers"])
    assert res.status_code == 409 and res.json()["code"] == "VOUCHER_IN_USE"
    assert (await client.get(f"{API}/{v['id']}", headers=o["headers"])).status_code == 200
    missing = await client.delete(f"{API}/{uuid.uuid4()}", headers=o["headers"])
    assert missing.status_code == 404


# ------------------------------------------------------------------ GET /vouchers/available (bảng chọn ở màn bán hàng)
async def available(client, headers, amount, customer_id=None):
    params = {"order_amount": amount}
    if customer_id:
        params["customer_id"] = customer_id
    res = await client.get(f"{API}/available", headers=headers, params=params)
    assert res.status_code == 200, res.text
    return res.json()


@pytest.mark.asyncio
async def test_available_is_open_to_staff_and_hides_admin_fields(client: AsyncClient):
    o = await register_store(client)
    staff = await ready_staff(client, o["headers"], "STAFF")
    v = await mk(client, o["headers"], max_discount_amount=50_000, min_order_amount=100_000, usage_limit=5)
    rows = await available(client, staff["headers"], 300_000)
    row = next(r for r in rows if r["id"] == v["id"])
    assert row["eligible"] is True and row["reason"] is None and row["estimated_discount"] == 30_000
    assert row["code"] == v["code"] and row["min_order_amount"] == 100_000 and row["end_date"] is not None
    for hidden in ("used_count", "usage_limit", "per_customer_limit", "store_id", "status", "created_at"):
        assert hidden not in row
    assert (await client.get(f"{API}/available", params={"order_amount": 1})).status_code == 401


@pytest.mark.asyncio
async def test_available_requires_sale_create(client: AsyncClient):
    o = await register_store(client)
    staff = await ready_staff(client, o["headers"], "STAFF", label="nosale",
                              permissions={"revoke": ["sale.create"]})
    res = await client.get(f"{API}/available", headers=staff["headers"], params={"order_amount": 1})
    assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED"


@pytest.mark.asyncio
async def test_available_lists_only_live_vouchers(client: AsyncClient):
    o = await register_store(client)
    live = await mk(client, o["headers"])
    future = await mk(client, o["headers"], start_date=iso(2), end_date=iso(10))
    old = await mk(client, o["headers"])
    await db_execute("UPDATE vouchers SET start_date = now() - interval '10 days', "
                     "end_date = now() - interval '1 day' WHERE id = :i", i=old["id"])
    off = await mk(client, o["headers"])
    assert (await client.patch(f"{API}/{off['id']}", headers=o["headers"], json={"status": "INACTIVE"})).status_code == 200
    full = await mk(client, o["headers"], usage_limit=1)
    await db_execute("UPDATE vouchers SET used_count = 1 WHERE id = :i", i=full["id"])
    other = await register_store(client)
    foreign = await mk(client, other["headers"])

    ids = {r["id"] for r in await available(client, o["headers"], 500_000)}
    assert live["id"] in ids
    assert not ids & {future["id"], old["id"], off["id"], full["id"], foreign["id"]}


@pytest.mark.asyncio
async def test_available_marks_minimum_order_not_met_with_reason(client: AsyncClient):
    o = await register_store(client)
    v = await mk(client, o["headers"], min_order_amount=500_000)
    row = next(r for r in await available(client, o["headers"], 300_000) if r["id"] == v["id"])
    assert row["eligible"] is False and row["estimated_discount"] == 0
    assert row["reason"] == "VOUCHER_MIN_ORDER_NOT_MET" and row["message"]
    row = next(r for r in await available(client, o["headers"], 500_000) if r["id"] == v["id"])
    assert row["eligible"] is True and row["estimated_discount"] == 50_000


@pytest.mark.asyncio
async def test_available_orders_usable_first_then_by_biggest_discount(client: AsyncClient):
    o = await register_store(client)
    small = await mk(client, o["headers"], discount_value=5)
    big = await mk(client, o["headers"], discount_value=20)
    locked = await mk(client, o["headers"], discount_value=50, min_order_amount=900_000)
    rows = await available(client, o["headers"], 200_000)
    order = [r["id"] for r in rows if r["id"] in {small["id"], big["id"], locked["id"]}]
    assert order == [big["id"], small["id"], locked["id"]]


@pytest.mark.asyncio
async def test_available_matches_validate_amounts(client: AsyncClient):
    o = await register_store(client)
    vs = [await mk(client, o["headers"], discount_value=7, max_discount_amount=15_000),
          await mk(client, o["headers"], discount_type="FIXED_AMOUNT", discount_value=99_000)]
    rows = {r["id"]: r for r in await available(client, o["headers"], 123_457)}
    for v in vs:
        check = await validate(client, o["headers"], v["code"], 123_457)
        assert rows[v["id"]]["estimated_discount"] == check["discount_amount"]


@pytest.mark.asyncio
async def test_available_per_customer_limit_and_unknown_customer(client: AsyncClient):
    o = await register_store(client)
    v = await mk(client, o["headers"], per_customer_limit=1)
    a, b = await mk_customer(client, o["headers"]), await mk_customer(client, o["headers"])
    await insert_order(o["store_id"], a, "CANCELLED", 100_000, voucher_id=v["id"])
    row = next(r for r in await available(client, o["headers"], 100_000, a) if r["id"] == v["id"])
    assert row["eligible"] is True  # đơn đã hủy không tính
    await insert_order(o["store_id"], a, "PAID", 100_000, voucher_id=v["id"])
    row = next(r for r in await available(client, o["headers"], 100_000, a) if r["id"] == v["id"])
    assert row["eligible"] is False and row["reason"] == "VOUCHER_CUSTOMER_LIMIT_EXCEEDED"
    row = next(r for r in await available(client, o["headers"], 100_000, b) if r["id"] == v["id"])
    assert row["eligible"] is True
    row = next(r for r in await available(client, o["headers"], 100_000) if r["id"] == v["id"])
    assert row["eligible"] is True  # bán cho khách lẻ
    res = await client.get(f"{API}/available", headers=o["headers"],
                           params={"order_amount": 1, "customer_id": str(uuid.uuid4())})
    assert res.status_code == 404


@pytest.mark.asyncio
async def test_available_validates_amount_and_does_not_consume(client: AsyncClient):
    o = await register_store(client)
    v = await mk(client, o["headers"])
    for bad in ({}, {"order_amount": -1}, {"order_amount": "abc"}):
        assert (await client.get(f"{API}/available", headers=o["headers"], params=bad)).status_code == 400, bad
    await available(client, o["headers"], 100_000)
    assert (await client.get(f"{API}/{v['id']}", headers=o["headers"])).json()["used_count"] == 0

