"""M8 - trả hàng (ROADMAP nghiệm thu 1-6, BR-RET-01..08, quy tắc "voucher thì trả hết")."""
import uuid
from decimal import Decimal

import pytest
from httpx import AsyncClient

from tests.m3_helpers import fetch_rows
from tests.returns.return_helpers import (
    RET, add_manager, assert_return_invariants, balance_of, checkout, checkout_body, code_of, do_return,
    get_invoice, item, make_batched_product, make_combo, make_product, make_voucher, new_shop, pay, post_return,
    return_body, rline, sell, set_settings, stock_of,
)


async def _sell_one(client, shop, price=379_000, stock="5", qty="1", **prod):
    product = await make_product(client, shop["admin"], price=price, stock=stock, **prod)
    inv = await sell(client, shop["staff"], [item(product, qty)],
                     [pay("CASH", shop["cash"], price * int(qty))])
    return product, inv


def _stock_movements(product_id):
    return fetch_rows(
        "SELECT movement_type, quantity, unit_cost FROM stock_movements WHERE product_id = :p ORDER BY created_at, id",
        p=uuid.UUID(product_id))


# --------------------------------------------------------------- nghiệm thu 1: restock=false → ghi hủy
@pytest.mark.asyncio
async def test_return_defective_writes_off_without_restock(client: AsyncClient):
    shop = await new_shop(client)
    product, inv = await _sell_one(client, shop)
    assert await stock_of(client, shop["admin"], product) == "4.000"
    cash_before = await balance_of(client, shop["admin"], shop["cash"])

    ret = await do_return(client, shop["staff"], inv, [rline(inv["lines"][0]["id"], "1", restock=False)], shop["cash"])

    assert ret["status"] == "COMPLETED" and ret["total_refund_amount"] == 379_000
    assert ret["return_code"].startswith("TH")
    assert await stock_of(client, shop["admin"], product) == "4.000"   # không tăng tồn bán được
    assert await balance_of(client, shop["admin"], shop["cash"]) == cash_before - 379_000
    types = [m[0] for m in await _stock_movements(product["id"])]
    assert "RETURN_IN" in types and "WRITE_OFF" in types
    refreshed = await get_invoice(client, shop["admin"], inv["id"])
    assert refreshed["lines"][0]["returned_quantity"] in ("1.000", 1) or Decimal(str(refreshed["lines"][0]["returned_quantity"])) == 1
    await assert_return_invariants(shop["store_id"])


# --------------------------------------------------------------- nghiệm thu 2: restock=true → +1 theo giá vốn gốc
@pytest.mark.asyncio
async def test_return_restock_increases_stock_at_original_cost(client: AsyncClient):
    shop = await new_shop(client)
    product, inv = await _sell_one(client, shop)
    ret = await do_return(client, shop["staff"], inv, [rline(inv["lines"][0]["id"], "1", restock=True)], shop["cash"])
    assert ret["status"] == "COMPLETED"
    assert await stock_of(client, shop["admin"], product) == "5.000"
    ins = [m for m in await _stock_movements(product["id"]) if m[0] == "RETURN_IN"]
    assert len(ins) == 1 and Decimal(ins[0][1]) == 1
    assert "WRITE_OFF" not in [m[0] for m in await _stock_movements(product["id"])]
    await assert_return_invariants(shop["store_id"])


# --------------------------------------------------------------- trả một phần, hoàn tiền theo tỉ lệ
@pytest.mark.asyncio
async def test_partial_return_without_voucher_and_status_transitions(client: AsyncClient):
    shop = await new_shop(client)
    product, inv = await _sell_one(client, shop, price=100_000, qty="3", stock="10")
    did = inv["lines"][0]["id"]
    r1 = await do_return(client, shop["staff"], inv, [rline(did, "1")], shop["cash"])
    assert r1["total_refund_amount"] == 100_000
    assert (await get_invoice(client, shop["admin"], inv["id"]))["return_status"] == "PARTIAL"
    r2 = await do_return(client, shop["staff"], inv, [rline(did, "2")], shop["cash"])
    assert r2["total_refund_amount"] == 200_000
    assert (await get_invoice(client, shop["admin"], inv["id"]))["return_status"] == "FULL"
    assert await stock_of(client, shop["admin"], product) == "10.000"
    over = await post_return(client, shop["staff"], return_body(inv, [rline(did, "1")], shop["cash"]))
    assert over.status_code == 422 and code_of(over) == "RETURN_QUANTITY_EXCEEDED"
    await assert_return_invariants(shop["store_id"])


