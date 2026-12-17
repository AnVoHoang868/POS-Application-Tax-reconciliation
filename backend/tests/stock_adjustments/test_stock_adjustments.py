"""M8 - kiểm kê kho (ROADMAP nghiệm thu 7-8, BR-STK-01..04, D13)."""
import uuid
from datetime import date, datetime, timedelta, timezone
from decimal import Decimal

import pytest
from httpx import AsyncClient

from app.core.ids import new_uuid7
from tests.m3_helpers import create_staff, fetch_rows
from tests.pos.pos_helpers import (
    assert_pos_invariants, code_of, item, make_batched_product, make_combo, make_product, new_shop, pay, sell,
    stock_of,
)

ADJ = "/api/v1/stock-adjustments"


def cline(product: dict, actual: str, batch_id=None, **extra) -> dict:
    body = {"product_id": product["id"], "actual_quantity": actual, **extra}
    if batch_id:
        body["batch_id"] = batch_id
    return body


def adj_body(lines: list[dict], adjustment_type: str = "COUNT", **extra) -> dict:
    return {"id": str(new_uuid7()), "adjustment_type": adjustment_type, "lines": lines, **extra}


async def create(client, headers, body, expect=201):
    res = await client.post(ADJ, json=body, headers=headers)
    assert res.status_code == expect, res.text
    return res.json()


async def shop_with_manager(client) -> dict:
    shop = await new_shop(client)
    m = await create_staff(client, shop["admin"], role="MANAGER")
    shop["manager"], shop["manager_id"] = m["headers"], m["user_id"]
    return shop


# --------------------------------------------------------------- nghiệm thu 7: đếm lệch + bán trong lúc chờ duyệt
@pytest.mark.asyncio
async def test_count_diff_is_applied_at_count_time_not_overwritten(client: AsyncClient):
    shop = await shop_with_manager(client)
    product = await make_product(client, shop["admin"], price=100_000, stock="10")

    adj = await create(client, shop["staff"], adj_body([cline(product, "8")], reason="Kiểm cuối ngày"))
    assert adj["status"] == "DRAFT" and adj["adjustment_code"].startswith("KK")
    # nhân viên đếm không thấy tồn hệ thống
    assert adj["lines"][0]["system_quantity"] is None and adj["lines"][0]["diff_quantity"] is None
    assert Decimal(adj["lines"][0]["actual_quantity"]) == 8
    # người duyệt thấy tồn hệ thống 10 và chênh -2
    seen = (await client.get(f"{ADJ}/{adj['id']}", headers=shop["manager"])).json()
    assert Decimal(seen["lines"][0]["system_quantity"]) == 10 and Decimal(seen["lines"][0]["diff_quantity"]) == -2

    await sell(client, shop["staff"], [item(product, "3")], [pay("CASH", shop["cash"], 300_000)])
    assert await stock_of(client, shop["admin"], product) == "7.000"

    done = await client.post(f"{ADJ}/{adj['id']}/approve", headers=shop["manager"])
    assert done.status_code == 200, done.text
    assert done.json()["status"] == "APPROVED" and done.json()["approved_by"] == shop["manager_id"]
    assert await stock_of(client, shop["admin"], product) == "5.000"   # 7 - 2, không ghi đè thành 8
    outs = await fetch_rows("SELECT movement_type, quantity FROM stock_movements WHERE product_id = :p "
                            "AND ref_type = 'STOCK_ADJUSTMENT' AND movement_type = 'ADJUST_OUT'",
                            p=uuid.UUID(product["id"]))
    assert len(outs) == 1 and Decimal(outs[0][1]) == -2
    await assert_pos_invariants(shop["store_id"])


@pytest.mark.asyncio
async def test_count_surplus_creates_adjust_in_and_zero_diff_no_movement(client: AsyncClient):
    shop = await shop_with_manager(client)
    more = await make_product(client, shop["admin"], stock="4")
    same = await make_product(client, shop["admin"], stock="6")
    adj = await create(client, shop["staff"], adj_body([cline(more, "9.500"), cline(same, "6")]))
    done = await client.post(f"{ADJ}/{adj['id']}/approve", headers=shop["admin"])
    assert done.status_code == 200
    assert await stock_of(client, shop["admin"], more) == "9.500"
    assert await stock_of(client, shop["admin"], same) == "6.000"
    n = await fetch_rows("SELECT count(*) FROM stock_movements WHERE ref_type = 'STOCK_ADJUSTMENT' AND ref_id = :r",
                         r=uuid.UUID(adj["id"]))
    assert n[0][0] == 1
    await assert_pos_invariants(shop["store_id"])


