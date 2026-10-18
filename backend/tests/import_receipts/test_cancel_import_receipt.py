"""
Module M3: hủy phiếu nhập kho theo cách B (TC-M3-18 .. TC-M3-22).
"""
import uuid
from contextlib import contextmanager
from datetime import timedelta
from decimal import Decimal

import pytest
from httpx import AsyncClient
from sqlalchemy import event, select
from sqlalchemy.engine import Engine

from app.core.ids import new_uuid7
from app.db.models.product import InventoryBatch, Product, StockMovement
from app.services.ledger import post_stock_movement, utcnow

from tests.m3_helpers import (
    register_admin,
    create_account,
    get_account,
    create_supplier,
    get_supplier,
    create_product,
    get_product,
    receipt_payload,
    create_receipt,
    line,
    future_date,
    fetch_rows,
    simulate_sale_out,
    simulate_debt_payment,
    db_session,
    error_code,
    error_details,
    assert_invariants,
)


async def _cancel(client: AsyncClient, headers: dict, receipt_id: str, reason: str = "Nhập sai số lượng"):
    return await client.post(
        f"/api/v1/import-receipts/{receipt_id}/cancel", json={"reason": reason}, headers=headers
    )


@contextmanager
def _capture_selects():
    """Ghi lại các câu SELECT gửi tới DB trong khối (mọi engine của tiến trình test)."""
    statements: list[str] = []

    def _listen(conn, cursor, statement, parameters, context, executemany):
        if statement.lstrip().upper().startswith("SELECT"):
            statements.append(statement)

    event.listen(Engine, "before_cursor_execute", _listen)
    try:
        yield statements
    finally:
        event.remove(Engine, "before_cursor_execute", _listen)


def _count(statements: list[str], table: str) -> int:
    return sum(1 for s in statements if table in s)


