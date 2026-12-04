"""Helper test M8 trả hàng."""
from __future__ import annotations

from datetime import datetime, timedelta, timezone

from httpx import AsyncClient, Response

from app.core.ids import new_uuid7
from tests.m3_helpers import create_staff
from tests.pos.pos_helpers import *  # noqa: F401,F403

RET = "/api/v1/returns"


async def new_shop(client: AsyncClient, **kwargs) -> dict:  # noqa: F811
    """Shop for the return tests: a cashier's return completes at once, because these tests cover the return
    mechanics. The approval rule itself is covered by tests/returns/test_staff_approval.py (which uses the default)."""
    from tests.pos import pos_helpers
    shop = await pos_helpers.new_shop(client, **kwargs)
    await set_settings(client, shop, return_staff_requires_approval=False)
    return shop


async def add_manager(client: AsyncClient, shop: dict) -> dict:
    m = await create_staff(client, shop["admin"], role="MANAGER")
    shop["manager"], shop["manager_id"] = m["headers"], m["user_id"]
    return shop


async def set_settings(client: AsyncClient, shop: dict, **values) -> None:
    res = await client.put("/api/v1/store/settings", headers=shop["admin"], json=values)
    assert res.status_code == 200, res.text


async def make_voucher(client: AsyncClient, headers: dict, code: str = "GIAM10", percent: int = 10) -> dict:
    res = await client.post("/api/v1/vouchers", headers=headers, json={
        "code": code, "name": "Giảm", "discount_type": "PERCENT", "discount_value": percent,
        "start_date": (datetime.now(timezone.utc) - timedelta(days=1)).isoformat(),
        "end_date": (datetime.now(timezone.utc) + timedelta(days=30)).isoformat()})
    assert res.status_code == 201, res.text
    return res.json()


def rline(detail_id: str, quantity: str = "1", restock: bool = True, **extra) -> dict:
    return {"invoice_detail_id": detail_id, "quantity": quantity, "restock": restock, **extra}


def return_body(invoice: dict, lines: list[dict], account: dict, method: str = "CASH", **extra) -> dict:
    return {"id": str(new_uuid7()), "invoice_id": invoice["id"], "lines": lines, "refund_method": method,
            "account_id": account["id"], **extra}


async def post_return(client: AsyncClient, headers: dict, body: dict) -> Response:
    return await client.post(RET, json=body, headers=headers)


async def do_return(client: AsyncClient, headers: dict, invoice: dict, lines: list[dict], account: dict,
                    **extra) -> dict:
    res = await post_return(client, headers, return_body(invoice, lines, account, **extra))
    assert res.status_code == 201, res.text
    return res.json()


async def assert_return_invariants(store_id: str) -> None:
    """I-01, I-02, I-05, I-09: returned_quantity = tổng các phiếu trả đã duyệt."""
    import uuid
    from tests.m3_helpers import assert_invariants, fetch_rows
    await assert_pos_invariants(store_id)  # noqa: F405
    bad = await fetch_rows(
        """
        SELECT d.id FROM invoice_details d JOIN invoices i ON i.id = d.invoice_id
        WHERE i.store_id = :s AND d.returned_quantity <> COALESCE((
            SELECT SUM(r.quantity) FROM return_order_details r JOIN return_orders o ON o.id = r.return_order_id
            WHERE r.invoice_detail_id = d.id AND o.status = 'COMPLETED'), 0)
        """, s=uuid.UUID(str(store_id)))
    assert not bad, f"I-09 violated: {bad}"