@pytest.mark.asyncio
async def test_counted_at_in_past_uses_system_quantity_at_that_time(client: AsyncClient):
    shop = await shop_with_manager(client)
    product = await make_product(client, shop["admin"], stock="10")
    past = (datetime.now(timezone.utc) - timedelta(days=1)).isoformat()
    adj = await create(client, shop["staff"], adj_body([cline(product, "0", counted_at=past)]))
    seen = (await client.get(f"{ADJ}/{adj['id']}", headers=shop["manager"])).json()
    assert Decimal(seen["lines"][0]["system_quantity"]) == 0      # lúc đó chưa có hàng
    future = (datetime.now(timezone.utc) + timedelta(days=2)).isoformat()
    bad = await client.post(ADJ, headers=shop["staff"], json=adj_body([cline(product, "1", counted_at=future)]))
    assert bad.status_code == 400


# --------------------------------------------------------------- nghiệm thu 8: duyệt lần 2, sản phẩm không theo dõi tồn
@pytest.mark.asyncio
async def test_double_approve_and_cancel_rules(client: AsyncClient):
    shop = await shop_with_manager(client)
    product = await make_product(client, shop["admin"], stock="10")
    adj = await create(client, shop["staff"], adj_body([cline(product, "7")]))
    assert (await client.post(f"{ADJ}/{adj['id']}/approve", headers=shop["manager"])).status_code == 200
    again = await client.post(f"{ADJ}/{adj['id']}/approve", headers=shop["manager"])
    assert again.status_code == 409 and code_of(again) == "ADJUSTMENT_NOT_DRAFT"
    assert await stock_of(client, shop["admin"], product) == "7.000"
    late_cancel = await client.post(f"{ADJ}/{adj['id']}/cancel", headers=shop["manager"], json={})
    assert late_cancel.status_code == 409 and code_of(late_cancel) == "ADJUSTMENT_NOT_DRAFT"
    late_patch = await client.patch(f"{ADJ}/{adj['id']}", headers=shop["manager"], json={"reason": "x"})
    assert late_patch.status_code == 409 and code_of(late_patch) == "ADJUSTMENT_NOT_DRAFT"

    adj2 = await create(client, shop["staff"], adj_body([cline(product, "1")]))
    cancelled = await client.post(f"{ADJ}/{adj2['id']}/cancel", headers=shop["staff"], json={"reason": "Đếm nhầm"})
    assert cancelled.status_code == 200 and cancelled.json()["status"] == "CANCELLED"
    assert cancelled.json()["cancel_reason"] == "Đếm nhầm"
    dead = await client.post(f"{ADJ}/{adj2['id']}/approve", headers=shop["manager"])
    assert dead.status_code == 409 and code_of(dead) == "ADJUSTMENT_NOT_DRAFT"
    assert await stock_of(client, shop["admin"], product) == "7.000"


@pytest.mark.asyncio
async def test_service_combo_and_untracked_products_cannot_be_counted(client: AsyncClient):
    shop = await shop_with_manager(client)
    goods = await make_product(client, shop["admin"], stock="5")
    service = await make_product(client, shop["admin"], product_type="SERVICE", stock=None)
    combo = await make_combo(client, shop["admin"], 90_000, [(goods, "1")])
    for p in (service, combo):
        res = await client.post(ADJ, headers=shop["staff"], json=adj_body([cline(p, "1")]))
        assert res.status_code == 422 and code_of(res) == "ADJUSTMENT_PRODUCT_NOT_TRACKED", res.text


