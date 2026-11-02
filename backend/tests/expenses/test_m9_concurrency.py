"""M9 đồng thời: khóa tài khoản, không lost update, không deadlock (ADR-M9-0001 7.1, 7.4; AC-M9-38..41, 72)."""
import asyncio

import pytest

from tests.expenses.m9_helpers import (
    ACCOUNTS, EXP, Shop, assert_ledger_consistent, balance, ledger_rows, uid,
)
from tests.helpers import db_execute


@pytest.mark.asyncio
async def test_two_expenses_race_for_exact_balance_only_one_wins(client):
    for _ in range(5):  # lặp để lộ race (không chỉ chạy may mắn một lần)
        shop = await Shop.create(client, roles=False)
        acc, cat = await shop.account(1_000), await shop.category()
        a, b = await asyncio.gather(shop.expense(cat, acc, 800, expect=None), shop.expense(cat, acc, 800, expect=None))
        codes = sorted([a[0].status_code, b[0].status_code])
        assert codes == [201, 422], codes
        loser = a[0] if a[0].status_code == 422 else b[0]
        assert loser.json()["code"] == "ACCOUNT_BALANCE_INSUFFICIENT" and loser.json()["details"] == {"required": 800}
        assert await balance(acc["id"]) == 200
        await assert_ledger_consistent(acc["id"])


@pytest.mark.asyncio
async def test_many_parallel_expenses_no_lost_update_and_unique_sequential_codes(client):
    shop = await Shop.create(client, roles=False)
    acc = await shop.account(10_000)
    chi, thu = await shop.category("c", "EXPENSE"), await shop.category("t", "OTHER_INCOME")
    jobs = []
    for i in range(10):
        jobs.append(shop.expense(chi, acc, 100 + i, expect=None))
        jobs.append(shop.expense(thu, acc, 50 + i, expect=None))
    out = await asyncio.gather(*jobs)
    assert all(r.status_code == 201 for r, _ in out), [r.text for r, _ in out if r.status_code != 201]
    expected = 10_000 - sum(100 + i for i in range(10)) + sum(50 + i for i in range(10))
    assert await balance(acc["id"]) == expected
    await assert_ledger_consistent(acc["id"])
    codes = [r.json()["expense_code"] for r, _ in out]
    assert len(set(codes)) == 20
    assert sorted(c for c in codes if c.startswith("PC")) == [f"PC{i:06d}" for i in range(1, 11)]
    assert sorted(c for c in codes if c.startswith("PT")) == [f"PT{i:06d}" for i in range(1, 11)]
    # occurred_at (lấy sau khi khóa) tăng cùng chiều balance_after
    rows = await db_execute("SELECT balance_after FROM account_transactions WHERE account_id = :a "
                            "AND ref_type = 'EXPENSE' ORDER BY occurred_at, id", a=acc["id"])
    running = 10_000
    sums = await db_execute("SELECT signed_amount FROM account_transactions WHERE account_id = :a "
                            "AND ref_type = 'EXPENSE' ORDER BY occurred_at, id", a=acc["id"])
    for (after,), (signed,) in zip(rows, sums):
        running += int(signed)
        assert int(after) == running



@pytest.mark.asyncio
async def test_expense_in_parallel_with_transfer_from_same_account(client):
    for _ in range(3):
        shop = await Shop.create(client, roles=False)
        src, dst = await shop.account(1_000), await shop.account(0)
        cat = await shop.category()

        async def transfer():
            return await client.post(f"{ACCOUNTS}/transfer", headers=shop.admin, json={
                "id": uid(), "from_account_id": src["id"], "to_account_id": dst["id"], "amount": 700})

        t, e = await asyncio.gather(transfer(), shop.expense(cat, src, 700, expect=None))
        codes = sorted([t.status_code, e[0].status_code])
        assert codes == [201, 422], codes  # chỉ một trong hai đủ tiền
        assert await balance(src["id"]) == 300
        await assert_ledger_consistent(src["id"])
        await assert_ledger_consistent(dst["id"])


@pytest.mark.asyncio
async def test_opposite_transfers_and_expenses_do_not_deadlock(client):
    shop = await Shop.create(client, roles=False)
    a, b = await shop.account(100_000), await shop.account(100_000)
    cat = await shop.category()

    async def transfer(x, y):
        return await client.post(f"{ACCOUNTS}/transfer", headers=shop.admin, json={
            "id": uid(), "from_account_id": x["id"], "to_account_id": y["id"], "amount": 10})

    jobs = []
    for _ in range(6):
        jobs += [transfer(a, b), transfer(b, a), shop.expense(cat, a, 5, expect=None), shop.expense(cat, b, 5, expect=None)]
    out = await asyncio.wait_for(asyncio.gather(*jobs), timeout=60)
    statuses = [(o[0] if isinstance(o, tuple) else o).status_code for o in out]
    assert set(statuses) == {201}
    assert await balance(a["id"]) + await balance(b["id"]) == 200_000 - 12 * 5
    await assert_ledger_consistent(a["id"])
    await assert_ledger_consistent(b["id"])


@pytest.mark.asyncio
async def test_parallel_voids_of_different_expenses_restore_exact_amounts(client):
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(100_000), await shop.category()
    bodies = [(await shop.expense(cat, acc, 1_000 + i))[1] for i in range(8)]
    res = await asyncio.gather(*[client.post(f"{EXP}/{b['id']}/void", headers=shop.admin, json={"reason": "x"})
                                 for b in bodies])
    assert all(r.status_code == 200 for r in res)
    assert await balance(acc["id"]) == 100_000
    for b in bodies:
        assert len(await ledger_rows(b["id"])) == 2
    await assert_ledger_consistent(acc["id"])


@pytest.mark.asyncio
async def test_repeated_void_race_thirty_rounds_keep_invariants(client):
    """NFR 12.1: 30 lượt kịch bản hủy song song, 0 vi phạm I-05 và I-M9-b."""
    shop = await Shop.create(client, roles=False)
    acc, cat = await shop.account(1_000_000), await shop.category()
    for _ in range(30):
        _, body = await shop.expense(cat, acc, 100)
        res = await asyncio.gather(*[client.post(f"{EXP}/{body['id']}/void", headers=shop.admin, json={"reason": "r"})
                                     for _ in range(3)])
        assert sorted(r.status_code for r in res) == [200, 409, 409]
    assert await balance(acc["id"]) == 1_000_000
    await assert_ledger_consistent(acc["id"])
    voided = (await db_execute("SELECT count(*) FROM expenses WHERE store_id = :s AND status = 'VOIDED'",
                               s=shop.store_id))[0][0]
    void_rows = (await db_execute("SELECT count(*) FROM account_transactions WHERE store_id = :s "
                                  "AND ref_type = 'EXPENSE_VOID'", s=shop.store_id))[0][0]
    assert voided == void_rows == 30
