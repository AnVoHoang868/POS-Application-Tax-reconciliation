"""M5 - hóa đơn chờ thanh toán, hủy, hết hạn, idempotency, tranh chấp và quyền (nghiệm thu 6, 7, 10, 11)."""
import asyncio
import uuid
from datetime import datetime, timedelta, timezone

import pytest
from httpx import AsyncClient
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker, create_async_engine
from sqlalchemy.pool import NullPool

from app.core.config import settings
from app.modules.pos.expiry import expire_due_invoices
from tests.helpers import db_execute
from tests.m3_helpers import create_staff, fetch_rows
from tests.pos.pos_helpers import (
    API, assert_pos_invariants, balance_of, checkout, checkout_body, code_of, get_invoice, item, make_product,
    new_shop, pay, sell, stock_of,
)


async def pending_invoice(client, shop, product, price: int, *, cash: int = 0, headers=None, **extra) -> dict:
    """Hóa đơn chờ: `cash` thu tiền mặt ngay, phần còn lại chờ chuyển khoản."""
    payments = ([pay("CASH", shop["cash"], cash)] if cash else []) + [pay("VIETQR", shop["bank"], price - cash)]
    return await sell(client, headers or shop["staff"], [item(product)], payments, **extra)


async def force_due(invoice_id: str) -> None:
    await db_execute("UPDATE invoices SET pending_expires_at = now() - interval '1 minute' WHERE id = :i", i=invoice_id)


def session_factory():
    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    return engine, async_sessionmaker(bind=engine, class_=AsyncSession, expire_on_commit=False)


# ------------------------------------------------------------------ nghiệm thu 6: hết hạn
@pytest.mark.asyncio
async def test_background_sweep_expires_overdue_invoices(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=100_000, stock="3")
    inv = await pending_invoice(client, shop, product, 100_000)
    assert await stock_of(client, shop["admin"], product) == "2.000"
    await force_due(inv["id"])

    engine, factory = session_factory()
    try:
        assert await expire_due_invoices(factory) >= 1  # DB dùng chung: có thể còn đơn quá hạn của test khác
        assert await expire_due_invoices(factory) == 0  # lượt sau không còn gì
    finally:
        await engine.dispose()

    done = await get_invoice(client, shop["staff"], inv["id"])
    assert done["status"] == "CANCELLED" and done["cancel_reason"] and done["cancelled_by"] is None
    assert done["payments"][0]["status"] == "EXPIRED" and done["paid_amount"] == 0
    assert await stock_of(client, shop["admin"], product) == "3.000"  # tồn trở về như trước
    await assert_pos_invariants(shop["store_id"])


@pytest.mark.asyncio
async def test_overdue_invoice_is_expired_when_accessed(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=100_000, stock="3")
    inv = await pending_invoice(client, shop, product, 100_000)
    await force_due(inv["id"])

    seen = await get_invoice(client, shop["staff"], inv["id"])  # chưa có tác vụ nền nào chạy
    assert seen["status"] == "CANCELLED" and seen["payments"][0]["status"] == "EXPIRED"
    assert await stock_of(client, shop["admin"], product) == "3.000"


@pytest.mark.asyncio
async def test_cannot_confirm_after_expiry(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=100_000, stock="3")
    inv = await pending_invoice(client, shop, product, 100_000)
    await force_due(inv["id"])

    res = await client.post(f"{API}/invoices/{inv['id']}/payments/{inv['payments'][0]['id']}/confirm",
                            headers=shop["admin"])
    assert res.status_code == 409 and code_of(res) == "INVOICE_NOT_PENDING"
    assert (await get_invoice(client, shop["admin"], inv["id"]))["status"] == "CANCELLED"
    assert await balance_of(client, shop["admin"], shop["bank"]) == 0
    await assert_pos_invariants(shop["store_id"])


@pytest.mark.asyncio
async def test_store_setting_changes_the_pending_timeout(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=10_000)
    assert (await client.put("/api/v1/store/settings", headers=shop["admin"],
                             json={"pending_payment_timeout_minutes": 5})).status_code == 200
    inv = await pending_invoice(client, shop, product, 10_000)
    expires = datetime.fromisoformat(inv["pending_expires_at"])
    created = datetime.fromisoformat(inv["created_time"])
    assert timedelta(minutes=4, seconds=50) < expires - created <= timedelta(minutes=5, seconds=5)
    assert inv["payments"][0]["expires_at"] == inv["pending_expires_at"]


