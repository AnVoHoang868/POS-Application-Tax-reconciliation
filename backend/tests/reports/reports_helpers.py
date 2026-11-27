"""Helpers for the `/reports/*` tests. Sales go through the real API; timestamps are then moved with SQL so a test can
place a sale at an exact Vietnam time (the API always stamps "now")."""
from __future__ import annotations

import uuid
from datetime import datetime, timedelta, timezone

from tests.helpers import db_execute

API = "/api/v1/reports"
VN = timezone(timedelta(hours=7))


def vn(y: int, mo: int, d: int, h: int = 12, mi: int = 0) -> datetime:
    return datetime(y, mo, d, h, mi, tzinfo=VN)


async def set_cost(product: dict, cost: int) -> None:
    """Current moving-average cost of a product; invoice lines capture it at sale time."""
    await db_execute("UPDATE products SET average_cost = :c WHERE id = :i", c=cost, i=uuid.UUID(product["id"]))


async def move_invoice(invoice: dict, when: datetime) -> None:
    """Re-time a completed invoice and the payments it was paid with."""
    i = uuid.UUID(invoice["id"])
    await db_execute("UPDATE invoices SET completed_at = :t WHERE id = :i", t=when, i=i)
    await db_execute("UPDATE invoice_payments SET confirmed_at = :t WHERE invoice_id = :i", t=when, i=i)


async def move_return(ret: dict, when: datetime) -> None:
    await db_execute("UPDATE return_orders SET return_time = :t WHERE id = :i", t=when, i=uuid.UUID(ret["id"]))


async def get(client, headers: dict, path: str, **params):
    return await client.get(f"{API}/{path}", headers=headers, params={k: v for k, v in params.items() if v is not None})


async def ok(client, headers: dict, path: str, **params) -> dict:
    res = await get(client, headers, path, **params)
    assert res.status_code == 200, res.text
    return res.json()
