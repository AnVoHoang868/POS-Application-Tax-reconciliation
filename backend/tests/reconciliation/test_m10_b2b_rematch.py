"""M10 round B2b, group 4: POST /reconciliation/rematch (spec 7.6.7, BR-M10-18, AC-M10-42).

Candidates are CREDIT transactions with `result = UNMATCHED` and `processing_status = UNHANDLED` only. Real PostgreSQL.
"""
from __future__ import annotations

import asyncio
import logging
import uuid
from datetime import datetime, timedelta, timezone

import pytest
from sqlalchemy import text

from app.core.config import settings
from tests.helpers import ready_staff, register_store
from tests.m3_helpers import db_session, fetch_rows

from m10_b2a_helpers import (
    assert_invariants_hold, confirm_by_hand, ledger_count, payment_state, recon_row, resolve, seed_debit, seed_result,
)
from m10_b2b_helpers import (
    LOCK_SQL, RECON, audit_rows, lock_key, pending, recon_rows, set_plan,
)
from m10_b2b_helpers import new_bank
from m10_helpers import counts

URL = f"{RECON}/rematch"


async def rematch(client, shop, body=None, headers=None):
    return await client.post(URL, headers=headers or shop["admin"], json=body if body is not None else {})


async def snapshot(shop) -> list[dict]:
    return await recon_rows(shop)