# ------------------------------------------------------------------ hủy đơn chờ
@pytest.mark.asyncio
async def test_cancel_pending_refunds_cash_restores_stock_and_voucher(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=100_000, stock="3")
    voucher = (await client.post("/api/v1/vouchers", headers=shop["admin"], json={
        "code": "HUY10", "name": "Giảm 10k", "discount_type": "FIXED_AMOUNT", "discount_value": 10_000,
        "start_date": (datetime.now(timezone.utc) - timedelta(days=1)).isoformat(),
        "end_date": (datetime.now(timezone.utc) + timedelta(days=5)).isoformat()})).json()
    inv = await pending_invoice(client, shop, product, 90_000, cash=40_000, voucher_code="HUY10")
    assert await balance_of(client, shop["admin"], shop["cash"]) == 40_000
    assert (await client.get(f"/api/v1/vouchers/{voucher['id']}", headers=shop["admin"])).json()["used_count"] == 1

    res = await client.post(f"{API}/invoices/{inv['id']}/cancel-pending", headers=shop["staff"],
                            json={"reason": "Khách đổi ý"})
    assert res.status_code == 200, res.text
    out = res.json()
    assert out["status"] == "CANCELLED" and out["cancel_reason"] == "Khách đổi ý"
    assert out["cancelled_by"] == shop["staff_id"] and out["paid_amount"] == 0
    assert {p["method"]: p["status"] for p in out["payments"]} == {"CASH": "REFUNDED", "VIETQR": "CANCELLED"}
    assert await balance_of(client, shop["admin"], shop["cash"]) == 0  # tiền mặt đã hoàn lại
    assert await stock_of(client, shop["admin"], product) == "3.000"
    assert (await client.get(f"/api/v1/vouchers/{voucher['id']}", headers=shop["admin"])).json()["used_count"] == 0
    types = await fetch_rows("SELECT txn_type FROM account_transactions WHERE store_id = :s ORDER BY occurred_at",
                             s=uuid.UUID(shop["store_id"]))
    assert [t[0] for t in types if t[0] in ("PAYMENT_IN", "REFUND_OUT")] == ["PAYMENT_IN", "REFUND_OUT"]
    await assert_pos_invariants(shop["store_id"])

    again = await client.post(f"{API}/invoices/{inv['id']}/cancel-pending", headers=shop["staff"],
                              json={"reason": "lần hai"})
    assert again.status_code == 409 and code_of(again) == "INVOICE_NOT_PENDING"


@pytest.mark.asyncio
async def test_cancelled_invoice_frees_its_serial(client: AsyncClient):
    shop = await new_shop(client)
    phone = await make_product(client, shop["admin"], price=100_000, stock="2", track_warranty=True, warranty_days=5)
    inv = await sell(client, shop["staff"], [item(phone, serial="SN-X")], [pay("VIETQR", shop["bank"], 100_000)])
    blocked = await checkout(client, shop["staff"], checkout_body(
        [item(phone, serial="SN-X")], [pay("CASH", shop["cash"], 100_000)]))
    assert blocked.status_code == 409  # hóa đơn chờ vẫn giữ serial
    await client.post(f"{API}/invoices/{inv['id']}/cancel-pending", headers=shop["staff"], json={"reason": "hủy"})
    ok = await checkout(client, shop["staff"], checkout_body(
        [item(phone, serial="SN-X")], [pay("CASH", shop["cash"], 100_000)]))
    assert ok.status_code == 201


@pytest.mark.asyncio
async def test_completed_invoice_is_immutable(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=100_000)
    cash_inv = await sell(client, shop["staff"], [item(product)], [pay("CASH", shop["cash"], 100_000)])
    res = await client.post(f"{API}/invoices/{cash_inv['id']}/cancel-pending", headers=shop["admin"],
                            json={"reason": "thử hủy"})
    assert res.status_code == 409 and code_of(res) == "INVOICE_COMPLETED_IMMUTABLE"
    add = await client.post(f"{API}/invoices/{cash_inv['id']}/payments", headers=shop["admin"],
                            json=pay("CASH", shop["cash"], 1))
    assert add.status_code == 409 and code_of(add) == "INVOICE_COMPLETED_IMMUTABLE"
    assert (await get_invoice(client, shop["admin"], cash_inv["id"]))["status"] == "COMPLETED"


