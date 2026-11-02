"""SEC-M9-01: POST /accounts/transfer gửi song song cùng id chỉ ghi một lần."""
import asyncio
import uuid

import pytest
from sqlalchemy.exc import DBAPIError

from tests.helpers import db_execute, register_store

API = "/api/v1/accounts"


async def _acc(client, h, opening):
    res = await client.post(API, headers=h, json={"name": f"A{uuid.uuid4().hex[:6]}", "account_type": "CASH",
                                                  "opening_balance": opening})
    assert res.status_code == 201, res.text
    return res.json()


async def _bal(aid):
    return int((await db_execute("SELECT current_balance FROM accounts WHERE id = :i", i=aid))[0][0])


async def _rows(tid):
    return await db_execute("SELECT account_id::text, signed_amount FROM account_transactions "
                            "WHERE ref_type = 'ACCOUNT_TRANSFER' AND ref_id = :i", i=tid)


@pytest.mark.asyncio
async def test_parallel_same_id_same_content_posts_once_thirty_rounds(client):
    o = await register_store(client)
    h = o["headers"]
    src, dst = await _acc(client, h, 1_000_000), await _acc(client, h, 0)
    for round_no in range(30):
        tid = str(uuid.uuid4())
        body = {"id": tid, "from_account_id": src["id"], "to_account_id": dst["id"], "amount": 1_000,
                "note": f"vòng {round_no}"}
        res = await asyncio.gather(*[client.post(f"{API}/transfer", headers=h, json=body) for _ in range(4)])
        assert sorted(r.status_code for r in res) == [200, 200, 200, 201], [r.text for r in res]
        assert len(await _rows(tid)) == 2
        assert len({tuple(t["id"] for t in r.json()["transactions"]) for r in res}) == 1
    assert await _bal(src["id"]) == 1_000_000 - 30 * 1_000 and await _bal(dst["id"]) == 30 * 1_000
    total = (await db_execute("SELECT COALESCE(SUM(signed_amount),0) FROM account_transactions "
                              "WHERE account_id = :i", i=src["id"]))[0][0]
    assert int(total) == await _bal(src["id"])


@pytest.mark.asyncio
async def test_parallel_same_id_different_content_one_winner_others_409(client):
    o = await register_store(client)
    h = o["headers"]
    src, dst = await _acc(client, h, 100_000), await _acc(client, h, 0)
    for _ in range(10):
        tid = str(uuid.uuid4())

        def body(amount, note=None):
            return {"id": tid, "from_account_id": src["id"], "to_account_id": dst["id"], "amount": amount,
                    "note": note}

        variants = [body(100), body(200), body(100, "khác ghi chú"), body(100)]
        res = await asyncio.gather(*[client.post(f"{API}/transfer", headers=h, json=v) for v in variants])
        created = [i for i, r in enumerate(res) if r.status_code == 201]
        assert len(created) == 1, [r.status_code for r in res]
        winner = variants[created[0]]
        for v, r in zip(variants, res):
            if v == winner and r.status_code != 201:
                assert r.status_code == 200
            elif v != winner:
                assert r.status_code == 409 and r.json()["code"] == "DUPLICATE_REQUEST"
                assert r.json()["details"] == {"id": tid}
        assert len(await _rows(tid)) == 2


@pytest.mark.asyncio
async def test_replay_with_different_note_is_409_sequential(client):
    o = await register_store(client)
    h = o["headers"]
    src, dst = await _acc(client, h, 1_000), await _acc(client, h, 0)
    body = {"id": str(uuid.uuid4()), "from_account_id": src["id"], "to_account_id": dst["id"], "amount": 10,
            "note": "a"}
    assert (await client.post(f"{API}/transfer", headers=h, json=body)).status_code == 201
    assert (await client.post(f"{API}/transfer", headers=h, json=body)).status_code == 200
    clash = await client.post(f"{API}/transfer", headers=h, json={**body, "note": "b"})
    assert clash.status_code == 409 and clash.json()["code"] == "DUPLICATE_REQUEST"
    assert await _bal(src["id"]) == 990


@pytest.mark.asyncio
async def test_database_blocks_second_transfer_row_for_same_id_and_account(client):
    o = await register_store(client)
    h = o["headers"]
    src, dst = await _acc(client, h, 1_000), await _acc(client, h, 0)
    tid = str(uuid.uuid4())
    assert (await client.post(f"{API}/transfer", headers=h, json={
        "id": tid, "from_account_id": src["id"], "to_account_id": dst["id"], "amount": 10})).status_code == 201
    with pytest.raises(DBAPIError):
        await db_execute(
            "INSERT INTO account_transactions (id, store_id, account_id, txn_type, signed_amount, balance_after, "
            "ref_type, ref_id, occurred_at) SELECT gen_random_uuid(), store_id, account_id, txn_type, signed_amount, "
            "balance_after, ref_type, ref_id, occurred_at FROM account_transactions WHERE ref_id = :i LIMIT 1", i=tid)
    assert len(await _rows(tid)) == 2
