"""M10 round D, R3-07: rematch with `account_id` is batched too; an account that goes busy between batches is reported
(skipped_accounts + partial audit row) even though part of its rows was already rematched."""
from __future__ import annotations

import uuid
from types import SimpleNamespace

import pytest
from sqlalchemy import text

from app.core.errors import AppError
from app.modules.reconciliation import rematch, txn_guard
from app.modules.reconciliation.rematch import RematchService
from tests.m3_helpers import db_session

from m10_b2a_helpers import seed_result
from m10_b2b_helpers import LOCK_SQL, RECON, audit_rows, lock_key

URL = f"{RECON}/rematch"


def actor_of(shop):
    return SimpleNamespace(id=uuid.UUID(shop["admin_id"]), store_id=uuid.UUID(shop["store_id"]))


async def _seed(rs, n):
    for i in range(n):
        await seed_result(rs, amount=50_000 + i, desc="khong co ma")


def _count_begins(monkeypatch, *, on_call=None):
    calls: list[int] = []
    real = txn_guard.begin_account_write

    async def spy(db, account_id):
        calls.append(1)
        if on_call is not None:
            await on_call(len(calls), real, db, account_id)
        else:
            await real(db, account_id)

    monkeypatch.setattr(txn_guard, "begin_account_write", spy)
    return calls


class TestExplicitAccountIsBatched:
    async def test_each_batch_is_its_own_transaction_and_there_is_one_audit_row(self, client, rs, monkeypatch):
        monkeypatch.setattr(rematch, "REMATCH_BATCH_ROWS", 2)
        await _seed(rs, 5)
        calls = _count_begins(monkeypatch)
        res = await client.post(URL, headers=rs["admin"], json={"account_id": rs["bank"]["id"]})
        assert res.status_code == 200 and res.json()["checked"] == 5 and res.json()["skipped_accounts"] == []
        assert len(calls) == 3                                           # 2 + 2 + 1: three transactions, one lock key
        [row] = await audit_rows(rs, "REMATCH")
        assert row[3]["checked"] == 5 and "partial" not in row[3]

    async def test_a_small_account_keeps_the_audit_row_in_the_same_transaction(self, client, rs, monkeypatch):
        monkeypatch.setattr(rematch, "REMATCH_BATCH_ROWS", 10)
        await _seed(rs, 3)
        calls = _count_begins(monkeypatch)
        res = await client.post(URL, headers=rs["admin"], json={"account_id": rs["bank"]["id"]})
        assert res.json()["checked"] == 3 and len(calls) == 1
        assert len(await audit_rows(rs, "REMATCH")) == 1

    async def test_an_account_with_nothing_to_do_still_gets_its_audit_row(self, client, rs):
        res = await client.post(URL, headers=rs["admin"], json={"account_id": rs["bank"]["id"]})
        assert res.status_code == 200 and res.json()["checked"] == 0
        assert len(await audit_rows(rs, "REMATCH")) == 1

    async def test_failure_midway_keeps_the_committed_batches_and_writes_a_partial_row(self, client, rs, monkeypatch):
        monkeypatch.setattr(rematch, "REMATCH_BATCH_ROWS", 2)
        await _seed(rs, 5)

        async def boom_on_second(n, real, db, account_id):
            if n == 2:
                raise RuntimeError("middle failure")
            await real(db, account_id)

        _count_begins(monkeypatch, on_call=boom_on_second)
        async with db_session() as db:
            with pytest.raises(RuntimeError, match="middle failure"):
                await RematchService.run(db, actor_of(rs), uuid.UUID(rs["bank"]["id"]))
        [row] = await audit_rows(rs, "REMATCH")
        assert row[3]["partial"] is True and row[3]["checked"] == 2         # batch 1 stays committed and is recorded


class TestBusyBetweenBatches:
    @staticmethod
    def _go_busy_on_second_batch(account_id: str):
        async def hook(n, real, db, acc):
            if n != 2:
                await real(db, acc)
                return
            async with db_session() as other:                               # "an import" holds the account lock
                await other.execute(text(LOCK_SQL), {"k": lock_key(account_id)})
                try:
                    await real(db, acc)
                finally:
                    await other.rollback()
        return hook

    @pytest.mark.parametrize("explicit", [True, False])
    async def test_busy_after_a_committed_batch_is_reported(self, client, rs, monkeypatch, explicit):
        monkeypatch.setattr(rematch, "REMATCH_BATCH_ROWS", 2)
        await _seed(rs, 5)
        _count_begins(monkeypatch, on_call=self._go_busy_on_second_batch(rs["bank"]["id"]))
        body = {"account_id": rs["bank"]["id"]} if explicit else {}
        res = await client.post(URL, headers=rs["admin"], json=body)
        assert res.status_code == 200, res.text                              # not a 409: batch 1 is already committed
        data = res.json()
        assert data["skipped_accounts"] == [rs["bank"]["id"]] and data["checked"] == 2
        [row] = await audit_rows(rs, "REMATCH")
        assert row[3]["partial"] is True and row[3]["skipped_accounts"] == [rs["bank"]["id"]]
        assert row[3]["checked"] == 2

    async def test_the_skipped_account_is_listed_once(self, client, rs, monkeypatch):
        monkeypatch.setattr(rematch, "REMATCH_BATCH_ROWS", 2)
        await _seed(rs, 5)
        tally = rematch._Tally()
        account = uuid.UUID(rs["bank"]["id"])
        tally.skip(account, midway=True)
        tally.skip(account, midway=False)
        assert tally.skipped == [account] and tally.interrupted is True

    async def test_busy_before_the_first_batch_is_unchanged(self, client, rs, monkeypatch):
        monkeypatch.setattr(rematch, "REMATCH_BATCH_ROWS", 2)
        await _seed(rs, 3)

        async def always_busy(n, real, db, account_id):
            raise AppError("IMPORT_IN_PROGRESS", "busy", 409)

        _count_begins(monkeypatch, on_call=always_busy)
        one = await client.post(URL, headers=rs["admin"], json={"account_id": rs["bank"]["id"]})
        assert one.status_code == 409 and one.json()["code"] == "IMPORT_IN_PROGRESS"
        every = await client.post(URL, headers=rs["admin"], json={})
        assert every.status_code == 200 and every.json()["skipped_accounts"] == [rs["bank"]["id"]]
        [row] = await audit_rows(rs, "REMATCH")
        assert row[3]["skipped_accounts"] == [rs["bank"]["id"]] and "partial" not in row[3]    # nothing was done at all