# ------------------------------------------------------------------ đổi phương thức khi đang chờ
@pytest.mark.asyncio
async def test_switch_from_qr_to_cash_while_pending(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=100_000)
    inv = await pending_invoice(client, shop, product, 100_000)
    qr = inv["payments"][0]

    too_much = await client.post(f"{API}/invoices/{inv['id']}/payments", headers=shop["staff"],
                                 json=pay("CASH", shop["cash"], 50_000))
    assert too_much.status_code == 422 and code_of(too_much) == "PAYMENT_AMOUNT_INVALID"  # QR còn đang giữ phần này

    cancel = await client.post(f"{API}/invoices/{inv['id']}/payments/{qr['id']}/cancel", headers=shop["staff"])
    assert cancel.status_code == 200 and cancel.json()["payments"][0]["status"] == "CANCELLED"
    assert cancel.json()["status"] == "PENDING_PAYMENT" and cancel.json()["remaining_amount"] == 100_000

    cash = pay("CASH", shop["cash"], 100_000, tendered=120_000)
    done = await client.post(f"{API}/invoices/{inv['id']}/payments", headers=shop["staff"], json=cash)
    assert done.status_code == 201, done.text
    assert done.json()["status"] == "COMPLETED" and done.json()["completed_at"] is not None
    assert await balance_of(client, shop["admin"], shop["cash"]) == 100_000

    replay = await client.post(f"{API}/invoices/{inv['id']}/payments", headers=shop["staff"], json=cash)
    assert replay.status_code in (201, 409)  # đã hoàn tất: không thêm được khoản mới
    await assert_pos_invariants(shop["store_id"])


@pytest.mark.asyncio
async def test_split_remaining_across_two_additions(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=100_000)
    inv = await pending_invoice(client, shop, product, 100_000)
    await client.post(f"{API}/invoices/{inv['id']}/payments/{inv['payments'][0]['id']}/cancel", headers=shop["staff"])

    first = pay("CASH", shop["cash"], 30_000)
    one = await client.post(f"{API}/invoices/{inv['id']}/payments", headers=shop["staff"], json=first)
    assert one.status_code == 201 and one.json()["status"] == "PENDING_PAYMENT"
    assert one.json()["paid_amount"] == 30_000 and one.json()["remaining_amount"] == 70_000
    same = await client.post(f"{API}/invoices/{inv['id']}/payments", headers=shop["staff"], json=first)
    assert same.status_code == 201 and same.json()["paid_amount"] == 30_000  # gửi lại không thu hai lần
    changed = await client.post(f"{API}/invoices/{inv['id']}/payments", headers=shop["staff"],
                                json={**first, "amount": 31_000})
    assert changed.status_code == 409 and code_of(changed) == "DUPLICATE_REQUEST"

    two = await client.post(f"{API}/invoices/{inv['id']}/payments", headers=shop["staff"],
                            json=pay("CASH", shop["cash"], 70_000))
    assert two.json()["status"] == "COMPLETED"
    assert await balance_of(client, shop["admin"], shop["cash"]) == 100_000
    await assert_pos_invariants(shop["store_id"])


@pytest.mark.asyncio
async def test_manual_confirm_is_idempotent_and_restricted(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=100_000)
    inv = await pending_invoice(client, shop, product, 100_000)
    url = f"{API}/invoices/{inv['id']}/payments/{inv['payments'][0]['id']}/confirm"

    denied = await client.post(url, headers=shop["staff"])
    assert denied.status_code == 403 and code_of(denied) == "PERMISSION_DENIED"
    first = await client.post(url, headers=shop["admin"], json={"note": "Khách đưa màn hình CK"})
    assert first.status_code == 200 and first.json()["status"] == "COMPLETED"
    again = await client.post(url, headers=shop["admin"])
    assert again.status_code == 200 and again.json()["status"] == "COMPLETED"
    assert await balance_of(client, shop["admin"], shop["bank"]) == 100_000  # chỉ ghi sổ một lần
    await assert_pos_invariants(shop["store_id"])


