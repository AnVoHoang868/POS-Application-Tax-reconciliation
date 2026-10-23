"""M5 - chốt đơn (ROADMAP 6.5, tiêu chuẩn nghiệm thu 1-5, 8, 9)."""
import re
import uuid
from datetime import datetime, timedelta, timezone

import pytest
from httpx import AsyncClient

from app.services.ledger import VN_TZ
from tests.m3_helpers import fetch_rows
from tests.pos.pos_helpers import (
    API, assert_pos_invariants, balance_of, checkout, checkout_body, code_of, get_invoice, item,
    make_batched_product, make_combo, make_product, new_shop, pay, sell, stock_of,
)
from tests.helpers import db_execute


# ------------------------------------------------------------------ nghiệm thu 3: tiền mặt và tiền thừa
@pytest.mark.asyncio
async def test_cash_sale_completes_with_change(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=379_000, stock="5")

    inv = await sell(client, shop["staff"], [item(product)], [pay("CASH", shop["cash"], 379_000, tendered=500_000)])

    assert inv["status"] == "COMPLETED" and inv["payment_amount"] == 379_000 and inv["paid_amount"] == 379_000
    assert re.fullmatch(r"HD-\d{8}-0001", inv["invoice_code"])
    cash = inv["payments"][0]
    assert cash["tendered_amount"] == 500_000 and cash["change_amount"] == 121_000
    assert cash["status"] == "CONFIRMED" and cash["confirmation_source"] == "INSTANT"
    assert await balance_of(client, shop["admin"], shop["cash"]) == 379_000
    assert await stock_of(client, shop["admin"], product) == "4.000"
    await assert_pos_invariants(shop["store_id"])


@pytest.mark.asyncio
async def test_invoice_codes_increase_within_the_store(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=10_000)
    first = await sell(client, shop["staff"], [item(product)], [pay("CASH", shop["cash"], 10_000)])
    second = await sell(client, shop["staff"], [item(product)], [pay("CASH", shop["cash"], 10_000)])
    assert first["invoice_code"].endswith("-0001") and second["invoice_code"].endswith("-0002")
    assert first["invoice_code"][:12] == second["invoice_code"][:12]


# ------------------------------------------------------------------ nghiệm thu 1: chia thanh toán, serial, bảo hành
@pytest.mark.asyncio
async def test_split_payment_with_warranty_then_manual_confirm(client: AsyncClient):
    shop = await new_shop(client)
    phone = await make_product(client, shop["admin"], price=379_000, stock="3", track_warranty=True,
                               warranty_days=30)
    body = checkout_body([item(phone, serial="SN-889922")], [
        pay("CASH", shop["cash"], 100_000), pay("VIETQR", shop["bank"], 279_000)])
    res = await checkout(client, shop["staff"], body)
    assert res.status_code == 201, res.text
    inv = res.json()

    assert inv["status"] == "PENDING_PAYMENT" and inv["paid_amount"] == 100_000 and inv["remaining_amount"] == 279_000
    assert inv["pending_expires_at"] is not None
    assert await stock_of(client, shop["admin"], phone) == "2.000"  # tồn trừ ngay khi chốt đơn
    qr = next(p for p in inv["payments"] if p["method"] == "VIETQR")
    assert re.fullmatch(r"[A-Z0-9]{10}", qr["transfer_code"]) and qr["status"] == "PENDING"
    assert qr["transfer_content"] == qr["transfer_code"] and qr["transfer_code"] in qr["qr_payload"]
    assert "amount=279000" in qr["qr_payload"] and qr["account_number"] == shop["bank"]["account_number"]
    assert inv["lines"][0]["warranty_end_date"] is None  # chưa bán xong thì chưa tính bảo hành
    assert await balance_of(client, shop["admin"], shop["bank"]) == 0

    confirm = await client.post(f"{API}/invoices/{inv['id']}/payments/{qr['id']}/confirm", headers=shop["admin"])
    assert confirm.status_code == 200, confirm.text
    done = confirm.json()
    assert done["status"] == "COMPLETED" and done["paid_amount"] == 379_000 and done["pending_expires_at"] is None
    confirmed = next(p for p in done["payments"] if p["method"] == "VIETQR")
    assert confirmed["confirmation_source"] == "MANUAL" and confirmed["confirmed_by"] == shop["admin_id"]
    assert await balance_of(client, shop["admin"], shop["cash"]) == 100_000
    assert await balance_of(client, shop["admin"], shop["bank"]) == 279_000

    receipt = (await client.get(f"{API}/invoices/{inv['id']}/receipt", headers=shop["staff"])).json()
    sold = receipt["lines"][0]
    assert sold["serial"] == "SN-889922"
    end = datetime.fromisoformat(sold["warranty_end_date"]).astimezone(VN_TZ)
    completed = datetime.fromisoformat(done["completed_at"]).astimezone(VN_TZ)
    assert end.date() == completed.date() + timedelta(days=30) and (end.hour, end.minute) == (23, 59)
    assert "điện tử" not in str(receipt).lower()
    await assert_pos_invariants(shop["store_id"])