# --------------------------------------------------------------- lô
@pytest.mark.asyncio
async def test_batch_products_must_be_counted_per_batch(client: AsyncClient):
    shop = await shop_with_manager(client)
    product = await make_batched_product(client, shop["admin"], [("L1", "5", 60), ("L2", "5", 90)])
    rows = await fetch_rows("SELECT id, batch_code FROM inventory_batches WHERE product_id = :p ORDER BY batch_code",
                            p=uuid.UUID(product["id"]))
    l1, l2 = str(rows[0][0]), str(rows[1][0])
    no_batch = await client.post(ADJ, headers=shop["staff"], json=adj_body([cline(product, "3")]))
    assert no_batch.status_code == 400
    plain = await make_product(client, shop["admin"], stock="2")
    batch_on_plain = await client.post(ADJ, headers=shop["staff"], json=adj_body([cline(plain, "1", batch_id=l1)]))
    assert batch_on_plain.status_code == 400

    adj = await create(client, shop["staff"], adj_body([cline(product, "3", batch_id=l1), cline(product, "7", batch_id=l2)]))
    assert {l["batch_code"] for l in adj["lines"]} == {"L1", "L2"}
    assert (await client.post(f"{ADJ}/{adj['id']}/approve", headers=shop["manager"])).status_code == 200
    assert await stock_of(client, shop["admin"], product) == "10.000"      # -2 ở L1, +2 ở L2
    qty = await fetch_rows("SELECT batch_code, quantity FROM inventory_batches WHERE product_id = :p ORDER BY batch_code",
                           p=uuid.UUID(product["id"]))
    assert [(r[0], Decimal(r[1])) for r in qty] == [("L1", Decimal(3)), ("L2", Decimal(7))]
    await assert_pos_invariants(shop["store_id"])


# --------------------------------------------------------------- tồn đầu kỳ
@pytest.mark.asyncio
async def test_opening_balance_only_for_products_without_movements(client: AsyncClient):
    shop = await shop_with_manager(client)
    fresh = await make_product(client, shop["admin"], stock=None)
    used = await make_product(client, shop["admin"], stock="3")
    bad = await client.post(ADJ, headers=shop["staff"], json=adj_body([cline(used, "9")], "OPENING_BALANCE"))
    assert bad.status_code == 422 and code_of(bad) == "ADJUSTMENT_OPENING_BALANCE_NOT_ALLOWED"

    adj = await create(client, shop["staff"], adj_body([cline(fresh, "12")], "OPENING_BALANCE"))
    seen = (await client.get(f"{ADJ}/{adj['id']}", headers=shop["manager"])).json()
    assert Decimal(seen["lines"][0]["system_quantity"]) == 0 and Decimal(seen["lines"][0]["diff_quantity"]) == 12
    # có biến động xen vào giữa lúc nháp và lúc duyệt → duyệt bị chặn
    adj2 = await create(client, shop["staff"], adj_body([cline(fresh, "5")], "OPENING_BALANCE"))
    assert (await client.post(f"{ADJ}/{adj['id']}/approve", headers=shop["manager"])).status_code == 200
    assert await stock_of(client, shop["admin"], fresh) == "12.000"
    blocked = await client.post(f"{ADJ}/{adj2['id']}/approve", headers=shop["manager"])
    assert blocked.status_code == 422 and code_of(blocked) == "ADJUSTMENT_OPENING_BALANCE_NOT_ALLOWED"
    assert await stock_of(client, shop["admin"], fresh) == "12.000"
    await assert_pos_invariants(shop["store_id"])


# --------------------------------------------------------------- tồn đầu kỳ: lô mới cho hàng có hạn dùng
def nb(code: str, days: int = 90) -> dict:
    return {"batch_code": code, "expiry_date": (date.today() + timedelta(days=days)).isoformat()}


