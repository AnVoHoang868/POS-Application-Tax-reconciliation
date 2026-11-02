"""M9 hủy phiếu: E8 (ADR-M9-0001 7.2, P-1, P-3, P-8)."""
import asyncio

import pytest

from tests.expenses.m9_helpers import (
    BALANCE_KEYS, EXP, Shop, assert_ledger_consistent, audit_rows, balance, find_numbers, ledger_rows, uid,
)
from tests.helpers import db_execute


def void_url(eid: str) -> str:
    return f"{EXP}/{eid}/void"


@pytest.mark.asyncio
async def test_void_expense_posts_counter_row_and_restores_balance(client):
    shop = await Shop.create(client)
    acc, cat = await shop.account(5_000_000), await shop.category()
    _, body = await shop.expense(cat, acc, 1_500_000)
    assert await balance(acc["id"]) == 3_500_000
    before_rows = await db_execute("SELECT id::text, signed_amount, balance_after FROM account_transactions "
                                   "WHERE ref_id = :i", i=body["id"])

    res = await client.post(void_url(body["id"]), headers={**shop.admin, "X-Device-Id": "dev-v"},
                            json={"reason": "  Nhập nhầm số tiền  "})
    assert res.status_code == 200, res.text
    data = res.json()
    assert data["status"] == "VOIDED" and data["void_reason"] == "Nhập nhầm số tiền"
    assert data["voided_by"]["id"] == shop.owner["user"]["id"] and data["voided_at"].endswith("Z")
    assert [(e["txn_type"], e["signed_amount"], e["ref_type"]) for e in data["ledger_entries"]] == [
        ("EXPENSE_OUT", -1_500_000, "EXPENSE"), ("EXPENSE_OUT", 1_500_000, "EXPENSE_VOID")]
    assert find_numbers(data, BALANCE_KEYS) == []
    assert await balance(acc["id"]) == 5_000_000
    await assert_ledger_consistent(acc["id"])

    # sổ cái chỉ ghi thêm: dòng gốc không đổi (I-M9-b)
    after_rows = await db_execute("SELECT id::text, signed_amount, balance_after FROM account_transactions "
                                  "WHERE ref_id = :i ORDER BY occurred_at", i=body["id"])
    assert after_rows[0] == before_rows[0] and len(after_rows) == 2
    rows = await ledger_rows(body["id"])
    assert rows[1]["signed_amount"] == -rows[0]["signed_amount"] and rows[1]["account_id"] == rows[0]["account_id"]
    note = (await db_execute("SELECT note FROM account_transactions WHERE ref_type = 'EXPENSE_VOID' AND ref_id = :i",
                             i=body["id"]))[0][0]
    assert note == "Hủy phiếu chi PC000001"

    logs = [log for log in await audit_rows(body["id"]) if log["action"] == "VOID"]
    assert len(logs) == 1 and logs[0]["module"] == "EXPENSE" and logs[0]["summary"] == "Nhập nhầm số tiền"
    assert logs[0]["before"] == {"status": "ACTIVE"} and logs[0]["after"]["status"] == "VOIDED"
    assert logs[0]["after"]["voided_by"] == shop.owner["user"]["id"] and logs[0]["device_id"] == "dev-v"

    # GET shows the same two entries; voided shows in list but not in summary
    got = (await client.get(f"{EXP}/{body['id']}", headers=shop.admin)).json()
    assert got["status"] == "VOIDED" and len(got["ledger_entries"]) == 2


@pytest.mark.asyncio
async def test_void_twice_is_409_and_changes_nothing(client):
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(1_000), await shop.category()
    _, body = await shop.expense(cat, acc, 400)
    first = await client.post(void_url(body["id"]), headers=shop.admin, json={"reason": "một"})
    assert first.status_code == 200
    second = await client.post(void_url(body["id"]), headers=shop.admin, json={"reason": "hai"})
    assert second.status_code == 409 and second.json()["code"] == "EXPENSE_ALREADY_VOIDED"
    det = second.json()["details"]
    assert det["status"] == "VOIDED" and det["voided_by"] == shop.owner["user"]["id"] and det["voided_at"].endswith("Z")
    assert await balance(acc["id"]) == 1_000 and len(await ledger_rows(body["id"])) == 2
    assert (await client.get(f"{EXP}/{body['id']}", headers=shop.admin)).json()["void_reason"] == "một"


@pytest.mark.asyncio
@pytest.mark.parametrize("payload", [{}, {"reason": ""}, {"reason": "   "}, {"reason": "x" * 501}, {"reason": None},
                                     {"reason": "ok", "extra": 1}])
async def test_void_reason_validation(client, payload):
    shop = await Shop.create(client, roles=False)
    _, body = await shop.expense(await shop.category(), await shop.account(100), 10)
    res = await client.post(void_url(body["id"]), headers=shop.admin, json=payload)
    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"
    assert (await client.get(f"{EXP}/{body['id']}", headers=shop.admin)).json()["status"] == "ACTIVE"


