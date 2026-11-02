"""QA M9: khoảng trống độ phủ và các ca biên bổ sung (chỉ thêm, không sửa test cũ).

Kỳ vọng lấy từ đặc tả M9 (m9-spec.md v1.3), không từ hành vi mã. Test ĐỎ ở đây là bằng chứng bug (không skip).
"""
import itertools

import pytest

from app.core.permissions import can_manage_expense_categories, can_view_balances
from tests.expenses.m9_helpers import (
    BALANCE_KEYS, CASHBOOK, EXP, Shop, assert_ledger_consistent, balance, find_numbers, ledger_rows, uid,
)
from tests.helpers import db_execute


# ----------------------------------------------------------------------------- MC/DC quyền (BR-M9-04, BR-M9-43)
@pytest.mark.parametrize("role,perms,expected", [
    ("ADMIN", {"account.manage", "cashbook.write"}, True),
    ("MANAGER", {"cashbook.write"}, True),                  # chỉ vai trò + cờ: đổi được kết quả
    ("MANAGER", set(), False),                              # thiếu cờ cashbook.write
    ("STAFF", {"cashbook.write"}, False),                   # đúng cờ nhưng sai vai trò
    ("STAFF", set(), False),
    ("STAFF", {"account.manage"}, True),                    # account.manage tự quyết định (điều kiện 1)
    ("MANAGER", {"account.manage"}, True),
])
def test_qa_m9_br_04_can_view_balances_mcdc(role, perms, expected):
    assert can_view_balances(role, perms) is expected


@pytest.mark.parametrize("role,perms,expected", [
    ("ADMIN", {"account.manage", "cashbook.write"}, True), ("MANAGER", {"cashbook.write"}, True), ("MANAGER", set(), False),
    ("STAFF", {"cashbook.write"}, False), ("STAFF", set(), False),
])
def test_qa_m9_br_43_can_manage_categories_mcdc(role, perms, expected):
    assert can_manage_expense_categories(role, perms) is expected


# ----------------------------------------------------------------------------- BUG: ngày cực đoan gây 500
@pytest.mark.asyncio
@pytest.mark.parametrize("params", [
    {"from": "0001-01-01", "to": "0001-01-01"}, {"from": "9999-12-31", "to": "9999-12-31"},
    {"from": "0001-01-01", "to": "0001-06-01"},
])
async def test_qa_m9_bug_report_extreme_dates_must_not_500(client, params):
    """Spec mục 9: INTERNAL_ERROR 'không được xảy ra với bất kỳ giá trị biên nào'. Mong 200 hoặc 400."""
    shop = await Shop.create(client, roles=False)
    res = await client.get(f"{CASHBOOK}/report", headers=shop.admin, params=params)
    assert res.status_code in (200, 400), f"{res.status_code} {res.text[:200]}"


@pytest.mark.asyncio
@pytest.mark.parametrize("params", [{"from": "0001-01-01"}, {"to": "9999-12-31"}])
async def test_qa_m9_bug_list_extreme_dates_must_not_500(client, params):
    shop = await Shop.create(client, roles=False)
    res = await client.get(EXP, headers=shop.admin, params=params)
    assert res.status_code in (200, 400), f"{res.status_code} {res.text[:200]}"


@pytest.mark.asyncio
async def test_qa_m9_bug_m1_transactions_extreme_dates_must_not_500(client):
    shop = await Shop.create(client, roles=False)
    acc = await shop.account(1000)
    for params in ({"from": "0001-01-01"}, {"to": "9999-12-31"}):
        res = await client.get(f"/api/v1/accounts/{acc['id']}/transactions", headers=shop.admin, params=params)
        assert res.status_code in (200, 400), f"{params}: {res.status_code}"


# ----------------------------------------------------------------------------- BR-M9-32 phòng vệ hủy khi mất dòng gốc
@pytest.mark.asyncio
async def test_qa_m9_br_32_void_without_original_ledger_row_is_state_conflict(client):
    shop = await Shop.create(client)
    acc, cat = await shop.account(1_000_000), await shop.category()
    _, body = await shop.expense(cat, acc, 100_000)
    await db_execute("DELETE FROM account_transactions WHERE ref_id = :i AND ref_type = 'EXPENSE'", i=body["id"])
    res = await client.post(f"{EXP}/{body['id']}/void", headers=shop.admin, json={"reason": "mất dòng gốc"})
    assert res.status_code == 409 and res.json()["code"] == "STATE_CONFLICT", res.text
    assert await balance(acc["id"]) == 900_000          # không cộng tiền vào quỹ không từng bị trừ
    rows = await db_execute("SELECT status FROM expenses WHERE id = :i", i=body["id"])
    assert rows[0][0] == "ACTIVE"


