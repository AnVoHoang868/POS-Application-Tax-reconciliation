"""M10 round C: L-4 (rematch of every account in batches, one global rematch per store) and W-4 (the partial audit row is
no longer swallowed silently; `except Exception`, not `BaseException`). Real PostgreSQL, synthetic data."""
from __future__ import annotations

import asyncio
import logging
import uuid
from types import SimpleNamespace

import pytest
from sqlalchemy import text

from app.modules.reconciliation import rematch, txn_guard
from app.modules.reconciliation.rematch import RematchService
from tests.m3_helpers import db_session

from m10_b2a_helpers import recon_row, seed_result
from m10_b2b_helpers import LOCK_SQL, RECON, audit_rows, new_bank, pending, recon_rows
from m10_helpers import counts

URL = f"{RECON}/rematch"


def actor_of(shop):
    return SimpleNamespace(id=uuid.UUID(shop["admin_id"]), store_id=uuid.UUID(shop["store_id"]))


class TestBatches:
    async def test_rows_are_processed_in_batches_and_each_batch_is_one_transaction(self, client, rs, monkeypatch):
        monkeypatch.setattr(rematch, "REMATCH_BATCH_ROWS", 2)
        payments = [await pending(client, rs, 100_000 + 1_000 * i) for i in range(5)]
        for p in payments:
            await seed_result(rs, amount=p["payment_amount"] if "payment_amount" in p else p["amount"],
                              desc=p["transfer_code"])
        begins: list[int] = []
        real = txn_guard.begin_account_write

        async def spy(db, account_id):
            begins.append(1)
            await real(db, account_id)

        monkeypatch.setattr(txn_guard, "begin_account_write", spy)
        res = await client.post(URL, headers=rs["admin"], json={})
        assert res.status_code == 200, res.text
        data = res.json()
        assert (data["checked"], data["changed"]) == (5, 5) and data["results"]["matched"] == 5
        # 5 rows, batch of 2: 2 + 2 + 1 = three transactions for the single account that has candidates, plus none
        # for the cash account (not a bank account)
        assert len(begins) == 3
        assert all(r["result"] == "MATCHED" for r in await recon_rows(rs))
        assert len(await audit_rows(rs, "REMATCH")) == 1                       # still ONE audit row per call

    async def test_exact_multiple_of_the_batch_size_ends(self, client, rs, monkeypatch):
        monkeypatch.setattr(rematch, "REMATCH_BATCH_ROWS", 2)
        for i in range(4):
            await seed_result(rs, amount=50_000 + i, desc="khong co ma")
        res = await client.post(URL, headers=rs["admin"], json={})
        assert (res.json()["checked"], res.json()["changed"]) == (4, 0)

    async def test_settled_results_are_never_touched(self, client, rs, monkeypatch):
        monkeypatch.setattr(rematch, "REMATCH_BATCH_ROWS", 1)
        done = await seed_result(rs, amount=70_000, result="MATCHED", reason=None, desc="da khop")
        open_one = await seed_result(rs, amount=71_000, desc="chua khop")
        before = await recon_row(done["recon_id"])
        res = await client.post(URL, headers=rs["admin"], json={})
        assert res.json()["checked"] == 1
        assert await recon_row(done["recon_id"]) == before
        assert (await recon_row(open_one["recon_id"]))["result"] == "UNMATCHED"

    async def test_with_account_id_it_is_batched_too_one_transaction_per_batch(self, client, rs, monkeypatch):
        """R3-07: no longer one transaction for the whole account; one advisory lock key, taken once per batch."""
        monkeypatch.setattr(rematch, "REMATCH_BATCH_ROWS", 1)
        for i in range(3):
            await seed_result(rs, amount=50_000 + i, desc="khong co ma")
        begins: list[int] = []
        real = txn_guard.begin_account_write

        async def spy(db, account_id):
            begins.append(1)
            await real(db, account_id)

        monkeypatch.setattr(txn_guard, "begin_account_write", spy)
        res = await client.post(URL, headers=rs["admin"], json={"account_id": rs["bank"]["id"]})
        assert res.json()["checked"] == 3
        assert len(begins) == 4          # 1 + 1 + 1 rows, then the empty batch that ends the keyset
        assert len(await audit_rows(rs, "REMATCH")) == 1


