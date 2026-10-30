"""
Module M3: lập phiếu nhập kho (TC-M3-08 .. TC-M3-17, TC-M3-23, phần khóa sản phẩm của TC-M3-03).
"""
import asyncio
import uuid
from datetime import date, datetime, timedelta, timezone
from decimal import Decimal

import pytest
from httpx import AsyncClient
from sqlalchemy import select, text

from app.core.ids import new_uuid7
from app.core.limits import MAX_MONEY_VND, MAX_QUANTITY, MAX_STOCK_QUANTITY, MAX_UNIT_PRICE_VND
from app.db.models.product import Product, ProductImage
from app.services.ledger import post_stock_movement
from tests.m3_helpers import (
    register_admin,
    create_staff,
    create_account,
    get_account,
    create_supplier,
    get_supplier,
    create_product,
    get_product,
    receipt_payload,
    simulate_stock_in,
    create_receipt,
    line,
    future_date,
    fetch_rows,
    db_session,
    error_code,
    assert_invariants,
)


async def _ledger(client: AsyncClient, headers: dict, account_id: str) -> list:
    res = await client.get(f"/api/v1/accounts/{account_id}/transactions", headers=headers)
    assert res.status_code == 200
    return res.json()["items"]


async def _movements(client: AsyncClient, headers: dict, product_id: str) -> list:
    res = await client.get(f"/api/v1/products/{product_id}/stock-movements", headers=headers)
    assert res.status_code == 200
    return res.json()["items"]