# ------------------------------------------------------------------ nghiệm thu 2: thanh toán đủ 100%
@pytest.mark.asyncio
@pytest.mark.parametrize("paid", [378_999, 379_001])
async def test_payment_must_match_exactly(client: AsyncClient, paid: int):
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=379_000, stock="2")
    res = await checkout(client, shop["staff"], checkout_body([item(product)], [pay("CASH", shop["cash"], paid)]))
    assert res.status_code == 422 and code_of(res) == "PAYMENT_NOT_FULL"
    assert res.json()["details"] == {"payment_amount": 379_000, "paid_total": paid}
    assert await stock_of(client, shop["admin"], product) == "2.000"
    assert await balance_of(client, shop["admin"], shop["cash"]) == 0


@pytest.mark.asyncio
async def test_no_debt_option_exists(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=10_000)
    for payments in ([], [{**pay("CASH", shop["cash"], 10_000), "method": "DEBT"}]):
        res = await checkout(client, shop["staff"], checkout_body([item(product)], payments))
        assert res.status_code in (400, 422)


@pytest.mark.asyncio
async def test_account_must_fit_the_payment_method(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=10_000)
    for method, account in (("CASH", shop["bank"]), ("VIETQR", shop["cash"])):
        res = await checkout(client, shop["staff"], checkout_body([item(product)], [pay(method, account, 10_000)]))
        assert res.status_code == 422 and code_of(res) == "PAYMENT_ACCOUNT_INVALID", res.text


# ------------------------------------------------------------------ nghiệm thu 4: combo
@pytest.mark.asyncio
async def test_combo_revenue_comes_from_children(client: AsyncClient):
    shop = await new_shop(client)
    a = await make_product(client, shop["admin"], price=200_000, stock="5")
    b = await make_product(client, shop["admin"], price=100_000, stock="5")
    combo = await make_combo(client, shop["admin"], 300_000, [(a, "1"), (b, "1")])

    inv = await sell(client, shop["staff"], [item(combo)], [pay("CASH", shop["cash"], 300_000)])

    by_type = {}
    for ln in inv["lines"]:
        by_type.setdefault(ln["line_type"], []).append(ln)
    assert [l["amount"] for l in by_type["COMBO_PARENT"]] == [300_000]
    assert sorted(l["amount"] for l in by_type["COMBO_CHILD"]) == [100_000, 200_000]
    assert all(l["parent_id"] == by_type["COMBO_PARENT"][0]["id"] for l in by_type["COMBO_CHILD"])
    revenue = sum(l["amount"] for l in inv["lines"] if l["line_type"] != "COMBO_PARENT")
    assert revenue == 300_000  # không tính trùng thành 600.000
    assert await stock_of(client, shop["admin"], a) == "4.000" and await stock_of(client, shop["admin"], b) == "4.000"
    await assert_pos_invariants(shop["store_id"])


# ------------------------------------------------------------------ nghiệm thu 5: phân bổ giảm giá
@pytest.mark.asyncio
async def test_voucher_and_manual_discount_are_allocated(client: AsyncClient):
    shop = await new_shop(client)
    products = [await make_product(client, shop["admin"], price=p) for p in (100_000, 50_000, 30_000)]
    voucher = await client.post("/api/v1/vouchers", headers=shop["admin"], json={
        "code": "GIAM10", "name": "Giảm 10%", "discount_type": "PERCENT", "discount_value": 10,
        "start_date": (datetime.now(timezone.utc) - timedelta(days=1)).isoformat(),
        "end_date": (datetime.now(timezone.utc) + timedelta(days=30)).isoformat()})
    assert voucher.status_code == 201, voucher.text

    inv = await sell(
        client, shop["admin"], [item(p) for p in products], [pay("CASH", shop["cash"], 142_000)],
        voucher_code="giam10", manual_discount={"amount": 20_000, "reason": "Khách quen"})

    assert inv["total_amount"] == 180_000 and inv["voucher_discount_amount"] == 18_000
    assert inv["manual_discount_amount"] == 20_000 and inv["discount_amount"] == 38_000
    assert inv["payment_amount"] == 142_000 and inv["voucher_code"] == "GIAM10"
    assert sum(l["discount_amount"] for l in inv["lines"]) == 38_000
    assert sum(l["amount"] for l in inv["lines"]) == 142_000
    biggest = max(inv["lines"], key=lambda l: l["list_price"])
    assert biggest["discount_amount"] == max(l["discount_amount"] for l in inv["lines"])
    used = (await client.get(f"/api/v1/vouchers/{voucher.json()['id']}", headers=shop["admin"])).json()
    assert used["used_count"] == 1
    await assert_pos_invariants(shop["store_id"])


