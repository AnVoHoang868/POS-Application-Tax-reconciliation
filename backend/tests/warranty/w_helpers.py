"""Helper test M6. Dữ liệu bán hàng dựng bằng SQL (M6 chỉ đọc) để đặt được ngày bán, hạn bảo hành, trạng thái hóa đơn."""
from __future__ import annotations

import uuid
from datetime import date, datetime, timedelta, timezone
from typing import Optional

from app.core.ids import new_uuid7
from app.services.ledger import VN_TZ
from tests.helpers import db_execute, ready_staff, register_store
from tests.m3_helpers import simulate_stock_in  # noqa: F401
from tests.pos.pos_helpers import make_product  # noqa: F401

API = "/api/v1/warranty"
SEARCH = f"{API}/search"

# Giờ máy chủ được đóng băng ở D = 2026-10-30 10:00 giờ VN (03:00Z)
NOW = datetime(2026, 10, 30, 3, 0, 0, tzinfo=timezone.utc)
TODAY = date(2026, 10, 30)

SENSITIVE_KEY_PARTS = ("cost", "purchase", "average_cost", "stock", "payment", "paid", "account", "balance",
                       "loyalty", "email", "address", "created_by", "selling_price", "amount")
ITEM_KEYS = {
    "invoice_detail_id", "invoice_id", "invoice_code", "sold_at", "product_id", "product_name", "sku", "serial",
    "line_type", "combo_parent_product_name", "quantity", "returned_quantity", "warranty_days",
    "warranty_start_date", "warranty_end_date", "status", "days_remaining", "customer",
}
CUSTOMER_KEYS = {"id", "name", "phone", "is_deleted"}


def uid() -> str:
    return str(new_uuid7())


def end_of(day: date) -> datetime:
    """Hạn bảo hành đúng quy ước M5: 23:59:59 giờ VN của `day`, quy về UTC."""
    return datetime(day.year, day.month, day.day, 23, 59, 59, tzinfo=VN_TZ).astimezone(timezone.utc)


def at_vn(day: date, hh: int = 12, mm: int = 0, ss: int = 0) -> datetime:
    return datetime(day.year, day.month, day.day, hh, mm, ss, tzinfo=VN_TZ).astimezone(timezone.utc)


def freeze(monkeypatch, moment: datetime = NOW) -> None:
    from app.modules.warranty import controller
    monkeypatch.setattr(controller, "utcnow", lambda: moment)


def all_keys(obj) -> set[str]:
    keys: set[str] = set()
    if isinstance(obj, dict):
        for k, v in obj.items():
            keys.add(k)
            keys |= all_keys(v)
    elif isinstance(obj, list):
        for v in obj:
            keys |= all_keys(v)
    return keys


def sensitive_hits(obj) -> list[str]:
    return [k for k in all_keys(obj) if any(part in k for part in SENSITIVE_KEY_PARTS)]


