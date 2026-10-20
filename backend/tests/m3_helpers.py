"""
Helper cho test Module M3 (nhà cung cấp, phiếu nhập kho).

- Dữ liệu nghiệp vụ được tạo qua API; mỗi test dùng một cửa hàng riêng (đăng ký ADMIN mới).
- Client của conftest đã bóc envelope: thành công → `res.json()` là `data`;
  lỗi → `{"detail", "code", "details"}`.
- Các nghiệp vụ chưa có API (bán hàng M5, trả nợ M7) được giả lập trực tiếp trên DB
  bằng đúng helper ghi sổ của hệ thống để giữ nguyên bất biến.
"""
from __future__ import annotations

import random
import uuid
from contextlib import asynccontextmanager
from datetime import date, timedelta
from decimal import Decimal
from typing import Optional

from httpx import AsyncClient, Response
from sqlalchemy import select, text
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker, create_async_engine
from sqlalchemy.pool import NullPool

from app.core.config import settings
from app.core.ids import new_uuid7
from app.db.models.debt import SupplierDebt
from app.db.models.inventory import Supplier
from app.db.models.product import Product, InventoryBatch
from app.services.ledger import post_stock_movement
from tests.helpers import ready_staff, register_store


def unique_code(prefix: str) -> str:
    return f"{prefix}_{uuid.uuid4().hex[:8].upper()}"


def future_date(days: int = 180) -> str:
    return (date.today() + timedelta(days=days)).isoformat()


def error_code(res: Response) -> Optional[str]:
    return res.json().get("code")


def error_details(res: Response) -> dict:
    return res.json().get("details") or {}


# ==========================================
# TẠO DỮ LIỆU QUA API
# ==========================================
async def register_admin(client: AsyncClient) -> dict:
    owner = await register_store(client, label="m3_admin")
    return {"headers": owner["headers"], "store_id": owner["store_id"], "user_id": owner["user"]["id"]}


async def create_staff(client: AsyncClient, admin_headers: dict, role: str = "STAFF",
                       grant: Optional[list[str]] = None, revoke: Optional[list[str]] = None) -> dict:
    """Nhân viên đã đổi mật khẩu lần đầu; ủy quyền đặt ngay khi tạo (đổi quyền sau đó buộc đăng nhập lại)."""
    extra = {}
    if grant or revoke:
        extra["permissions"] = {"grant": grant or [], "revoke": revoke or []}
    staff = await ready_staff(client, admin_headers, role=role, label=f"m3_{role.lower()}", **extra)
    return {"headers": staff["headers"], "user_id": staff["id"]}


async def create_account(
    client: AsyncClient,
    admin_headers: dict,
    *,
    opening_balance: int = 0,
    account_type: str = "CASH",
    allow_negative: bool = False,
) -> dict:
    payload = {
        "name": unique_code(f"Quỹ {account_type}"),
        "account_type": account_type,
        "opening_balance": opening_balance,
        "allow_negative": allow_negative,
    }
    if account_type == "BANK":
        payload.update(bank_code="MB", account_number=f"{random.randint(10**11, 10**12 - 1)}")
    res = await client.post("/api/v1/accounts", json=payload, headers=admin_headers)
    assert res.status_code == 201, res.text
    return res.json()


async def get_account(client: AsyncClient, headers: dict, account_id: str) -> dict:
    res = await client.get(f"/api/v1/accounts/{account_id}", headers=headers)
    assert res.status_code == 200, res.text
    return res.json()


async def create_supplier(client: AsyncClient, headers: dict, **fields) -> dict:
    payload = {"name": unique_code("NCC"), **fields}
    res = await client.post("/api/v1/suppliers", json=payload, headers=headers)
    assert res.status_code == 201, res.text
    return res.json()


async def get_supplier(client: AsyncClient, headers: dict, supplier_id: int) -> dict:
    res = await client.get(f"/api/v1/suppliers/{supplier_id}", headers=headers)
    assert res.status_code == 200, res.text
    return res.json()


async def create_product(
    client: AsyncClient,
    headers: dict,
    *,
    name: Optional[str] = None,
    selling_price: int = 20000,
    track_expiry: bool = False,
    product_type: str = "GOODS",
) -> dict:
    payload = {
        "sku": unique_code("SKU"),
        "name": name or unique_code("Hàng"),
        "selling_price": selling_price,
        "track_expiry": track_expiry,
        "product_type": product_type,
    }
    res = await client.post("/api/v1/products", json=payload, headers=headers)
    assert res.status_code == 201, res.text
    return res.json()