# ------------------------------------------------------------------ nghiệm thu 10: gửi lại cùng invoice id
@pytest.mark.asyncio
async def test_resending_the_same_invoice_id_creates_one_invoice(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=100_000, stock="5")
    body = checkout_body([item(product)], [pay("CASH", shop["cash"], 100_000)])

    statuses = [(await checkout(client, shop["staff"], body)).status_code for _ in range(3)]
    assert statuses == [201, 200, 200]
    assert await stock_of(client, shop["admin"], product) == "4.000"
    assert await balance_of(client, shop["admin"], shop["cash"]) == 100_000
    count = await fetch_rows("SELECT count(*) FROM invoices WHERE store_id = :s", s=uuid.UUID(shop["store_id"]))
    assert count[0][0] == 1

    different = {**body, "note": "đổi nội dung"}
    res = await checkout(client, shop["staff"], different)
    assert res.status_code == 409 and code_of(res) == "DUPLICATE_REQUEST"
    await assert_pos_invariants(shop["store_id"])


@pytest.mark.asyncio
async def test_concurrent_duplicates_create_one_invoice(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=100_000, stock="5")
    body = checkout_body([item(product)], [pay("CASH", shop["cash"], 100_000)])

    results = await asyncio.gather(*[checkout(client, shop["staff"], body) for _ in range(4)])
    assert sorted(r.status_code for r in results) == [200, 200, 200, 201]
    assert await stock_of(client, shop["admin"], product) == "4.000"
    await assert_pos_invariants(shop["store_id"])


# ------------------------------------------------------------------ nghiệm thu 7: hai máy cùng bán món cuối
@pytest.mark.asyncio
async def test_two_devices_selling_the_last_item(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=100_000, stock="1")
    bodies = [checkout_body([item(product)], [pay("CASH", shop["cash"], 100_000)]) for _ in range(2)]

    results = await asyncio.gather(*[checkout(client, shop["staff"], b) for b in bodies])
    assert sorted(r.status_code for r in results) == [201, 422]
    failed = next(r for r in results if r.status_code == 422)
    assert code_of(failed) == "STOCK_INSUFFICIENT" and failed.json()["details"]["available"] == "0.000"
    assert await stock_of(client, shop["admin"], product) == "0.000"
    assert await balance_of(client, shop["admin"], shop["cash"]) == 100_000
    await assert_pos_invariants(shop["store_id"])


@pytest.mark.asyncio
async def test_cannot_sell_more_than_stock(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=10_000, stock="2")
    res = await checkout(client, shop["staff"], checkout_body([item(product, "3")], [pay("CASH", shop["cash"], 30_000)]))
    assert res.status_code == 422 and code_of(res) == "STOCK_INSUFFICIENT"
    assert await stock_of(client, shop["admin"], product) == "2.000"


# ------------------------------------------------------------------ nghiệm thu 11: quyền
@pytest.mark.asyncio
async def test_staff_cannot_override_price_or_discount(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=100_000)
    price = await checkout(client, shop["staff"], checkout_body(
        [item(product, price_override={"price": 1, "reason": "x"})], [pay("CASH", shop["cash"], 1)]))
    assert price.status_code == 403 and code_of(price) == "PRICE_OVERRIDE_DENIED"
    discount = await checkout(client, shop["staff"], checkout_body(
        [item(product)], [pay("CASH", shop["cash"], 90_000)], manual_discount={"amount": 10_000, "reason": "x"}))
    assert discount.status_code == 403 and code_of(discount) == "DISCOUNT_DENIED"
    assert await stock_of(client, shop["admin"], product) == "10.000"

    granted = await create_staff(client, shop["admin"], role="STAFF", grant=["price.override"])
    ok = await checkout(client, granted["headers"], checkout_body(
        [item(product, price_override={"price": 90_000, "reason": "x"})], [pay("CASH", shop["cash"], 90_000)]))
    assert ok.status_code == 201