@pytest.mark.asyncio
async def test_cancel_restores_everything(client: AsyncClient):
    """
    TC-M3-18 (roadmap AC5, ví dụ 1 mục 4.7): hủy phiếu chưa bán, chưa trả nợ đưa tồn, lô, giá vốn,
    giá nhập, két và nợ NCC về đúng như trước phiếu.
    """
    admin = await register_admin(client)
    h = admin["headers"]
    cash = await create_account(client, h, opening_balance=5_800_000)
    supplier = await create_supplier(client, h)
    mouse = await create_product(client, h, name="Chuột G102")
    milk = await create_product(client, h, name="Sữa thùng", track_expiry=True)
    expiry = future_date(150)

    # Trước phiếu: chuột tồn 10, giá vốn 80.000 (trả đủ 800.000 → két còn 5.000.000)
    await create_receipt(
        client, h,
        receipt_payload(supplier["id"], [line(mouse["id"], "10.000", 80_000)], paid_amount=800_000, account_id=cash["id"]),
    )
    before_mouse = await get_product(client, h, mouse["id"])
    before_milk = await get_product(client, h, milk["id"])

    receipt = await create_receipt(
        client, h,
        receipt_payload(
            supplier["id"],
            [line(mouse["id"], "10.000", 100_000), line(milk["id"], "30.000", 300_000, "L01", expiry)],
            paid_amount=4_000_000,
            account_id=cash["id"],
        ),
    )
    assert receipt["total_amount"] == 10_000_000
    assert (await get_product(client, h, mouse["id"]))["average_cost"] == 90_000
    assert (await get_account(client, h, cash["id"]))["current_balance"] == 1_000_000
    assert (await get_supplier(client, h, supplier["id"]))["current_debt"] == 6_000_000

    res = await _cancel(client, h, receipt["id"])
    assert res.status_code == 200
    body = res.json()
    assert body["status"] == "CANCELLED"
    assert body["cancel_reason"] == "Nhập sai số lượng"
    assert body["cancelled_by"] == admin["user_id"]
    assert body["cancelled_at"] is not None

    mouse_after = await get_product(client, h, mouse["id"])
    assert float(mouse_after["stock_quantity"]) == 10.0
    assert mouse_after["average_cost"] == before_mouse["average_cost"] == 80_000
    assert mouse_after["purchase_price"] == before_mouse["purchase_price"] == 80_000

    milk_after = await get_product(client, h, milk["id"])
    assert float(milk_after["stock_quantity"]) == 0.0
    assert (milk_after["average_cost"], milk_after["purchase_price"]) == (
        before_milk["average_cost"], before_milk["purchase_price"],
    )
    batches = (await client.get(f"/api/v1/products/{milk['id']}/batches?only_available=false", headers=h)).json()
    assert [(b["batch_code"], float(b["quantity"])) for b in batches] == [("L01", 0.0)]

    assert (await get_account(client, h, cash["id"]))["current_balance"] == 5_000_000
    supplier_after = await get_supplier(client, h, supplier["id"])
    assert supplier_after["current_debt"] == 0
    assert supplier_after["open_debts"] == []

    detail = (await client.get(f"/api/v1/import-receipts/{receipt['id']}", headers=h)).json()
    assert detail["debt"]["status"] == "CANCELLED"
    assert detail["debt"]["remain_amount"] == 6_000_000  # số liệu nợ giữ nguyên, chỉ đổi trạng thái

    # Sổ kho, sổ cái chỉ ghi thêm dòng đối ứng
    cancel_moves = await fetch_rows(
        "SELECT product_id, quantity FROM stock_movements WHERE ref_id = :rid AND movement_type = 'IMPORT_CANCEL_OUT'",
        rid=uuid.UUID(receipt["id"]),
    )
    assert sorted(float(q) for _, q in cancel_moves) == [-30.0, -10.0]
    refunds = await fetch_rows(
        "SELECT signed_amount FROM account_transactions WHERE ref_id = :rid AND txn_type = 'IMPORT_CANCEL_REFUND'",
        rid=uuid.UUID(receipt["id"]),
    )
    assert [r[0] for r in refunds] == [4_000_000]
    audit = await fetch_rows(
        "SELECT changes_summary FROM audit_logs WHERE target_id = :rid AND action_type = 'CANCEL'",
        rid=receipt["id"],
    )
    assert len(audit) == 1 and "Nhập sai số lượng" in audit[0][0]
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_cancel_with_later_import(client: AsyncClient):
    """TC-M3-19 (ví dụ 2 mục 4.7): hủy phiếu cũ khi đã có phiếu nhập sau, chưa bán."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)

    r1 = await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "10.000", 100_000)]))
    r2 = await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "10.000", 120_000)]))
    assert (await get_product(client, h, product["id"]))["average_cost"] == 110_000

    assert (await _cancel(client, h, r1["id"])).status_code == 200
    after = await get_product(client, h, product["id"])
    assert float(after["stock_quantity"]) == 10.0
    assert after["average_cost"] == 120_000
    assert after["purchase_price"] == 120_000  # PN sau vẫn hiệu lực nên giữ giá nhập gần nhất

    # Hủy nốt phiếu sau: về trạng thái chưa từng nhập
    assert (await _cancel(client, h, r2["id"])).status_code == 200
    final = await get_product(client, h, product["id"])
    assert float(final["stock_quantity"]) == 0.0
    assert (final["average_cost"], final["purchase_price"]) == (0, 0)
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_cancel_latest_restores_previous_purchase_price(client: AsyncClient):
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)

    await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "10.000", 100_000)]))
    r2 = await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "10.000", 120_000)]))

    assert (await _cancel(client, h, r2["id"])).status_code == 200
    after = await get_product(client, h, product["id"])
    assert (after["average_cost"], after["purchase_price"], float(after["stock_quantity"])) == (100_000, 100_000, 10.0)
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_cancel_blocked_when_stock_consumed(client: AsyncClient):
    """
    TC-M3-20: nhập 10, bán 2, nhập thêm 5 (tồn 13 ≥ 10) → phiếu đầu vẫn bị chặn hủy (cách B).
    Phiếu nhập sau lần bán thì vẫn hủy được.
    """
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)

    r1 = await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "10.000", 10_000)]))
    await simulate_sale_out(product["id"], "2.000")
    r2 = await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "5.000", 10_000)]))
    assert float((await get_product(client, h, product["id"]))["stock_quantity"]) == 13.0

    blocked = await _cancel(client, h, r1["id"])
    assert blocked.status_code == 422
    assert error_code(blocked) == "IMPORT_CANNOT_CANCEL"
    assert blocked.json()["details"]["reason"] == "STOCK_CONSUMED"
    assert blocked.json()["details"]["product_ids"] == [product["id"]]

    assert (await _cancel(client, h, r2["id"])).status_code == 200
    assert float((await get_product(client, h, product["id"]))["stock_quantity"]) == 8.0
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_cancel_blocked_when_batch_sold(client: AsyncClient):
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    milk = await create_product(client, h, track_expiry=True)

    receipt = await create_receipt(
        client, h, receipt_payload(supplier["id"], [line(milk["id"], "10.000", 30_000, "L01", future_date(90))])
    )
    batch_id = (await client.get(f"/api/v1/products/{milk['id']}/batches", headers=h)).json()[0]["id"]
    await simulate_sale_out(milk["id"], "1.000", batch_id=batch_id)

    blocked = await _cancel(client, h, receipt["id"])
    assert error_code(blocked) == "IMPORT_CANNOT_CANCEL"
    assert blocked.json()["details"]["reason"] == "STOCK_CONSUMED"
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_cancel_blocked_when_debt_paid(client: AsyncClient):
    """TC-M3-21 (roadmap AC5): khoản nợ đã trả một phần → không hủy được."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)

    receipt = await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "10.000", 10_000)]))
    await simulate_debt_payment(receipt["supplier_debt_id"], 1_000)

    blocked = await _cancel(client, h, receipt["id"])
    assert blocked.status_code == 422
    assert error_code(blocked) == "IMPORT_CANNOT_CANCEL"
    assert blocked.json()["details"]["reason"] == "DEBT_PAID"
    assert float((await get_product(client, h, product["id"]))["stock_quantity"]) == 10.0
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_cancel_state_and_input_rules(client: AsyncClient):
    """TC-M3-22: hủy hai lần, thiếu lý do, phiếu không tồn tại, tài khoản trả ngay đã đóng."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)
    cash = await create_account(client, h, opening_balance=1_000_000)

    receipt = await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "1.000", 1_000)]))

    no_reason = await client.post(f"/api/v1/import-receipts/{receipt['id']}/cancel", json={}, headers=h)
    assert no_reason.status_code == 400
    assert error_code(no_reason) == "VALIDATION_FAILED"
    blank_reason = await _cancel(client, h, receipt["id"], reason="   ")
    assert blank_reason.status_code == 400

    assert (await _cancel(client, h, receipt["id"])).status_code == 200
    twice = await _cancel(client, h, receipt["id"])
    assert twice.status_code == 409
    assert error_code(twice) == "STATE_CONFLICT"

    missing = await _cancel(client, h, str(uuid.uuid4()))
    assert missing.status_code == 404
    assert error_code(missing) == "NOT_FOUND"

    paid = await create_receipt(
        client, h,
        receipt_payload(supplier["id"], [line(product["id"], "1.000", 1_000)], paid_amount=1_000, account_id=cash["id"]),
    )
    # Đưa số dư về 0 rồi đóng tài khoản đã trả tiền cho phiếu
    adjust = await client.post(
        f"/api/v1/accounts/{cash['id']}/adjust",
        json={"id": str(uuid.uuid4()), "actual_balance": 0, "reason": "Rút hết két"},
        headers=h,
    )
    assert adjust.status_code == 201, adjust.text
    close = await client.post(f"/api/v1/accounts/{cash['id']}/close", headers=h)
    assert close.status_code == 200, close.text
    closed = await _cancel(client, h, paid["id"])
    assert closed.status_code == 422
    assert error_code(closed) == "IMPORT_CANNOT_CANCEL"
    assert closed.json()["details"]["reason"] == "ACCOUNT_CLOSED"
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_cancel_chain_skips_cancelled_receipts(client: AsyncClient):
    """
    Hủy lần lượt nhiều phiếu: giá vốn / giá nhập khôi phục bỏ qua ảnh hưởng của các phiếu đã hủy trước đó.
    PN0 nhập 10 @80.000 rồi bán hết; PN1 10 @100.000; PN2 10 @120.000; hủy PN1 rồi PN2 → về trạng thái sau PN0.
    """
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)

    await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "10.000", 80_000)]))
    await simulate_sale_out(product["id"], "10.000")
    r1 = await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "10.000", 100_000)]))
    r2 = await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "10.000", 120_000)]))

    assert (await _cancel(client, h, r1["id"])).status_code == 200
    assert (await _cancel(client, h, r2["id"])).status_code == 200
    after = await get_product(client, h, product["id"])
    assert (float(after["stock_quantity"]), after["average_cost"], after["purchase_price"]) == (0.0, 80_000, 80_000)
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_cancel_keeps_manual_purchase_price_edit(client: AsyncClient):
    """Giá nhập sửa tay giữa hai phiếu (M2-R5) được giữ khi hủy các phiếu."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)

    r1 = await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "10.000", 100_000)]))
    await client.patch(f"/api/v1/products/{product['id']}", json={"purchase_price": 105_000}, headers=h)
    r2 = await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "10.000", 120_000)]))

    assert (await _cancel(client, h, r1["id"])).status_code == 200
    assert (await _cancel(client, h, r2["id"])).status_code == 200
    after = await get_product(client, h, product["id"])
    assert (float(after["stock_quantity"]), after["average_cost"], after["purchase_price"]) == (0.0, 0, 105_000)
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_cancel_keeps_purchase_price_edited_after_receipt(client: AsyncClient):
    """
    Giá nhập sửa tay SAU phiếu (M2-R5) không bị hủy phiếu ghi đè; giá vốn và tồn vẫn đảo đúng.
    Đối chứng: sản phẩm không sửa tay (hai dòng trong phiếu) vẫn khôi phục giá nhập trước phiếu.
    """
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    edited = await create_product(client, h)
    control = await create_product(client, h)

    await create_receipt(client, h, receipt_payload(supplier["id"], [line(control["id"], "10.000", 40_000)]))
    receipt = await create_receipt(
        client, h,
        receipt_payload(
            supplier["id"],
            [
                line(edited["id"], "10.000", 100_000),
                line(control["id"], "5.000", 50_000),
                line(control["id"], "5.000", 60_000),
            ],
        ),
    )
    assert (await get_product(client, h, control["id"]))["purchase_price"] == 60_000
    res = await client.patch(f"/api/v1/products/{edited['id']}", json={"purchase_price": 110_000}, headers=h)
    assert res.status_code == 200, res.text

    assert (await _cancel(client, h, receipt["id"])).status_code == 200
    edited_after = await get_product(client, h, edited["id"])
    assert (float(edited_after["stock_quantity"]), edited_after["average_cost"], edited_after["purchase_price"]) == (
        0.0, 0, 110_000,
    )
    control_after = await get_product(client, h, control["id"])
    assert (float(control_after["stock_quantity"]), control_after["average_cost"], control_after["purchase_price"]) == (
        10.0, 40_000, 40_000,
    )
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_cancel_walk_back_ignores_receipts_cancelled_before(client: AsyncClient):
    """
    Phiếu đã hủy TRƯỚC khi phiếu đang hủy được lập không còn trong ảnh chụp prev_* của nó, nên không được lùi qua.
    PN0 10 @80.000; PN1 10 @100.000 rồi hủy PN1; bán hết; sửa tay giá nhập 100.000; PN2 5 @120.000; hủy PN2
    → giá nhập về 100.000 (giá sửa tay), không phải 80.000.
    """
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)

    await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "10.000", 80_000)]))
    r1 = await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "10.000", 100_000)]))
    assert (await _cancel(client, h, r1["id"])).status_code == 200
    after_r1 = await get_product(client, h, product["id"])
    assert (float(after_r1["stock_quantity"]), after_r1["average_cost"], after_r1["purchase_price"]) == (
        10.0, 80_000, 80_000,
    )

    await simulate_sale_out(product["id"], "10.000")
    res = await client.patch(f"/api/v1/products/{product['id']}", json={"purchase_price": 100_000}, headers=h)
    assert res.status_code == 200, res.text
    r2 = await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "5.000", 120_000)]))
    snapshot = await fetch_rows(
        "SELECT prev_average_cost, prev_purchase_price FROM import_receipt_details WHERE import_receipt_id = :rid",
        rid=uuid.UUID(r2["id"]),
    )
    assert [tuple(r) for r in snapshot] == [(80_000, 100_000)]

    assert (await _cancel(client, h, r2["id"])).status_code == 200
    after = await get_product(client, h, product["id"])
    assert (float(after["stock_quantity"]), after["average_cost"], after["purchase_price"]) == (0.0, 80_000, 100_000)
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_cancel_query_count_does_not_grow_with_products(client: AsyncClient):
    """
    Lập / hủy phiếu không nạp lại dòng hàng chỉ để trả kết quả; số truy vấn sổ kho và dòng phiếu khi hủy
    không tăng theo số sản phẩm của phiếu (kể cả khi phải lùi qua phiếu đã hủy liền trước).
    """
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)

    counts = {}
    for n in (1, 5):
        products = [await create_product(client, h) for _ in range(n)]
        with _capture_selects() as create_selects:
            pn_a = await create_receipt(
                client, h, receipt_payload(supplier["id"], [line(p["id"], "10.000", 100_000) for p in products])
            )
        assert _count(create_selects, "import_receipt_details") == 0
        pn_b = await create_receipt(
            client, h, receipt_payload(supplier["id"], [line(p["id"], "10.000", 120_000) for p in products])
        )

        with _capture_selects() as cancel_a:
            assert (await _cancel(client, h, pn_a["id"])).status_code == 200
        assert _count(cancel_a, "import_receipt_details") == 1  # chỉ đọc dòng để đảo
        # Hủy PN_b: tồn về 0, khôi phục giá nhập, lùi qua PN_a vừa hủy
        with _capture_selects() as cancel_b:
            res = await _cancel(client, h, pn_b["id"])
        assert res.status_code == 200
        assert res.json()["status"] == "CANCELLED"
        counts[n] = tuple(
            _count(statements, table)
            for statements in (cancel_a, cancel_b)
            for table in ("stock_movements", "import_receipt_details")
        )
        for p in products:
            after = await get_product(client, h, p["id"])
            assert (float(after["stock_quantity"]), after["average_cost"], after["purchase_price"]) == (0.0, 0, 0)

    assert counts[5] == counts[1], counts
    await assert_invariants(admin["store_id"])


