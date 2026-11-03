"""M10 round C, L-2: deadlock (40P01), serialization failure (40001) and unhandled IntegrityError map to stable 409 codes
(decision in `txn_guard`), with a full rollback, and the same request can be sent again. Real conditions: a second
connection builds a lock cycle; the settle guard is switched off to let `uq_recon_payment_settled` really fire."""
from __future__ import annotations

import asyncio
import uuid

import pytest
from sqlalchemy import text
from sqlalchemy.exc import DBAPIError, IntegrityError

from app.core.errors import AppError
from app.modules.reconciliation import settle, txn_guard
from tests.m3_helpers import db_session

from m10_b2a_helpers import confirm_by_hand, seed_result
from m10_b2b_helpers import (
    LOCK_SQL, RECON, import_rows, lock_key, manual_body, mb_row, pending, post_manual, row_lock,
)
from m10_helpers import counts


class Orig(Exception):
    def __init__(self, state, message=""):
        super().__init__(message)
        self.sqlstate = state


class TestMapping:
    def test_deadlock_and_serialization(self):
        dead = txn_guard.map_db_error(DBAPIError("s", {}, Orig("40P01")))
        assert (dead.code, dead.status_code, dead.details) == ("IMPORT_IN_PROGRESS", 409, {"reason": "DEADLOCK"})
        ser = txn_guard.map_db_error(DBAPIError("s", {}, Orig("40001")))
        assert ser.details == {"reason": "SERIALIZATION_FAILURE"} and ser.status_code == 409

    def test_resolve_keeps_its_own_code(self):
        busy = AppError("STATE_CONFLICT", "x", 409, {"reason": "LOCK_TIMEOUT"})
        mapped = txn_guard.map_db_error(DBAPIError("s", {}, Orig("40P01")), lock_busy=busy)
        assert (mapped.code, mapped.details) == ("STATE_CONFLICT", {"reason": "DEADLOCK"})

    def test_integrity_errors(self):
        settled = txn_guard.map_db_error(IntegrityError(
            "s", {}, Orig("23505", 'duplicate key value violates unique constraint "uq_recon_payment_settled"')))
        assert (settled.code, settled.status_code, settled.details) == (
            "STATE_CONFLICT", 409, {"reason": "PAYMENT_ALREADY_SETTLED"})
        other = txn_guard.map_db_error(IntegrityError("s", {}, Orig("23505", "unique constraint something_else")))
        assert other.details == {"reason": "UNIQUE_CONFLICT"}
        fk = txn_guard.map_db_error(IntegrityError("s", {}, Orig("23503")))
        assert fk.details == {"reason": "REFERENCE_CONFLICT"}
        assert txn_guard.map_db_error(IntegrityError("s", {}, Orig("23514"))) is None      # CHECK: a defect, stays 500
        assert txn_guard.map_db_error(IntegrityError("s", {}, Orig("23502"))) is None
        assert txn_guard.map_db_error(DBAPIError("s", {}, Orig("23505"))) is None          # not an IntegrityError

    def test_messages_hold_no_sql(self):
        for state in ("40P01", "40001"):
            assert "SELECT" not in txn_guard.map_db_error(DBAPIError("s", {}, Orig(state))).message


async def _cycle(db, account_id: str, request_coro):
    """`db` already holds a row lock the request will wait on; once the request holds the account advisory lock, `db`
    asks for that advisory lock: a lock cycle the server breaks at `deadlock_timeout` (1 s), victim = the request."""
    request = asyncio.create_task(request_coro)
    await asyncio.sleep(0.4)
    blocker = asyncio.create_task(db.execute(text(LOCK_SQL), {"k": lock_key(account_id)}))
    response = await asyncio.wait_for(request, 20)
    await asyncio.wait_for(blocker, 20)          # granted as soon as the request rolled back
    await db.rollback()
    return response


def assert_conflict(res, reason):
    assert res.status_code == 409, res.text
    assert res.json()["code"] == "IMPORT_IN_PROGRESS" and res.json()["details"] == {"reason": reason}
    assert "SELECT" not in res.text
    assert res.envelope["request_id"]


class TestRealDeadlock:
    async def test_manual_entry_then_retry_with_the_same_id(self, client, rs):
        payment = await pending(client, rs, 100_000)
        n = await counts()
        body = manual_body(rs, amount=100_000, desc=payment["transfer_code"])
        async with db_session() as db:
            await row_lock(db, "invoices", payment["invoice_id"])
            res = await _cycle(db, rs["bank"]["id"], post_manual(client, rs, body))
        assert_conflict(res, "DEADLOCK")
        assert await counts() == n                                   # rolled back: nothing written
        retry = await post_manual(client, rs, body)                  # the same id is accepted
        assert retry.status_code == 201, retry.text
        assert retry.json()["reconciliation"]["result"] == "MATCHED"

    async def test_import_then_retry_with_the_same_batch(self, client, rs):
        payment = await pending(client, rs, 100_000)
        n = await counts()
        batch = uuid.uuid4()
        rows = [mb_row(100_000, payment["transfer_code"])]
        async with db_session() as db:
            await row_lock(db, "invoices", payment["invoice_id"])
            res = await _cycle(db, rs["bank"]["id"], import_rows(client, rs, rows, batch=batch))
        assert_conflict(res, "DEADLOCK")
        assert await counts() == n
        retry = await import_rows(client, rs, rows, batch=batch)
        assert retry.status_code == 200, retry.text
        assert retry.json()["results"]["matched"] == 1


@pytest.fixture
def no_settle_guard(monkeypatch):
    async def passthrough(db, store_id, decisions):
        return decisions
    monkeypatch.setattr(settle, "_drop_double_settlement", passthrough)


async def _settled_payment(client, rs, amount=150_000):
    payment = await pending(client, rs, amount)
    assert (await confirm_by_hand(client, rs, payment)).status_code == 200
    first = await post_manual(client, rs, manual_body(rs, amount=amount, desc=payment["transfer_code"]))
    assert first.status_code == 201 and first.json()["reconciliation"]["result"] == "MANUAL_CONFIRMED"
    return payment


class TestRealUniqueViolation:
    async def test_manual_entry(self, client, rs, no_settle_guard):
        payment = await _settled_payment(client, rs)
        n = await counts()
        body = manual_body(rs, amount=150_000, desc=payment["transfer_code"])
        res = await post_manual(client, rs, body)
        assert res.status_code == 409, res.text
        assert (res.json()["code"], res.json()["details"]) == ("STATE_CONFLICT", {"reason": "PAYMENT_ALREADY_SETTLED"})
        assert "uq_recon" not in res.text and "INSERT" not in res.text
        assert await counts() == n

    async def test_import_write(self, client, rs, no_settle_guard):
        payment = await _settled_payment(client, rs)
        n = await counts()
        res = await import_rows(client, rs, [mb_row(150_000, payment["transfer_code"])])
        assert res.status_code == 409, res.text
        assert (res.json()["code"], res.json()["details"]) == ("STATE_CONFLICT", {"reason": "PAYMENT_ALREADY_SETTLED"})
        assert await counts() == n

    async def test_rematch(self, client, rs, no_settle_guard):
        payment = await _settled_payment(client, rs)
        await seed_result(rs, amount=150_000, desc=payment["transfer_code"])
        n = await counts()
        res = await client.post(f"{RECON}/rematch", headers=rs["admin"], json={"account_id": rs["bank"]["id"]})
        assert res.status_code == 409, res.text
        assert res.json()["details"] == {"reason": "PAYMENT_ALREADY_SETTLED"}
        assert await counts() == n
