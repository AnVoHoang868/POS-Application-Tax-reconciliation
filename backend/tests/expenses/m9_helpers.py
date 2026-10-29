"""Helper dùng chung cho test M9 (thu chi và sổ quỹ)."""
from __future__ import annotations

import uuid
from datetime import datetime, timezone

from app.core.ids import new_uuid7
from tests.helpers import db_execute, ready_staff, register_store

API = "/api/v1"
CATS = f"{API}/expense-categories"
EXP = f"{API}/expenses"
CASHBOOK = f"{API}/cashbook"
ACCOUNTS = f"{API}/accounts"
GRANT_CASHBOOK = {"grant": ["cashbook.write"], "revoke": []}
REVOKE_CASHBOOK = {"grant": [], "revoke": ["cashbook.write"]}


def uid() -> str:
    return str(new_uuid7())


class Shop:
    """Một cửa hàng với đủ vai trò: ADMIN, MANAGER, STAFF (có / không cashbook.write), MANAGER bị thu hồi."""

    def __init__(self, client, owner):
        self.client = client
        self.owner = owner
        self.admin = owner["headers"]
        self.store_id = owner["store_id"]

    @classmethod
    async def create(cls, client, roles: bool = True) -> "Shop":
        shop = cls(client, await register_store(client))
        if roles:
            shop.mgr = (await ready_staff(client, shop.admin, "MANAGER", "mgr"))["headers"]
            shop.staff_w = (await ready_staff(client, shop.admin, "STAFF", "stw", permissions=GRANT_CASHBOOK))["headers"]
            shop.staff = (await ready_staff(client, shop.admin, "STAFF", "st"))["headers"]
            shop.mgr_revoked = (await ready_staff(client, shop.admin, "MANAGER", "mgrv",
                                                  permissions=REVOKE_CASHBOOK))["headers"]
        return shop

    async def account(self, opening: int = 0, *, kind: str = "CASH", allow_negative: bool = False,
                      name: str | None = None, **kw) -> dict:
        body = {"name": name or f"Acc {uuid.uuid4().hex[:6]}", "account_type": kind, "opening_balance": opening,
                "allow_negative": allow_negative, **kw}
        if kind == "BANK":
            body.setdefault("bank_code", "MB")
            body.setdefault("account_number", f"9{uuid.uuid4().int % 10**9}")
        res = await self.client.post(ACCOUNTS, headers=self.admin, json=body)
        assert res.status_code == 201, res.text
        return res.json()

    async def category(self, name: str | None = None, type_: str = "EXPENSE", deductible: bool = True,
                       headers: dict | None = None) -> dict:
        res = await self.client.post(CATS, headers=headers or self.admin, json={
            "name": name or f"Cat {uuid.uuid4().hex[:8]}", "type": type_, "is_tax_deductible": deductible})
        assert res.status_code == 201, res.text
        return res.json()

    async def expense(self, cat, acc, amount: int, *, headers: dict | None = None, expect: int | None = 201,
                      **extra):
        body = {"id": uid(), "category_id": cat["id"], "account_id": acc["id"], "amount": amount, **extra}
        res = await self.client.post(EXP, headers=headers or self.admin, json=body)
        if expect is not None:
            assert res.status_code == expect, res.text
        return res, body


async def balance(account_id: str) -> int:
    return int((await db_execute("SELECT current_balance FROM accounts WHERE id = :i", i=account_id))[0][0])


async def ledger_sum(account_id: str) -> int:
    return int((await db_execute(
        "SELECT COALESCE(SUM(signed_amount),0) FROM account_transactions WHERE account_id = :i", i=account_id))[0][0])


async def assert_ledger_consistent(account_id: str) -> None:
    """I-05: current_balance equals the sum of the ledger (OPENING rows are the opening balance)."""
    current = await balance(account_id)
    total = await ledger_sum(account_id)
    assert current == total, f"current_balance {current} != ledger sum {total}"


async def ledger_rows(expense_id: str) -> list[dict]:
    rows = await db_execute(
        "SELECT txn_type, signed_amount, ref_type, account_id, occurred_at FROM account_transactions "
        "WHERE ref_id = :i AND ref_type IN ('EXPENSE','EXPENSE_VOID') ORDER BY occurred_at, id", i=expense_id)
    return [{"txn_type": r[0], "signed_amount": int(r[1]), "ref_type": r[2], "account_id": str(r[3]),
             "occurred_at": r[4]} for r in rows]


async def audit_rows(entity_id: str) -> list[dict]:
    rows = await db_execute(
        "SELECT function_module, action_type, target_entity, changes_summary, before_data, after_data, device_id "
        "FROM audit_logs WHERE target_id = :i ORDER BY id", i=entity_id)
    return [{"module": r[0], "action": r[1], "entity": r[2], "summary": r[3], "before": r[4], "after": r[5],
             "device_id": r[6]} for r in rows]


def utc(y, mo, d, h=0, mi=0, s=0, us=0) -> datetime:
    return datetime(y, mo, d, h, mi, s, us, tzinfo=timezone.utc)


def freeze_now(monkeypatch, moment: datetime) -> None:
    """Đóng băng giờ máy chủ: lúc nhận request (controller), lúc ghi sổ (service M9) và hàm gốc ở ledger."""
    from app.modules.expenses import controller, service
    from app.services import ledger
    for module in (controller, service, ledger):
        monkeypatch.setattr(module, "utcnow", lambda: moment)


def find_numbers(obj, forbidden: set[str]) -> list[str]:
    """Các khóa bị cấm (số dư) xuất hiện đâu đó trong JSON."""
    hits: list[str] = []
    if isinstance(obj, dict):
        for k, v in obj.items():
            if k in forbidden:
                hits.append(k)
            hits += find_numbers(v, forbidden)
    elif isinstance(obj, list):
        for v in obj:
            hits += find_numbers(v, forbidden)
    return hits


BALANCE_KEYS = {"balance_after", "current_balance", "opening_balance", "closing_balance", "balance", "allow_negative"}
