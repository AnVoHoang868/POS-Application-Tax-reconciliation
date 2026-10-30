"""
QA bo sung M3: phu cac khoang trong do do do phu (nhanh chua co test): huy phieu khong no,
tinh lai gia von khi co ton dau, null/khoang trang o schema, ham so kho/so cai o muc don vi,
va nhanh dua dong (IntegrityError) cua idempotency.
Ma TC: M3-WB-xx (xem frontend/doc/test/m3-test-plan.md muc 3).
"""
import uuid
from decimal import Decimal
from types import SimpleNamespace

import pytest
from httpx import AsyncClient
from sqlalchemy.exc import IntegrityError

from app.core.errors import AppError
from app.core.ids import new_uuid7
from app.db.models.account import Account
from app.db.models.product import InventoryBatch, Product
from app.modules.import_receipts.service import ImportReceiptService
from app.services.ledger import ensure_balance_sufficient, post_stock_movement, post_transaction
from tests.m3_helpers import (
    assert_invariants,
    create_account,
    create_product,
    create_receipt,
    create_supplier,
    error_code,
    get_account,
    get_product,
    get_supplier,
    line,
    receipt_payload,
    register_admin,
    simulate_stock_in,
)


@pytest.mark.asyncio
async def test_m3_wb_01_cancel_fully_paid_receipt_has_no_debt_to_cancel(client: AsyncClient):
    """Huy phieu tra du (khong co SupplierDebt): nhanh `debt is None` cua cancel_receipt (BR-PUR-04)."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)
    cash = await create_account(client, h, opening_balance=50_000)
    r = await create_receipt(client, h, receipt_payload(
        supplier["id"], [line(product["id"], "5.000", 10_000)], paid_amount=50_000, account_id=cash["id"]))
    assert r["debt_status"] is None and r["supplier_debt_id"] is None
    assert (await get_account(client, h, cash["id"]))["current_balance"] == 0
    res = await client.post(f"/api/v1/import-receipts/{r['id']}/cancel", json={"reason": "tra du roi huy"}, headers=h)
    assert res.status_code == 200, res.text
    body = res.json()
    assert body["status"] == "CANCELLED" and body["debt_status"] is None and body["debt_remain_amount"] == 0
    assert (await get_account(client, h, cash["id"]))["current_balance"] == 50_000
    assert float((await get_product(client, h, product["id"]))["stock_quantity"]) == 0.0
    assert (await get_supplier(client, h, supplier["id"]))["current_debt"] == 0
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_m3_wb_02_cancel_replays_cost_from_opening_stock(client: AsyncClient):
    """Ton dau (ADJUST_IN, gia von 0) + 2 phieu: huy phieu sau, gia von tinh lai tu anh chup cua phieu dau."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)
    await simulate_stock_in(product["id"], "5")                      # ton 5, gia von 0
    r1 = await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "5.000", 2_000)]))
    # (5*0 + 10.000) / 10 = 1.000
    assert (await get_product(client, h, product["id"]))["average_cost"] == 1_000
    r2 = await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "5.000", 3_000)]))
    # (10*1.000 + 15.000) / 15 = 1.666,67 -> 1.667
    assert (await get_product(client, h, product["id"]))["average_cost"] == 1_667
    res = await client.post(f"/api/v1/import-receipts/{r2['id']}/cancel", json={"reason": "huy phieu sau"}, headers=h)
    assert res.status_code == 200, res.text
    p = await get_product(client, h, product["id"])
    assert p["average_cost"] == 1_000 and float(p["stock_quantity"]) == 10.0
    assert p["purchase_price"] == 2_000                                # ve gia nhap cua phieu 1
    # huy not phieu 1: gia von ve gia ban dau cua san pham (0), ton ve ton dau 5
    res = await client.post(f"/api/v1/import-receipts/{r1['id']}/cancel", json={"reason": "huy not"}, headers=h)
    assert res.status_code == 200, res.text
    p = await get_product(client, h, product["id"])
    assert p["average_cost"] == 0 and float(p["stock_quantity"]) == 5.0
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_m3_wb_03_manual_price_edit_then_cancel_keeps_price(client: AsyncClient):
    """Gia nhap bi sua tay sau phieu: huy phieu khong khoi phuc gia nhap (M2-R5), gia von van duoc dao."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)
    r = await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "4.000", 10_000)]))
    # san pham con ton: PATCH gia nhap duoc phep
    up = await client.patch(f"/api/v1/products/{product['id']}", json={"purchase_price": 12_345}, headers=h)
    assert up.status_code == 200, up.text
    res = await client.post(f"/api/v1/import-receipts/{r['id']}/cancel", json={"reason": "x"}, headers=h)
    assert res.status_code == 200, res.text
    p = await get_product(client, h, product["id"])
    assert p["purchase_price"] == 12_345 and p["average_cost"] == 0 and float(p["stock_quantity"]) == 0.0
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_m3_wb_04_explicit_nulls_and_blank_values(client: AsyncClient):
    """null tuong minh / khoang trang o schema: batch_code null, SDT null, SDT chi dau cach, PATCH name/phone null."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)
    res = await client.post("/api/v1/import-receipts", headers=h, json=receipt_payload(
        supplier["id"], [{"product_id": product["id"], "quantity": "1.000", "unit_price": 1000,
                          "batch_code": None, "expiry_date": None}]))
    assert res.status_code == 201, res.text
    for phone in (None, "  ", "---"):
        s = await client.post("/api/v1/suppliers", json={"name": f"NCC {uuid.uuid4().hex[:6]}", "phone": phone,
                                                         "email": None}, headers=h)
        assert s.status_code == 201, s.text
        assert s.json()["phone"] is None and s.json()["email"] is None
    upd = await client.patch(f"/api/v1/suppliers/{supplier['id']}",
                             json={"name": None, "phone": None, "email": None}, headers=h)
    assert upd.status_code == 200, upd.text
    assert upd.json()["name"] == supplier["name"]
    # import_time lech mui gio lam tran datetime
    res = await client.post("/api/v1/import-receipts", headers=h, json=receipt_payload(
        supplier["id"], [line(product["id"], "1.000", 1000)], import_time="9999-12-31T23:59:59-05:00"))
    assert res.status_code == 400 and error_code(res) == "VALIDATION_FAILED", res.text
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_m3_wb_05_account_of_other_store_is_not_found(client: AsyncClient):
    """lock_account: tai khoan cua cua hang khac -> 404, khong ghi gi."""
    a = await register_admin(client)
    b = await register_admin(client)
    sup = await create_supplier(client, a["headers"])
    prod = await create_product(client, a["headers"])
    foreign = await create_account(client, b["headers"], opening_balance=10_000)
    res = await client.post("/api/v1/import-receipts", headers=a["headers"], json=receipt_payload(
        sup["id"], [line(prod["id"], "1.000", 1000)], paid_amount=1000, account_id=foreign["id"]))
    assert res.status_code == 404 and error_code(res) == "NOT_FOUND", res.text
    assert float((await get_product(client, a["headers"], prod["id"]))["stock_quantity"]) == 0.0
    assert (await get_account(client, b["headers"], foreign["id"]))["current_balance"] == 10_000
    await assert_invariants(a["store_id"])
    await assert_invariants(b["store_id"])