async def get_product(client: AsyncClient, headers: dict, product_id: str) -> dict:
    res = await client.get(f"/api/v1/products/{product_id}", headers=headers)
    assert res.status_code == 200, res.text
    return res.json()


def line(
    product_id: str,
    quantity: str,
    unit_price: int,
    batch_code: Optional[str] = None,
    expiry_date: Optional[str] = None,
) -> dict:
    item = {"product_id": product_id, "quantity": quantity, "unit_price": unit_price}
    if batch_code is not None:
        item["batch_code"] = batch_code
    if expiry_date is not None:
        item["expiry_date"] = expiry_date
    return item


def receipt_payload(
    supplier_id: int,
    lines: list[dict],
    *,
    paid_amount: int = 0,
    account_id: Optional[str] = None,
    receipt_id: Optional[str] = None,
    **extra,
) -> dict:
    payload = {
        "id": receipt_id or str(new_uuid7()),
        "supplier_id": supplier_id,
        "lines": lines,
        "paid_amount": paid_amount,
    }
    if account_id is not None:
        payload["account_id"] = account_id
    payload.update(extra)
    return payload


async def create_receipt(client: AsyncClient, headers: dict, payload: dict) -> dict:
    res = await client.post("/api/v1/import-receipts", json=payload, headers=headers)
    assert res.status_code == 201, res.text
    return res.json()


# ==========================================
# TRUY CẬP DB TRỰC TIẾP (giả lập M5, M7 và kiểm tra bất biến)
# ==========================================
@asynccontextmanager
async def db_session():
    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    factory = async_sessionmaker(bind=engine, class_=AsyncSession, expire_on_commit=False)
    try:
        async with factory() as session:
            yield session
    finally:
        await engine.dispose()


async def simulate_sale_out(product_id: str, quantity: str, batch_id: Optional[str] = None) -> None:
    """Giả lập một lần bán hàng (M5 chưa làm): ghi SALE_OUT qua helper sổ kho."""
    async with db_session() as db:
        product = await db.scalar(
            select(Product).where(Product.id == uuid.UUID(product_id)).with_for_update()
        )
        batch = None
        if batch_id is not None:
            batch = await db.scalar(
                select(InventoryBatch).where(InventoryBatch.id == uuid.UUID(batch_id)).with_for_update()
            )
        post_stock_movement(
            db,
            product=product,
            quantity=-Decimal(quantity),
            movement_type="SALE_OUT",
            unit_cost=product.average_cost,
            ref_type="INVOICE",
            ref_id=uuid.uuid4(),
            created_by=None,
            batch=batch,
        )
        await db.commit()


async def simulate_stock_in(product_id: str, quantity: str) -> None:
    """Giả lập tăng tồn ngoài phiếu nhập (điều chỉnh kho chưa có API): ghi ADJUST_IN qua helper sổ kho."""
    async with db_session() as db:
        product = await db.scalar(select(Product).where(Product.id == uuid.UUID(product_id)).with_for_update())
        post_stock_movement(
            db,
            product=product,
            quantity=Decimal(quantity),
            movement_type="ADJUST_IN",
            unit_cost=0,
            ref_type="STOCK_ADJUSTMENT",
            ref_id=uuid.uuid4(),
            created_by=None,
        )
        await db.commit()


async def simulate_debt_payment(debt_id: str, amount: int) -> None:
    """Giả lập một đợt trả nợ NCC (M7 chưa làm), giữ nguyên I-07. Khóa NCC rồi mới tới khoản nợ như hủy phiếu."""
    async with db_session() as db:
        supplier_id = await db.scalar(select(SupplierDebt.supplier_id).where(SupplierDebt.id == uuid.UUID(debt_id)))
        supplier = await db.scalar(select(Supplier).where(Supplier.id == supplier_id).with_for_update())
        debt = await db.scalar(
            select(SupplierDebt).where(SupplierDebt.id == uuid.UUID(debt_id)).with_for_update()
        )
        debt.paid_amount += amount
        debt.remain_amount -= amount
        debt.status = "PAID" if debt.remain_amount == 0 else "PARTIAL"
        supplier.current_debt -= amount
        await db.commit()


