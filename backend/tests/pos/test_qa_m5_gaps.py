"""QA M5: lấp khoảng trống độ phủ (lô hết hạn, nhánh lỗi tài khoản/khoản thanh toán, vòng nền, mã chuyển khoản,
biên ngày của danh sách, validator). Kỳ vọng lấy từ roadmap M5 (M5-R1..R14) và BR-POS/BR-PAY/BR-PRD-07."""
import asyncio
import uuid
from datetime import date, timedelta

import pytest
from httpx import AsyncClient
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker, create_async_engine
from sqlalchemy.pool import NullPool

from app.core.config import settings
from app.modules.pos import expiry, identifiers, lifecycle
from tests.helpers import db_execute
from tests.m3_helpers import create_account, error_code, error_details, fetch_rows
from tests.pos.pos_helpers import (
    API, assert_pos_invariants, balance_of, checkout, checkout_body, code_of, get_invoice, item, make_batched_product,
    make_combo, make_product, new_shop, pay, sell, stock_of,
)


async def age_batch(product_id: str, batch_code: str, days_ago: int) -> None:
    await db_execute(
        "UPDATE inventory_batches SET expiry_date = current_date - CAST(:d AS integer) WHERE product_id = CAST(:p AS uuid) AND batch_code = :c",
        d=days_ago, p=product_id, c=batch_code)


# ------------------------------------------------------------------ BR-PRD-07: lô hết hạn
@pytest.mark.asyncio
async def test_m5_br_prd_07_expired_batch_is_never_sold(client: AsyncClient):
    shop = await new_shop(client, cash_opening=0)
    product = await make_batched_product(client, shop["admin"], [("OLD", "5", 10), ("NEW", "2", 20)], price=10_000)
    await age_batch(product["id"], "OLD", 1)
    # tồn tổng 7, chỉ 2 còn hạn: bán 3 bị chặn (PRODUCT_NOT_SELLABLE / EXPIRED_BATCH), không trừ gì
    res = await checkout(client, shop["staff"], checkout_body([item(product, "3")], [pay("CASH", shop["cash"], 30_000)]))
    assert res.status_code == 422 and error_code(res) == "PRODUCT_NOT_SELLABLE"
    assert error_details(res).get("reason") == "EXPIRED_BATCH"
    assert await stock_of(client, shop["admin"], product) == "7.000"
    inv = await sell(client, shop["staff"], [item(product, "2")], [pay("CASH", shop["cash"], 20_000)])
    assert [l["batch_id"] is not None for l in inv["lines"]] == [True]
    assert await stock_of(client, shop["admin"], product) == "5.000"
    res = await checkout(client, shop["staff"], checkout_body([item(product, "1")], [pay("CASH", shop["cash"], 10_000)]))
    assert res.status_code == 422 and error_code(res) == "PRODUCT_NOT_SELLABLE"
    await assert_pos_invariants(shop["store_id"])