async def _state(client: AsyncClient, headers: dict, product_id: str) -> tuple:
    p = await get_product(client, headers, product_id)
    return (float(p["stock_quantity"]), p["average_cost"], p["purchase_price"])


@pytest.mark.asyncio
@pytest.mark.parametrize(
    "steps",
    [
        # e1 bị hủy sau khi e2 lập nhưng trước khi X lập: e1 nằm trong ảnh chụp của e2, không nằm trong của X
        ("e1", "e2", "cancel e1", "x", "cancel e2", "cancel x"),
        # e2 bị hủy trước khi X lập (không có trong prev_* của X), e1 bị hủy sau X
        ("e1", "e2", "cancel e2", "x", "cancel e1", "cancel x"),
        # Cả hai bị hủy sau khi X lập
        ("e1", "e2", "x", "cancel e1", "cancel e2", "cancel x"),
    ],
    ids=["e1-cancelled-between-e2-and-x", "e2-cancelled-before-x", "both-cancelled-after-x"],
)
async def test_cancel_chain_of_three_mixed_order(client: AsyncClient, steps: tuple):
    """
    Chuỗi ba phiếu hủy theo thứ tự xen kẽ: hủy hết thì sản phẩm về đúng trạng thái ban đầu (0, 0, 0).
    Mốc so sánh khi lùi qua phiếu đã hủy là thời điểm ghi sổ của ảnh chụp đang giữ, không cố định ở phiếu đang hủy.
    """
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)
    lines = {"e1": ("10.000", 100_000), "e2": ("10.000", 120_000), "x": ("5.000", 150_000)}

    receipts = {}
    for step in steps:
        if step.startswith("cancel "):
            assert (await _cancel(client, h, receipts[step[7:]])).status_code == 200
        else:
            qty, price = lines[step]
            receipts[step] = (
                await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], qty, price)]))
            )["id"]

    assert await _state(client, h, product["id"]) == (0.0, 0, 0)
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_cancel_restores_exact_average_cost_despite_rounding(client: AsyncClient):
    """
    Giá vốn sau khi hủy = đúng giá vốn như chưa từng có phiếu, kể cả khi giá vốn hiện tại đã bị làm tròn
    (tính ngược từ giá đã làm tròn làm sai số bị nhân lên, thậm chí âm rồi bị kẹp về 0).
    """
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)

    # Gõ nhầm số lượng rồi hủy để làm lại: (100.000 + 950.010.000) / 10.001 = 95.001,4998 → 95.001
    typo = await create_product(client, h)
    await create_receipt(client, h, receipt_payload(supplier["id"], [line(typo["id"], "1.000", 100_000)]))
    wrong = await create_receipt(client, h, receipt_payload(supplier["id"], [line(typo["id"], "10000.000", 95_001)]))
    assert (await get_product(client, h, typo["id"]))["average_cost"] == 95_001
    assert (await _cancel(client, h, wrong["id"])).status_code == 200
    assert await _state(client, h, typo["id"]) == (1.0, 100_000, 100_000)

    # Hủy phiếu cũ khi đã có phiếu sau: A 10.000 @10.000, B 1 @4.000 → 9.999,40 → 9.999
    clamp = await create_product(client, h)
    a = await create_receipt(client, h, receipt_payload(supplier["id"], [line(clamp["id"], "10000.000", 10_000)]))
    b = await create_receipt(client, h, receipt_payload(supplier["id"], [line(clamp["id"], "1.000", 4_000)]))
    assert (await get_product(client, h, clamp["id"]))["average_cost"] == 9_999
    assert (await _cancel(client, h, a["id"])).status_code == 200
    assert await _state(client, h, clamp["id"]) == (1.0, 4_000, 4_000)  # trước đây: 0
    assert (await _cancel(client, h, b["id"])).status_code == 200
    assert await _state(client, h, clamp["id"]) == (0.0, 0, 0)
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_cancel_recomputes_cost_through_later_imports(client: AsyncClient):
    """Hủy phiếu giữa: các phiếu sau được tính lại bình quân như chưa từng có phiếu đó."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)
    await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "3.000", 10_000)]))
    middle = await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "7.000", 33_333)]))
    await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "5.000", 20_001)]))

    assert (await _cancel(client, h, middle["id"])).status_code == 200
    # Như chỉ có 3 @10.000 rồi 5 @20.001: (3 × 10.000 + 100.005) / 8 = 16.250,6 → 16.251
    assert await _state(client, h, product["id"]) == (8.0, 16_251, 20_001)
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_cancel_keeps_purchase_price_when_later_import_has_same_price(client: AsyncClient):
    """Giá hiện tại trùng giá phiếu bị hủy nhưng do phiếu sau (còn hiệu lực) để lại → giữ nguyên giá nhập."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)
    r1 = await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "10.000", 100_000)]))
    await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "10.000", 100_000)]))

    assert (await _cancel(client, h, r1["id"])).status_code == 200
    assert await _state(client, h, product["id"]) == (10.0, 100_000, 100_000)
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_redo_after_cancel_with_wrong_expiry(client: AsyncClient):
    """Nhập lô với hạn dùng gõ sai → hủy → nhập lại cùng số lô với hạn dùng đúng (lô rỗng nhận hạn dùng mới)."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    milk = await create_product(client, h, track_expiry=True)
    wrong_expiry, right_expiry = future_date(90), future_date(360)

    wrong = await create_receipt(
        client, h, receipt_payload(supplier["id"], [line(milk["id"], "10.000", 30_000, "L01", wrong_expiry)])
    )
    assert (await _cancel(client, h, wrong["id"])).status_code == 200
    redo = await create_receipt(
        client, h, receipt_payload(supplier["id"], [line(milk["id"], "10.000", 30_000, "L01", right_expiry)])
    )

    batches = (await client.get(f"/api/v1/products/{milk['id']}/batches", headers=h)).json()
    assert [(b["batch_code"], b["expiry_date"], float(b["quantity"])) for b in batches] == [("L01", right_expiry, 10.0)]
    # Dòng của phiếu đã hủy vẫn giữ hạn dùng của chính nó
    old_lines = (await client.get(f"/api/v1/import-receipts/{wrong['id']}", headers=h)).json()["lines"]
    new_lines = (await client.get(f"/api/v1/import-receipts/{redo['id']}", headers=h)).json()["lines"]
    assert (old_lines[0]["expiry_date"], new_lines[0]["expiry_date"]) == (wrong_expiry, right_expiry)
    assert old_lines[0]["batch_id"] == new_lines[0]["batch_id"]

    # Lô còn hàng thì vẫn không đổi hạn dùng được
    mismatch = await client.post(
        "/api/v1/import-receipts",
        json=receipt_payload(supplier["id"], [line(milk["id"], "1.000", 30_000, "L01", wrong_expiry)]),
        headers=h,
    )
    assert error_code(mismatch) == "IMPORT_BATCH_EXPIRY_MISMATCH"
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_cancel_blocked_by_outflow_stamped_before_import(client: AsyncClient):
    """Xuất kho ghi sau phiếu nhập nhưng occurred_at sớm hơn vẫn chặn hủy: thứ tự theo seq, không theo giờ."""
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)
    await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "5.000", 100_000)]))
    later = await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "10.000", 200_000)]))

    async with db_session() as db:
        locked = await db.scalar(select(Product).where(Product.id == uuid.UUID(product["id"])).with_for_update())
        post_stock_movement(
            db, product=locked, quantity=Decimal("-3"), movement_type="SALE_OUT", unit_cost=locked.average_cost,
            ref_type="INVOICE", ref_id=uuid.uuid4(), created_by=None, occurred_at=utcnow() - timedelta(hours=1),
        )
        await db.commit()

    res = await _cancel(client, h, later["id"])
    assert res.status_code == 422, res.text
    assert error_details(res)["reason"] == "STOCK_CONSUMED"
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_cancel_blocked_when_track_expiry_turned_on(client: AsyncClient):
    """
    Dòng nhập không theo lô của sản phẩm nay đã bật hạn dùng: hủy bị chặn thay vì trừ tồn mà không trừ lô (I-02).
    Chỉ xảy ra với dữ liệu cũ có tồn âm: tồn -5 → nhập 5 (tồn 0) → bật hạn dùng → nhập 10 vào lô L01.
    """
    admin = await register_admin(client)
    h = admin["headers"]
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)
    async with db_session() as db:  # dòng sổ kho cũ (trước khi có kiểm tra tồn âm)
        locked = await db.scalar(select(Product).where(Product.id == uuid.UUID(product["id"])).with_for_update())
        locked.stock_quantity = Decimal("-5")
        db.add(StockMovement(
            id=new_uuid7(), store_id=locked.store_id, product_id=locked.id, movement_type="ADJUST_OUT",
            quantity=Decimal("-5"), balance_after=Decimal("-5"), unit_cost=0, ref_type="MIGRATION",
        ))
        await db.commit()

    r1 = await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "5.000", 10_000)]))
    toggle = await client.patch(f"/api/v1/products/{product['id']}", json={"track_expiry": True}, headers=h)
    assert toggle.status_code == 200, toggle.text
    await create_receipt(
        client, h, receipt_payload(supplier["id"], [line(product["id"], "10.000", 10_000, "L01", future_date())])
    )

    res = await _cancel(client, h, r1["id"])
    assert res.status_code == 422, res.text
    assert error_details(res) == {"reason": "TRACK_EXPIRY_CHANGED", "product_ids": [product["id"]]}
    await assert_invariants(admin["store_id"])


def test_stock_movement_rejects_foreign_or_missing_batch():
    """Sổ kho từ chối lô của sản phẩm khác và ghi không theo lô cho hàng có hạn dùng (bảo vệ I-02)."""
    class _NoDb:
        def add(self, _):
            raise AssertionError("không được ghi")

    store_id = uuid.uuid4()
    milk = Product(id=uuid.uuid4(), store_id=store_id, name="Sữa", stock_quantity=Decimal("10"), track_expiry=True)
    other = InventoryBatch(id=uuid.uuid4(), store_id=store_id, product_id=uuid.uuid4(), batch_code="X1",
                           quantity=Decimal("10"))
    for batch in (other, None):
        try:
            post_stock_movement(_NoDb(), product=milk, quantity=Decimal("-1"), movement_type="SALE_OUT",
                                unit_cost=0, ref_type=None, ref_id=None, created_by=None, batch=batch)
        except Exception as exc:  # AppError
            assert getattr(exc, "code", None) == "STOCK_BATCH_INVALID", exc
        else:
            raise AssertionError("phải báo lỗi STOCK_BATCH_INVALID")
    assert (milk.stock_quantity, other.quantity) == (Decimal("10"), Decimal("10"))