@pytest.mark.asyncio
async def test_opening_balance_creates_new_batch_for_expiry_product(client: AsyncClient):
    shop = await shop_with_manager(client)
    product = await make_product(client, shop["admin"], track_expiry=True, stock=None)
    body = adj_body([cline(product, "20", new_batch=nb("LA"))], "OPENING_BALANCE")
    adj = await create(client, shop["staff"], body)
    assert adj["lines"][0]["batch_code"] == "LA" and adj["lines"][0]["batch_id"]
    # gửi lại cùng id và nội dung: trả phiếu cũ, không tạo thêm lô
    again = await client.post(ADJ, json=body, headers=shop["staff"])
    assert again.status_code == 200 and again.json()["id"] == adj["id"]
    rows = await fetch_rows("SELECT quantity FROM inventory_batches WHERE product_id = :p", p=uuid.UUID(product["id"]))
    assert len(rows) == 1 and Decimal(rows[0][0]) == 0          # nháp chưa ghi hàng
    assert (await client.post(f"{ADJ}/{adj['id']}/approve", headers=shop["manager"])).status_code == 200
    assert await stock_of(client, shop["admin"], product) == "20.000"
    rows = await fetch_rows("SELECT batch_code, quantity FROM inventory_batches WHERE product_id = :p",
                            p=uuid.UUID(product["id"]))
    assert [(r[0], Decimal(r[1])) for r in rows] == [("LA", Decimal(20))]
    moves = await fetch_rows("SELECT movement_type, batch_id FROM stock_movements WHERE product_id = :p",
                             p=uuid.UUID(product["id"]))
    assert [(m[0], str(m[1])) for m in moves] == [("ADJUST_IN", adj["lines"][0]["batch_id"])]
    await assert_pos_invariants(shop["store_id"])


@pytest.mark.asyncio
async def test_new_batch_rejected_in_wrong_cases_and_rolls_back(client: AsyncClient):
    shop = await shop_with_manager(client)
    expiry = await make_product(client, shop["admin"], track_expiry=True, stock=None)
    plain = await make_product(client, shop["admin"], stock=None)
    on_count = await client.post(ADJ, headers=shop["staff"], json=adj_body([cline(expiry, "1", new_batch=nb("X"))]))
    assert on_count.status_code == 400                           # chỉ phiếu tồn đầu kỳ mới tạo lô
    on_plain = await client.post(ADJ, headers=shop["staff"], json=adj_body(
        [cline(plain, "1", new_batch=nb("X"))], "OPENING_BALANCE"))
    assert on_plain.status_code == 400                           # hàng không theo dõi hạn dùng
    both = await client.post(ADJ, headers=shop["staff"], json=adj_body(
        [cline(expiry, "1", batch_id=str(uuid.uuid4()), new_batch=nb("X"))], "OPENING_BALANCE"))
    assert both.status_code in (400, 422)
    bad_dates = await client.post(ADJ, headers=shop["staff"], json=adj_body(
        [cline(expiry, "1", new_batch={**nb("X"), "manufacturing_date": (date.today() + timedelta(days=200)).isoformat()})],
        "OPENING_BALANCE"))
    assert bad_dates.status_code in (400, 422)
    stocked = await make_batched_product(client, shop["admin"], [("L1", "5", 60)])
    dup = await client.post(ADJ, headers=shop["staff"], json=adj_body(
        [cline(stocked, "1", new_batch=nb("L1"))], "OPENING_BALANCE"))
    assert dup.status_code == 422 and code_of(dup) == "ADJUSTMENT_BATCH_EXISTS"
    moved = await client.post(ADJ, headers=shop["staff"], json=adj_body(
        [cline(stocked, "1", new_batch=nb("L9"))], "OPENING_BALANCE"))
    assert moved.status_code == 422 and code_of(moved) == "ADJUSTMENT_OPENING_BALANCE_NOT_ALLOWED"
    left = await fetch_rows("SELECT count(*) FROM inventory_batches WHERE product_id IN (:a, :b)",
                            a=uuid.UUID(expiry["id"]), b=uuid.UUID(stocked["id"]))
    assert left[0][0] == 1                                       # chỉ L1 có sẵn, không lô nào bị tạo dở


