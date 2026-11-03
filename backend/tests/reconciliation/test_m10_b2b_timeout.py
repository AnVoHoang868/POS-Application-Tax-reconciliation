"""M10 round B2b, group 5: `statement_timeout` (SQLSTATE 57014, asyncpg QueryCanceledError) is `503 OPERATION_TIMEOUT`,
not a 500 (decision in `txn_guard`). The timeout is lowered with monkeypatch; a statement is made slow by a lock held
in a second session (a statement waiting for a lock counts against `statement_timeout`).
"""
from __future__ import annotations

import logging
import uuid

import pytest
from sqlalchemy import text
from sqlalchemy.exc import DBAPIError

from app.modules.reconciliation import txn_guard
from tests.helpers import db_execute
from tests.m3_helpers import db_session, fetch_rows

from m10_b2a_helpers import recon_row, resolve, seed_result
from m10_b2b_helpers import RECON, BANK_TXNS, import_rows, manual_body, mb_row, pending, post_manual, row_lock
from m10_helpers import counts

SQL_SECRET = "NGUYEN VAN KIEM THU"


@pytest.fixture
def fast_timeout(monkeypatch):
    monkeypatch.setattr(txn_guard, "STATEMENT_TIMEOUT", "1ms")


def assert_timeout(res):
    assert res.status_code == 503, res.text
    assert res.json()["code"] == "OPERATION_TIMEOUT"
    assert res.json()["details"] == {"reason": "STATEMENT_TIMEOUT"}
    assert "SELECT" not in res.text and "INSERT" not in res.text and SQL_SECRET not in res.text
    assert res.envelope["request_id"]


class TestMapping:
    async def test_a_real_timeout_is_a_dbapi_error_with_sqlstate_57014(self, client):
        async with db_session() as db:
            await db.execute(text("SET LOCAL statement_timeout = '50ms'"))
            with pytest.raises(DBAPIError) as exc:
                await db.execute(text("SELECT pg_sleep(2)"))
            assert txn_guard.sqlstate(exc.value) == "57014"
            mapped = txn_guard.map_db_error(exc.value)
            assert (mapped.code, mapped.status_code) == ("OPERATION_TIMEOUT", 503)
            await db.rollback()

    def test_lock_timeout_and_unknown_codes(self):
        class Orig(Exception):
            def __init__(self, state):
                self.sqlstate = state

        lock = txn_guard.map_db_error(DBAPIError("s", {}, Orig("55P03")))
        assert (lock.code, lock.status_code, lock.details) == ("IMPORT_IN_PROGRESS", 409, {"reason": "LOCK_TIMEOUT"})
        assert txn_guard.map_db_error(DBAPIError("s", {}, Orig("23505"))) is None
        assert txn_guard.map_db_error(DBAPIError("s", {}, Orig(None))) is None
        custom = txn_guard.operation_timeout()
        assert custom.status_code == 503 and "SELECT" not in custom.message


class TestEndpoints:
    async def test_import_write(self, client, rs, fast_timeout):
        n = await counts()
        async with db_session() as db:
            await row_lock(db, "accounts", rs["bank"]["id"])
            res = await import_rows(client, rs, [mb_row(50_000, "khong ma")])
            await db.rollback()
        assert_timeout(res)
        assert await counts() == n

    async def test_resolve(self, client, rs, fast_timeout):
        seeded = await seed_result(rs, amount=50_000, desc="khong ma")
        n = await counts()
        async with db_session() as db:
            await row_lock(db, "reconciliations", seeded["recon_id"])
            res = await resolve(client, rs["admin"], seeded["recon_id"], "IGNORE", note="bo qua khoan nay")
            await db.rollback()
        assert_timeout(res)
        assert await counts() == n and (await recon_row(seeded["recon_id"]))["processing_status"] == "UNHANDLED"

    async def test_manual_entry(self, client, rs, fast_timeout):
        n = await counts()
        async with db_session() as db:
            await row_lock(db, "accounts", rs["bank"]["id"])
            res = await post_manual(client, rs, manual_body(rs, desc="khong ma"))
            await db.rollback()
        assert_timeout(res)
        assert await counts() == n

    async def test_rematch(self, client, rs, fast_timeout):
        payment = await pending(client, rs, 100_000)
        seeded = await seed_result(rs, amount=100_000, desc=payment["transfer_code"])
        n = await counts()
        async with db_session() as db:
            await row_lock(db, "reconciliations", seeded["recon_id"])
            res = await client.post(f"{RECON}/rematch", headers=rs["admin"], json={"account_id": rs["bank"]["id"]})
            await db.rollback()
        assert_timeout(res)
        assert await counts() == n and (await recon_row(seeded["recon_id"]))["result"] == "UNMATCHED"

    async def test_rematch_all_accounts_also_maps_the_timeout(self, client, rs, fast_timeout):
        payment = await pending(client, rs, 100_000)
        seeded = await seed_result(rs, amount=100_000, desc=payment["transfer_code"])
        async with db_session() as db:
            await row_lock(db, "reconciliations", seeded["recon_id"])
            res = await client.post(f"{RECON}/rematch", headers=rs["admin"], json={})
            await db.rollback()
        assert_timeout(res)

    async def test_mapping_put(self, client, shop, fast_timeout):
        store, account, _ = shop
        good = {"profile": "MB"}
        async with db_session() as db:
            await db.execute(text("SELECT id FROM stores WHERE id = CAST(:s AS uuid) FOR UPDATE"),
                             {"s": store["store_id"]})
            res = await client.put(f"{RECON}/import-mapping", headers=store["headers"],
                                   json={"account_id": account["id"], "mapping": good})
            await db.rollback()
        assert_timeout(res)
        assert (await client.get(f"{RECON}/import-mapping", headers=store["headers"],
                                 params={"account_id": account["id"]})).json() is None

    async def test_the_service_works_again_right_after_a_timeout(self, client, rs, monkeypatch):
        monkeypatch.setattr(txn_guard, "STATEMENT_TIMEOUT", "1ms")
        async with db_session() as db:
            await row_lock(db, "accounts", rs["bank"]["id"])
            assert_timeout(await post_manual(client, rs, manual_body(rs, desc="khong ma")))
            await db.rollback()
        monkeypatch.setattr(txn_guard, "STATEMENT_TIMEOUT", "60s")
        res = await post_manual(client, rs, manual_body(rs, desc="khong ma"))
        assert res.status_code == 201, res.text

    async def test_timeout_is_logged_without_contents(self, client, rs, fast_timeout, caplog):
        caplog.set_level(logging.DEBUG)
        async with db_session() as db:
            await row_lock(db, "accounts", rs["bank"]["id"])
            res = await post_manual(client, rs, manual_body(rs, desc=f"{SQL_SECRET} chuyen khoan"))
            await db.rollback()
        assert_timeout(res)
        assert SQL_SECRET not in "\n".join(r.getMessage() for r in caplog.records)