# --------------------------------------------------------------- nghiệm thu 3: voucher → giá hoàn theo tiền sau giảm
@pytest.mark.asyncio
async def test_voucher_invoice_full_return_refunds_amount_after_discount(client: AsyncClient):
    shop = await new_shop(client)
    voucher = await make_voucher(client, shop["admin"])
    a = await make_product(client, shop["admin"], price=100_000)
    b = await make_product(client, shop["admin"], price=50_000)
    inv = await sell(client, shop["staff"], [item(a, "2"), item(b)], [pay("CASH", shop["cash"], 225_000)],
                     voucher_code="GIAM10")
    assert inv["payment_amount"] == 225_000
    lines = [rline(l["id"], l["quantity"]) for l in inv["lines"]]

    ret = await do_return(client, shop["staff"], inv, lines, shop["cash"])

    assert ret["total_refund_amount"] == 225_000   # đúng tiền khách đã trả, không phải giá niêm yết 250.000
    assert await balance_of(client, shop["admin"], shop["cash"]) == 0
    v = (await client.get(f"/api/v1/vouchers/{voucher['id']}", headers=shop["admin"])).json()
    assert v["used_count"] == 0      # trả hết: nhả lượt dùng voucher
    assert (await get_invoice(client, shop["admin"], inv["id"]))["return_status"] == "FULL"
    await assert_return_invariants(shop["store_id"])


# --------------------------------------------------------------- quy tắc mới: hóa đơn có voucher phải trả hết
@pytest.mark.asyncio
async def test_voucher_invoice_partial_return_is_rejected(client: AsyncClient):
    shop = await new_shop(client)
    await make_voucher(client, shop["admin"])
    a = await make_product(client, shop["admin"], price=100_000)
    b = await make_product(client, shop["admin"], price=50_000)
    inv = await sell(client, shop["staff"], [item(a, "2"), item(b)], [pay("CASH", shop["cash"], 225_000)],
                     voucher_code="GIAM10")
    la, lb = inv["lines"]

    # thiếu một dòng
    res = await post_return(client, shop["staff"], return_body(inv, [rline(la["id"], la["quantity"])], shop["cash"]))
    assert res.status_code == 422 and code_of(res) == "RETURN_FULL_REQUIRED"
    # đủ dòng nhưng thiếu số lượng
    res = await post_return(client, shop["staff"], return_body(
        inv, [rline(la["id"], "1"), rline(lb["id"], lb["quantity"])], shop["cash"]))
    assert res.status_code == 422 and code_of(res) == "RETURN_FULL_REQUIRED"
    assert await balance_of(client, shop["admin"], shop["cash"]) == 225_000
    lookup = (await client.get(f"{RET}/lookup", params={"q": inv["invoice_code"]}, headers=shop["staff"])).json()
    assert lookup[0]["full_return_required"] is True
    await assert_return_invariants(shop["store_id"])


@pytest.mark.asyncio
async def test_non_voucher_invoice_is_not_forced_to_full_return(client: AsyncClient):
    shop = await new_shop(client)
    _, inv = await _sell_one(client, shop, price=10_000, qty="2", stock="5")
    lookup = (await client.get(f"{RET}/lookup", params={"q": inv["invoice_code"]}, headers=shop["staff"])).json()
    assert lookup[0]["full_return_required"] is False
    ret = await do_return(client, shop["staff"], inv, [rline(inv["lines"][0]["id"], "1")], shop["cash"])
    assert ret["status"] == "COMPLETED"


# --------------------------------------------------------------- nghiệm thu 4: vượt số lượng
@pytest.mark.asyncio
async def test_quantity_exceeded(client: AsyncClient):
    shop = await new_shop(client)
    _, inv = await _sell_one(client, shop)
    res = await post_return(client, shop["staff"], return_body(inv, [rline(inv["lines"][0]["id"], "2")], shop["cash"]))
    assert res.status_code == 422 and code_of(res) == "RETURN_QUANTITY_EXCEEDED"