@pytest.mark.asyncio
async def test_new_batch_patch_and_reuse_after_cancel(client: AsyncClient):
    shop = await shop_with_manager(client)
    product = await make_product(client, shop["admin"], track_expiry=True, stock=None)
    adj = await create(client, shop["staff"], adj_body([cline(product, "5", new_batch=nb("LB"))], "OPENING_BALANCE"))
    patched = await client.patch(f"{ADJ}/{adj['id']}", headers=shop["staff"],
                                 json={"lines": [cline(product, "8", new_batch=nb("LB"))]})
    assert patched.status_code == 200, patched.text
    lines = patched.json()["lines"]
    assert len(lines) == 1 and Decimal(lines[0]["actual_quantity"]) == 8 and lines[0]["batch_code"] == "LB"
    assert (await client.post(f"{ADJ}/{adj['id']}/cancel", headers=shop["staff"], json={})).status_code == 200
    # lô rỗng còn sót được dùng lại với hạn dùng mới, không báo trùng
    adj2 = await create(client, shop["staff"], adj_body([cline(product, "6", new_batch=nb("LB", 120))], "OPENING_BALANCE"))
    rows = await fetch_rows("SELECT expiry_date FROM inventory_batches WHERE product_id = :p", p=uuid.UUID(product["id"]))
    assert len(rows) == 1 and rows[0][0] == date.today() + timedelta(days=120)
    assert (await client.post(f"{ADJ}/{adj2['id']}/approve", headers=shop["manager"])).status_code == 200
    assert await stock_of(client, shop["admin"], product) == "6.000"
    await assert_pos_invariants(shop["store_id"])


# --------------------------------------------------------------- sửa / hủy phiếu nháp
@pytest.mark.asyncio
async def test_patch_draft_add_replace_remove_lines(client: AsyncClient):
    shop = await shop_with_manager(client)
    a = await make_product(client, shop["admin"], stock="10")
    b = await make_product(client, shop["admin"], stock="10")
    c = await make_product(client, shop["admin"], stock="10")
    adj = await create(client, shop["staff"], adj_body([cline(a, "9"), cline(b, "9")]))
    res = await client.patch(f"{ADJ}/{adj['id']}", headers=shop["staff"], json={
        "reason": "Sửa lại", "lines": [cline(a, "8"), cline(c, "11")], "remove_lines": [{"product_id": b["id"]}]})
    assert res.status_code == 200, res.text
    body = res.json()
    got = {l["product_id"]: Decimal(l["actual_quantity"]) for l in body["lines"]}
    assert got == {a["id"]: Decimal(8), c["id"]: Decimal(11)} and body["reason"] == "Sửa lại"
    empty = await client.patch(f"{ADJ}/{adj['id']}", headers=shop["staff"], json={
        "remove_lines": [{"product_id": a["id"]}, {"product_id": c["id"]}]})
    assert empty.status_code == 400
    unknown = await client.patch(f"{ADJ}/{adj['id']}", headers=shop["staff"], json={"remove_lines": [{"product_id": b["id"]}]})
    assert unknown.status_code == 400
    assert (await client.post(f"{ADJ}/{adj['id']}/approve", headers=shop["manager"])).status_code == 200
    assert await stock_of(client, shop["admin"], a) == "8.000"
    assert await stock_of(client, shop["admin"], b) == "10.000"
    assert await stock_of(client, shop["admin"], c) == "11.000"


@pytest.mark.asyncio
async def test_only_creator_or_approver_can_edit_or_cancel(client: AsyncClient):
    shop = await shop_with_manager(client)
    other = await create_staff(client, shop["admin"], role="STAFF")
    product = await make_product(client, shop["admin"], stock="5")
    adj = await create(client, shop["staff"], adj_body([cline(product, "4")]))
    assert (await client.patch(f"{ADJ}/{adj['id']}", headers=other["headers"], json={"reason": "x"})).status_code == 403
    assert (await client.post(f"{ADJ}/{adj['id']}/cancel", headers=other["headers"], json={})).status_code == 403
    assert (await client.patch(f"{ADJ}/{adj['id']}", headers=shop["manager"], json={"reason": "ok"})).status_code == 200
    assert (await client.post(f"{ADJ}/{adj['id']}/cancel", headers=shop["manager"])).status_code == 200