@pytest.mark.asyncio
async def test_staff_only_sees_own_invoices(client: AsyncClient):
    shop = await new_shop(client)
    other_staff = await create_staff(client, shop["admin"], role="STAFF")
    manager = await create_staff(client, shop["admin"], role="MANAGER")
    product = await make_product(client, shop["admin"], price=10_000, stock="10")
    mine = await sell(client, shop["staff"], [item(product)], [pay("CASH", shop["cash"], 10_000)])
    theirs = await sell(client, other_staff["headers"], [item(product)], [pay("CASH", shop["cash"], 10_000)])

    listing = (await client.get(f"{API}/invoices", headers=shop["staff"])).json()
    assert [i["id"] for i in listing["items"]] == [mine["id"]] and listing["total"] == 1
    assert (await client.get(f"{API}/invoices/{theirs['id']}", headers=shop["staff"])).status_code == 404
    assert (await client.get(f"{API}/invoices/{theirs['id']}/receipt", headers=shop["staff"])).status_code == 404
    forced = (await client.get(f"{API}/invoices?created_by={other_staff['user_id']}", headers=shop["staff"])).json()
    assert [i["id"] for i in forced["items"]] == [mine["id"]]  # STAFF không lọc sang người khác được

    for headers in (manager["headers"], shop["admin"]):
        everything = (await client.get(f"{API}/invoices", headers=headers)).json()
        assert {i["id"] for i in everything["items"]} == {mine["id"], theirs["id"]}
        assert (await client.get(f"{API}/invoices/{theirs['id']}", headers=headers)).status_code == 200
    by_staff = (await client.get(f"{API}/invoices?created_by={other_staff['user_id']}", headers=shop["admin"])).json()
    assert [i["id"] for i in by_staff["items"]] == [theirs["id"]]


@pytest.mark.asyncio
async def test_invoices_are_isolated_between_stores(client: AsyncClient):
    shop, other = await new_shop(client), await new_shop(client)
    product = await make_product(client, shop["admin"], price=10_000)
    inv = await sell(client, shop["staff"], [item(product)], [pay("CASH", shop["cash"], 10_000)])
    for url in (f"{API}/invoices/{inv['id']}", f"{API}/invoices/{inv['id']}/receipt"):
        assert (await client.get(url, headers=other["admin"])).status_code == 404
    res = await client.post(f"{API}/invoices/{inv['id']}/cancel-pending", headers=other["admin"], json={"reason": "x"})
    assert res.status_code == 404
    spy = await checkout(client, other["admin"], checkout_body([item(product)], [pay("CASH", other["cash"], 10_000)]))
    assert spy.status_code == 404  # sản phẩm cửa hàng khác
    stolen = await checkout(client, other["admin"], checkout_body(
        [item(await make_product(client, other["admin"], price=10_000))], [pay("CASH", shop["cash"], 10_000)]))
    assert stolen.status_code == 404  # tài khoản cửa hàng khác


# ------------------------------------------------------------------ danh sách, tìm kiếm, tùy chọn thanh toán
@pytest.mark.asyncio
async def test_list_filters_and_search(client: AsyncClient):
    shop = await new_shop(client)
    phone = await make_product(client, shop["admin"], price=100_000, track_warranty=True, warranty_days=7)
    plain = await make_product(client, shop["admin"], price=10_000)
    customer = (await client.post("/api/v1/customers", headers=shop["admin"],
                                  json={"name": "Lan", "phone": "0912345678"})).json()
    a = await sell(client, shop["staff"], [item(phone, serial="IMEI-12345")], [pay("CASH", shop["cash"], 100_000)],
                   customer_id=customer["id"])
    b = await pending_invoice(client, shop, plain, 10_000)

    def ids(res):
        return {i["id"] for i in res.json()["items"]}

    assert ids(await client.get(f"{API}/invoices?status=PENDING_PAYMENT", headers=shop["admin"])) == {b["id"]}
    assert ids(await client.get(f"{API}/invoices?q=IMEI-123", headers=shop["admin"])) == {a["id"]}
    assert ids(await client.get(f"{API}/invoices?q=0912345", headers=shop["admin"])) == {a["id"]}
    assert ids(await client.get(f"{API}/invoices?q={a['invoice_code']}", headers=shop["admin"])) == {a["id"]}
    assert ids(await client.get(f"{API}/invoices?customer_id={customer['id']}", headers=shop["admin"])) == {a["id"]}
    today = datetime.now(timezone(timedelta(hours=7))).date().isoformat()
    assert ids(await client.get(f"{API}/invoices?from={today}&to={today}", headers=shop["admin"])) == {a["id"], b["id"]}
    assert ids(await client.get(f"{API}/invoices?to=2000-01-01", headers=shop["admin"])) == set()
    assert (await client.get(f"{API}/invoices?q=%25", headers=shop["admin"])).json()["total"] == 0  # % là ký tự thường
    page = (await client.get(f"{API}/invoices?limit=1", headers=shop["admin"])).json()
    assert len(page["items"]) == 1 and page["next_cursor"] and page["total"] == 2
    assert (await client.get(f"{API}/invoices?status=BOGUS", headers=shop["admin"])).status_code == 400