class TestOneGlobalRematchPerStore:
    async def test_second_global_call_is_409_and_the_guard_is_freed_afterwards(self, client, rs):
        await seed_result(rs, amount=50_000, desc="khong co ma")
        key = f"m10:rematch-all:{rs['store_id']}"
        async with db_session() as db:
            await db.execute(text(LOCK_SQL), {"k": key})                 # "another process" runs a global rematch
            busy = await client.post(URL, headers=rs["admin"], json={})
            one = await client.post(URL, headers=rs["admin"], json={"account_id": rs["bank"]["id"]})
            await db.rollback()
        assert busy.status_code == 409, busy.text
        assert (busy.json()["code"], busy.json()["details"]) == ("IMPORT_IN_PROGRESS", {"reason": "REMATCH_RUNNING"})
        assert one.status_code == 200                                     # a single-account rematch is not blocked
        ok = await client.post(URL, headers=rs["admin"], json={})
        assert ok.status_code == 200
        again = await client.post(URL, headers=rs["admin"], json={})      # the guard of a finished run was released
        assert again.status_code == 200

    async def test_other_stores_are_not_blocked(self, client, rs):
        from tests.pos.pos_helpers import new_shop
        other = await new_shop(client)
        key = f"m10:rematch-all:{rs['store_id']}"
        async with db_session() as db:
            await db.execute(text(LOCK_SQL), {"k": key})
            res = await client.post(URL, headers=other["admin"], json={})
            await db.rollback()
        assert res.status_code == 200

    async def test_the_guard_is_released_when_the_run_fails(self, client, rs, monkeypatch):
        await seed_result(rs, amount=50_000, desc="khong co ma")

        async def boom(*args, **kwargs):
            raise RuntimeError("boom")

        monkeypatch.setattr(RematchService, "_one_account", staticmethod(boom))
        async with db_session() as db:
            with pytest.raises(RuntimeError):
                await RematchService.run(db, actor_of(rs), None)
        monkeypatch.undo()
        assert (await client.post(URL, headers=rs["admin"], json={})).status_code == 200


class TestPartialAudit:
    async def _two_accounts_with_rows(self, client, rs):
        second = await new_bank(client, {"headers": rs["admin"]})
        await seed_result(rs, amount=50_000, desc="khong co ma")
        await seed_result(rs, amount=51_000, desc="khong co ma", account=second)
        return second

    def _fail_on_second_call(self, monkeypatch):
        real = RematchService._one_account
        calls = []

        async def wrapper(*args, **kwargs):
            calls.append(1)
            if len(calls) == 2:
                raise RuntimeError("middle failure")
            return await real(*args, **kwargs)

        monkeypatch.setattr(RematchService, "_one_account", staticmethod(wrapper))

    async def test_failure_midway_writes_a_partial_row(self, client, rs, monkeypatch):
        await self._two_accounts_with_rows(client, rs)
        self._fail_on_second_call(monkeypatch)
        async with db_session() as db:
            with pytest.raises(RuntimeError, match="middle failure"):
                await RematchService.run(db, actor_of(rs), None)
        rows = await audit_rows(rs, "REMATCH")
        assert len(rows) == 1 and rows[0][3]["partial"] is True and rows[0][3]["checked"] == 1

    async def test_a_failing_audit_is_logged_not_swallowed_and_the_original_error_wins(
            self, client, rs, monkeypatch, caplog):
        await self._two_accounts_with_rows(client, rs)
        self._fail_on_second_call(monkeypatch)

        def broken_audit(*args, **kwargs):
            raise ValueError("audit down")

        monkeypatch.setattr(rematch, "audit", broken_audit)
        caplog.set_level(logging.ERROR, logger="app.reconciliation.rematch")
        async with db_session() as db:
            with pytest.raises(RuntimeError, match="middle failure"):
                await RematchService.run(db, actor_of(rs), None)
        records = [r for r in caplog.records if "partial audit not written" in r.getMessage()]
        assert len(records) == 1 and records[0].exc_info is not None            # logger.exception: traceback kept
        message = records[0].getMessage()
        assert rs["store_id"] in message and "khong co ma" not in message and rs["bank"]["account_number"] not in message
        assert await audit_rows(rs, "REMATCH") == []

    async def test_cancellation_is_not_swallowed(self, client, rs, monkeypatch):
        """`except BaseException` is gone: a cancelled run still raises CancelledError (and writes its partial row)."""
        await self._two_accounts_with_rows(client, rs)
        real = RematchService._one_account
        calls = []

        async def wrapper(*args, **kwargs):
            calls.append(1)
            if len(calls) == 2:
                raise asyncio.CancelledError()
            return await real(*args, **kwargs)

        monkeypatch.setattr(RematchService, "_one_account", staticmethod(wrapper))
        async with db_session() as db:
            with pytest.raises(asyncio.CancelledError):
                await RematchService.run(db, actor_of(rs), None)
        rows = await audit_rows(rs, "REMATCH")
        assert len(rows) == 1 and rows[0][3]["partial"] is True
