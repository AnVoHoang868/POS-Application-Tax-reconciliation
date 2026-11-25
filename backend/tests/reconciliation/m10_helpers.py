"""Helper cho test M10 (đối soát ngân hàng): dựng tệp sao kê CSV và gọi API nhập."""
from __future__ import annotations

import uuid
from datetime import datetime, timedelta, timezone
from typing import Optional

from httpx import AsyncClient, Response

from app.core.ids import new_uuid7
from tests.m3_helpers import fetch_rows
from tests.pos.pos_helpers import item, pay, sell

API = "/api/v1/reconciliation"
HEADER = "Ngày giao dịch,Số tham chiếu,Ghi nợ,Ghi có,Số dư,Nội dung"
VN = timezone(timedelta(hours=7))


def line(credit: int = 0, content: str = "", *, debit: int = 0, ref: Optional[str] = None,
         balance: Optional[int] = None, when: Optional[datetime] = None) -> str:
    """Một dòng sao kê; số tiền viết kiểu ngân hàng ("279.000") để kiểm cả bước đọc số."""
    moment = (when or datetime.now(VN)).astimezone(VN).strftime("%d/%m/%Y %H:%M:%S")
    money = lambda v: f"{v:,}".replace(",", ".") if v else ""
    return ",".join([moment, ref or f"FT{uuid.uuid4().hex[:12]}", money(debit), money(credit),
                     money(balance) if balance is not None else "", f'"{content}"'])


def csv_file(*lines: str) -> bytes:
    return "\n".join([HEADER, *lines]).encode("utf-8")


async def import_file(client: AsyncClient, headers: dict, account: dict, content: bytes, *, dry_run: bool = False,
                      batch: Optional[str] = None, filename: str = "saoke.csv", **form) -> Response:
    data = {"import_batch_id": batch or str(new_uuid7()), "account_id": account["id"],
            "dry_run": "true" if dry_run else "false", **form}
    return await client.post(f"{API}/imports", headers=headers, data=data,
                             files={"file": (filename, content, "application/octet-stream")})


async def imported(client: AsyncClient, headers: dict, account: dict, *lines: str) -> dict:
    res = await import_file(client, headers, account, csv_file(*lines))
    assert res.status_code == 200, res.text
    return res.json()


async def results(client: AsyncClient, headers: dict, **params) -> list[dict]:
    res = await client.get(API, headers=headers, params=params)
    assert res.status_code == 200, res.text
    return res.json()["items"]


async def only_result(client: AsyncClient, headers: dict) -> dict:
    """Kết quả đối soát duy nhất của cửa hàng (mỗi test dùng cửa hàng riêng)."""
    items = await results(client, headers)
    assert len(items) == 1, items
    return items[0]["reconciliation"]


async def resolve(client: AsyncClient, headers: dict, reconciliation_id: str, action: str, **body) -> Response:
    return await client.post(f"{API}/{reconciliation_id}/resolve", headers=headers,
                             json={"action": action, "note": "Lý do xử lý", **body})


async def transfer_invoice(client: AsyncClient, shop: dict, product: dict, price: int, *, cash: int = 0) -> dict:
    """Hóa đơn chờ: `cash` thu tiền mặt ngay, phần còn lại chờ chuyển khoản VietQR."""
    payments = ([pay("CASH", shop["cash"], cash)] if cash else []) + [pay("VIETQR", shop["bank"], price - cash)]
    return await sell(client, shop["staff"], [item(product)], payments)


def transfer_of(invoice: dict) -> dict:
    return next(p for p in invoice["payments"] if p["transfer_code"])


async def bank_rows(store_id: str) -> int:
    return (await fetch_rows("SELECT count(*) FROM bank_transactions WHERE store_id = :s", s=uuid.UUID(store_id)))[0][0]


async def ledger_count(account: dict, txn_type: str) -> int:
    return (await fetch_rows(
        "SELECT count(*) FROM account_transactions WHERE account_id = :a AND txn_type = :t",
        a=uuid.UUID(account["id"]), t=txn_type))[0][0]