@pytest.mark.parametrize(
    "balance,allow_negative,amount,raises",
    [
        (100, False, -100, False),   # tra dung bang so du
        (100, False, -101, True),    # thieu 1 dong
        (100, True, -101, False),    # thieu nhung cho phep am
        (100, False, 50, False),     # thu tien (duong) khong bao gio bi chan
        (-5, True, -1, False),       # da am va cho phep am
        (-5, False, 0, False),       # so tien 0
        (0, False, -1, True),        # so du 0
    ],
)
def test_m3_wb_06_ensure_balance_sufficient_mcdc(balance, allow_negative, amount, raises):
    """MC/DC cho `signed < 0 and balance + signed < 0 and not allow_negative` (BR-CASH-01)."""
    acc = Account(id=uuid.uuid4(), store_id=uuid.uuid4(), name="t", account_type="CASH",
                  current_balance=balance, allow_negative=allow_negative)
    if raises:
        with pytest.raises(AppError) as ei:
            ensure_balance_sufficient(acc, amount)
        assert ei.value.code == "ACCOUNT_BALANCE_INSUFFICIENT"
    else:
        ensure_balance_sufficient(acc, amount)


@pytest.mark.asyncio
async def test_m3_wb_07_post_transaction_enforce_flag():
    """post_transaction: enforce_balance=False cho phep ghi am (dung khi dong tai khoan/hoan tien), True thi chan."""
    class _Db:
        def __init__(self):
            self.rows = []

        def add(self, row):
            self.rows.append(row)

        async def flush(self):
            return None

    acc = Account(id=uuid.uuid4(), store_id=uuid.uuid4(), name="t", account_type="CASH",
                  current_balance=10, allow_negative=False)
    db = _Db()
    with pytest.raises(AppError):
        await post_transaction(db, acc, txn_type="IMPORT_PAYMENT", signed_amount=-11)
    assert acc.current_balance == 10 and db.rows == []
    row = await post_transaction(db, acc, txn_type="IMPORT_PAYMENT", signed_amount=-11, enforce_balance=False)
    assert acc.current_balance == -1 and row.balance_after == -1 and len(db.rows) == 1