@pytest.mark.asyncio
async def test_payment_options_hide_balances(client: AsyncClient):
    shop = await new_shop(client, cash_opening=500_000)
    res = await client.get(f"{API}/payment-options", headers=shop["staff"])
    assert res.status_code == 200
    options = {o["id"]: o for o in res.json()}
    assert {shop["cash"]["id"], shop["bank"]["id"]} <= set(options)
    assert all("current_balance" not in o and "balance" not in o for o in options.values())
    assert options[shop["cash"]["id"]]["methods"] == ["CASH"] and options[shop["cash"]["id"]]["supports_qr"] is False
    assert options[shop["bank"]["id"]]["supports_qr"] is True
    assert {"VIETQR", "BANK_TRANSFER", "CARD"} <= set(options[shop["bank"]["id"]]["methods"])


# ------------------------------------------------------------------ tích điểm
@pytest.mark.asyncio
async def test_loyalty_points_are_earned_redeemed_and_returned(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=100_000, stock="10")
    await client.put("/api/v1/store/settings", headers=shop["admin"],
                     json={"loyalty_earn_per_amount": 10_000, "loyalty_redeem_value": 1_000})
    customer = (await client.post("/api/v1/customers", headers=shop["admin"], json={"name": "Hoa"})).json()

    first = await sell(client, shop["staff"], [item(product)], [pay("CASH", shop["cash"], 100_000)],
                       customer_id=customer["id"])
    assert first["loyalty_points_earned"] == 10
    points = lambda: client.get(f"/api/v1/customers/{customer['id']}", headers=shop["admin"])
    assert (await points()).json()["loyalty_points"] == 10

    redeemed = await sell(client, shop["staff"], [item(product)], [pay("VIETQR", shop["bank"], 95_000)],
                          customer_id=customer["id"], loyalty_points_to_redeem=5)
    assert redeemed["loyalty_discount_amount"] == 5_000 and redeemed["payment_amount"] == 95_000
    assert (await points()).json()["loyalty_points"] == 5  # đã trừ 5 điểm khi chốt đơn

    await client.post(f"{API}/invoices/{redeemed['id']}/cancel-pending", headers=shop["staff"], json={"reason": "hủy"})
    assert (await points()).json()["loyalty_points"] == 10  # trả lại điểm đã đổi

    too_many = await checkout(client, shop["staff"], checkout_body(
        [item(product)], [pay("CASH", shop["cash"], 50_000)], customer_id=customer["id"], loyalty_points_to_redeem=50))
    assert too_many.status_code == 422 and code_of(too_many) == "LOYALTY_POINTS_INSUFFICIENT"
    anonymous = await checkout(client, shop["staff"], checkout_body(
        [item(product)], [pay("CASH", shop["cash"], 95_000)], loyalty_points_to_redeem=5))
    assert anonymous.status_code == 422 and code_of(anonymous) == "LOYALTY_NOT_AVAILABLE"
    await assert_pos_invariants(shop["store_id"])


@pytest.mark.asyncio
async def test_customer_history_reads_invoices(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=100_000)
    customer = (await client.post("/api/v1/customers", headers=shop["admin"], json={"name": "Mai"})).json()
    await sell(client, shop["staff"], [item(product)], [pay("CASH", shop["cash"], 100_000)], customer_id=customer["id"])
    pending = await sell(client, shop["staff"], [item(product)], [pay("VIETQR", shop["bank"], 100_000)],
                         customer_id=customer["id"])
    detail = (await client.get(f"/api/v1/customers/{customer['id']}", headers=shop["admin"])).json()
    assert detail["order_count"] == 1 and detail["total_spent"] == 100_000  # đơn chờ chưa tính
    history = (await client.get(f"/api/v1/customers/{customer['id']}/invoices", headers=shop["admin"])).json()
    assert history["total"] == 2 and {i["status"] for i in history["items"]} == {"COMPLETED", "PENDING_PAYMENT"}
    assert pending["invoice_code"] in {i["code"] for i in history["items"]}