# ----------------------------------------------------------------------------- D-14: M11 doc co cua PHIEU
@pytest.mark.asyncio
async def test_qa_m9_d14_list_for_tax_uses_expense_flag_and_skips_voided(client):
    from datetime import datetime, timedelta, timezone
    from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker, create_async_engine
    from sqlalchemy.pool import NullPool
    from app.core.config import settings
    from app.modules.expenses.service import ExpenseQuery

    shop = await Shop.create(client)
    acc, cat = await shop.account(1_000_000), await shop.category(deductible=True)
    _, p1 = await shop.expense(cat, acc, 1000)
    _, p2 = await shop.expense(cat, acc, 2000)
    await client.patch(f"/api/v1/expense-categories/{cat['id']}", headers=shop.admin, json={"is_tax_deductible": False})
    _, p3 = await shop.expense(cat, acc, 4000)
    await client.post(f"{EXP}/{p2['id']}/void", headers=shop.admin, json={"reason": "huy"})

    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    async with async_sessionmaker(engine, class_=AsyncSession, expire_on_commit=False)() as db:
        import uuid
        now = datetime.now(timezone.utc)
        rows = await ExpenseQuery.list_for_tax(db, uuid.UUID(shop.store_id), now - timedelta(days=1), now + timedelta(days=1))
    await engine.dispose()
    by_id = {str(r["id"]): r for r in rows}
    assert set(by_id) == {p1["id"], p3["id"]}                   # VOIDED (p2) bi loai
    assert by_id[p1["id"]]["is_tax_deductible"] is True         # co luc lap, khong phai co hien hanh
    assert by_id[p3["id"]]["is_tax_deductible"] is False


# ----------------------------------------------------------------------------- ranh gioi so du (BVA) va khong lo so du
@pytest.mark.asyncio
@pytest.mark.parametrize("amount,ok", [(4_999_999, True), (5_000_000, True), (5_000_001, False)])
async def test_qa_m9_br_13_balance_boundary(client, amount, ok):
    shop = await Shop.create(client)
    acc, cat = await shop.account(5_000_000), await shop.category()
    res, _ = await shop.expense(cat, acc, amount, expect=None)
    assert (res.status_code == 201) is ok
    if not ok:
        body = res.json()
        assert body["code"] == "ACCOUNT_BALANCE_INSUFFICIENT" and set(body["details"]) == {"required"}
        assert "5000000" not in res.text
    await assert_ledger_consistent(acc["id"])


@pytest.mark.asyncio
async def test_qa_m9_br_30_void_older_than_30_days_expense_is_allowed(client):
    """BR-M9-30: khong gioi han thoi gian huy. Phieu lap cach day 30 ngay (expense_time sat bien) van huy duoc."""
    from datetime import datetime, timedelta, timezone
    shop = await Shop.create(client)
    acc, cat = await shop.account(1_000_000), await shop.category()
    from app.modules.expenses.common import vn_date, vn_day_start_utc
    earliest = vn_day_start_utc(vn_date(datetime.now(timezone.utc)) - timedelta(days=30))
    res, body = await shop.expense(cat, acc, 1000, expense_time=earliest.isoformat())
    await db_execute("UPDATE expenses SET created_at = created_at - interval '90 days' WHERE id = :i", i=body["id"])
    res = await client.post(f"{EXP}/{body['id']}/void", headers=shop.admin, json={"reason": "qua han"})
    assert res.status_code == 200 and await balance(acc["id"]) == 1_000_000


@pytest.mark.asyncio
async def test_qa_m9_d10_no_balance_keys_anywhere_for_staff_with_cashbook(client):
    shop = await Shop.create(client)
    acc, cat = await shop.account(10_000), await shop.category()
    res, body = await shop.expense(cat, acc, 500, headers=shop.staff_w)
    for r in (res, await client.get(f"{EXP}/{body['id']}", headers=shop.staff_w), await client.get(EXP, headers=shop.staff_w),
              await client.get(f"{CASHBOOK}/account-options", headers=shop.staff_w)):
        assert find_numbers(r.json(), BALANCE_KEYS) == [], r.text
    over = await client.post(EXP, headers=shop.staff_w, json={"id": uid(), "category_id": cat["id"], "account_id": acc["id"], "amount": 10**9})
    assert over.status_code == 422 and "9500" not in over.text and "10000" not in over.text.replace("1000000000", "")