# --------------------------------------------------------------- quyền, idempotency, cách ly
@pytest.mark.asyncio
async def test_permissions_and_tenant_isolation(client: AsyncClient):
    shop = await shop_with_manager(client)
    other = await new_shop(client)
    product = await make_product(client, shop["admin"], stock="5")
    adj = await create(client, shop["staff"], adj_body([cline(product, "4")]))
    denied = await client.post(f"{ADJ}/{adj['id']}/approve", headers=shop["staff"])
    assert denied.status_code == 403 and code_of(denied) == "PERMISSION_DENIED"
    assert (await client.get(ADJ)).status_code == 401
    assert (await client.get(f"{ADJ}/{adj['id']}", headers=other["admin"])).status_code == 404
    assert (await client.post(f"{ADJ}/{adj['id']}/approve", headers=other["admin"])).status_code == 404
    foreign_product = await client.post(ADJ, headers=other["admin"], json=adj_body([cline(product, "1")]))
    assert foreign_product.status_code == 404
    assert (await client.get(f"{ADJ}/{uuid.uuid4()}", headers=shop["admin"])).status_code == 404


@pytest.mark.asyncio
async def test_idempotent_create_and_conflict(client: AsyncClient):
    shop = await shop_with_manager(client)
    product = await make_product(client, shop["admin"], stock="5")
    body = adj_body([cline(product, "4")])
    first = await client.post(ADJ, headers=shop["staff"], json=body)
    assert first.status_code == 201
    replay = await client.post(ADJ, headers=shop["staff"], json=body)
    assert replay.status_code == 200 and replay.json()["id"] == first.json()["id"]
    assert replay.json()["adjustment_code"] == first.json()["adjustment_code"]
    changed = dict(body, lines=[cline(product, "3")])
    conflict = await client.post(ADJ, headers=shop["staff"], json=changed)
    assert conflict.status_code == 409 and code_of(conflict) == "DUPLICATE_REQUEST"
    listing = (await client.get(ADJ, headers=shop["staff"])).json()
    assert len(listing["items"]) == 1


@pytest.mark.asyncio
async def test_list_filter_and_validation(client: AsyncClient):
    shop = await shop_with_manager(client)
    product = await make_product(client, shop["admin"], stock="5")
    a1 = await create(client, shop["staff"], adj_body([cline(product, "4")]))
    a2 = await create(client, shop["staff"], adj_body([cline(product, "3")]))
    await client.post(f"{ADJ}/{a1['id']}/approve", headers=shop["manager"])
    drafts = (await client.get(ADJ, params={"status": "DRAFT"}, headers=shop["staff"])).json()["items"]
    assert [x["id"] for x in drafts] == [a2["id"]] and drafts[0]["line_count"] == 1
    approved = (await client.get(ADJ, params={"status": "APPROVED"}, headers=shop["staff"])).json()["items"]
    assert [x["id"] for x in approved] == [a1["id"]]
    for bad in (
        adj_body([]),                                              # không dòng
        adj_body([cline(product, "-1")]),                         # âm
        adj_body([cline(product, "1"), cline(product, "2")]),     # trùng sản phẩm
        adj_body([cline(product, "1")], "BOGUS"),                  # loại lạ
    ):
        assert (await client.post(ADJ, headers=shop["staff"], json=bad)).status_code in (400, 422)


@pytest.mark.asyncio
async def test_approve_blocked_when_it_would_make_stock_negative(client: AsyncClient):
    shop = await shop_with_manager(client)
    product = await make_product(client, shop["admin"], price=10_000, stock="10")
    adj = await create(client, shop["staff"], adj_body([cline(product, "6")]))     # chênh -4
    await sell(client, shop["staff"], [item(product, "9")], [pay("CASH", shop["cash"], 90_000)])
    res = await client.post(f"{ADJ}/{adj['id']}/approve", headers=shop["manager"])
    assert res.status_code in (409, 422), res.text
    assert await stock_of(client, shop["admin"], product) == "1.000"
    still = (await client.get(f"{ADJ}/{adj['id']}", headers=shop["manager"])).json()
    assert still["status"] == "DRAFT"
    await assert_pos_invariants(shop["store_id"])


@pytest.mark.asyncio
async def test_staff_with_only_stock_count_can_list_batches(client: AsyncClient):
    """The count form lists batches of expiry products; a plain staff (stock.count, no product.write) must see them."""
    shop = await shop_with_manager(client)
    product = await make_batched_product(client, shop["admin"], [("L1", "5", 60)])
    res = await client.get(f"/api/v1/products/{product['id']}/batches", headers=shop["staff"])
    assert res.status_code == 200, res.text
    assert [b["batch_code"] for b in res.json()] == ["L1"]
