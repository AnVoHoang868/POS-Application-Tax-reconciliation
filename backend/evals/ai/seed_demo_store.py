"""Fill one EMPTY store with realistic data for testing the AI assistant end to end (M13 Module 3).

Everything goes through the real API as the logged-in ADMIN (accounts, suppliers, credit purchases with batches,
sales, a return, a pending invoice), so stock, cost, debts and balances are computed by the app itself. Then a few
invoices are moved to yesterday and last month (direct SQL, the API always stamps "now") so period questions have
answers. Refuses to run on a store that already has products.

Run from backend/ with the backend up (make up):
    /home/anvo/POSTAX/.venv/bin/python -m evals.ai.seed_demo_store EMAIL PASSWORD [API_BASE]
"""
from __future__ import annotations

import asyncio
import sys
import uuid
from datetime import date, datetime, time, timedelta
from zoneinfo import ZoneInfo

import httpx
from sqlalchemy import text
from sqlalchemy.ext.asyncio import create_async_engine
from sqlalchemy.pool import NullPool

from app.core.config import settings
from app.core.ids import new_uuid7

VN = ZoneInfo("Asia/Ho_Chi_Minh")

# name, selling price, min stock, tracks expiry
PRODUCTS = [
    ("Nước suối Lavie 500ml", 6_000, 24, False),
    ("Mì Hảo Hảo tôm chua cay", 4_500, 30, False),
    ("Sữa tươi Vinamilk 180ml", 8_000, 24, True),
    ("Cà phê lon Highlands", 15_000, 12, False),
    ("Bánh mì sandwich", 15_000, 10, True),
    ("Nước ngọt Coca-Cola 330ml", 10_000, 24, False),
]
# supplier, due in days (negative = overdue), lines: (product, qty, unit cost, batch, expires in days)
RECEIPTS = [
    ("Công ty TNHH Phân phối Minh Long", -10, [("Nước suối Lavie 500ml", 48, 4_000, None, None),
                                               ("Mì Hảo Hảo tôm chua cay", 60, 3_200, None, None),
                                               ("Cà phê lon Highlands", 24, 11_000, None, None)]),
    ("Đại lý nước giải khát Sông Hàn", 20, [("Nước ngọt Coca-Cola 330ml", 48, 7_500, None, None),
                                            ("Sữa tươi Vinamilk 180ml", 30, 6_000, "L-SUA1", 5),
                                            ("Bánh mì sandwich", 12, 11_000, "L-BM1", 2)]),
]
# day: 0 today, 1 yesterday, "last_month"; items: (product, qty)
SALES = [
    (0, [("Nước suối Lavie 500ml", 6), ("Mì Hảo Hảo tôm chua cay", 10)]),
    (0, [("Cà phê lon Highlands", 6), ("Bánh mì sandwich", 2)]),
    (0, [("Nước ngọt Coca-Cola 330ml", 12), ("Sữa tươi Vinamilk 180ml", 6)]),
    (1, [("Nước ngọt Coca-Cola 330ml", 10), ("Nước suối Lavie 500ml", 12)]),
    (1, [("Cà phê lon Highlands", 4), ("Mì Hảo Hảo tôm chua cay", 20)]),
    ("last_month", [("Nước ngọt Coca-Cola 330ml", 8), ("Cà phê lon Highlands", 4)]),
    ("last_month", [("Nước suối Lavie 500ml", 6), ("Mì Hảo Hảo tôm chua cay", 6)]),
]


def ok(res: httpx.Response) -> dict:
    body = res.json()
    if res.status_code >= 400 or not body.get("success"):
        raise SystemExit(f"{res.request.method} {res.request.url.path} failed: {res.status_code} {body}")
    return body["data"]


def sale_date(day: int | str, today: date) -> date:
    if day == "last_month":
        return (today.replace(day=1) - timedelta(days=1)).replace(day=10)
    return today - timedelta(days=day)


