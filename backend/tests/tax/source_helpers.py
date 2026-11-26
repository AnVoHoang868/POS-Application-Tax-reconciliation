"""Dựng dữ liệu nguồn thật cho test collector M11: bán qua POS, trả qua M8, chi qua M9 (đều qua API).

Máy chủ luôn đóng dấu thời gian bằng giờ hiện tại, nên helper chỉ dời `completed_at`, `return_time`,
`expense_time` của bản ghi ĐÃ TẠO SẴN bằng API về thời điểm cần thử (không dựng bản ghi bằng INSERT tay).
"""
from __future__ import annotations

import uuid
from datetime import date, datetime, timedelta, timezone
from decimal import Decimal
from typing import Optional

from app.modules.tax.rules.repository import load_rule_set
from tests.helpers import db_execute
from tests.returns.return_helpers import do_return, item, make_product, new_shop, pay, rline, sell

VN = timezone(timedelta(hours=7))
Y = 2026
NONCASH_MIN = Decimal(5_000_000)
EXPENSES = "/api/v1/expenses"


def vn(month: int, day: int, hour: int = 12, minute: int = 0, second: int = 0, year: int = Y) -> datetime:
    return datetime(year, month, day, hour, minute, second, tzinfo=VN)


async def shop_with_cash(client, opening: int = 100_000_000) -> dict:
    """Cửa hàng có quỹ tiền mặt và ngân hàng; STAFF bán, ADMIN quản lý."""
    return await new_shop(client, cash_opening=opening)


async def sell_at(client, shop: dict, product: dict, when: datetime, *, quantity: str = "1", amount: Optional[int] = None,
                  **extra) -> dict:
    """Bán `quantity` sản phẩm bằng tiền mặt rồi dời `completed_at` về `when`."""
    total = amount if amount is not None else int(Decimal(product["selling_price"]) * Decimal(quantity))
    invoice = await sell(client, shop["staff"], [item(product, quantity)], [pay("CASH", shop["cash"], total)], **extra)
    await db_execute("UPDATE invoices SET completed_at = :t WHERE id = :i", t=when, i=invoice["id"])
    return invoice


async def return_at(client, shop: dict, invoice: dict, when: datetime, *, quantity: str = "1", line_index: int = 0,
                    restock: bool = True) -> dict:
    """Trả hàng qua API rồi dời `return_time` về `when` (phải không trước `completed_at` của hóa đơn gốc).

    Chỉ dùng cho test collector: `created_at`, sổ cái và sổ kho vẫn mang giờ thật, không bị dời theo.
    """
    ret = await do_return(client, shop["staff"], invoice, [rline(invoice["lines"][line_index]["id"], quantity, restock)],
                          shop["cash"])
    (sold_at,) = (await db_execute("SELECT completed_at FROM invoices WHERE id = :i", i=invoice["id"]))[0]
    assert when >= sold_at, "return_time không được trước completed_at của hóa đơn gốc"
    await db_execute("UPDATE return_orders SET return_time = :t WHERE id = :i", t=when, i=ret["id"])
    return ret


async def add_einvoice(shop: dict, invoice: dict, *, status: str = "ISSUED", noted: bool = True,
                       kind: str = "ORIGINAL", original_id: Optional[str] = None,
                       return_order_id: Optional[str] = None, amount: Optional[int] = None) -> str:
    """Hóa đơn điện tử của `invoice` (chưa có worker ở S4 nên dựng bằng INSERT, như dời `completed_at`).
    `ADJUSTMENT` cần `original_id` và `return_order_id`; `REPLACEMENT` chỉ cần `original_id`."""
    einvoice_id = str(uuid.uuid4())
    issued = status == "ISSUED"
    await db_execute(
        "INSERT INTO invoice_einvoices (id, store_id, invoice_id, kind, return_order_id, original_id, status, "
        "amount_total, vat_reduction_noted, issued_at, provider_ref, tax_authority_code) "
        "VALUES (:id, :s, :i, :k, :ro, :orig, :st, :amt, :n, :at, :ref, :code)",
        id=einvoice_id, s=shop["store_id"], i=invoice["id"], k=kind, ro=return_order_id, orig=original_id, st=status,
        amt=int(invoice["payment_amount"]) if amount is None else amount, n=noted,
        at=datetime.now(timezone.utc) if issued else None, ref=f"REF-{einvoice_id}" if issued else None,
        code=f"CQT-{einvoice_id[:8]}" if issued else None)
    return einvoice_id


async def make_category(client, shop: dict, *, deductible: bool = True, type_: str = "EXPENSE") -> dict:
    res = await client.post("/api/v1/expense-categories", headers=shop["admin"], json={
        "name": f"Danh mục {uuid.uuid4().hex[:8]}", "type": type_, "is_tax_deductible": deductible})
    assert res.status_code == 201, res.text
    return res.json()


async def spend(client, shop: dict, category: dict, amount: int, *, account: Optional[dict] = None,
                when: Optional[datetime] = None, document: Optional[tuple[str, Optional[str]]] = None,
                group: str = "D") -> dict:
    """Lập phiếu chi qua API (kèm chứng từ và nhóm) rồi dời `expense_time` về `when`. Mặc định: hóa đơn có số riêng."""
    document = document or ("HOA_DON", f"HD-{uuid.uuid4().hex[:8]}")
    body = {"id": str(uuid.uuid4()), "category_id": category["id"], "account_id": (account or shop["cash"])["id"],
            "amount": amount, "document_type": document[0], "document_ref": document[1], "pit_expense_group": group}
    res = await client.post(EXPENSES, headers=shop["admin"], json=body)
    assert res.status_code == 201, res.text
    expense = res.json()
    if when is not None:
        await db_execute("UPDATE expenses SET expense_time = :t WHERE id = :i", t=when, i=expense["id"])
    return expense


async def void_expense(client, shop: dict, expense: dict) -> None:
    res = await client.post(f"{EXPENSES}/{expense['id']}/void", headers=shop["admin"], json={"reason": "Nhập nhầm"})
    assert res.status_code == 200, res.text


async def rules_in(db_session):
    return await load_rule_set(db_session, date(Y, 12, 31))


def revenue_of(buckets, *, quarter: Optional[int] = None, industry: Optional[str] = None,
               reduced: Optional[bool] = None) -> Decimal:
    return sum((b.revenue for b in buckets
                if (quarter is None or b.quarter == quarter) and (industry is None or b.industry_code == industry)
                and (reduced is None or b.is_vat_reduced_20 == reduced)), Decimal(0))


__all__ = [
    "Y", "NONCASH_MIN", "vn", "shop_with_cash", "sell_at", "return_at", "add_einvoice", "make_category", "spend",
    "void_expense",
    "rules_in", "revenue_of", "make_product", "item", "pay", "sell",
]