@pytest.mark.asyncio
async def test_full_payment_from_cash(client: AsyncClient):
    """TC-M3-08: nhập 10 Redbull × 10.000, trả đủ 100.000 từ két."""
    admin = await register_admin(client)
    h = admin["headers"]
    cash = await create_account(client, h, opening_balance=500_000)
    supplier = await create_supplier(client, h)
    redbull = await create_product(client, h, name="Redbull 250ml")

    receipt = await create_receipt(
        client,
        h,
        receipt_payload(
            supplier["id"], [line(redbull["id"], "10.000", 10_000)], paid_amount=100_000, account_id=cash["id"]
        ),
    )
    assert receipt["receipt_code"] == "PN000001"
    assert (receipt["total_amount"], receipt["paid_amount"], receipt["debt_amount"]) == (100_000, 100_000, 0)
    assert receipt["supplier_debt_id"] is None
    assert receipt["status"] == "COMPLETED"

    product = await get_product(client, h, redbull["id"])
    assert float(product["stock_quantity"]) == 10.0
    assert (await get_account(client, h, cash["id"]))["current_balance"] == 400_000
    assert (await get_supplier(client, h, supplier["id"]))["current_debt"] == 0

    movements = await _movements(client, h, redbull["id"])
    assert [(m["movement_type"], float(m["quantity"]), m["ref_type"], m["ref_id"]) for m in movements] == [
        ("IMPORT_IN", 10.0, "IMPORT_RECEIPT", receipt["id"])
    ]
    payment = [t for t in await _ledger(client, h, cash["id"]) if t["txn_type"] == "IMPORT_PAYMENT"]
    assert len(payment) == 1
    assert (payment[0]["signed_amount"], payment[0]["balance_after"], payment[0]["ref_id"]) == (
        -100_000, 400_000, receipt["id"],
    )
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_partial_payment_creates_one_debt(client: AsyncClient):
    """TC-M3-09 (roadmap AC1): tổng 10tr, trả ngay 4tr từ két có 5tr."""
    admin = await register_admin(client)
    h = admin["headers"]
    cash = await create_account(client, h, opening_balance=5_000_000)
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)

    receipt = await create_receipt(
        client,
        h,
        receipt_payload(
            supplier["id"],
            [line(product["id"], "100.000", 100_000)],
            paid_amount=4_000_000,
            account_id=cash["id"],
            due_date=future_date(30),
        ),
    )
    assert (receipt["total_amount"], receipt["paid_amount"], receipt["debt_amount"]) == (
        10_000_000, 4_000_000, 6_000_000,
    )
    assert (await get_account(client, h, cash["id"]))["current_balance"] == 1_000_000
    assert float((await get_product(client, h, product["id"]))["stock_quantity"]) == 100.0

    detail = (await client.get(f"/api/v1/import-receipts/{receipt['id']}", headers=h)).json()
    assert detail["debt"]["id"] == receipt["supplier_debt_id"]
    assert (detail["debt"]["total_amount"], detail["debt"]["remain_amount"], detail["debt"]["status"]) == (
        6_000_000, 6_000_000, "UNPAID",
    )
    assert detail["debt"]["due_date"] == future_date(30)
    assert [(l["line_no"], l["amount"]) for l in detail["lines"]] == [(1, 10_000_000)]

    supplier_detail = await get_supplier(client, h, supplier["id"])
    assert supplier_detail["current_debt"] == 6_000_000
    assert len(supplier_detail["open_debts"]) == 1
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_moving_average_cost(client: AsyncClient):
    """TC-M3-10 (roadmap AC2): tồn 10 @80.000, nhập 10 @100.000 → giá vốn 90.000."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)

    await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "10.000", 80_000)]))
    after_first = await get_product(client, h, product["id"])
    assert (after_first["average_cost"], after_first["purchase_price"]) == (80_000, 80_000)

    await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "10.000", 100_000)]))
    after_second = await get_product(client, h, product["id"])
    assert after_second["average_cost"] == 90_000
    assert after_second["purchase_price"] == 100_000
    assert float(after_second["stock_quantity"]) == 20.0

    latest = (await _movements(client, h, product["id"]))[0]
    assert (latest["unit_cost"], float(latest["balance_after"])) == (100_000, 20.0)
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_same_product_twice_in_one_receipt(client: AsyncClient):
    """TC-M3-11: giá vốn áp theo thứ tự dòng; ảnh chụp prev_* đúng cho từng dòng."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)

    receipt = await create_receipt(
        client,
        h,
        receipt_payload(
            supplier["id"],
            [line(product["id"], "5.000", 100_000), line(product["id"], "5.000", 120_000)],
        ),
    )
    assert receipt["total_amount"] == 1_100_000
    after = await get_product(client, h, product["id"])
    assert after["average_cost"] == 110_000
    assert after["purchase_price"] == 120_000

    snapshots = await fetch_rows(
        "SELECT line_no, prev_average_cost, prev_purchase_price FROM import_receipt_details "
        "WHERE import_receipt_id = :rid ORDER BY line_no",
        rid=uuid.UUID(receipt["id"]),
    )
    assert [tuple(r) for r in snapshots] == [(1, 0, 0), (2, 100_000, 100_000)]

    balances = sorted(float(m["balance_after"]) for m in await _movements(client, h, product["id"]))
    assert balances == [5.0, 10.0]
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_rounding_of_fractional_quantity(client: AsyncClient):
    """Thành tiền = round_half_up(số lượng × đơn giá) về đồng."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h, name="Gạo (kg)")

    receipt = await create_receipt(
        client, h, receipt_payload(supplier["id"], [line(product["id"], "1.255", 15_001)])
    )
    # 1.255 × 15.001 = 18826.255 → 18826
    assert receipt["total_amount"] == 18_826
    assert receipt["debt_amount"] == 18_826


@pytest.mark.asyncio
async def test_batches_and_expiry(client: AsyncClient):
    """TC-M3-12 (roadmap AC3): lô và hạn dùng cho hàng track_expiry."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    milk = await create_product(client, h, name="Sữa tươi thùng", track_expiry=True)
    expiry = future_date(150)

    missing = await client.post(
        "/api/v1/import-receipts",
        json=receipt_payload(supplier["id"], [line(milk["id"], "10.000", 300_000)]),
        headers=h,
    )
    assert missing.status_code == 422
    assert error_code(missing) == "IMPORT_BATCH_REQUIRED"
    assert missing.json()["details"]["line_no"] == 1

    past = await client.post(
        "/api/v1/import-receipts",
        json=receipt_payload(
            supplier["id"],
            [line(milk["id"], "10.000", 300_000, "L00", (date.today() - timedelta(days=2)).isoformat())],
        ),
        headers=h,
    )
    assert error_code(past) == "IMPORT_BATCH_REQUIRED"

    await create_receipt(
        client, h, receipt_payload(supplier["id"], [line(milk["id"], "10.000", 300_000, "L01", expiry)])
    )
    await create_receipt(
        client, h, receipt_payload(supplier["id"], [line(milk["id"], "5.000", 300_000, "L01", expiry)])
    )
    batches = (await client.get(f"/api/v1/products/{milk['id']}/batches", headers=h)).json()
    assert [(b["batch_code"], b["expiry_date"], float(b["quantity"])) for b in batches] == [("L01", expiry, 15.0)]

    mismatch = await client.post(
        "/api/v1/import-receipts",
        json=receipt_payload(supplier["id"], [line(milk["id"], "1.000", 300_000, "L01", future_date(200))]),
        headers=h,
    )
    assert mismatch.status_code == 422
    assert error_code(mismatch) == "IMPORT_BATCH_EXPIRY_MISMATCH"
    assert mismatch.json()["details"] == {
        "line_no": 1, "product_id": milk["id"], "batch_code": "L01", "existing_expiry_date": expiry,
    }

    same_receipt_mismatch = await client.post(
        "/api/v1/import-receipts",
        json=receipt_payload(
            supplier["id"],
            [
                line(milk["id"], "1.000", 300_000, "L02", future_date(100)),
                line(milk["id"], "1.000", 300_000, "L02", future_date(101)),
            ],
        ),
        headers=h,
    )
    assert error_code(same_receipt_mismatch) == "IMPORT_BATCH_EXPIRY_MISMATCH"
    assert same_receipt_mismatch.json()["detail"] == "Các dòng cùng số lô phải có cùng hạn dùng."
    assert same_receipt_mismatch.json()["details"] == {"line_no": 2, "product_id": milk["id"], "batch_code": "L02"}

    # Hai lô khác nhau trong một phiếu
    await create_receipt(
        client,
        h,
        receipt_payload(
            supplier["id"],
            [
                line(milk["id"], "2.000", 300_000, "L02", future_date(100)),
                line(milk["id"], "3.000", 300_000, "L03", future_date(60)),
            ],
        ),
    )
    batches = (await client.get(f"/api/v1/products/{milk['id']}/batches", headers=h)).json()
    assert [(b["batch_code"], float(b["quantity"])) for b in batches] == [("L03", 3.0), ("L02", 2.0), ("L01", 15.0)]
    assert float((await get_product(client, h, milk["id"]))["stock_quantity"]) == 20.0
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_only_goods_can_be_imported(client: AsyncClient):
    """TC-M3-13: dịch vụ, combo, sản phẩm đã xóa hoặc không tồn tại → IMPORT_LINE_INVALID_PRODUCT."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    goods = await create_product(client, h)
    service = await create_product(client, h, product_type="SERVICE")
    combo = await create_product(client, h, product_type="COMBO")
    deleted = await create_product(client, h)
    assert (await client.delete(f"/api/v1/products/{deleted['id']}", headers=h)).status_code == 204

    for bad_id in (service["id"], combo["id"], deleted["id"], str(uuid.uuid4())):
        res = await client.post(
            "/api/v1/import-receipts",
            json=receipt_payload(supplier["id"], [line(goods["id"], "1.000", 1_000), line(bad_id, "1.000", 1_000)]),
            headers=h,
        )
        assert res.status_code == 422
        assert error_code(res) == "IMPORT_LINE_INVALID_PRODUCT"
        assert res.json()["details"] == {"line_no": 2, "product_id": bad_id}

    # Không có gì được ghi
    assert float((await get_product(client, h, goods["id"]))["stock_quantity"]) == 0.0


@pytest.mark.asyncio
async def test_payment_rules(client: AsyncClient):
    """TC-M3-14 (roadmap AC4): ràng buộc tiền trả ngay, tài khoản chi, số dư."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)
    cash = await create_account(client, h, opening_balance=2_000_000)
    lines = [line(product["id"], "100.000", 100_000)]  # tổng 10.000.000

    exceeds = await client.post(
        "/api/v1/import-receipts",
        json=receipt_payload(supplier["id"], lines, paid_amount=10_000_001, account_id=cash["id"]),
        headers=h,
    )
    assert exceeds.status_code == 422
    assert error_code(exceeds) == "IMPORT_PAID_EXCEEDS_TOTAL"

    no_account = await client.post(
        "/api/v1/import-receipts", json=receipt_payload(supplier["id"], lines, paid_amount=1_000), headers=h
    )
    assert error_code(no_account) == "IMPORT_ACCOUNT_REQUIRED"

    insufficient = await client.post(
        "/api/v1/import-receipts",
        json=receipt_payload(supplier["id"], lines, paid_amount=10_000_000, account_id=cash["id"]),
        headers=h,
    )
    assert insufficient.status_code == 422
    assert error_code(insufficient) == "ACCOUNT_BALANCE_INSUFFICIENT"
    # Không lộ số dư cho người lập phiếu (có thể là STAFF không được xem tài khoản)
    assert insufficient.json()["details"] == {"account_id": cash["id"], "required": 10_000_000}

    # Nhiều lỗi cùng lúc: lỗi số dư vẫn báo trước lỗi hạn trả nợ
    both = await client.post(
        "/api/v1/import-receipts",
        json=receipt_payload(
            supplier["id"], lines, paid_amount=5_000_000, account_id=cash["id"],
            due_date=(date.today() - timedelta(days=5)).isoformat(),
        ),
        headers=h,
    )
    assert both.status_code == 422
    assert error_code(both) == "ACCOUNT_BALANCE_INSUFFICIENT"
    assert both.json()["details"] == {"account_id": cash["id"], "required": 5_000_000}

    # Bị từ chối thì không ghi gì: tồn, két, nợ, phiếu đều như cũ
    assert float((await get_product(client, h, product["id"]))["stock_quantity"]) == 0.0
    assert (await get_account(client, h, cash["id"]))["current_balance"] == 2_000_000
    assert (await get_supplier(client, h, supplier["id"]))["current_debt"] == 0
    assert (await client.get("/api/v1/import-receipts", headers=h)).json()["total"] == 0

    # Tài khoản BANK cho phép âm
    bank = await create_account(client, h, account_type="BANK", allow_negative=True)
    ok = await client.post(
        "/api/v1/import-receipts",
        json=receipt_payload(supplier["id"], lines, paid_amount=1_000_000, account_id=bank["id"]),
        headers=h,
    )
    assert ok.status_code == 201
    assert (await get_account(client, h, bank["id"]))["current_balance"] == -1_000_000

    # Tài khoản ngừng hoạt động
    await client.patch(f"/api/v1/accounts/{cash['id']}", json={"status": "INACTIVE"}, headers=h)
    inactive = await client.post(
        "/api/v1/import-receipts",
        json=receipt_payload(supplier["id"], lines, paid_amount=1_000, account_id=cash["id"]),
        headers=h,
    )
    assert error_code(inactive) == "ACCOUNT_CLOSED"  # cùng mã với chuyển tiền M1

    # Hạn trả nợ trước ngày nhập
    bad_due = await client.post(
        "/api/v1/import-receipts",
        json=receipt_payload(supplier["id"], lines, due_date=(date.today() - timedelta(days=5)).isoformat()),
        headers=h,
    )
    assert bad_due.status_code == 400
    assert error_code(bad_due) == "VALIDATION_FAILED"
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_import_time_rules(client: AsyncClient):
    """TC-M3-15: ngày chứng từ không ở tương lai, không lùi quá 30 ngày; sổ kho ghi theo lúc lưu."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)
    lines = [line(product["id"], "1.000", 1_000)]
    now = datetime.now(timezone.utc)

    for when in (now + timedelta(days=1), now - timedelta(days=31)):
        res = await client.post(
            "/api/v1/import-receipts",
            json=receipt_payload(supplier["id"], lines, import_time=when.isoformat()),
            headers=h,
        )
        assert res.status_code == 422
        assert error_code(res) == "IMPORT_TIME_INVALID"

    naive = await client.post(
        "/api/v1/import-receipts",
        json=receipt_payload(supplier["id"], lines, import_time="2026-10-01T08:00:00"),
        headers=h,
    )
    assert naive.status_code == 400
    assert error_code(naive) == "VALIDATION_FAILED"

    backdated = now - timedelta(days=3)
    receipt = await create_receipt(
        client, h, receipt_payload(supplier["id"], lines, import_time=backdated.isoformat())
    )
    assert datetime.fromisoformat(receipt["import_time"]) == backdated
    movement = (await _movements(client, h, product["id"]))[0]
    assert datetime.fromisoformat(movement["occurred_at"]) > now - timedelta(minutes=5)


@pytest.mark.asyncio
async def test_idempotent_resubmission(client: AsyncClient):
    """TC-M3-16 (roadmap AC6): cùng id cùng nội dung → 200 phiếu cũ; khác nội dung → 409."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)
    payload = receipt_payload(supplier["id"], [line(product["id"], "10.000", 10_000)])

    first = await client.post("/api/v1/import-receipts", json=payload, headers=h)
    assert first.status_code == 201
    # Gửi lại với số lượng viết khác dạng nhưng cùng giá trị → vẫn là cùng nội dung
    retry = await client.post(
        "/api/v1/import-receipts",
        json={**payload, "lines": [line(product["id"], "10", 10_000)]},
        headers=h,
    )
    assert retry.status_code == 200
    assert retry.json()["receipt_code"] == first.json()["receipt_code"]
    assert float((await get_product(client, h, product["id"]))["stock_quantity"]) == 10.0
    assert (await get_supplier(client, h, supplier["id"]))["current_debt"] == 100_000

    changed = await client.post("/api/v1/import-receipts", json={**payload, "note": "khác"}, headers=h)
    assert changed.status_code == 409
    assert error_code(changed) == "DUPLICATE_REQUEST"

    # Cùng id ở cửa hàng khác
    other = await register_admin(client)
    other_supplier = await create_supplier(client, other["headers"])
    other_product = await create_product(client, other["headers"])
    foreign = await client.post(
        "/api/v1/import-receipts",
        json=receipt_payload(
            other_supplier["id"], [line(other_product["id"], "1.000", 1_000)], receipt_id=payload["id"]
        ),
        headers=other["headers"],
    )
    assert foreign.status_code == 409
    assert error_code(foreign) == "DUPLICATE_REQUEST"
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_concurrent_submissions(client: AsyncClient):
    """TC-M3-17: gửi đồng thời không trùng mã phiếu; cùng id gửi đồng thời chỉ nhập một lần."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)

    different = await asyncio.gather(*[
        client.post(
            "/api/v1/import-receipts",
            json=receipt_payload(supplier["id"], [line(product["id"], "10.000", 10_000)]),
            headers=h,
        )
        for _ in range(3)
    ])
    assert [r.status_code for r in different] == [201, 201, 201]
    assert sorted(r.json()["receipt_code"] for r in different) == ["PN000001", "PN000002", "PN000003"]

    same = receipt_payload(supplier["id"], [line(product["id"], "5.000", 10_000)])
    duplicated = await asyncio.gather(*[client.post("/api/v1/import-receipts", json=same, headers=h) for _ in range(2)])
    assert sorted(r.status_code for r in duplicated) == [200, 201]
    assert duplicated[0].json()["receipt_code"] == duplicated[1].json()["receipt_code"] == "PN000004"

    assert float((await get_product(client, h, product["id"]))["stock_quantity"]) == 35.0
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_list_and_filters(client: AsyncClient):
    admin = await register_admin(client)
    h = admin["headers"]
    supplier_a = await create_supplier(client, h)
    supplier_b = await create_supplier(client, h)
    product = await create_product(client, h)
    now = datetime.now(timezone.utc)

    r1 = await create_receipt(
        client, h,
        receipt_payload(supplier_a["id"], [line(product["id"], "1.000", 1_000)],
                        import_time=(now - timedelta(days=10)).isoformat()),
    )
    r2 = await create_receipt(client, h, receipt_payload(supplier_b["id"], [line(product["id"], "1.000", 1_000)]))
    await client.post(f"/api/v1/import-receipts/{r2['id']}/cancel", json={"reason": "Nhầm"}, headers=h)

    all_items = (await client.get("/api/v1/import-receipts", headers=h)).json()
    assert [r["id"] for r in all_items["items"]] == [r2["id"], r1["id"]]  # mới nhất trước

    by_supplier = (await client.get(f"/api/v1/import-receipts?supplier_id={supplier_a['id']}", headers=h)).json()
    assert [r["id"] for r in by_supplier["items"]] == [r1["id"]]
    cancelled = (await client.get("/api/v1/import-receipts?status=CANCELLED", headers=h)).json()
    assert [r["id"] for r in cancelled["items"]] == [r2["id"]]
    old_day = (now - timedelta(days=10)).astimezone(timezone(timedelta(hours=7))).date().isoformat()
    by_day = (await client.get(f"/api/v1/import-receipts?from={old_day}&to={old_day}", headers=h)).json()
    assert [r["id"] for r in by_day["items"]] == [r1["id"]]
    by_code = (await client.get(f"/api/v1/import-receipts?q={r2['receipt_code']}", headers=h)).json()
    assert [r["id"] for r in by_code["items"]] == [r2["id"]]


@pytest.mark.asyncio
async def test_import_permissions(client: AsyncClient):
    """TC-M3-23 (roadmap AC7): STAFF mặc định bị chặn; được ủy quyền thì lập được; debt.pay chỉ xem."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)
    staff = await create_staff(client, h)
    payload = receipt_payload(supplier["id"], [line(product["id"], "1.000", 1_000)])

    denied = await client.post("/api/v1/import-receipts", json=payload, headers=staff["headers"])
    assert denied.status_code == 403
    assert error_code(denied) == "PERMISSION_DENIED"
    assert (await client.get("/api/v1/import-receipts", headers=staff["headers"])).status_code == 403

    delegated = await create_staff(client, h, grant=["import.create"])
    allowed = await client.post("/api/v1/import-receipts", json=payload, headers=delegated["headers"])
    assert allowed.status_code == 201

    payer = await create_staff(client, h, role="MANAGER", revoke=["import.create"])
    assert (await client.get("/api/v1/import-receipts", headers=payer["headers"])).status_code == 200
    assert (await client.get(f"/api/v1/import-receipts/{allowed.json()['id']}", headers=payer["headers"])).status_code == 200
    payer_create = await client.post(
        "/api/v1/import-receipts",
        json=receipt_payload(supplier["id"], [line(product["id"], "1.000", 1_000)]),
        headers=payer["headers"],
    )
    assert payer_create.status_code == 403
    payer_cancel = await client.post(
        f"/api/v1/import-receipts/{allowed.json()['id']}/cancel", json={"reason": "x"}, headers=payer["headers"]
    )
    assert payer_cancel.status_code == 403