@pytest.mark.asyncio
async def test_void_reason_length_boundary_one_and_500(client):
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(100), await shop.category()
    _, b1 = await shop.expense(cat, acc, 10)
    _, b2 = await shop.expense(cat, acc, 10)
    assert (await client.post(void_url(b1["id"]), headers=shop.admin, json={"reason": "x"})).status_code == 200
    assert (await client.post(void_url(b2["id"]), headers=shop.admin, json={"reason": "y" * 500})).status_code == 200


@pytest.mark.asyncio
async def test_void_other_income_with_insufficient_balance_is_422_with_required_only(client):
    shop = await Shop.create(client, roles=False)
    acc = await shop.account(0)
    chi, thu = await shop.category("c", "EXPENSE"), await shop.category("t", "OTHER_INCOME")
    _, income = await shop.expense(thu, acc, 500)
    await shop.expense(chi, acc, 500)           # tiêu hết số tiền đã thu
    assert await balance(acc["id"]) == 0
    res = await client.post(void_url(income["id"]), headers=shop.admin, json={"reason": "nhầm"})
    assert res.status_code == 422 and res.json()["code"] == "ACCOUNT_BALANCE_INSUFFICIENT"
    assert res.json()["details"] == {"required": 500}
    assert (await client.get(f"{EXP}/{income['id']}", headers=shop.admin)).json()["status"] == "ACTIVE"
    assert len(await ledger_rows(income["id"])) == 1 and await balance(acc["id"]) == 0


@pytest.mark.asyncio
async def test_void_other_income_exact_balance_and_one_short(client):
    shop = await Shop.create(client, roles=False)
    acc = await shop.account(0)
    chi, thu = await shop.category("c", "EXPENSE"), await shop.category("t", "OTHER_INCOME")
    _, income = await shop.expense(thu, acc, 500)
    await shop.expense(chi, acc, 1)             # còn 499: thiếu đúng 1 đồng
    short = await client.post(void_url(income["id"]), headers=shop.admin, json={"reason": "nhầm"})
    assert short.status_code == 422 and short.json()["details"] == {"required": 500}
    await shop.expense(thu, acc, 1)             # còn 500: đủ đúng bằng
    ok = await client.post(void_url(income["id"]), headers=shop.admin, json={"reason": "nhầm"})
    assert ok.status_code == 200 and await balance(acc["id"]) == 0


@pytest.mark.asyncio
async def test_void_other_income_allow_negative_account(client):
    shop = await Shop.create(client, roles=False)
    acc = await shop.account(0, allow_negative=True)
    chi, thu = await shop.category("c", "EXPENSE"), await shop.category("t", "OTHER_INCOME")
    _, income = await shop.expense(thu, acc, 500)
    await shop.expense(chi, acc, 500)
    res = await client.post(void_url(income["id"]), headers=shop.admin, json={"reason": "nhầm"})
    assert res.status_code == 200 and await balance(acc["id"]) == -500


@pytest.mark.asyncio
async def test_void_when_account_closed_is_422_and_inactive_is_allowed(client):
    shop = await Shop.create(client, roles=False)
    cat = await shop.category()
    closed = await shop.account(1_000)
    _, on_closed = await shop.expense(cat, closed, 1_000)
    # đưa số dư về 0 rồi đóng: phiếu chi 1.000 đã làm số dư 0
    assert (await client.post(f"/api/v1/accounts/{closed['id']}/close", headers=shop.admin)).status_code == 200
    res = await client.post(void_url(on_closed["id"]), headers=shop.admin, json={"reason": "x"})
    assert res.status_code == 422 and res.json()["code"] == "ACCOUNT_CLOSED"
    assert await balance(closed["id"]) == 0 and len(await ledger_rows(on_closed["id"])) == 1

    inactive = await shop.account(1_000)
    _, on_inactive = await shop.expense(cat, inactive, 400)
    assert (await client.patch(f"/api/v1/accounts/{inactive['id']}", headers=shop.admin,
                               json={"status": "INACTIVE"})).status_code == 200
    ok = await client.post(void_url(on_inactive["id"]), headers=shop.admin, json={"reason": "x"})
    assert ok.status_code == 200 and await balance(inactive["id"]) == 1_000


@pytest.mark.asyncio
async def test_void_then_new_expense_gets_new_code(client):
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(1_000), await shop.category()
    r1, b1 = await shop.expense(cat, acc, 100)
    await client.post(void_url(b1["id"]), headers=shop.admin, json={"reason": "x"})
    r2, _ = await shop.expense(cat, acc, 100)
    assert (r1.json()["expense_code"], r2.json()["expense_code"]) == ("PC000001", "PC000002")