class Shop:
    """Một cửa hàng: ADMIN, MANAGER, STAFF (có sale.create mặc định), STAFF bị thu hồi sale.create."""

    def __init__(self, client, owner):
        self.client = client
        self.owner = owner
        self.admin = owner["headers"]
        self.store_id = owner["store_id"]
        self.roles: dict[str, dict] = {"ADMIN": self.admin}
        self.counter = 0

    @classmethod
    async def create(cls, client, roles: bool = True) -> "Shop":
        shop = cls(client, await register_store(client))
        if roles:
            shop.mgr = (await ready_staff(client, shop.admin, "MANAGER", "w_mgr"))["headers"]
            st = await ready_staff(client, shop.admin, "STAFF", "w_st")
            shop.staff, shop.staff_id = st["headers"], uuid.UUID(st["id"])
            st2 = await ready_staff(client, shop.admin, "STAFF", "w_st2")
            shop.staff2, shop.staff2_id = st2["headers"], uuid.UUID(st2["id"])
            shop.no_sale = (await ready_staff(client, shop.admin, "STAFF", "w_ns",
                                              permissions={"grant": [], "revoke": ["sale.create"]}))["headers"]
            shop.roles.update(MANAGER=shop.mgr, STAFF=shop.staff)
        return shop

    # ---------------------------------------------------------------- dữ liệu
    async def product(self, name: Optional[str] = None, **fields) -> dict:
        fields.setdefault("stock", None)
        p = await make_product(self.client, self.admin, **fields)
        if name:
            await db_execute("UPDATE products SET name = :n WHERE id = :i", n=name, i=uuid.UUID(p["id"]))
            p["name"] = name
        return p

    async def customer(self, name: str = "Khách A", phone: Optional[str] = None) -> dict:
        body = {"name": name}
        if phone:
            body["phone"] = phone
        res = await self.client.post("/api/v1/customers", headers=self.admin, json=body)
        assert res.status_code in (200, 201), res.text
        return res.json()

    async def user_id(self) -> uuid.UUID:
        """Một người dùng bất kỳ của cửa hàng (ADMIN tạo cửa hàng) để làm created_by của hóa đơn dựng bằng SQL."""
        rows = await db_execute("SELECT id FROM users WHERE store_id = :s ORDER BY id LIMIT 1",
                                s=uuid.UUID(self.store_id))
        return rows[0][0]

    async def invoice(self, lines: list[dict], *, code: Optional[str] = None, status: str = "COMPLETED",
                      sold_at: Optional[datetime] = None, customer_id: Optional[str] = None,
                      created_by: Optional[uuid.UUID] = None) -> dict:
        """
        Tạo hóa đơn bằng SQL. Mỗi dòng: product_id (bắt buộc), serial, warranty_days, end (datetime | None để
        không có hạn; bỏ qua = tính theo warranty_days từ ngày bán), returned, line_type, parent_key, key.
        Trả {"id", "code", "details": {key_hoặc_serial: detail_id}}.
        """
        self.counter += 1
        sold = sold_at or (NOW - timedelta(days=2))
        inv_id = uuid.UUID(uid())
        code = code or f"HD-{uuid.uuid4().hex[:8].upper()}"
        creator = created_by or await self.user_id()
        completed = sold if status == "COMPLETED" else None
        await db_execute(
            "INSERT INTO invoices (id, store_id, invoice_code, created_by, customer_id, created_time, completed_at, "
            "total_amount, discount_amount, payment_amount, paid_amount, status, request_hash, pending_expires_at) "
            "VALUES (:id, :s, :code, :u, :c, :t, :done, 100000, 0, 100000, "
            "CASE WHEN CAST(:st AS text) = 'COMPLETED' THEN 100000 ELSE 0 END, :st, 'test', "
            "CASE WHEN CAST(:st AS text) = 'PENDING_PAYMENT' THEN now() + interval '1 hour' END)",
            id=inv_id, s=uuid.UUID(self.store_id), code=code, u=creator,
            c=uuid.UUID(customer_id) if customer_id else None, t=sold, done=completed, st=status)
        details: dict[str, uuid.UUID] = {}
        for no, ln in enumerate(lines, start=1):
            did = uuid.UUID(ln.get("id") or uid())
            serial = ln.get("serial")
            days = ln.get("warranty_days", 365)
            if "end" in ln:
                end = ln["end"]
            elif serial and days > 0:
                end = end_of(sold.astimezone(VN_TZ).date() + timedelta(days=days))
            else:
                end = None
            start = sold if end is not None else None
            parent = details.get(ln["parent_key"]) if ln.get("parent_key") else None
            await db_execute(
                "INSERT INTO invoice_details (id, invoice_id, line_no, line_type, parent_detail_id, product_id, "
                "quantity, list_price, selling_price, cost_price, discount_amount, amount, tax_category_code, "
                "vat_rate_snapshot, pit_rate_snapshot, serial_number, warranty_days, warranty_start_date, "
                "warranty_end_date, returned_quantity) "
                "VALUES (:id, :inv, :no, :lt, :parent, :p, 1, 100000, 100000, 70000, 0, 100000, "
                "'DISTRIBUTION_GOODS', 0.0100, 0.0050, :serial, :days, CAST(:start AS timestamptz), :end, :ret)",
                id=did, inv=inv_id, no=no, lt=ln.get("line_type", "NORMAL"), parent=parent,
                p=uuid.UUID(ln["product_id"]), serial=serial, days=days, start=start, end=end,
                ret=ln.get("returned", 0))
            details[ln.get("key") or serial or str(no)] = did
        return {"id": str(inv_id), "code": code, "details": {k: str(v) for k, v in details.items()}}

    async def device(self, serial: str, product: dict, *, sold_at: Optional[datetime] = None, end=..., days: int = 365,
                     returned: int = 0, customer_id: Optional[str] = None, status: str = "COMPLETED",
                     code: Optional[str] = None, created_by: Optional[uuid.UUID] = None) -> dict:
        """Một hóa đơn một máy. `end`: bỏ qua = theo warranty_days; None = không hạn; datetime = đặt tay."""
        line = {"product_id": product["id"], "serial": serial, "warranty_days": days, "returned": returned}
        if end is not ...:
            line["end"] = end
        inv = await self.invoice([line], sold_at=sold_at, customer_id=customer_id, status=status, code=code,
                                 created_by=created_by)
        return {"invoice_id": inv["id"], "code": inv["code"], "id": inv["details"][serial]}

    async def get(self, path: str, headers: Optional[dict] = None, **params):
        return await self.client.get(path, headers=headers or self.admin, params=params or None)