# --------------------------------------------------------------- nghiệm thu 5: combo
@pytest.mark.asyncio
async def test_combo_return_whole_only(client: AsyncClient):
    shop = await new_shop(client)
    p1 = await make_product(client, shop["admin"], price=60_000, stock="10")
    p2 = await make_product(client, shop["admin"], price=40_000, stock="10")
    combo = await make_combo(client, shop["admin"], 90_000, [(p1, "1"), (p2, "2")])
    inv = await sell(client, shop["staff"], [item(combo)], [pay("CASH", shop["cash"], 90_000)])
    parent = next(l for l in inv["lines"] if l["line_type"] == "COMBO_PARENT")
    child = next(l for l in inv["lines"] if l["line_type"] == "COMBO_CHILD")
    assert await stock_of(client, shop["admin"], p2) == "8.000"

    bad = await post_return(client, shop["staff"], return_body(inv, [rline(child["id"], "1")], shop["cash"]))
    assert bad.status_code == 422 and code_of(bad) == "RETURN_COMBO_PARTIAL_NOT_SUPPORTED"

    ret = await do_return(client, shop["staff"], inv, [rline(parent["id"], "1")], shop["cash"])
    assert ret["total_refund_amount"] == 90_000
    assert {l["line_type"] for l in ret["lines"]} == {"COMBO_PARENT", "COMBO_CHILD"}
    assert await stock_of(client, shop["admin"], p1) == "10.000"
    assert await stock_of(client, shop["admin"], p2) == "10.000"
    await assert_return_invariants(shop["store_id"])


# --------------------------------------------------------------- nghiệm thu 6: ngưỡng duyệt
@pytest.mark.asyncio
async def test_over_threshold_goes_pending_then_manager_approves(client: AsyncClient):
    shop = await add_manager(client, await new_shop(client))
    await set_settings(client, shop, refund_approval_threshold=500_000)
    product, inv = await _sell_one(client, shop, price=600_000)
    cash_before = await balance_of(client, shop["admin"], shop["cash"])

    ret = await do_return(client, shop["staff"], inv, [rline(inv["lines"][0]["id"], "1")], shop["cash"])
    assert ret["status"] == "PENDING_APPROVAL"
    assert await stock_of(client, shop["admin"], product) == "4.000"          # chưa ghi kho
    assert await balance_of(client, shop["admin"], shop["cash"]) == cash_before   # chưa ghi quỹ

    approved = await client.post(f"{RET}/{ret['id']}/approve", headers=shop["manager"])
    assert approved.status_code == 200, approved.text
    body = approved.json()
    assert body["status"] == "COMPLETED" and body["approved_by"] == shop["manager_id"]
    assert await stock_of(client, shop["admin"], product) == "5.000"
    assert await balance_of(client, shop["admin"], shop["cash"]) == cash_before - 600_000

    again = await client.post(f"{RET}/{ret['id']}/approve", headers=shop["manager"])
    assert again.status_code == 409
    await assert_return_invariants(shop["store_id"])


@pytest.mark.asyncio
async def test_threshold_equal_amount_is_not_pending_and_zero_means_off(client: AsyncClient):
    shop = await new_shop(client)
    await set_settings(client, shop, refund_approval_threshold=500_000)
    _, inv = await _sell_one(client, shop, price=500_000)
    ret = await do_return(client, shop["staff"], inv, [rline(inv["lines"][0]["id"], "1")], shop["cash"])
    assert ret["status"] == "COMPLETED"           # chỉ vượt ngưỡng (>) mới chờ duyệt
    await set_settings(client, shop, refund_approval_threshold=0)
    _, inv2 = await _sell_one(client, shop, price=900_000)
    ret2 = await do_return(client, shop["staff"], inv2, [rline(inv2["lines"][0]["id"], "1")], shop["cash"])
    assert ret2["status"] == "COMPLETED"


@pytest.mark.asyncio
async def test_self_approval_forbidden_and_staff_cannot_approve(client: AsyncClient):
    shop = await add_manager(client, await new_shop(client))
    await set_settings(client, shop, refund_approval_threshold=100_000)
    _, inv = await _sell_one(client, shop, price=300_000)
    # manager tự lập phiếu rồi tự duyệt
    ret = await do_return(client, shop["manager"], inv, [rline(inv["lines"][0]["id"], "1")], shop["cash"])
    assert ret["status"] == "PENDING_APPROVAL"
    own = await client.post(f"{RET}/{ret['id']}/approve", headers=shop["manager"])
    assert own.status_code == 403 and code_of(own) == "RETURN_SELF_APPROVAL"
    staff = await client.post(f"{RET}/{ret['id']}/approve", headers=shop["staff"])
    assert staff.status_code == 403 and code_of(staff) == "PERMISSION_DENIED"
    ok = await client.post(f"{RET}/{ret['id']}/approve", headers=shop["admin"])
    assert ok.status_code == 200 and ok.json()["status"] == "COMPLETED"