def test_m3_wb_08_stock_movement_cannot_go_negative_product_or_batch():
    """post_stock_movement: ton san pham am va ton lo am deu bi chan va khong doi so (I-01, I-02)."""
    class _NoDb:
        def add(self, _):
            raise AssertionError("khong duoc ghi")

    store = uuid.uuid4()
    plain = Product(id=uuid.uuid4(), store_id=store, name="Hang", stock_quantity=Decimal("1"), track_expiry=False)
    with pytest.raises(AppError) as ei:
        post_stock_movement(_NoDb(), product=plain, quantity=Decimal("-2"), movement_type="SALE_OUT", unit_cost=0,
                            ref_type=None, ref_id=None, created_by=None)
    assert ei.value.code == "STOCK_INSUFFICIENT" and plain.stock_quantity == Decimal("1")
    milk = Product(id=uuid.uuid4(), store_id=store, name="Sua", stock_quantity=Decimal("10"), track_expiry=True)
    batch = InventoryBatch(id=uuid.uuid4(), store_id=store, product_id=milk.id, batch_code="L1", quantity=Decimal("1"))
    with pytest.raises(AppError) as ei:
        post_stock_movement(_NoDb(), product=milk, quantity=Decimal("-2"), movement_type="SALE_OUT", unit_cost=0,
                            ref_type=None, ref_id=None, created_by=None, batch=batch)
    assert ei.value.code == "STOCK_INSUFFICIENT" and batch.quantity == Decimal("1") and milk.stock_quantity == Decimal("10")


@pytest.mark.asyncio
async def test_m3_wb_09_unique_violation_race_paths(client: AsyncClient, monkeypatch):
    """Nhanh IntegrityError cua create_receipt: (a) hai request cung id dua nhau -> tra phieu da co (200);
    (b) khong tim thay phieu sau khi trung khoa -> 409 STATE_CONFLICT."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)
    payload = receipt_payload(supplier["id"], [line(product["id"], "2.000", 1000)])
    first = await client.post("/api/v1/import-receipts", json=payload, headers=h)
    assert first.status_code == 201

    class _Orig(Exception):
        sqlstate = "23505"

    class _OtherOrig(Exception):
        sqlstate = "23503"

    real_find = ImportReceiptService._find_replay
    calls = {"n": 0}

    async def fake_find(db, store_id, receipt_id, request_hash):
        calls["n"] += 1
        return None if calls["n"] == 1 else await real_find(db, store_id, receipt_id, request_hash)

    async def boom(*args, **kwargs):
        raise IntegrityError("INSERT", {}, _Orig())

    monkeypatch.setattr(ImportReceiptService, "_find_replay", staticmethod(fake_find))
    monkeypatch.setattr(ImportReceiptService, "_create", staticmethod(boom))
    res = await client.post("/api/v1/import-receipts", json=payload, headers=h)       # (a)
    assert res.status_code == 200 and res.json()["id"] == payload["id"], res.text

    async def find_none(*args, **kwargs):
        return None

    monkeypatch.setattr(ImportReceiptService, "_find_replay", staticmethod(find_none))
    res = await client.post("/api/v1/import-receipts", json=payload, headers=h)       # (b)
    assert res.status_code == 409 and error_code(res) == "STATE_CONFLICT", res.text

    async def boom_fk(*args, **kwargs):
        raise IntegrityError("INSERT", {}, _OtherOrig())

    monkeypatch.setattr(ImportReceiptService, "_create", staticmethod(boom_fk))        # (c) loi khoa ngoai khong phai trung khoa
    with pytest.raises(IntegrityError):
        await client.post("/api/v1/import-receipts", json=payload, headers=h)
    monkeypatch.undo()
    assert float((await get_product(client, h, product["id"]))["stock_quantity"]) == 2.0
    await assert_invariants(admin["store_id"])