@pytest.mark.asyncio
async def test_discounts_cannot_exceed_the_order(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=50_000)
    res = await checkout(client, shop["admin"], checkout_body(
        [item(product)], [], manual_discount={"amount": 50_001, "reason": "quá tay"}))
    assert res.status_code == 422 and code_of(res) == "DISCOUNT_EXCEEDS_LIMIT"


@pytest.mark.asyncio
async def test_manual_discount_respects_store_limit(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=100_000)
    put = await client.put("/api/v1/store/settings", headers=shop["admin"], json={"manual_discount_max_percent": 10})
    assert put.status_code == 200, put.text
    over = await checkout(client, shop["admin"], checkout_body(
        [item(product)], [pay("CASH", shop["cash"], 89_000)], manual_discount={"amount": 11_000, "reason": "x"}))
    assert over.status_code == 422 and code_of(over) == "DISCOUNT_EXCEEDS_LIMIT"
    assert over.json()["details"]["max_amount"] == 10_000
    ok = await checkout(client, shop["admin"], checkout_body(
        [item(product)], [pay("CASH", shop["cash"], 90_000)], manual_discount={"amount": 10_000, "reason": "x"}))
    assert ok.status_code == 201


@pytest.mark.asyncio
async def test_price_override_changes_the_price_and_is_audited(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=150_000)
    inv = await sell(client, shop["admin"], [item(product, price_override={"price": 140_000, "reason": "Hàng trưng bày"})],
                     [pay("CASH", shop["cash"], 140_000)])
    line = inv["lines"][0]
    assert line["list_price"] == 150_000 and line["selling_price"] == 140_000
    assert line["price_override_reason"] == "Hàng trưng bày" and inv["total_amount"] == 140_000
    audits = await fetch_rows("SELECT action_type FROM audit_logs WHERE store_id = :s AND function_module = 'POS'",
                              s=uuid.UUID(shop["store_id"]))
    assert "PRICE_OVERRIDE" in {a[0] for a in audits}