@pytest.mark.asyncio
async def test_pending_return_blocks_new_return_and_reject_releases(client: AsyncClient):
    shop = await add_manager(client, await new_shop(client))
    await set_settings(client, shop, refund_approval_threshold=100_000)
    product, inv = await _sell_one(client, shop, price=300_000, qty="2", stock="10")
    did = inv["lines"][0]["id"]
    first = await do_return(client, shop["staff"], inv, [rline(did, "1")], shop["cash"])
    assert first["status"] == "PENDING_APPROVAL"

    blocked = await post_return(client, shop["staff"], return_body(inv, [rline(did, "1")], shop["cash"]))
    assert blocked.status_code == 409 and code_of(blocked) == "RETURN_PENDING_APPROVAL"

    no_reason = await client.post(f"{RET}/{first['id']}/reject", headers=shop["manager"], json={})
    assert no_reason.status_code == 400
    rej = await client.post(f"{RET}/{first['id']}/reject", headers=shop["manager"], json={"reason": "Hàng đã dùng"})
    assert rej.status_code == 200
    assert rej.json()["status"] == "REJECTED" and rej.json()["reject_reason"] == "Hàng đã dùng"
    assert await stock_of(client, shop["admin"], product) == "8.000"
    assert await balance_of(client, shop["admin"], shop["cash"]) == 600_000

    again = await client.post(f"{RET}/{first['id']}/reject", headers=shop["manager"], json={"reason": "x"})
    assert again.status_code == 409
    second = await do_return(client, shop["staff"], inv, [rline(did, "2")], shop["cash"])   # mở lại được
    assert second["status"] == "PENDING_APPROVAL"
    await assert_return_invariants(shop["store_id"])


# --------------------------------------------------------------- idempotency
@pytest.mark.asyncio
async def test_replay_same_id_returns_same_return_and_conflict_on_change(client: AsyncClient):
    shop = await new_shop(client)
    product, inv = await _sell_one(client, shop, price=100_000, qty="2", stock="10")
    did = inv["lines"][0]["id"]
    body = return_body(inv, [rline(did, "1")], shop["cash"])
    first = await post_return(client, shop["staff"], body)
    assert first.status_code == 201
    replay = await post_return(client, shop["staff"], body)
    assert replay.status_code == 200 and replay.json()["id"] == first.json()["id"]
    assert replay.json()["return_code"] == first.json()["return_code"]
    assert await balance_of(client, shop["admin"], shop["cash"]) == 100_000   # chỉ hoàn một lần
    changed = dict(body, lines=[rline(did, "2")])
    conflict = await post_return(client, shop["staff"], changed)
    assert conflict.status_code == 409 and code_of(conflict) == "DUPLICATE_REQUEST"
    await assert_return_invariants(shop["store_id"])


# --------------------------------------------------------------- serial
@pytest.mark.asyncio
async def test_serial_must_match(client: AsyncClient):
    shop = await new_shop(client)
    phone = await make_product(client, shop["admin"], price=379_000, stock="3", track_warranty=True, warranty_days=30)
    inv = await sell(client, shop["staff"], [item(phone, serial="SN-1")], [pay("CASH", shop["cash"], 379_000)])
    did = inv["lines"][0]["id"]
    for serial in (None, "SN-2"):
        res = await post_return(client, shop["staff"], return_body(inv, [rline(did, "1", serial=serial)], shop["cash"]))
        assert res.status_code == 422 and code_of(res) == "RETURN_SERIAL_MISMATCH"
    ok = await do_return(client, shop["staff"], inv, [rline(did, "1", serial="SN-1")], shop["cash"])
    assert ok["lines"][0]["serial"] == "SN-1"


# --------------------------------------------------------------- trạng thái hóa đơn và tài khoản hoàn
@pytest.mark.asyncio
async def test_invoice_must_be_completed(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=100_000)
    res = await checkout(client, shop["staff"], checkout_body(
        [item(product)], [pay("VIETQR", shop["bank"], 100_000)]))
    assert res.status_code == 201 and res.json()["status"] == "PENDING_PAYMENT"
    inv = res.json()
    out = await post_return(client, shop["staff"], return_body(inv, [rline(inv["lines"][0]["id"], "1")], shop["cash"]))
    assert out.status_code == 422 and code_of(out) == "RETURN_INVOICE_NOT_COMPLETED"
    missing = await post_return(client, shop["staff"], dict(
        return_body(inv, [rline(inv["lines"][0]["id"], "1")], shop["cash"]), invoice_id=str(uuid.uuid4())))
    assert missing.status_code == 404