@pytest.mark.asyncio
async def test_qa_m9_ec_idempotent_replay_cross_store_does_not_leak(client):
    a, b = await Shop.create(client, roles=False), await Shop.create(client, roles=False)
    acc_a, cat_a = await a.account(1000), await a.category()
    acc_b, cat_b = await b.account(1000), await b.category()
    _, body = await a.expense(cat_a, acc_a, 100)
    res = await client.post(EXP, headers=b.admin, json={**body, "category_id": cat_b["id"], "account_id": acc_b["id"]})
    assert res.status_code == 409 and res.json()["code"] == "DUPLICATE_REQUEST" and set(res.json()["details"]) == {"id"}
    assert len(await ledger_rows(body["id"])) == 1


# ----------------------------------------------------------------------------- vong 2: phu auth.py / permissions.py
@pytest.mark.asyncio
async def test_qa_m9_auth_token_errors_and_locked_user(client):
    from datetime import timedelta
    from app.core.security import create_access_token
    shop = await Shop.create(client)
    uid_ = shop.owner["user"]["id"]
    expired = create_access_token({"sub": uid_, "tv": 0}, expires_delta=timedelta(seconds=-5))
    r = await client.get(EXP, headers={"Authorization": f"Bearer {expired}"})
    assert r.status_code == 401 and r.json()["code"] == "AUTH_TOKEN_EXPIRED"
    r = await client.get(EXP, headers={"Authorization": "Bearer not.a.jwt"})
    assert r.status_code == 401 and r.json()["code"] == "AUTH_TOKEN_INVALID"
    bad_sub = create_access_token({"sub": "not-a-uuid", "tv": 0})
    r = await client.get(EXP, headers={"Authorization": f"Bearer {bad_sub}"})
    assert r.status_code == 401 and r.json()["code"] == "AUTH_TOKEN_INVALID"
    r = await client.get(EXP, headers={"Authorization": "Bearer "})
    assert r.status_code in (401, 403)
    r = await client.get(EXP)
    assert r.status_code in (401, 403)
    # khoa tai khoan nhan vien: AUTH_ACCOUNT_LOCKED 403, khong thay du lieu
    await db_execute("UPDATE users SET status='LOCKED' WHERE id = :i", i=shop.staff_w["Authorization"] and (await client.get("/api/v1/auth/me", headers=shop.staff_w)).json()["user"]["id"])
    r = await client.get(EXP, headers=shop.staff_w)
    assert r.status_code == 403 and r.json()["code"] == "AUTH_ACCOUNT_LOCKED"
    # token_version doi -> REVOKED
    await db_execute("UPDATE users SET token_version = token_version + 1 WHERE id = :i", i=uid_)
    r = await client.get(EXP, headers=shop.admin)
    assert r.status_code == 401 and r.json()["code"] == "AUTH_TOKEN_REVOKED"


@pytest.mark.asyncio
async def test_qa_m9_require_any_permission_denied_branch(client):
    shop = await Shop.create(client)          # STAFF mac dinh khong co import.create / debt.pay
    r = await client.get("/api/v1/suppliers", headers=shop.staff)
    assert r.status_code == 403 and r.json()["code"] == "PERMISSION_DENIED"
    assert set(r.json()["details"]["required_any"]) == {"debt.pay", "import.create"}
    ok = await client.get("/api/v1/suppliers", headers=shop.mgr)
    assert ok.status_code == 200


@pytest.mark.asyncio
async def test_qa_m9_require_role_checker_both_branches():
    from types import SimpleNamespace
    from app.core.errors import AppError
    from app.dependencies.auth import require_role
    from app.db.enum import UserRole
    checker = require_role(UserRole.ADMIN)
    assert (await checker(SimpleNamespace(role="ADMIN"))).role == "ADMIN"
    with pytest.raises(AppError) as ei:
        await checker(SimpleNamespace(role="STAFF"))
    assert ei.value.status_code == 403


def test_qa_m9_permissions_validate_overrides_branches():
    from app.core.permissions import validate_overrides
    assert validate_overrides(None) == {"grant": [], "revoke": []}
    assert validate_overrides({"grant": ["cashbook.write"], "revoke": ["sale.create"]}) == {"grant": ["cashbook.write"], "revoke": ["sale.create"]}
    with pytest.raises(ValueError):
        validate_overrides({"grant": ["no.such.flag"]})
    with pytest.raises(ValueError):
        validate_overrides({"grant": ["account.manage"]})            # ADMIN_ONLY khong cap duoc
    assert validate_overrides({"revoke": ["account.manage"]})["revoke"] == ["account.manage"]   # thu hoi thi duoc


def test_qa_m9_permissions_has_all_and_admin_only_stripped():
    from app.core.permissions import effective_permissions, has_all
    assert has_all({"a", "b"}, "a") and not has_all({"a"}, "a", "b") and has_all(set())
    assert "account.manage" not in effective_permissions("STAFF", {"grant": ["account.manage"], "revoke": []})
    assert "account.manage" in effective_permissions("ADMIN", {"grant": [], "revoke": ["account.manage"]})