@pytest.mark.asyncio
async def test_void_permissions_only_admin_and_store_isolation(client):
    shop = await Shop.create(client)
    other = await Shop.create(client, roles=False)
    acc, cat = await shop.account(10_000), await shop.category()
    _, body = await shop.expense(cat, acc, 100)
    for label, h in (("mgr", shop.mgr), ("staff_w", shop.staff_w), ("staff", shop.staff),
                     ("mgr_revoked", shop.mgr_revoked)):
        res = await client.post(void_url(body["id"]), headers=h, json={"reason": "x"})
        assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED", label
    # 403 trước 400 (dependency quyền chạy trước khi kiểm thân)
    assert (await client.post(void_url(body["id"]), headers=shop.mgr, json={})).status_code == 403
    for target in (body["id"], uid()):
        res = await client.post(void_url(target), headers=other.admin, json={"reason": "x"})
        assert res.status_code == 404 and res.json()["code"] == "NOT_FOUND"
    assert (await client.post(void_url(uid()), headers=shop.admin, json={"reason": "x"})).status_code == 404
    assert (await client.get(f"{EXP}/{body['id']}", headers=shop.admin)).json()["status"] == "ACTIVE"
    assert await balance(acc["id"]) == 9_900


@pytest.mark.asyncio
async def test_concurrent_void_exactly_one_wins(client):
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(10_000), await shop.category()
    _, body = await shop.expense(cat, acc, 1_000)
    results = await asyncio.gather(*[client.post(void_url(body["id"]), headers=shop.admin, json={"reason": "song song"})
                                     for _ in range(8)])
    codes = sorted(r.status_code for r in results)
    assert codes == [200] + [409] * 7, codes
    assert {r.json()["code"] for r in results if r.status_code == 409} == {"EXPENSE_ALREADY_VOIDED"}
    assert await balance(acc["id"]) == 10_000 and len(await ledger_rows(body["id"])) == 2
    await assert_ledger_consistent(acc["id"])


@pytest.mark.asyncio
async def test_void_in_parallel_with_new_expenses_keeps_ledger_consistent(client):
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(10_000), await shop.category()
    olds = [(await shop.expense(cat, acc, 100))[1]["id"] for _ in range(4)]

    async def void(eid):
        return await client.post(void_url(eid), headers=shop.admin, json={"reason": "x"})

    async def create():
        return (await shop.expense(cat, acc, 50, expect=None))[0]

    out = await asyncio.gather(*[void(e) for e in olds], *[create() for _ in range(4)])
    assert all(r.status_code in (200, 201) for r in out), [r.text for r in out]
    assert await balance(acc["id"]) == 10_000 - 4 * 50
    await assert_ledger_consistent(acc["id"])


@pytest.mark.asyncio
async def test_invariants_i_m9_a_b_c_hold_after_mixed_operations(client):
    shop = await Shop.create(client, roles=False)
    acc = await shop.account(100_000)
    chi, thu = await shop.category("c", "EXPENSE"), await shop.category("t", "OTHER_INCOME")
    ids = []
    for i in range(3):
        ids.append((await shop.expense(chi, acc, 100 + i))[1]["id"])
        ids.append((await shop.expense(thu, acc, 200 + i))[1]["id"])
    await client.post(void_url(ids[0]), headers=shop.admin, json={"reason": "x"})
    await client.post(void_url(ids[3]), headers=shop.admin, json={"reason": "x"})

    bad_a = await db_execute(
        "SELECT e.id FROM expenses e JOIN expense_categories c ON c.id = e.category_id "
        "WHERE e.store_id = :s AND (SELECT count(*) FROM account_transactions t WHERE t.ref_type='EXPENSE' AND "
        "t.ref_id = e.id AND t.account_id = e.account_id AND t.signed_amount = CASE WHEN c.type='EXPENSE' "
        "THEN -e.amount ELSE e.amount END AND t.txn_type = CASE WHEN c.type='EXPENSE' THEN 'EXPENSE_OUT' "
        "ELSE 'INCOME_IN' END) <> 1", s=shop.store_id)
    assert bad_a == []
    bad_b = await db_execute(
        "SELECT e.id FROM expenses e WHERE e.store_id = :s AND (e.status = 'VOIDED') <> "
        "((SELECT count(*) FROM account_transactions v WHERE v.ref_type='EXPENSE_VOID' AND v.ref_id = e.id) = 1)",
        s=shop.store_id)
    assert bad_b == []
    bad_b2 = await db_execute(
        "SELECT e.id FROM expenses e JOIN account_transactions o ON o.ref_type='EXPENSE' AND o.ref_id = e.id "
        "JOIN account_transactions v ON v.ref_type='EXPENSE_VOID' AND v.ref_id = e.id "
        "WHERE e.store_id = :s AND (v.txn_type <> o.txn_type OR v.account_id <> o.account_id "
        "OR v.signed_amount <> -o.signed_amount)", s=shop.store_id)
    assert bad_b2 == []
    bad_c = await db_execute(
        "SELECT e.id FROM expenses e JOIN expense_categories c ON c.id = e.category_id WHERE e.store_id = :s AND NOT "
        "((c.type='EXPENSE' AND e.expense_code ~ '^PC[0-9]{6,}$') OR (c.type='OTHER_INCOME' AND "
        "e.expense_code ~ '^PT[0-9]{6,}$'))", s=shop.store_id)
    assert bad_c == []
    await assert_ledger_consistent(acc["id"])