@pytest.mark.asyncio
async def test_refund_account_checks(client: AsyncClient):
    shop = await new_shop(client)
    _, inv = await _sell_one(client, shop, price=100_000, qty="2", stock="10")
    did = inv["lines"][0]["id"]
    # CASH nhưng chọn tài khoản ngân hàng
    wrong = await post_return(client, shop["staff"], return_body(inv, [rline(did, "1")], shop["bank"], method="CASH"))
    assert wrong.status_code in (400, 422), wrong.text
    # BANK_TRANSFER hoàn vào tài khoản ngân hàng nhưng số dư không đủ (chưa có tiền)
    broke = await post_return(client, shop["staff"], return_body(
        inv, [rline(did, "1")], shop["bank"], method="BANK_TRANSFER"))
    assert broke.status_code in (400, 422), broke.text
    # quỹ tiền mặt cạn
    await client.post(f"/api/v1/accounts/{shop['cash']['id']}/adjust", headers=shop["admin"],
                      json={"id": str(uuid.uuid4()), "actual_balance": 0, "reason": "Rút hết"})
    empty = await post_return(client, shop["staff"], return_body(inv, [rline(did, "1")], shop["cash"]))
    assert empty.status_code == 422, empty.text
    assert "INSUFFICIENT" in (code_of(empty) or "")
    assert await stock_of(client, shop["admin"], (await _product_of(client, shop, inv))) == "8.000"
    await assert_return_invariants(shop["store_id"])


async def _product_of(client, shop, inv):
    return {"id": inv["lines"][0]["product_id"]}