@pytest.mark.asyncio
async def test_product_locks_after_stock_exists(client: AsyncClient):
    """TC-M3-03 (phần khóa): không đổi loại sản phẩm đã có sổ kho; không bật hạn dùng khi còn tồn."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)
    await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "3.000", 5_000)]))

    type_change = await client.patch(f"/api/v1/products/{product['id']}", json={"product_type": "SERVICE"}, headers=h)
    assert type_change.status_code == 409
    assert error_code(type_change) == "PRODUCT_TYPE_LOCKED"

    expiry_on = await client.patch(f"/api/v1/products/{product['id']}", json={"track_expiry": True}, headers=h)
    assert expiry_on.status_code == 409
    assert error_code(expiry_on) == "STATE_CONFLICT"

    # Sửa giá nhập tham khảo không đổi giá vốn bình quân (M2-R5)
    price_edit = await client.patch(f"/api/v1/products/{product['id']}", json={"purchase_price": 9_999}, headers=h)
    assert price_edit.status_code == 200
    assert (price_edit.json()["purchase_price"], price_edit.json()["average_cost"]) == (9_999, 5_000)


@pytest.mark.asyncio
async def test_value_limits(client: AsyncClient):
    """Giá trị vượt giới hạn cột (BIGINT, NUMERIC(18,3)) → 400 VALIDATION_FAILED, không ghi gì, không bao giờ 500."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)
    other = await create_product(client, h)
    cash = await create_account(client, h, opening_balance=1_000_000)

    async def post(lines: list[dict], **extra):
        return await client.post(
            "/api/v1/import-receipts", json=receipt_payload(supplier["id"], lines, **extra), headers=h
        )

    # Một trường vượt giới hạn của chính nó → lỗi schema
    schema_cases = [
        # Đơn giá giới hạn như giá nhập của API sản phẩm, để PATCH /products sau đó không bị từ chối
        (await post([line(product["id"], "1.000", MAX_UNIT_PRICE_VND + 1)]), "lines.0.unit_price"),
        (await post([line(product["id"], "1.000", 10**20)]), "lines.0.unit_price"),  # vượt cả BIGINT
        (await post([line(product["id"], f"{MAX_QUANTITY + 1}", 1)]), "lines.0.quantity"),
        (
            await post([line(product["id"], "1.000", 1_000)], paid_amount=MAX_MONEY_VND + 1, account_id=cash["id"]),
            "paid_amount",
        ),
    ]
    for res, field in schema_cases:
        assert res.status_code == 400, res.text
        assert error_code(res) == "VALIDATION_FAILED"
        assert [f["field"] for f in res.json()["details"]["fields"]] == [field]

    # Từng trường trong giới hạn nhưng thành tiền một dòng / tổng phiếu vượt
    over_line = await post([line(product["id"], "1.000", 1_000), line(other["id"], "1000.000", MAX_UNIT_PRICE_VND)])
    assert over_line.status_code == 400, over_line.text
    assert error_code(over_line) == "VALIDATION_FAILED"
    assert over_line.json()["details"]["line_no"] == 2
    assert [f["field"] for f in over_line.json()["details"]["fields"]] == ["lines.1.quantity", "lines.1.unit_price"]

    over_total = await post([line(product["id"], "100.000", MAX_MONEY_VND // 100), line(other["id"], "1.000", 1)])
    assert over_total.status_code == 400, over_total.text
    assert error_code(over_total) == "VALIDATION_FAILED"
    assert over_total.json()["details"]["total_amount"] == MAX_MONEY_VND + 1
    assert [f["field"] for f in over_total.json()["details"]["fields"]] == ["lines"]

    # Không ghi gì
    assert (await client.get("/api/v1/import-receipts", headers=h)).json()["total"] == 0
    for p in (product, other):
        assert float((await get_product(client, h, p["id"]))["stock_quantity"]) == 0.0
    assert (await get_account(client, h, cash["id"]))["current_balance"] == 1_000_000
    assert (await get_supplier(client, h, supplier["id"]))["current_debt"] == 0

    # Đúng bằng giới hạn thì vẫn ghi được
    at_limit = await create_receipt(
        client, h, receipt_payload(supplier["id"], [line(product["id"], "100.000", MAX_MONEY_VND // 100)])
    )
    assert (at_limit["total_amount"], at_limit["debt_amount"]) == (MAX_MONEY_VND, MAX_MONEY_VND)
    # Form sửa sản phẩm luôn gửi lại purchase_price: giá ghi từ phiếu phải hợp lệ với API sản phẩm
    imported = await get_product(client, h, product["id"])
    edit = await client.patch(
        f"/api/v1/products/{product['id']}",
        json={"name": "Đổi tên", "purchase_price": imported["purchase_price"]},
        headers=h,
    )
    assert edit.status_code == 200, edit.text
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_stock_cannot_exceed_column_range(client: AsyncClient):
    """Tồn sau nhập vượt NUMERIC(18,3) → 400 VALIDATION_FAILED trước khi ghi; vừa đúng giới hạn thì được."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)
    await simulate_stock_in(product["id"], f"{MAX_STOCK_QUANTITY - 1000:.3f}")

    # Hai dòng cùng sản phẩm cộng lại vượt 0,001
    res = await client.post(
        "/api/v1/import-receipts",
        json=receipt_payload(supplier["id"], [line(product["id"], "600.000", 1), line(product["id"], "400.001", 1)]),
        headers=h,
    )
    assert res.status_code == 400, res.text
    assert error_code(res) == "VALIDATION_FAILED"
    assert res.json()["details"]["product_id"] == product["id"]
    assert [f["field"] for f in res.json()["details"]["fields"]] == ["lines.0.quantity", "lines.1.quantity"]
    assert (await client.get("/api/v1/import-receipts", headers=h)).json()["total"] == 0
    assert Decimal((await get_product(client, h, product["id"]))["stock_quantity"]) == MAX_STOCK_QUANTITY - 1000

    await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "1000.000", 1)]))
    assert Decimal((await get_product(client, h, product["id"]))["stock_quantity"]) == MAX_STOCK_QUANTITY
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_update_product_waits_for_concurrent_stock_posting(client: AsyncClient):
    """Sửa sản phẩm khóa dòng, nên thấy tồn do giao dịch nhập kho đồng thời vừa ghi (không chen ngang)."""
    admin = await register_admin(client)
    h = admin["headers"]
    product = await create_product(client, h)

    async with db_session() as db:
        # Giao dịch nhập kho đang chạy: đã khóa sản phẩm và ghi sổ, chưa commit
        locked = await db.scalar(
            select(Product).where(Product.id == uuid.UUID(product["id"])).with_for_update()
        )
        post_stock_movement(
            db,
            product=locked,
            quantity=Decimal("5.000"),
            movement_type="IMPORT_IN",
            unit_cost=1_000,
            ref_type="IMPORT_RECEIPT",
            ref_id=uuid.uuid4(),
            created_by=None,
        )
        await db.flush()
        holder_pid = await db.scalar(text("SELECT pg_backend_pid()"))

        patch = asyncio.create_task(
            client.patch(f"/api/v1/products/{product['id']}", json={"track_expiry": True}, headers=h)
        )
        # Chờ tới khi PATCH thật sự bị giao dịch này chặn (pg_locks là dữ liệu sống), không dùng sleep cố định
        blocked = 0
        for _ in range(200):
            blocked = await db.scalar(
                text("SELECT count(*) FROM pg_locks WHERE NOT granted AND :pid = ANY(pg_blocking_pids(pid))"),
                {"pid": holder_pid},
            )
            if blocked or patch.done():
                break
            await asyncio.sleep(0.05)
        assert not patch.done(), "PATCH phải chờ khóa dòng sản phẩm"
        assert blocked, "PATCH chưa chạm tới khóa dòng sản phẩm sau 10 giây"
        await db.commit()

    res = await asyncio.wait_for(patch, timeout=10)
    # Sau khi chờ, PATCH thấy tồn 5 nên bị chặn, thay vì bật hạn dùng trên tồn không có lô
    assert res.status_code == 409, res.text
    assert error_code(res) == "STATE_CONFLICT"
    final = await get_product(client, h, product["id"])
    assert (final["track_expiry"], Decimal(str(final["stock_quantity"]))) == (False, Decimal("5"))

    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_concurrent_duplicate_pay_now_is_replayed(client: AsyncClient):
    """
    Bấm "Lưu" nhiều lần với phiếu trả ngay: request sau chờ khóa của request trước rồi nhận lại phiếu đã ghi
    (HTTP 200), không bị báo thiếu số dư (khiến người dùng nhập lại phiếu mới, nhân đôi tồn / nợ / tiền chi).
    """
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)
    cash = await create_account(client, h, opening_balance=5_000_000)

    same = receipt_payload(
        supplier["id"], [line(product["id"], "10.000", 400_000)], paid_amount=4_000_000, account_id=cash["id"]
    )
    results = await asyncio.gather(*[client.post("/api/v1/import-receipts", json=same, headers=h) for _ in range(3)])
    assert sorted(r.status_code for r in results) == [200, 200, 201], [r.text for r in results]
    assert {r.json()["id"] for r in results} == {same["id"]}

    assert float((await get_product(client, h, product["id"]))["stock_quantity"]) == 10.0
    assert (await get_account(client, h, cash["id"]))["current_balance"] == 1_000_000
    assert (await client.get("/api/v1/import-receipts", headers=h)).json()["total"] == 1
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_product_create_replay_after_import(client: AsyncClient):
    """Phiếu nhập ghi đè giá nhập, nhưng gửi lại đúng request tạo sản phẩm (mất phản hồi) vẫn là 200."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    body = {"id": str(new_uuid7()), "sku": "SKU_REPLAY_" + uuid.uuid4().hex[:6], "name": "Sữa chua",
            "selling_price": 12_000, "purchase_price": 0}
    first = await client.post("/api/v1/products", json=body, headers=h)
    assert first.status_code == 201, first.text
    await create_receipt(client, h, receipt_payload(supplier["id"], [line(body["id"], "10.000", 8_000)]))
    assert (await get_product(client, h, body["id"]))["purchase_price"] == 8_000

    replay = await client.post("/api/v1/products", json=body, headers=h)
    assert replay.status_code == 200, replay.text
    assert replay.json()["id"] == body["id"]
    changed = await client.post("/api/v1/products", json={**body, "purchase_price": 5_000}, headers=h)
    assert changed.status_code == 409
    assert error_code(changed) == "DUPLICATE_REQUEST"


@pytest.mark.asyncio
async def test_input_bounds_never_500(client: AsyncClient):
    """Giá trị biên (supplier_id không phải UUID, ngày 0001 / 9999, id không phải UUIDv7, trường lạ) → 400 hoặc 200, không 500."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)
    lines = [line(product["id"], "1.000", 1_000)]

    bad_payloads = [
        (receipt_payload("123", lines), "supplier_id"),
        (receipt_payload(supplier["id"], lines, import_time="0001-01-01T00:00:00+07:00"), "import_time"),
        (receipt_payload(supplier["id"], lines, import_time="9999-12-31T23:59:59-07:00"), "import_time"),
        (receipt_payload(supplier["id"], lines, receipt_id=str(uuid.uuid4())), "id"),
        (receipt_payload(supplier["id"], lines, discount=5), "discount"),
        (receipt_payload(supplier["id"], [{**lines[0], "vat": 10}]), "lines.0.vat"),
    ]
    for payload, field in bad_payloads:
        res = await client.post("/api/v1/import-receipts", json=payload, headers=h)
        assert res.status_code == 400, res.text
        assert error_code(res) == "VALIDATION_FAILED"
        assert [f["field"] for f in res.json()["details"]["fields"]] == [field]

    await create_receipt(client, h, receipt_payload(supplier["id"], lines))
    for params in ({"to": "9999-12-31"}, {"from": "0001-01-01"}, {"from": "0001-01-01", "to": "9999-12-31"}):
        res = await client.get("/api/v1/import-receipts", params=params, headers=h)
        assert res.status_code == 200, res.text
        assert res.json()["total"] == 1
    assert (await client.get("/api/v1/import-receipts", params={"to": "0001-01-01"}, headers=h)).json()["total"] == 0


@pytest.mark.asyncio
async def test_receipt_code_search_treats_wildcards_literally(client: AsyncClient):
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)
    for _ in range(2):
        await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "1.000", 1_000)]))

    async def total(q: str) -> int:
        res = await client.get("/api/v1/import-receipts", params={"q": q}, headers=h)
        assert res.status_code == 200, res.text
        return res.json()["total"]

    assert await total("PN0000") == 2
    assert await total("PN000002") == 1
    assert await total("PN_0") == 0
    assert await total("%") == 0


@pytest.mark.asyncio
async def test_detail_lines_include_primary_product_image(client: AsyncClient):
    """Chi tiết phiếu trả ảnh chính của sản phẩm để app hiển thị thẻ dòng hàng; không có ảnh thì null."""
    admin = await register_admin(client)
    h = admin["headers"]
    cash = await create_account(client, h, opening_balance=5_000_000)
    supplier = await create_supplier(client, h)
    with_image = await create_product(client, h)
    without_image = await create_product(client, h)

    async with db_session() as db:
        db.add(ProductImage(product_id=uuid.UUID(with_image["id"]), image_url="/media/a.jpg", is_primary=False))
        db.add(ProductImage(product_id=uuid.UUID(with_image["id"]), image_url="/media/b.jpg", is_primary=True))
        await db.commit()

    receipt = await create_receipt(
        client,
        h,
        receipt_payload(
            supplier["id"],
            [line(with_image["id"], "1.000", 10_000), line(without_image["id"], "1.000", 10_000)],
            paid_amount=20_000,
            account_id=cash["id"],
        ),
    )
    detail = (await client.get(f"/api/v1/import-receipts/{receipt['id']}", headers=h)).json()
    images = {l["product_id"]: l["image_url"] for l in detail["lines"]}
    assert images[with_image["id"]] == "/media/b.jpg"
    assert images[without_image["id"]] is None