# ------------------------------------------------------------------ AC-M10-42
class TestRematch:
    async def test_unmatched_row_is_matched_when_the_payment_now_exists(self, client, rs):
        payment = await pending(client, rs, 279_000)
        seeded = await seed_result(rs, amount=279_000, desc=f"CK {payment['transfer_code']} cam on")
        res = await rematch(client, rs, {"account_id": rs["bank"]["id"]})
        assert res.status_code == 200, res.text
        data = res.json()
        assert (data["checked"], data["changed"]) == (1, 1) and data["skipped_accounts"] == []
        assert data["results"] == {"matched": 1, "manual_confirmed": 0, "underpaid": 0, "overpaid": 0, "unmatched": 0}
        row = await recon_row(seeded["recon_id"])
        assert row["result"] == "MATCHED" and row["processing_status"] == "RESOLVED"
        assert row["discrepancy_reason"] is None and str(row["payment_id"]) == payment["id"]
        assert (row["expected_amount"], row["actual_amount"]) == (279_000, 279_000)
        assert await payment_state(payment["id"]) == ("CONFIRMED", "BANK_MATCH")
        assert await ledger_count(rs) == 1
        assert len(await audit_rows(rs, "REMATCH")) == 1
        await assert_invariants_hold(rs)

    async def test_without_account_id_every_bank_account_is_processed(self, client, rs):
        second = await new_bank(client, {"headers": rs["admin"]})
        p1 = await pending(client, rs, 100_000)
        p2 = await pending(client, rs, 200_000, bank=second)
        await seed_result(rs, amount=100_000, desc=p1["transfer_code"])
        await seed_result(rs, amount=200_000, desc=p2["transfer_code"], account=second)
        res = await client.post(URL, headers=rs["admin"])                       # no body at all
        assert res.status_code == 200, res.text
        assert (res.json()["checked"], res.json()["changed"], res.json()["results"]["matched"]) == (2, 2, 2)
        assert len(await audit_rows(rs, "REMATCH")) == 1                        # one row per call
        await assert_invariants_hold(rs)

    async def test_nothing_else_is_touched(self, client, rs):
        """MATCHED, MANUAL_CONFIRMED, UNDERPAID, OVERPAID, resolved and ignored results never change, even when their
        text now names a matching PENDING payment; DEBIT rows have no result."""
        pays = [await pending(client, rs, 100_000 + i * 1_000) for i in range(8)]
        kept = []
        kept.append(await seed_result(rs, amount=100_000, result="MATCHED", reason=None, desc=pays[0]["transfer_code"],
                                      payment_id=pays[0]["id"], expected=100_000))
        kept.append(await seed_result(rs, amount=101_000, result="UNDERPAID", reason=None, desc=pays[1]["transfer_code"],
                                      payment_id=pays[1]["id"], expected=102_000))
        kept.append(await seed_result(rs, amount=103_000, result="OVERPAID", reason=None, desc=pays[2]["transfer_code"],
                                      payment_id=pays[2]["id"], expected=102_000))
        kept.append(await seed_result(rs, amount=105_000, desc=pays[3]["transfer_code"], status="RESOLVED"))
        kept.append(await seed_result(rs, amount=104_000, desc=pays[4]["transfer_code"], status="IGNORED"))
        await seed_debit(rs, amount=105_000, desc=pays[5]["transfer_code"])
        target = await seed_result(rs, amount=106_000, desc=pays[6]["transfer_code"])
        before = {r["id"]: r for r in await snapshot(rs)}
        res = await rematch(client, rs)
        assert res.status_code == 200, res.text
        assert (res.json()["checked"], res.json()["changed"]) == (1, 1)
        after = {r["id"]: r for r in await snapshot(rs)}
        for k in kept:
            assert after[uuid.UUID(k["recon_id"])] == before[uuid.UUID(k["recon_id"])]
        assert after[uuid.UUID(target["recon_id"])]["result"] == "MATCHED"
        assert await payment_state(pays[3]["id"]) == ("PENDING", None)           # the ignored / resolved ones stay open
        assert await payment_state(pays[4]["id"]) == ("PENDING", None)
        assert await payment_state(pays[5]["id"]) == ("PENDING", None)
        assert len(await fetch_rows("SELECT 1 FROM reconciliations WHERE store_id = CAST(:s AS uuid) "
                                    "AND bank_transaction_id IN (SELECT id FROM bank_transactions "
                                    "WHERE transaction_type = 'DEBIT' AND store_id = CAST(:s AS uuid))",
                                    s=rs["store_id"])) == 0

    async def test_idempotent_second_run_changes_nothing(self, client, rs):
        payment = await pending(client, rs, 150_000)
        await seed_result(rs, amount=150_000, desc=payment["transfer_code"])
        await seed_result(rs, amount=9_000, desc="khong co ma")
        first = await rematch(client, rs)
        assert (first.json()["checked"], first.json()["changed"]) == (2, 1)
        snap = await snapshot(rs)
        n = await counts()
        second = await rematch(client, rs)
        assert second.status_code == 200
        assert (second.json()["checked"], second.json()["changed"]) == (1, 0)    # only the no-code row is still open
        assert second.json()["results"] == {"matched": 0, "manual_confirmed": 0, "underpaid": 0, "overpaid": 0,
                                            "unmatched": 0}
        after_counts = await counts()
        assert await snapshot(rs) == snap                                         # no row, no reconciliation_time moved
        assert {k: v for k, v in after_counts.items() if k != "audit_logs"} == \
               {k: v for k, v in n.items() if k != "audit_logs"}
        assert len(await audit_rows(rs, "REMATCH")) == 2                          # one OperationHistory per call

    async def test_no_candidates(self, client, rs):
        res = await rematch(client, rs)
        assert res.status_code == 200
        assert (res.json()["checked"], res.json()["changed"], res.json()["skipped_accounts"]) == (0, 0, [])
        assert len(await audit_rows(rs, "REMATCH")) == 1

    async def test_result_kinds(self, client, rs):
        under = await pending(client, rs, 200_000)
        over = await pending(client, rs, 210_000)
        manual = await pending(client, rs, 220_000)
        expired = await pending(client, rs, 230_000)
        assert (await confirm_by_hand(client, rs, manual)).status_code == 200
        async with db_session() as db:
            await db.execute(text("UPDATE invoices SET pending_expires_at = now() - interval '1 minute' "
                                  "WHERE id = CAST(:i AS uuid)"), {"i": expired["invoice_id"]})
            await db.commit()
        a = await seed_result(rs, amount=190_000, desc=under["transfer_code"])
        b = await seed_result(rs, amount=215_000, desc=over["transfer_code"])
        c = await seed_result(rs, amount=220_000, desc=manual["transfer_code"])
        d = await seed_result(rs, amount=230_000, desc=expired["transfer_code"])
        res = await rematch(client, rs)
        assert res.status_code == 200, res.text
        assert res.json()["results"] == {"matched": 0, "manual_confirmed": 1, "underpaid": 1, "overpaid": 1,
                                         "unmatched": 1}
        assert (res.json()["checked"], res.json()["changed"]) == (4, 4)
        assert (await recon_row(a["recon_id"]))["result"] == "UNDERPAID"
        assert (await recon_row(a["recon_id"]))["processing_status"] == "UNHANDLED"
        assert (await recon_row(b["recon_id"]))["result"] == "OVERPAID"
        assert await payment_state(over["id"]) == ("CONFIRMED", "BANK_MATCH")
        row_c = await recon_row(c["recon_id"])
        assert row_c["result"] == "MANUAL_CONFIRMED" and row_c["processing_status"] == "RESOLVED"
        row_d = await recon_row(d["recon_id"])
        assert (row_d["result"], row_d["discrepancy_reason"]) == ("UNMATCHED", "EXPIRED_PAYMENT")
        assert await payment_state(expired["id"]) == ("PENDING", None)           # M10 never cancels
        await assert_invariants_hold(rs)

    async def test_a_payment_goes_to_one_row_only(self, client, rs):
        payment = await pending(client, rs, 120_000)
        t0 = datetime.now(timezone.utc) - timedelta(hours=3)
        first = await seed_result(rs, amount=120_000, desc=payment["transfer_code"], when=t0)
        second = await seed_result(rs, amount=120_000, desc=payment["transfer_code"], when=t0 + timedelta(hours=1))
        res = await rematch(client, rs)
        assert res.status_code == 200, res.text
        assert (await recon_row(first["recon_id"]))["result"] == "MATCHED"
        row = await recon_row(second["recon_id"])
        assert (row["result"], row["discrepancy_reason"]) == ("UNMATCHED", "ALREADY_SETTLED")
        assert await ledger_count(rs) == 1
        await assert_invariants_hold(rs)

    async def test_a_resolved_unmatched_row_is_not_rematched(self, client, rs):
        payment = await pending(client, rs, 120_000)
        seeded = await seed_result(rs, amount=120_000, desc=payment["transfer_code"])
        assert (await resolve(client, rs["admin"], seeded["recon_id"], "IGNORE", note="bo qua khoan nay")).status_code == 200
        res = await rematch(client, rs)
        assert (res.json()["checked"], res.json()["changed"]) == (0, 0)
        assert (await recon_row(seeded["recon_id"]))["processing_status"] == "IGNORED"
        assert await payment_state(payment["id"]) == ("PENDING", None)

    async def test_only_the_asked_account(self, client, rs):
        second = await new_bank(client, {"headers": rs["admin"]})
        p1 = await pending(client, rs, 100_000)
        p2 = await pending(client, rs, 200_000, bank=second)
        a = await seed_result(rs, amount=100_000, desc=p1["transfer_code"])
        b = await seed_result(rs, amount=200_000, desc=p2["transfer_code"], account=second)
        res = await rematch(client, rs, {"account_id": second["id"]})
        assert (res.json()["checked"], res.json()["changed"]) == (1, 1)
        assert (await recon_row(a["recon_id"]))["result"] == "UNMATCHED"
        assert (await recon_row(b["recon_id"]))["result"] == "MATCHED"

    async def test_audit_has_counts_only(self, client, rs, caplog):
        caplog.set_level(logging.DEBUG)
        payment = await pending(client, rs, 100_000)
        await seed_result(rs, amount=100_000, desc=f"NGUYEN VAN KIEM THU {payment['transfer_code']}",
                          name="NGUYEN VAN KIEM THU")
        assert (await rematch(client, rs)).status_code == 200
        [row] = await audit_rows(rs, "REMATCH")
        blob = f"{row[2]}{row[3]}{row[5]}"
        assert "NGUYEN" not in blob and payment["transfer_code"] not in blob
        assert row[3]["checked"] == 1 and row[3]["changed"] == 1
        logs = "\n".join(r.getMessage() for r in caplog.records)
        assert "NGUYEN" not in logs and payment["transfer_code"] not in logs