# --------------------------------------------------------------- lô và hạn dùng
@pytest.mark.asyncio
async def test_batch_return_restock_and_writeoff_use_original_batch(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_batched_product(client, shop["admin"], [("L1", "5", 60)], price=50_000)
    inv = await sell(client, shop["staff"], [item(product, "2")], [pay("CASH", shop["cash"], 100_000)])
    did = inv["lines"][0]["id"]
    assert await stock_of(client, shop["admin"], product) == "3.000"
    await do_return(client, shop["staff"], inv, [rline(did, "1", restock=True)], shop["cash"])
    assert await stock_of(client, shop["admin"], product) == "4.000"
    await do_return(client, shop["staff"], inv, [rline(did, "1", restock=False)], shop["cash"])
    assert await stock_of(client, shop["admin"], product) == "4.000"
    rows = await fetch_rows("SELECT quantity FROM inventory_batches WHERE product_id = :p", p=uuid.UUID(product["id"]))
    assert Decimal(rows[0][0]) == 4
    await assert_return_invariants(shop["store_id"])


# --------------------------------------------------------------- điểm tích lũy
@pytest.mark.asyncio
async def test_loyalty_points_reversed_on_return(client: AsyncClient):
    shop = await new_shop(client)
    await set_settings(client, shop, loyalty_earn_per_amount=10_000, loyalty_redeem_value=1_000)
    cust = (await client.post("/api/v1/customers", headers=shop["admin"], json={"name": "Khách A"})).json()
    product = await make_product(client, shop["admin"], price=100_000, stock="10")
    inv = await sell(client, shop["staff"], [item(product, "2")], [pay("CASH", shop["cash"], 200_000)],
                     customer_id=cust["id"])
    assert inv["loyalty_points_earned"] == 20
    got = (await client.get(f"/api/v1/customers/{cust['id']}", headers=shop["admin"])).json()
    assert got["loyalty_points"] == 20
    ret = await do_return(client, shop["staff"], inv, [rline(inv["lines"][0]["id"], "1")], shop["cash"])
    assert ret["loyalty_points_reversed"] == 10 and ret["customer_id"] == cust["id"]
    got = (await client.get(f"/api/v1/customers/{cust['id']}", headers=shop["admin"])).json()
    assert got["loyalty_points"] == 10
    ret2 = await do_return(client, shop["staff"], inv, [rline(inv["lines"][0]["id"], "1")], shop["cash"])
    assert ret2["loyalty_points_reversed"] == 10
    got = (await client.get(f"/api/v1/customers/{cust['id']}", headers=shop["admin"])).json()
    assert got["loyalty_points"] == 0
    await assert_return_invariants(shop["store_id"])


@pytest.mark.asyncio
async def test_loyalty_clamped_when_customer_already_spent_points(client: AsyncClient):
    shop = await new_shop(client)
    await set_settings(client, shop, loyalty_earn_per_amount=10_000, loyalty_redeem_value=1_000)
    cust = (await client.post("/api/v1/customers", headers=shop["admin"], json={"name": "Khách B"})).json()
    product = await make_product(client, shop["admin"], price=100_000, stock="10")
    inv = await sell(client, shop["staff"], [item(product)], [pay("CASH", shop["cash"], 100_000)],
                     customer_id=cust["id"])
    assert inv["loyalty_points_earned"] == 10
    from tests.helpers import db_execute
    await db_execute("UPDATE customers SET loyalty_points = 3 WHERE id = :i", i=cust["id"])   # đã tiêu bớt điểm
    ret = await do_return(client, shop["staff"], inv, [rline(inv["lines"][0]["id"], "1")], shop["cash"])
    assert ret["status"] == "COMPLETED" and ret["loyalty_points_reversed"] == 3
    got = (await client.get(f"/api/v1/customers/{cust['id']}", headers=shop["admin"])).json()
    assert got["loyalty_points"] == 0


# --------------------------------------------------------------- tra cứu, danh sách, phân quyền, cô lập cửa hàng
@pytest.mark.asyncio
async def test_lookup_list_get_and_tenant_isolation(client: AsyncClient):
    shop = await new_shop(client)
    other = await new_shop(client)
    _, inv = await _sell_one(client, shop, price=100_000, qty="2", stock="5")
    did = inv["lines"][0]["id"]

    found = (await client.get(f"{RET}/lookup", params={"q": inv["invoice_code"]}, headers=shop["staff"])).json()
    assert len(found) == 1 and found[0]["invoice_id"] == inv["id"]
    assert Decimal(found[0]["lines"][0]["returnable_quantity"]) == 2
    # hóa đơn do admin bán, STAFF khác vẫn tra được
    assert (await client.get(f"{RET}/lookup", params={"q": inv["invoice_code"]}, headers=shop["admin"])).json()
    nobody = (await client.get(f"{RET}/lookup", params={"q": inv["invoice_code"]}, headers=other["admin"])).json()
    assert nobody == []

    ret = await do_return(client, shop["staff"], inv, [rline(did, "2")], shop["cash"])
    after = (await client.get(f"{RET}/lookup", params={"q": inv["invoice_code"]}, headers=shop["staff"])).json()
    assert after == []                      # trả hết thì không còn đủ điều kiện

    lst = await client.get(RET, headers=shop["staff"])
    assert lst.status_code == 200 and [r["id"] for r in lst.json()["items"]] == [ret["id"]]
    assert (await client.get(RET, params={"status": "PENDING_APPROVAL"}, headers=shop["staff"])).json()["items"] == []
    assert (await client.get(RET, params={"invoice_id": inv["id"]}, headers=shop["staff"])).json()["items"]
    one = await client.get(f"{RET}/{ret['id']}", headers=shop["staff"])
    assert one.status_code == 200 and one.json()["lines"][0]["product_name"]
    foreign = await client.get(f"{RET}/{ret['id']}", headers=other["admin"])
    assert foreign.status_code == 404
    foreign_post = await post_return(client, other["admin"], return_body(inv, [rline(did, "1")], other["cash"]))
    assert foreign_post.status_code == 404
    assert (await client.get(RET)).status_code == 401


@pytest.mark.asyncio
async def test_validation_errors(client: AsyncClient):
    shop = await new_shop(client)
    _, inv = await _sell_one(client, shop, price=100_000, qty="2", stock="5")
    did = inv["lines"][0]["id"]
    for bad in (
        dict(return_body(inv, [], shop["cash"])),                                          # không có dòng
        return_body(inv, [rline(did, "0")], shop["cash"]),                                 # số lượng 0
        return_body(inv, [rline(did, "1"), rline(did, "1")], shop["cash"]),                # trùng dòng
        return_body(inv, [rline(did, "1")], shop["cash"], method="CHEQUE"),                # phương thức lạ
        return_body(inv, [rline(str(uuid.uuid4()), "1")], shop["cash"]),                   # dòng không thuộc hóa đơn
    ):
        res = await post_return(client, shop["staff"], bad)
        assert res.status_code in (400, 422), res.text
    body = return_body(inv, [rline(did, "1")], shop["cash"])
    body["id"] = str(uuid.uuid4())      # không phải UUIDv7
    assert (await post_return(client, shop["staff"], body)).status_code in (400, 422)
    assert await balance_of(client, shop["admin"], shop["cash"]) == 200_000