async def main(email: str, password: str, api: str) -> None:
    async with httpx.AsyncClient(base_url=f"{api}/api/v1", timeout=30) as c:
        token = ok(await c.post("/auth/login", json={"email": email, "password": password}))["access_token"]
        c.headers["Authorization"] = f"Bearer {token}"
        if ok(await c.get("/products", params={"limit": 1}))["total"]:
            raise SystemExit("This store already has products; run the script on an empty store only.")

        existing = {a["name"]: a for a in ok(await c.get("/accounts"))}  # reuse on a rerun after a failed attempt
        cash = existing.get("Tiền mặt tại quầy") or ok(await c.post("/accounts", json={
            "name": "Tiền mặt tại quầy", "account_type": "CASH", "opening_balance": 2_000_000}))
        bank = existing.get("Ngân hàng MB") or ok(await c.post("/accounts", json={
            "name": "Ngân hàng MB", "account_type": "BANK", "bank_code": "MB", "opening_balance": 15_000_000,
            "account_number": str(uuid.uuid4().int)[:12]}))  # bank numbers are unique across all stores
        products = {}
        for i, (name, price, min_stock, expiry) in enumerate(PRODUCTS, 1):
            products[name] = ok(await c.post("/products", json={
                "sku": f"DEMO-{i:02d}-{uuid.uuid4().hex[:4]}", "name": name, "selling_price": price,
                "min_stock_alert": min_stock, "track_expiry": expiry}))

        today = datetime.now(VN).date()
        receipts = []
        for supplier_name, due_days, lines in RECEIPTS:
            supplier = ok(await c.post("/suppliers", json={"name": supplier_name}))
            items = []
            for name, qty, cost, batch, expires in lines:
                line = {"product_id": products[name]["id"], "quantity": str(qty), "unit_price": cost}
                if batch:
                    line.update(batch_code=batch, expiry_date=(today + timedelta(days=expires)).isoformat())
                items.append(line)
            receipt = ok(await c.post("/import-receipts", json={"id": str(new_uuid7()), "supplier_id": supplier["id"],
                                                                "lines": items, "paid_amount": 0}))
            receipts.append((receipt["id"], today + timedelta(days=due_days)))

        invoices = []
        for day, lines in SALES:
            amount = sum(products[n]["selling_price"] * q for n, q in lines)
            inv = ok(await c.post("/pos/checkout", json={
                "id": str(new_uuid7()), "items": [{"product_id": products[n]["id"], "quantity": str(q)} for n, q in lines],
                "payments": [{"id": str(new_uuid7()), "method": "CASH", "account_id": cash["id"], "amount": amount}]}))
            invoices.append((day, inv))

        first = invoices[0][1]  # customer brings back 2 bottles of water from today's first sale
        ok(await c.post("/returns", json={"id": str(new_uuid7()), "invoice_id": first["id"], "refund_method": "CASH",
                                          "account_id": cash["id"], "lines": [{"invoice_detail_id": first["lines"][0]["id"],
                                                                              "quantity": "2", "restock": True}]}))
        pending = ok(await c.post("/pos/checkout", json={
            "id": str(new_uuid7()), "items": [{"product_id": products["Mì Hảo Hảo tôm chua cay"]["id"], "quantity": "2"}],
            "payments": [{"id": str(new_uuid7()), "method": "CASH", "account_id": cash["id"], "amount": 4_000},
                         {"id": str(new_uuid7()), "method": "VIETQR", "account_id": bank["id"], "amount": 5_000}]}))
        assert pending["status"] == "PENDING_PAYMENT", pending["status"]

    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    async with engine.begin() as db:
        for day, inv in invoices:
            if day == 0:
                continue
            at = datetime.combine(sale_date(day, today), time(10, 0), VN)
            await db.execute(text("UPDATE invoices SET completed_at = :at, created_time = :at WHERE id = :id"),
                             {"at": at, "id": uuid.UUID(inv["id"])})
        for receipt_id, due in receipts:
            await db.execute(text("UPDATE supplier_debts SET due_date = :d WHERE import_receipt_id = :r"),
                             {"d": due, "r": uuid.UUID(receipt_id)})
    await engine.dispose()

    print(f"Seeded store of {email}: {len(PRODUCTS)} products, 2 suppliers on credit, {len(SALES)} sales "
          f"(3 today, 2 yesterday, 2 last month), 1 return, 1 pending invoice.")
    print("Try asking: 'Doanh thu hôm nay?', 'Doanh thu hôm qua?', 'Doanh thu tháng trước?', 'Món nào bán chạy tháng này?',"
          " 'Hàng nào sắp hết?', 'Còn nợ nhà cung cấp bao nhiêu?', 'Số dư các tài khoản?', 'Có hóa đơn nào chờ thanh toán?'")

if __name__ == "__main__":
    if len(sys.argv) < 3:
        raise SystemExit(__doc__)
    asyncio.run(main(sys.argv[1], sys.argv[2], sys.argv[3] if len(sys.argv) > 3 else "http://localhost:8002"))
