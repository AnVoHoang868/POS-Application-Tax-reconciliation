"""Helper cho test M5 (bán hàng & thanh toán). Dữ liệu dựng qua API; tồn đầu kỳ ghi bằng helper sổ kho."""
from __future__ import annotations

import uuid
from datetime import date, timedelta
from typing import Optional

from httpx import AsyncClient, Response

from app.core.ids import new_uuid7
from tests.m3_helpers import (
    assert_invariants, create_account, create_receipt, create_staff, create_supplier, fetch_rows, line,
    receipt_payload, register_admin, simulate_stock_in, unique_code,
)

API = "/api/v1/pos"


async def new_shop(client: AsyncClient, *, cash_opening: int = 0, with_staff: bool = True) -> dict:
    """Cửa hàng mới: ADMIN, một quỹ tiền mặt, một tài khoản ngân hàng có thông tin QR, và một STAFF."""
    admin = await register_admin(client)
    shop = {
        "admin": admin["headers"], "store_id": admin["store_id"], "admin_id": admin["user_id"],
        "cash": await create_account(client, admin["headers"], opening_balance=cash_opening),
        "bank": await create_account(client, admin["headers"], account_type="BANK"),
    }
    if with_staff:
        staff = await create_staff(client, admin["headers"], role="STAFF")
        shop["staff"], shop["staff_id"] = staff["headers"], staff["user_id"]
    return shop


async def make_product(client: AsyncClient, headers: dict, *, price: int = 100_000, stock: Optional[str] = "10",
                       **fields) -> dict:
    payload = {"sku": unique_code("SKU"), "name": unique_code("Hàng"), "selling_price": price, **fields}
    res = await client.post("/api/v1/products", json=payload, headers=headers)
    assert res.status_code == 201, res.text
    product = res.json()
    if stock is not None and payload.get("product_type", "GOODS") == "GOODS" and not payload.get("track_expiry"):
        await simulate_stock_in(product["id"], stock)
    return product


async def make_combo(client: AsyncClient, headers: dict, price: int, components: list[tuple[dict, str]]) -> dict:
    combo = await make_product(client, headers, price=price, product_type="COMBO", stock=None)
    res = await client.put(f"/api/v1/products/{combo['id']}/combo", headers=headers, json={
        "components": [{"product_id": p["id"], "quantity": q} for p, q in components]})
    assert res.status_code == 200, res.text
    return combo


async def make_batched_product(client: AsyncClient, headers: dict, batches: list[tuple[str, str, int]], *,
                               price: int = 50_000) -> dict:
    """Hàng có hạn dùng, nhập qua phiếu nhập. `batches`: (mã lô, số lượng, số ngày còn hạn)."""
    product = await make_product(client, headers, price=price, track_expiry=True, stock=None)
    supplier = await create_supplier(client, headers)
    lines = [line(product["id"], qty, 10_000, code, (date.today() + timedelta(days=days)).isoformat())
             for code, qty, days in batches]
    await create_receipt(client, headers, receipt_payload(supplier["id"], lines))
    return product


def item(product: dict, quantity: str = "1", **extra) -> dict:
    return {"product_id": product["id"], "quantity": quantity, **extra}


def pay(method: str, account: dict, amount: int, tendered: Optional[int] = None) -> dict:
    body = {"id": str(new_uuid7()), "method": method, "account_id": account["id"], "amount": amount}
    if tendered is not None:
        body["tendered_amount"] = tendered
    return body


def checkout_body(items: list[dict], payments: list[dict], **extra) -> dict:
    return {"id": str(new_uuid7()), "items": items, "payments": payments, **extra}


async def checkout(client: AsyncClient, headers: dict, body: dict) -> Response:
    return await client.post(f"{API}/checkout", json=body, headers=headers)


async def sell(client: AsyncClient, headers: dict, items: list[dict], payments: list[dict], **extra) -> dict:
    """Chốt đơn thành công (201) và trả hóa đơn."""
    res = await checkout(client, headers, checkout_body(items, payments, **extra))
    assert res.status_code == 201, res.text
    return res.json()


async def get_invoice(client: AsyncClient, headers: dict, invoice_id: str) -> dict:
    res = await client.get(f"{API}/invoices/{invoice_id}", headers=headers)
    assert res.status_code == 200, res.text
    return res.json()


async def balance_of(client: AsyncClient, headers: dict, account: dict) -> int:
    res = await client.get(f"/api/v1/accounts/{account['id']}", headers=headers)
    assert res.status_code == 200, res.text
    return res.json()["current_balance"]


async def stock_of(client: AsyncClient, headers: dict, product: dict) -> str:
    res = await client.get(f"/api/v1/products/{product['id']}", headers=headers)
    assert res.status_code == 200, res.text
    return res.json()["stock_quantity"]


def code_of(res: Response) -> Optional[str]:
    return res.json().get("code")


async def assert_pos_invariants(store_id: str) -> None:
    """I-01, I-02, I-05 và các bất biến hóa đơn: I-06, I-10, I-14."""
    await assert_invariants(store_id)
    sid = uuid.UUID(str(store_id))
    i06 = await fetch_rows(
        """
        SELECT i.id FROM invoices i
        WHERE i.store_id = :s AND i.status = 'COMPLETED' AND (
            i.payment_amount <> i.total_amount - i.discount_amount
            OR i.paid_amount <> i.payment_amount
            OR i.payment_amount <> COALESCE((SELECT SUM(p.payment_amount) FROM invoice_payments p
                                             WHERE p.invoice_id = i.id AND p.status = 'CONFIRMED'), 0))
        """, s=sid)
    assert not i06, f"I-06 violated: {i06}"
    i10 = await fetch_rows(
        """
        SELECT i.id FROM invoices i
        WHERE i.store_id = :s AND i.status <> 'CANCELLED'
          AND i.payment_amount <> COALESCE((SELECT SUM(d.amount) FROM invoice_details d WHERE d.invoice_id = i.id
                                            AND d.line_type IN ('NORMAL', 'COMBO_CHILD')), 0)
        """, s=sid)
    assert not i10, f"I-10 (revenue lines) violated: {i10}"
    i10_combo = await fetch_rows(
        """
        SELECT parent.id FROM invoice_details parent
        JOIN invoices i ON i.id = parent.invoice_id
        WHERE i.store_id = :s AND parent.line_type = 'COMBO_PARENT'
          AND parent.amount <> (SELECT COALESCE(SUM(c.amount), 0) FROM invoice_details c
                                WHERE c.parent_detail_id = parent.id)
        """, s=sid)
    assert not i10_combo, f"I-10 (combo) violated: {i10_combo}"
    pending_overdue = await fetch_rows(
        "SELECT id FROM invoices WHERE store_id = :s AND status = 'PENDING_PAYMENT' AND pending_expires_at IS NULL",
        s=sid)
    assert not pending_overdue, "Hóa đơn chờ thanh toán phải có hạn chờ"