async def fetch_rows(sql: str, **params) -> list:
    async with db_session() as db:
        return list((await db.execute(text(sql), params)).all())


async def assert_invariants(store_id: str) -> None:
    """Kiểm tra I-01, I-02, I-05, I-07 trên toàn bộ dữ liệu của một cửa hàng."""
    store_id = uuid.UUID(str(store_id))
    # I-01: tồn = Σ sổ kho, và dòng sổ kho cuối có balance_after = tồn
    i01 = await fetch_rows(
        """
        SELECT p.id, p.stock_quantity, COALESCE(SUM(m.quantity), 0) AS ledger
        FROM products p LEFT JOIN stock_movements m ON m.product_id = p.id
        WHERE p.store_id = :store_id
        GROUP BY p.id, p.stock_quantity
        HAVING p.stock_quantity <> COALESCE(SUM(m.quantity), 0)
        """,
        store_id=store_id,
    )
    assert not i01, f"I-01 violated: {i01}"
    last_balance = await fetch_rows(
        """
        SELECT p.id, p.stock_quantity, last.balance_after
        FROM products p
        JOIN LATERAL (
            SELECT m.balance_after FROM stock_movements m
            WHERE m.product_id = p.id
            ORDER BY m.seq DESC
            LIMIT 1
        ) last ON TRUE
        WHERE p.store_id = :store_id AND last.balance_after <> p.stock_quantity
        """,
        store_id=store_id,
    )
    assert not last_balance, f"I-01 balance_after violated: {last_balance}"

    # I-02: hàng có hạn dùng: Σ lô = tồn
    i02 = await fetch_rows(
        """
        SELECT p.id, p.stock_quantity, COALESCE(SUM(b.quantity), 0) AS batches
        FROM products p LEFT JOIN inventory_batches b ON b.product_id = p.id
        WHERE p.store_id = :store_id AND p.track_expiry
        GROUP BY p.id, p.stock_quantity
        HAVING p.stock_quantity <> COALESCE(SUM(b.quantity), 0)
        """,
        store_id=store_id,
    )
    assert not i02, f"I-02 violated: {i02}"

    # I-05: số dư = Σ sổ cái; không âm trừ khi cho phép
    i05 = await fetch_rows(
        """
        SELECT a.id, a.current_balance, COALESCE(SUM(t.signed_amount), 0) AS ledger
        FROM accounts a LEFT JOIN account_transactions t ON t.account_id = a.id
        WHERE a.store_id = :store_id
        GROUP BY a.id, a.current_balance, a.allow_negative
        HAVING a.current_balance <> COALESCE(SUM(t.signed_amount), 0)
            OR (a.current_balance < 0 AND NOT a.allow_negative)
        """,
        store_id=store_id,
    )
    assert not i05, f"I-05 violated: {i05}"

    # I-07: nợ NCC = Σ còn nợ các khoản UNPAID/PARTIAL; phiếu: debt = total - paid
    i07 = await fetch_rows(
        """
        SELECT s.id, s.current_debt, COALESCE(SUM(d.remain_amount)
            FILTER (WHERE d.status IN ('UNPAID', 'PARTIAL')), 0) AS open_debt
        FROM suppliers s LEFT JOIN supplier_debts d ON d.supplier_id = s.id
        WHERE s.store_id = :store_id
        GROUP BY s.id, s.current_debt
        HAVING s.current_debt <> COALESCE(SUM(d.remain_amount) FILTER (WHERE d.status IN ('UNPAID', 'PARTIAL')), 0)
        """,
        store_id=store_id,
    )
    assert not i07, f"I-07 violated: {i07}"
    receipts = await fetch_rows(
        """
        SELECT r.id FROM import_receipts r
        LEFT JOIN supplier_debts d ON d.import_receipt_id = r.id
        WHERE r.store_id = :store_id
          AND (r.debt_amount <> r.total_amount - r.paid_amount
               OR (r.debt_amount > 0 AND d.id IS NULL)
               OR (r.debt_amount = 0 AND d.id IS NOT NULL))
        """,
        store_id=store_id,
    )
    assert not receipts, f"I-07 receipt/debt mismatch: {receipts}"