# ------------------------------------------------------------------ nghiệm thu 8: FEFO
@pytest.mark.asyncio
async def test_fefo_sells_earliest_expiry_first_and_splits_batches(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_batched_product(client, shop["admin"], [("EARLY", "5", 10), ("LATE", "5", 100)])

    first = await sell(client, shop["staff"], [item(product, "3")], [pay("CASH", shop["cash"], 150_000)])
    assert len(first["lines"]) == 1
    early_id = first["lines"][0]["batch_id"]

    second = await sell(client, shop["staff"], [item(product, "4")], [pay("CASH", shop["cash"], 200_000)])
    qty_by_batch = {l["batch_id"]: l["quantity"] for l in second["lines"]}
    assert qty_by_batch[early_id] == "2.000" and sorted(qty_by_batch.values()) == ["2.000", "2.000"]
    assert sum(l["amount"] for l in second["lines"]) == 200_000
    assert await stock_of(client, shop["admin"], product) == "3.000"
    await assert_pos_invariants(shop["store_id"])


@pytest.mark.asyncio
async def test_expired_batch_cannot_be_sold(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_batched_product(client, shop["admin"], [("OLD", "5", 10), ("NEW", "2", 100)])
    await db_execute("UPDATE inventory_batches SET expiry_date = current_date - 1 WHERE product_id = :p "
                     "AND batch_code = 'OLD'", p=product["id"])

    ok = await sell(client, shop["staff"], [item(product, "2")], [pay("CASH", shop["cash"], 100_000)])
    assert ok["lines"][0]["quantity"] == "2.000"
    res = await checkout(client, shop["staff"], checkout_body([item(product, "1")], [pay("CASH", shop["cash"], 50_000)]))
    assert res.status_code == 422 and code_of(res) == "PRODUCT_NOT_SELLABLE"
    assert res.json()["details"]["reason"] == "EXPIRED_BATCH"
    await assert_pos_invariants(shop["store_id"])


# ------------------------------------------------------------------ nghiệm thu 9 và các luật serial
@pytest.mark.asyncio
async def test_serial_rules(client: AsyncClient):
    shop = await new_shop(client)
    phone = await make_product(client, shop["admin"], price=100_000, stock="5", track_warranty=True, warranty_days=12)

    missing = await checkout(client, shop["staff"], checkout_body([item(phone)], [pay("CASH", shop["cash"], 100_000)]))
    assert missing.status_code == 422 and code_of(missing) == "SERIAL_REQUIRED"
    many = await checkout(client, shop["staff"], checkout_body(
        [item(phone, "2", serial="S1")], [pay("CASH", shop["cash"], 200_000)]))
    assert many.status_code == 400

    await sell(client, shop["staff"], [item(phone, serial="SN-1")], [pay("CASH", shop["cash"], 100_000)])
    dup = await checkout(client, shop["staff"], checkout_body(
        [item(phone, serial="SN-1")], [pay("CASH", shop["cash"], 100_000)]))
    assert dup.status_code == 409 and code_of(dup) == "SERIAL_ALREADY_SOLD"
    same_request = await checkout(client, shop["staff"], checkout_body(
        [item(phone, serial="SN-2"), item(phone, serial="SN-2")], [pay("CASH", shop["cash"], 200_000)]))
    assert same_request.status_code == 409 and code_of(same_request) == "SERIAL_ALREADY_SOLD"
    other = await sell(client, shop["staff"], [item(phone, serial="SN-3")], [pay("CASH", shop["cash"], 100_000)])
    assert other["lines"][0]["serial"] == "SN-3"
    assert await stock_of(client, shop["admin"], phone) == "3.000"


# ------------------------------------------------------------------ kiểm tra đầu vào
@pytest.mark.asyncio
async def test_unsellable_and_foreign_products_are_rejected(client: AsyncClient):
    shop, other = await new_shop(client), await new_shop(client)
    stopped = await make_product(client, shop["admin"], price=10_000, business_status="STOP_SELLING")
    foreign = await make_product(client, other["admin"], price=10_000)
    for product, status, code in ((stopped, 422, "PRODUCT_NOT_SELLABLE"), (foreign, 404, "NOT_FOUND")):
        res = await checkout(client, shop["staff"], checkout_body([item(product)], [pay("CASH", shop["cash"], 10_000)]))
        assert res.status_code == status and code_of(res) == code, res.text


@pytest.mark.asyncio
async def test_services_do_not_move_stock(client: AsyncClient):
    shop = await new_shop(client)
    service = await make_product(client, shop["admin"], price=80_000, product_type="SERVICE", stock=None)
    inv = await sell(client, shop["staff"], [item(service, "2")], [pay("CASH", shop["cash"], 160_000)])
    assert inv["status"] == "COMPLETED"
    moves = await fetch_rows("SELECT 1 FROM stock_movements WHERE product_id = :p",
                             p=uuid.UUID(service["id"]))
    assert moves == []


@pytest.mark.asyncio
async def test_free_invoice_completes_without_payment(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=20_000)
    inv = await sell(client, shop["admin"], [item(product)], [], manual_discount={"amount": 20_000, "reason": "Tặng"})
    assert inv["status"] == "COMPLETED" and inv["payment_amount"] == 0 and inv["payments"] == []
    await assert_pos_invariants(shop["store_id"])


@pytest.mark.asyncio
async def test_checkout_requires_authentication_and_valid_body(client: AsyncClient):
    shop = await new_shop(client)
    assert (await client.post(f"{API}/checkout", json={})).status_code == 401
    res = await client.post(f"{API}/checkout", headers=shop["staff"], json={"id": "not-a-uuid", "items": []})
    assert res.status_code == 400 and code_of(res) == "VALIDATION_FAILED"
    not_v7 = checkout_body([], [])
    not_v7["id"] = "11111111-1111-4111-8111-111111111111"
    assert (await client.post(f"{API}/checkout", headers=shop["staff"], json=not_v7)).status_code == 400
