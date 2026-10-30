"""M1 kèm theo M9 (ADR-M9-0001 D-08, 9.2, E10): ai được xem số dư tài khoản.

can_view_balances = account.manage, hoặc MANAGER có cashbook.write. STAFF được cấp cashbook.write không bao giờ thấy số dư.
"""
import uuid

import pytest

from app.core.permissions import can_manage_expense_categories, can_view_balances, effective_permissions
from tests.helpers import ready_staff, register_store

API = "/api/v1"
GRANT = {"grant": ["cashbook.write"], "revoke": []}
REVOKE = {"grant": [], "revoke": ["cashbook.write"]}


def test_can_view_balances_unit_matrix():
    assert can_view_balances("ADMIN", effective_permissions("ADMIN", None))
    assert can_view_balances("MANAGER", effective_permissions("MANAGER", None))
    assert can_manage_expense_categories("ADMIN", effective_permissions("ADMIN", None))
    assert can_manage_expense_categories("MANAGER", effective_permissions("MANAGER", None))
    assert not can_manage_expense_categories("MANAGER", effective_permissions("MANAGER", REVOKE))
    assert not can_manage_expense_categories("STAFF", effective_permissions("STAFF", GRANT))
    assert not can_manage_expense_categories("STAFF", effective_permissions("STAFF", None))
    assert not can_view_balances("MANAGER", effective_permissions("MANAGER", REVOKE))
    assert not can_view_balances("STAFF", effective_permissions("STAFF", None))
    assert not can_view_balances("STAFF", effective_permissions("STAFF", GRANT))
    assert can_view_balances("STAFF", {"account.manage"})          # theo cờ, không theo tên vai trò
    assert not can_view_balances("MANAGER", set())
    assert not can_view_balances("ADMIN", set())                   # ADMIN thật luôn có đủ cờ; thiếu cờ thì không


async def _shop(client):
    o = await register_store(client)
    h = o["headers"]
    return {
        "owner": o, "admin": h,
        "mgr": (await ready_staff(client, h, "MANAGER", "m"))["headers"],
        "mgr_revoked": (await ready_staff(client, h, "MANAGER", "mr", permissions=REVOKE))["headers"],
        "staff": (await ready_staff(client, h, "STAFF", "s"))["headers"],
        "staff_w": (await ready_staff(client, h, "STAFF", "sw", permissions=GRANT))["headers"],
    }


async def _account(client, h, opening=0, name=None):
    res = await client.post(f"{API}/accounts", headers=h, json={
        "name": name or f"A{uuid.uuid4().hex[:6]}", "account_type": "CASH", "opening_balance": opening})
    assert res.status_code == 201, res.text
    return res.json()


@pytest.mark.asyncio
async def test_auth_me_returns_can_view_balances(client):
    s = await _shop(client)
    expected = {"admin": True, "mgr": True, "mgr_revoked": False, "staff": False, "staff_w": False}
    manage = {"admin": True, "mgr": True, "mgr_revoked": False, "staff": False, "staff_w": False}
    for label, want in expected.items():
        res = await client.get(f"{API}/auth/me", headers=s[label])
        assert res.status_code == 200
        assert res.json()["can_view_balances"] is want, label
        assert res.json()["can_manage_expense_categories"] is manage[label], label


@pytest.mark.asyncio
async def test_balance_apis_forbidden_for_staff_with_cashbook_write(client):
    s = await _shop(client)
    acc = await _account(client, s["admin"], 5_000)
    urls = [f"{API}/accounts", f"{API}/accounts/summary", f"{API}/accounts/{acc['id']}",
            f"{API}/accounts/{acc['id']}/transactions"]
    for label in ("staff_w", "staff", "mgr_revoked"):
        for url in urls:
            res = await client.get(url, headers=s[label])
            assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED", (label, url)
            assert "5000" not in res.text
    for label in ("admin", "mgr"):
        for url in urls:
            res = await client.get(url, headers=s[label])
            assert res.status_code == 200, (label, url)
    assert (await client.get(f"{API}/accounts/{acc['id']}", headers=s["mgr"])).json()["current_balance"] == 5_000


@pytest.mark.asyncio
async def test_transfer_only_for_balance_viewers(client):
    """SEC-M9-02: chuyển quỹ chỉ cho người xem được số dư; STAFF được cấp cashbook.write nhận 403."""
    s = await _shop(client)
    src, dst = await _account(client, s["admin"], 10_000), await _account(client, s["admin"], 0)

    def body(amount, tid=None):
        return {"id": tid or str(uuid.uuid4()), "from_account_id": src["id"], "to_account_id": dst["id"],
                "amount": amount}

    for label in ("staff_w", "staff", "mgr_revoked"):
        res = await client.post(f"{API}/accounts/transfer", headers=s[label], json=body(1))
        assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED", label
        assert (await client.post(f"{API}/accounts/transfer", headers=s[label], json={})).status_code == 403
    tid = str(uuid.uuid4())
    admin = await client.post(f"{API}/accounts/transfer", headers=s["admin"], json=body(1_000, tid))
    assert admin.status_code == 201
    assert [t["balance_after"] for t in admin.json()["transactions"]] == [9_000, 1_000]
    replay = await client.post(f"{API}/accounts/transfer", headers=s["mgr"], json=body(1_000, tid))
    assert replay.status_code == 200 and [t["balance_after"] for t in replay.json()["transactions"]] == [9_000, 1_000]
    mgr = await client.post(f"{API}/accounts/transfer", headers=s["mgr"], json=body(500))
    assert mgr.status_code == 201 and [t["balance_after"] for t in mgr.json()["transactions"]] == [8_500, 1_500]


@pytest.mark.asyncio
async def test_transfer_insufficient_error_has_only_required(client):
    s = await _shop(client)
    src, dst = await _account(client, s["admin"], 1_234), await _account(client, s["admin"], 0)
    res = await client.post(f"{API}/accounts/transfer", headers=s["mgr"], json={
        "id": str(uuid.uuid4()), "from_account_id": src["id"], "to_account_id": dst["id"], "amount": 5_000})
    assert res.status_code == 422 and res.json()["code"] == "ACCOUNT_BALANCE_INSUFFICIENT"
    assert res.json()["details"] == {"required": 5_000}
    assert "1234" not in res.text and "1.234" not in res.text


@pytest.mark.asyncio
async def test_admin_only_endpoints_unchanged(client):
    s = await _shop(client)
    acc = await _account(client, s["admin"], 100)
    for label in ("mgr", "staff_w", "staff"):
        assert (await client.post(f"{API}/accounts", headers=s[label], json={"name": "z"})).status_code == 403
        assert (await client.post(f"{API}/accounts/{acc['id']}/adjust", headers=s[label], json={
            "id": str(uuid.uuid4()), "actual_balance": 1, "reason": "no way"})).status_code == 403
    assert (await client.patch(f"{API}/accounts/{acc['id']}", headers=s["admin"], json={"name": "đổi tên"})).status_code == 200