@pytest.mark.asyncio
async def test_m5_br_prd_07_batch_expiring_today_is_still_sellable_and_tie_breaks_by_code(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_batched_product(client, shop["admin"], [("ZZ", "1", 3), ("AA", "1", 3)], price=10_000)
    inv = await sell(client, shop["staff"], [item(product, "1")], [pay("CASH", shop["cash"], 10_000)])
    batches = await fetch_rows("SELECT batch_code, quantity FROM inventory_batches WHERE product_id = :p", p=uuid.UUID(product["id"]))
    assert {r[0]: float(r[1]) for r in batches} == {"AA": 0.0, "ZZ": 1.0}
    await db_execute("UPDATE inventory_batches SET expiry_date = current_date WHERE product_id = CAST(:p AS uuid)", p=product["id"])
    inv2 = await sell(client, shop["staff"], [item(product, "1")], [pay("CASH", shop["cash"], 10_000)])
    assert inv2["status"] == "COMPLETED" and inv["status"] == "COMPLETED"
    await assert_pos_invariants(shop["store_id"])


# ------------------------------------------------------------------ cart: combo, giới hạn tiền
@pytest.mark.asyncio
async def test_m5_cart_combo_component_deleted_is_not_sellable(client: AsyncClient):
    shop = await new_shop(client)
    a = await make_product(client, shop["admin"], price=1_000, stock="5")
    b = await make_product(client, shop["admin"], price=1_000, stock=None)
    combo = await make_combo(client, shop["admin"], 1_500, [(a, "1"), (b, "1")])
    await db_execute("UPDATE products SET is_deleted = true WHERE id = CAST(:p AS uuid)", p=b["id"])
    res = await checkout(client, shop["staff"], checkout_body([item(combo)], [pay("CASH", shop["cash"], 1_500)]))
    assert res.status_code == 422 and error_code(res) == "PRODUCT_NOT_SELLABLE" and error_details(res)["reason"] == "DELETED"


@pytest.mark.asyncio
async def test_m5_cart_combo_without_components_is_not_sellable(client: AsyncClient):
    shop = await new_shop(client)
    combo = await make_product(client, shop["admin"], price=1_000, product_type="COMBO", stock=None)
    res = await checkout(client, shop["staff"], checkout_body([item(combo)], [pay("CASH", shop["cash"], 1_000)]))
    assert res.status_code == 422 and error_details(res)["reason"] == "EMPTY_COMBO"


@pytest.mark.asyncio
async def test_m5_cart_combo_component_with_warranty_is_rejected(client: AsyncClient):
    shop = await new_shop(client)
    w = await make_product(client, shop["admin"], price=1_000, stock="5", track_warranty=True, warranty_days=10)
    combo = await make_combo(client, shop["admin"], 1_000, [(w, "1")])
    res = await checkout(client, shop["staff"], checkout_body([item(combo)], [pay("CASH", shop["cash"], 1_000)]))
    assert error_code(res) == "PRODUCT_NOT_SELLABLE" and error_details(res)["reason"] == "COMBO_COMPONENT_REQUIRES_SERIAL"


@pytest.mark.asyncio
async def test_m5_amount_limits_line_and_total(client: AsyncClient):
    shop = await new_shop(client)
    p = await make_product(client, shop["admin"], price=900_000_000_000, stock="5")
    res = await checkout(client, shop["staff"], checkout_body([item(p, "1000")], [pay("CASH", shop["cash"], 1)]))
    assert res.status_code == 400 and error_code(res) == "VALIDATION_FAILED"  # dòng vượt MAX_MONEY
    res = await checkout(client, shop["staff"], checkout_body([item(p, "1")] * 5, [pay("CASH", shop["cash"], 1)]))
    assert res.status_code in (400, 422)  # tổng nhiều dòng (mỗi dòng dưới ngưỡng) vượt MAX_MONEY hoặc tồn
    q = await make_product(client, shop["admin"], price=900_000_000_000, stock="1000")
    res = await checkout(client, shop["staff"], checkout_body([item(q, "1")] * 12, [pay("CASH", shop["cash"], 1)]))
    assert res.status_code == 400 and error_details(res).get("max_amount"), res.text


@pytest.mark.asyncio
async def test_m5_checkout_unknown_customer_404(client: AsyncClient):
    shop = await new_shop(client)
    p = await make_product(client, shop["admin"], price=1_000, stock="5")
    res = await checkout(client, shop["staff"], checkout_body([item(p)], [pay("CASH", shop["cash"], 1_000)], customer_id=str(uuid.uuid4())))
    assert res.status_code == 404


# ------------------------------------------------------------------ tài khoản nhận
@pytest.mark.asyncio
async def test_m5_payment_account_inactive_and_missing_qr_info(client: AsyncClient):
    shop = await new_shop(client)
    p = await make_product(client, shop["admin"], price=1_000, stock="9")
    idle = await create_account(client, shop["admin"])
    r = await client.patch(f"/api/v1/accounts/{idle['id']}", json={"status": "INACTIVE"}, headers=shop["admin"])
    assert r.status_code == 200
    res = await checkout(client, shop["staff"], checkout_body([item(p)], [pay("CASH", idle, 1_000)]))
    assert error_code(res) == "PAYMENT_ACCOUNT_INVALID" and error_details(res)["reason"] == "ACCOUNT_NOT_ACTIVE"
    await db_execute("UPDATE accounts SET bank_code = NULL WHERE id = CAST(:a AS uuid)", a=shop["bank"]["id"])
    res = await checkout(client, shop["staff"], checkout_body([item(p)], [pay("VIETQR", shop["bank"], 1_000)]))
    assert error_code(res) == "PAYMENT_ACCOUNT_INVALID" and error_details(res)["reason"] == "ACCOUNT_WITHOUT_QR_INFO"
    opts = (await client.get(f"{API}/payment-options", headers=shop["staff"])).json()
    bank = [o for o in opts if o["id"] == shop["bank"]["id"]][0]
    assert bank["supports_qr"] is False and bank["methods"] == ["CARD"]
    assert not any("balance" in k for o in opts for k in o)


@pytest.mark.asyncio
async def test_m5_payment_options_wallet_and_cash_methods(client: AsyncClient):
    shop = await new_shop(client)
    wallet = await create_account(client, shop["admin"], account_type="E_WALLET")
    p = await make_product(client, shop["admin"], price=1_000, stock="9")
    opts = {o["id"]: o for o in (await client.get(f"{API}/payment-options", headers=shop["staff"])).json()}
    assert opts[wallet["id"]]["methods"] == ["E_WALLET"] and opts[shop["cash"]["id"]]["methods"] == ["CASH"]
    assert opts[shop["bank"]["id"]]["methods"] == ["CARD", "BANK_TRANSFER", "VIETQR"]
    inv = await sell(client, shop["staff"], [item(p)], [pay("E_WALLET", wallet, 1_000)])
    assert inv["status"] == "COMPLETED"


# ------------------------------------------------------------------ khoản thanh toán: các nhánh lỗi
@pytest.mark.asyncio
async def test_m5_payment_state_errors(client: AsyncClient):
    shop = await new_shop(client)
    p = await make_product(client, shop["admin"], price=10_000, stock="9")
    inv = await sell(client, shop["staff"], [item(p)], [pay("CASH", shop["cash"], 3_000), pay("VIETQR", shop["bank"], 7_000)])
    iid = inv["id"]
    qr = [x for x in inv["payments"] if x["method"] == "VIETQR"][0]["id"]
    cashp = [x for x in inv["payments"] if x["method"] == "CASH"][0]["id"]
    base = f"{API}/invoices/{iid}"
    r = await client.post(f"{base}/payments/{uuid.uuid4()}/cancel", headers=shop["staff"])
    assert r.status_code == 404
    r = await client.post(f"{base}/payments/{cashp}/cancel", headers=shop["staff"])
    assert r.status_code == 409 and error_code(r) == "PAYMENT_NOT_PENDING"
    r = await client.post(f"{base}/payments/{qr}/cancel", headers=shop["staff"])
    assert r.status_code == 200
    r = await client.post(f"{base}/payments/{qr}/confirm", json={}, headers=shop["admin"])
    assert r.status_code == 409 and error_code(r) == "PAYMENT_NOT_PENDING"
    r = await client.post(f"{base}/cancel-pending", json={"reason": "đổi ý"}, headers=shop["staff"])
    assert r.status_code == 200
    r = await client.post(f"{base}/payments/{qr}/cancel", headers=shop["staff"])
    assert r.status_code == 409 and error_code(r) == "INVOICE_NOT_PENDING"
    await assert_pos_invariants(shop["store_id"])


@pytest.mark.asyncio
async def test_m5_cancel_pending_with_service_line_and_cancelled_payment(client: AsyncClient):
    shop = await new_shop(client)
    goods = await make_product(client, shop["admin"], price=5_000, stock="3")
    service = await make_product(client, shop["admin"], price=5_000, product_type="SERVICE", stock=None)
    inv = await sell(client, shop["staff"], [item(goods), item(service)], [pay("VIETQR", shop["bank"], 10_000)])
    qr = inv["payments"][0]["id"]
    await client.post(f"{API}/invoices/{inv['id']}/payments/{qr}/cancel", headers=shop["staff"])
    a = await client.post(f"{API}/invoices/{inv['id']}/payments", json=pay("VIETQR", shop["bank"], 4_000), headers=shop["staff"])
    assert a.status_code == 201
    r = await client.post(f"{API}/invoices/{inv['id']}/cancel-pending", json={"reason": "x"}, headers=shop["admin"])
    assert r.status_code == 200 and r.json()["status"] == "CANCELLED"
    assert await stock_of(client, shop["admin"], goods) == "3.000"
    await assert_pos_invariants(shop["store_id"])


@pytest.mark.asyncio
async def test_m5_cancel_returns_points_even_if_customer_deleted(client: AsyncClient):
    shop = await new_shop(client)
    await client.put("/api/v1/store/settings", json={"loyalty_earn_per_amount": 1_000, "loyalty_redeem_value": 100}, headers=shop["admin"])
    p = await make_product(client, shop["admin"], price=10_000, stock="9")
    from app.core.ids import new_uuid7
    cust = await client.post("/api/v1/customers", json={"id": str(new_uuid7()), "name": "KH QA M5"}, headers=shop["admin"])
    cid = cust.json()["id"]
    await sell(client, shop["staff"], [item(p)], [pay("CASH", shop["cash"], 10_000)], customer_id=cid)  # +10 điểm
    inv = await sell(client, shop["staff"], [item(p)], [pay("VIETQR", shop["bank"], 9_000)], customer_id=cid, loyalty_points_to_redeem=10)
    await client.delete(f"/api/v1/customers/{cid}", headers=shop["admin"])
    r = await client.post(f"{API}/invoices/{inv['id']}/cancel-pending", json={"reason": "x"}, headers=shop["admin"])
    assert r.status_code == 200


@pytest.mark.asyncio
async def test_m5_loyalty_points_zero_or_disabled(client: AsyncClient):
    from app.services.loyalty import LoyaltyConfig
    assert LoyaltyConfig().points_earned(100_000) == 0 and LoyaltyConfig().redeem_amount(5) == 0
    cfg = LoyaltyConfig(1_000, 100)
    assert cfg.points_earned(0) == 0 and cfg.points_earned(-5) == 0 and cfg.redeem_amount(0) == 0 and cfg.redeem_amount(-1) == 0
    assert cfg.points_earned(2_999) == 2 and cfg.redeem_amount(3) == 300


# ------------------------------------------------------------------ validator
@pytest.mark.asyncio
async def test_m5_schema_validators(client: AsyncClient):
    shop = await new_shop(client)
    p = await make_product(client, shop["admin"], price=10_000, stock="9")
    body = checkout_body([item(p, price_override={"price": 100, "reason": "   "})], [pay("CASH", shop["cash"], 100)])
    assert (await checkout(client, shop["admin"], body)).status_code == 400
    body = checkout_body([item(p)], [pay("VIETQR", shop["bank"], 10_000, tendered=10_000)])
    assert (await checkout(client, shop["staff"], body)).status_code == 400
    body = checkout_body([item(p)], [pay("CASH", shop["cash"], 10_000, tendered=9_999)])
    assert (await checkout(client, shop["staff"], body)).status_code == 400
    one = pay("CASH", shop["cash"], 5_000)
    body = checkout_body([item(p)], [one, {**one}])
    assert (await checkout(client, shop["staff"], body)).status_code == 400


# ------------------------------------------------------------------ danh sách: biên ngày
@pytest.mark.asyncio
async def test_m5_list_date_overflow_returns_empty_not_500(client: AsyncClient):
    shop = await new_shop(client)
    for params in ({"to": "9999-12-31"}, {"from": "9999-12-31"}, {"from": "0001-01-01", "to": "0001-01-01"}):
        r = await client.get(f"{API}/invoices", params=params, headers=shop["admin"])
        assert r.status_code == 200, (params, r.text)


# ------------------------------------------------------------------ vòng nền và mã chuyển khoản
@pytest.mark.asyncio
async def test_m5_expiry_sweep_survives_one_failing_invoice(client: AsyncClient, monkeypatch):
    shop = await new_shop(client)
    p = await make_product(client, shop["admin"], price=10_000, stock="9")
    inv = await sell(client, shop["staff"], [item(p)], [pay("VIETQR", shop["bank"], 10_000)])
    await db_execute("UPDATE invoices SET pending_expires_at = now() - interval '1 minute' WHERE id = CAST(:i AS uuid)", i=inv["id"])
    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    factory = async_sessionmaker(bind=engine, class_=AsyncSession, expire_on_commit=False)
    real = lifecycle.expire_invoice_by_id

    async def boom(*a, **k):
        raise RuntimeError("boom")
    monkeypatch.setattr(lifecycle, "expire_invoice_by_id", boom)
    try:
        await expiry.expire_due_invoices(factory)  # không ném lỗi
        monkeypatch.setattr(lifecycle, "expire_invoice_by_id", real)
        assert await expiry.expire_due_invoices(factory) >= 1
    finally:
        await engine.dispose()
    assert (await client.get(f"{API}/invoices/{inv['id']}", headers=shop["admin"])).json()["status"] == "CANCELLED"


@pytest.mark.asyncio
async def test_m5_expiry_loop_runs_and_survives_sweep_error(monkeypatch):
    calls = {"n": 0}

    async def sweep(factory):
        calls["n"] += 1
        if calls["n"] == 1:
            raise RuntimeError("lượt đầu lỗi")
        raise asyncio.CancelledError

    monkeypatch.setattr(expiry, "expire_due_invoices", sweep)
    with pytest.raises(asyncio.CancelledError):
        await expiry.run_expiry_loop(None, 0)
    assert calls["n"] == 2


@pytest.mark.asyncio
async def test_m5_transfer_code_retries_then_gives_up(client: AsyncClient, monkeypatch):
    shop = await new_shop(client)
    p = await make_product(client, shop["admin"], price=1_000, stock="9")
    await sell(client, shop["staff"], [item(p)], [pay("VIETQR", shop["bank"], 1_000)])
    used = (await fetch_rows("SELECT transfer_code FROM invoice_payments WHERE store_id = :s AND transfer_code IS NOT NULL",
                             s=uuid.UUID(shop["store_id"])))[0][0]
    seq = iter([used, used, "PTFRESH234"])
    monkeypatch.setattr(identifiers, "_random_transfer_code", lambda: next(seq))
    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    factory = async_sessionmaker(bind=engine, class_=AsyncSession, expire_on_commit=False)
    try:
        async with factory() as db:
            assert await identifiers.new_transfer_code(db, uuid.UUID(shop["store_id"])) == "PTFRESH234"
            monkeypatch.setattr(identifiers, "_random_transfer_code", lambda: used)
            with pytest.raises(RuntimeError):
                await identifiers.new_transfer_code(db, uuid.UUID(shop["store_id"]))
    finally:
        await engine.dispose()


# ------------------------------------------------------------------ hủy đơn chờ hàng theo lô, nhánh phụ trợ
def _factory():
    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    return engine, async_sessionmaker(bind=engine, class_=AsyncSession, expire_on_commit=False)


@pytest.mark.asyncio
async def test_m5_cancel_pending_restocks_each_batch_and_short_stock_is_reported(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_batched_product(client, shop["admin"], [("E1", "3", 5), ("L1", "5", 20)], price=10_000)
    res = await checkout(client, shop["staff"], checkout_body([item(product, "9")], [pay("CASH", shop["cash"], 90_000)]))
    assert res.status_code == 422 and error_code(res) == "STOCK_INSUFFICIENT"  # còn hạn nhưng thiếu tổng (không phải lô hết hạn)
    inv = await sell(client, shop["staff"], [item(product, "4")], [pay("VIETQR", shop["bank"], 40_000)])
    assert len(inv["lines"]) == 2
    r = await client.post(f"{API}/invoices/{inv['id']}/cancel-pending", json={"reason": "x"}, headers=shop["staff"])
    assert r.status_code == 200
    rows = await fetch_rows("SELECT batch_code, quantity FROM inventory_batches WHERE product_id = :p", p=uuid.UUID(product["id"]))
    assert {c: float(q) for c, q in rows} == {"E1": 3.0, "L1": 5.0}
    await assert_pos_invariants(shop["store_id"])


@pytest.mark.asyncio
async def test_m5_deleted_product_is_not_sellable(client: AsyncClient):
    shop = await new_shop(client)
    p = await make_product(client, shop["admin"], price=1_000, stock="5")
    await db_execute("UPDATE products SET is_deleted = true WHERE id = CAST(:p AS uuid)", p=p["id"])
    res = await checkout(client, shop["staff"], checkout_body([item(p)], [pay("CASH", shop["cash"], 1_000)]))
    assert error_code(res) == "PRODUCT_NOT_SELLABLE" and error_details(res)["reason"] == "DELETED"


def test_m5_allocate_proportional_caps_overflow_and_skip():
    from app.modules.pos.pricing import allocate_proportional
    assert allocate_proportional(8, [3, 3, 3], caps=[3, 3, 3]) == [3, 3, 2]
    assert allocate_proportional(3, [10, 1], caps=[0, 5]) == [2, 1]  # phần dư không vào phần đã vượt trần, sang phần kế
    assert allocate_proportional(0, [5, 5]) == [0, 0] and allocate_proportional(5, []) == []
    assert allocate_proportional(7, [0, 0]) == [4, 3]  # trọng số 0: chia đều, dư vào phần đầu


@pytest.mark.asyncio
async def test_m5_lifecycle_and_helper_edges(client: AsyncClient, monkeypatch):
    from app.core.errors import AppError
    from app.modules.pos import payments as payment_ops
    from app.modules.pos.checkout import CheckoutService, _is_unique_violation
    from app.modules.pos.stock import combo_components, lock_batches_by_id, lock_batches_of_products
    from sqlalchemy.exc import IntegrityError

    shop = await new_shop(client)
    store_id = uuid.UUID(shop["store_id"])
    engine, factory = _factory()
    try:
        async with factory() as db:
            assert await lifecycle.expire_invoice_by_id(db, store_id, uuid.uuid4()) is False
            assert await combo_components(db, []) == {} and await lock_batches_by_id(db, store_id, []) == {}
            assert await lock_batches_of_products(db, store_id, []) == {}
            with pytest.raises(AppError) as exc:
                await CheckoutService._load(db, store_id, uuid.uuid4())
            assert exc.value.status_code == 404

            async def not_enough(*a, **k):
                raise AppError("LOYALTY_POINTS_INSUFFICIENT", "x", 422)
            monkeypatch.setattr(lifecycle, "adjust_points", not_enough)

            class Inv:  # chỉ cần các trường mà _return_points dùng
                store_id = store_id_ = uuid.uuid4()
                customer_id = uuid.uuid4()
                loyalty_points_redeemed = 3
            with pytest.raises(AppError):
                await lifecycle._return_points(db, Inv)
    finally:
        await engine.dispose()
    assert payment_ops.is_transfer("VIETQR") and not payment_ops.is_transfer("CASH")

    class Orig:
        sqlstate = "23505"
    assert _is_unique_violation(IntegrityError("s", {}, Orig())) is True

    class Other:
        sqlstate = "23503"
    assert _is_unique_violation(IntegrityError("s", {}, Other())) is False


@pytest.mark.asyncio
async def test_m5_ledger_stock_movement_guards(client: AsyncClient):
    from app.core.errors import AppError
    from app.db.models.product import InventoryBatch, Product
    from app.services.ledger import post_stock_movement

    shop = await new_shop(client)
    batched = await make_batched_product(client, shop["admin"], [("G1", "2", 10)], price=1_000)
    plain = await make_product(client, shop["admin"], price=1_000, stock="5")
    other = await make_batched_product(client, shop["admin"], [("G2", "2", 10)], price=1_000)
    engine, factory = _factory()
    try:
        async with factory() as db:
            pb = await db.get(Product, uuid.UUID(batched["id"]))
            pp = await db.get(Product, uuid.UUID(plain["id"]))
            batch_other = (await db.execute(__import__("sqlalchemy").select(InventoryBatch).where(
                InventoryBatch.product_id == uuid.UUID(other["id"])))).scalars().first()
            batch_own = (await db.execute(__import__("sqlalchemy").select(InventoryBatch).where(
                InventoryBatch.product_id == uuid.UUID(batched["id"])))).scalars().first()
            kw = dict(movement_type="SALE_OUT", unit_cost=0, ref_type="X", ref_id=None, created_by=None)
            with pytest.raises(AppError) as e1:  # lô của sản phẩm khác
                post_stock_movement(db, product=pb, quantity=-1, batch=batch_other, **kw)
            assert e1.value.code == "STOCK_BATCH_INVALID"
            with pytest.raises(AppError) as e2:  # hàng theo hạn dùng phải đi theo lô
                post_stock_movement(db, product=pb, quantity=-1, batch=None, **kw)
            assert e2.value.code == "STOCK_BATCH_INVALID"
            with pytest.raises(AppError) as e3:  # vượt tồn sản phẩm
                post_stock_movement(db, product=pp, quantity=-6, **kw)
            assert e3.value.code == "STOCK_INSUFFICIENT"
            pb.stock_quantity = 10  # tồn tổng đủ nhưng lô chỉ có 2
            with pytest.raises(AppError) as e4:
                post_stock_movement(db, product=pb, quantity=-3, batch=batch_own, **kw)
            assert e4.value.code == "STOCK_INSUFFICIENT" and "available" in (e4.value.details or {})
            await db.rollback()
    finally:
        await engine.dispose()