# ------------------------------------------------------------------ locks
class TestLocks:
    async def test_busy_account_with_account_id_is_409(self, client, rs):
        payment = await pending(client, rs, 100_000)
        seeded = await seed_result(rs, amount=100_000, desc=payment["transfer_code"])
        n = await counts()
        async with db_session() as db:
            await db.execute(text(LOCK_SQL), {"k": lock_key(rs["bank"]["id"])})
            res = await rematch(client, rs, {"account_id": rs["bank"]["id"]})
            await db.rollback()
        assert res.status_code == 409 and res.json()["code"] == "IMPORT_IN_PROGRESS"
        assert await counts() == n and (await recon_row(seeded["recon_id"]))["result"] == "UNMATCHED"

    async def test_busy_account_without_account_id_is_skipped(self, client, rs):
        second = await new_bank(client, {"headers": rs["admin"]})
        p1 = await pending(client, rs, 100_000)
        p2 = await pending(client, rs, 200_000, bank=second)
        a = await seed_result(rs, amount=100_000, desc=p1["transfer_code"])
        b = await seed_result(rs, amount=200_000, desc=p2["transfer_code"], account=second)
        async with db_session() as db:
            await db.execute(text(LOCK_SQL), {"k": lock_key(second["id"])})
            res = await rematch(client, rs)
            await db.rollback()
        assert res.status_code == 200, res.text
        assert res.json()["skipped_accounts"] == [second["id"]]
        assert (res.json()["checked"], res.json()["changed"]) == (1, 1)
        assert (await recon_row(a["recon_id"]))["result"] == "MATCHED"
        assert (await recon_row(b["recon_id"]))["result"] == "UNMATCHED"
        again = await rematch(client, rs)                                        # lock released: the skipped one runs
        assert again.json()["skipped_accounts"] == [] and again.json()["changed"] == 1

    async def test_invoice_held_by_a_cashier_gives_lock_timeout_409(self, client, rs):
        payment = await pending(client, rs, 100_000)
        seeded = await seed_result(rs, amount=100_000, desc=payment["transfer_code"])
        async with db_session() as db:
            await db.execute(text("SELECT id FROM invoices WHERE id = CAST(:i AS uuid) FOR UPDATE"),
                             {"i": payment["invoice_id"]})
            res = await rematch(client, rs, {"account_id": rs["bank"]["id"]})
            await db.rollback()
        assert res.status_code == 409 and res.json()["details"] == {"reason": "LOCK_TIMEOUT"}
        assert (await recon_row(seeded["recon_id"]))["result"] == "UNMATCHED"

    async def test_lock_timeout_without_account_id_skips_that_account(self, client, rs):
        payment = await pending(client, rs, 100_000)
        await seed_result(rs, amount=100_000, desc=payment["transfer_code"])
        async with db_session() as db:
            await db.execute(text("SELECT id FROM invoices WHERE id = CAST(:i AS uuid) FOR UPDATE"),
                             {"i": payment["invoice_id"]})
            res = await rematch(client, rs)
            await db.rollback()
        assert res.status_code == 200 and res.json()["skipped_accounts"] == [rs["bank"]["id"]]
        assert res.json()["changed"] == 0

    @pytest.mark.parametrize("round_no", range(3))
    async def test_rematch_and_cashier_race_without_deadlock(self, client, rs, round_no):
        pays = [await pending(client, rs, 100_000 + i * 1_000) for i in range(3)]
        for p, i in zip(pays, range(3)):
            await seed_result(rs, amount=100_000 + i * 1_000, desc=p["transfer_code"])
        results = await asyncio.wait_for(asyncio.gather(
            rematch(client, rs), *[confirm_by_hand(client, rs, p) for p in reversed(pays)]), timeout=90)
        assert results[0].status_code in (200, 409), results[0].text
        assert all(r.status_code == 200 for r in results[1:])
        assert await ledger_count(rs) == 3
        await assert_invariants_hold(rs)

    async def test_two_rematches_at_once(self, client, rs):
        pays = [await pending(client, rs, 100_000 + i * 1_000) for i in range(3)]
        for i, p in enumerate(pays):
            await seed_result(rs, amount=100_000 + i * 1_000, desc=p["transfer_code"])
        a, b = await asyncio.gather(rematch(client, rs, {"account_id": rs["bank"]["id"]}),
                                    rematch(client, rs, {"account_id": rs["bank"]["id"]}))
        assert sorted([a.status_code, b.status_code]) in ([200, 200], [200, 409])
        assert await ledger_count(rs) == 3
        await assert_invariants_hold(rs)