async def bulk_devices(shop: Shop, product: dict, n: int, *, start: datetime, step_seconds: int = 60,
                       per_tick: int = 1, serial_prefix: str = "BULK", customer_id: Optional[str] = None) -> str:
    """
    Chèn n hóa đơn COMPLETED, mỗi hóa đơn một máy (bảo hành 365 ngày), bằng hai câu SQL. Ngày bán lùi dần từ `start`;
    `per_tick` dòng chung một thời điểm để thử đồng hạng (khóa phụ là invoice_detail_id).
    Trả tiền tố serial (serial = prefix-<số thứ tự>).
    """
    tag = uuid.uuid4().hex[:8]
    common = dict(s=uuid.UUID(shop.store_id), n=n, start=start, step=step_seconds, per=per_tick, tag=tag,
                  pre=serial_prefix, p=uuid.UUID(product["id"]), u=await shop.user_id(),
                  c=uuid.UUID(customer_id) if customer_id else None)
    await db_execute(
        "INSERT INTO invoices (id, store_id, invoice_code, created_by, customer_id, created_time, completed_at, "
        "total_amount, discount_amount, payment_amount, paid_amount, status, request_hash) "
        "SELECT (CAST(:tag AS text) || '-0000-4000-8000-' || lpad(g::text, 12, '0'))::uuid, :s, "
        "'BK-' || :tag || '-' || g, :u, :c, CAST(:start AS timestamptz) - ((g / CAST(:per AS integer)) * CAST(:step AS integer)) * interval '1 second', "
        "CAST(:start AS timestamptz) - ((g / CAST(:per AS integer)) * CAST(:step AS integer)) * interval '1 second', 100000, 0, 100000, 100000, 'COMPLETED', 'test' "
        "FROM generate_series(0, CAST(:n AS integer) - 1) g", **common)
    await db_execute(
        "INSERT INTO invoice_details (id, invoice_id, line_no, line_type, product_id, quantity, list_price, "
        "selling_price, cost_price, discount_amount, amount, tax_category_code, vat_rate_snapshot, "
        "pit_rate_snapshot, serial_number, warranty_days, warranty_start_date, warranty_end_date, returned_quantity) "
        "SELECT (CAST(:tag AS text) || '-0001-4000-8000-' || lpad(g::text, 12, '0'))::uuid, "
        "(CAST(:tag AS text) || '-0000-4000-8000-' || lpad(g::text, 12, '0'))::uuid, 1, 'NORMAL', :p, 1, 100000, "
        "100000, 70000, 0, 100000, 'DISTRIBUTION_GOODS', 0.0100, 0.0050, :pre || '-' || g, 365, CAST(:start AS timestamptz), "
        "CAST(:start AS timestamptz) + interval '365 days', 0 FROM generate_series(0, CAST(:n AS integer) - 1) g", **common)
    return tag