# ------------------------------------------------------------------ input and access
class TestAccess:
    async def test_body_rules(self, client, rs):
        for body in ({"account_id": "nope"}, {"account_id": rs["bank"]["id"], "extra": 1}, {"store_id": str(uuid.uuid4())}):
            res = await rematch(client, rs, body)
            assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED", body

    async def test_cash_account_is_422_and_other_store_is_404(self, client, rs):
        res = await rematch(client, rs, {"account_id": rs["cash"]["id"]})
        assert res.status_code == 422 and res.json()["code"] == "IMPORT_ACCOUNT_NOT_BANK"
        other = await register_store(client, "m10rem")
        foreign = await new_bank(client, other)
        n = await counts()
        res = await rematch(client, rs, {"account_id": foreign["id"]})
        assert res.status_code == 404 and res.json()["code"] == "NOT_FOUND"
        res = await rematch(client, rs, {"account_id": str(uuid.uuid4())})
        assert res.status_code == 404
        assert await counts() == n

    async def test_another_stores_rows_are_never_touched(self, client, rs):
        other = await register_store(client, "m10rem2")
        payment = await pending(client, rs, 100_000)
        seeded = await seed_result(rs, amount=100_000, desc=payment["transfer_code"])
        res = await client.post(URL, headers=other["headers"], json={})
        assert res.status_code == 200 and res.json()["checked"] == 0
        assert (await recon_row(seeded["recon_id"]))["result"] == "UNMATCHED"

    @pytest.mark.parametrize("role", ["MANAGER", "STAFF"])
    async def test_only_admin(self, client, rs, role):
        user = await ready_staff(client, rs["admin"], role=role, label=role.lower())
        n = await counts()
        res = await rematch(client, rs, headers=user["headers"])
        assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED"
        assert await counts() == n

    async def test_no_token(self, client, rs):
        assert (await client.post(URL, json={})).status_code == 401

    async def test_basic_plan(self, client, rs):
        await set_plan(rs["store_id"], "BASIC", "ACTIVE")
        res = await rematch(client, rs)
        assert res.status_code == 403 and res.json()["code"] == "ENTITLEMENT_REQUIRED"

    async def test_expired_subscription(self, client, rs, monkeypatch):
        monkeypatch.setattr(settings, "ENFORCE_SUBSCRIPTION_READ_ONLY", True)
        await set_plan(rs["store_id"], "TRIAL", "EXPIRED")
        n = await counts()
        res = await rematch(client, rs)
        assert res.status_code == 403 and res.json()["code"] == "SUBSCRIPTION_READ_ONLY"
        assert await counts() == n


# ------------------------------------------------------------------ fix of a B1 gap found in this round
async def test_import_second_line_for_a_manual_confirmed_payment_is_already_settled(client, rs):
    """Two statement lines naming the same MANUAL-confirmed payment used to hit uq_recon_payment_settled (500)."""
    from m10_b2b_helpers import import_rows, mb_row
    payment = await pending(client, rs, 150_000)
    assert (await confirm_by_hand(client, rs, payment)).status_code == 200
    first = await import_rows(client, rs, [mb_row(150_000, payment["transfer_code"], ref="FT-A1")])
    second = await import_rows(client, rs, [mb_row(150_000, payment["transfer_code"], ref="FT-A2")])
    assert first.status_code == second.status_code == 200, second.text
    assert first.json()["results"]["manual_confirmed"] == 1
    assert second.json()["results"]["unmatched"] == 1 and second.json()["results"]["manual_confirmed"] == 0
    reasons = [r["discrepancy_reason"] for r in await recon_rows(rs)]
    assert sorted(x or "" for x in reasons) == ["", "ALREADY_SETTLED"]
    await assert_invariants_hold(rs)
