"""M10 round B2b, group 3: POST /bank-transactions (manual entry; spec 5.9, 7.6.2, BR-M10-30, AC-M10-40, 41).

Real PostgreSQL: matching and confirmation through M5, idempotency, the per-account advisory lock, races.
"""
from __future__ import annotations

import asyncio
import logging
import uuid
from datetime import datetime, timedelta, timezone

import pytest
from sqlalchemy import text

from app.core.config import settings
from app.core.ids import new_uuid7
from tests.helpers import ready_staff, register_store
from tests.m3_helpers import db_session, fetch_rows
from tests.pos.pos_helpers import API, balance_of

from m10_b2a_helpers import assert_invariants_hold, confirm_by_hand, ledger_count, payment_state
from m10_b2b_helpers import (
    BANK_TXNS, LOCK_SQL, RECON, audit_rows, import_rows, iso, lock_key, manual_body, mb_row, pending, post_manual,
    recon_rows, set_plan,
)
from m10_b2b_helpers import new_bank
from m10_helpers import counts

PERSONAL = ["NGUYEN VAN KIEM THU", "0900000999", "9876543210123"]


async def stored(txn_id: str) -> dict:
    cols = ("source_transaction_id", "provider", "data_source", "import_batch_id", "balance_after_txn", "amount",
            "transaction_type", "description", "counterparty_name", "counterparty_account", "store_id", "account_id")
    rows = await fetch_rows(f"SELECT {', '.join(cols)} FROM bank_transactions WHERE id = CAST(:i AS uuid)", i=txn_id)
    return dict(zip(cols, rows[0])) if rows else {}


# ------------------------------------------------------------------ AC-M10-40
class TestCreate:
    async def test_credit_with_code_is_matched_in_the_same_transaction(self, client, rs):
        payment = await pending(client, rs, 279_000)
        before = await balance_of(client, rs["admin"], rs["bank"])
        body = manual_body(rs, amount=279_000, desc=f"CK {payment['transfer_code']}", counterparty_name="KHACH KIEM THU",
                           counterparty_account="9876543210123")
        res = await post_manual(client, rs, body)
        assert res.status_code == 201, res.text
        data = res.json()
        assert data["id"] == body["id"] and data["data_source"] == "MANUAL" and data["provider"] == "MANUAL"
        assert data["source_transaction_id"] == f"MANUAL-{body['id']}" and data["import_batch_id"] is None
        assert data["balance_after_txn"] is None and data["replayed"] is False
        assert data["reconciliation"]["result"] == "MATCHED" and data["reconciliation"]["processing_status"] == "RESOLVED"
        assert data["counterparty_account"] == "******0123" and data["transaction_type"] == "CREDIT"
        assert data["account_name"] == rs["bank"]["name"] and data["transaction_time"].endswith("+07:00")
        assert await payment_state(payment["id"]) == ("CONFIRMED", "BANK_MATCH")
        assert await balance_of(client, rs["admin"], rs["bank"]) == before + 279_000
        assert await ledger_count(rs) == 1
        assert len(await audit_rows(rs, "CREATE_MANUAL_TRANSACTION")) == 1
        row = await stored(body["id"])
        assert row["balance_after_txn"] is None and row["counterparty_account"] == "******0123"
        await assert_invariants_hold(rs)

    async def test_manual_credit_shows_in_the_list_like_an_imported_one(self, client, rs):
        body = manual_body(rs, desc="khong co ma")
        assert (await post_manual(client, rs, body)).status_code == 201
        res = await client.get(BANK_TXNS, headers=rs["admin"], params={"account_id": rs["bank"]["id"]})
        [item] = res.json()["items"]
        assert item["id"] == body["id"] and item["reconciliation"]["discrepancy_reason"] == "NO_CODE"

    async def test_debit_is_only_stored(self, client, rs):
        body = manual_body(rs, amount=5_000, type_="DEBIT", desc=None)
        res = await post_manual(client, rs, body)
        assert res.status_code == 201, res.text
        assert res.json()["reconciliation"] is None and res.json()["description"] is None
        assert await recon_rows(rs) == [] and await ledger_count(rs) == 0
        assert (await stored(body["id"]))["transaction_type"] == "DEBIT"
        await assert_invariants_hold(rs)

    async def test_debit_with_a_code_still_does_not_match(self, client, rs):
        payment = await pending(client, rs, 100_000)
        res = await post_manual(client, rs, manual_body(rs, amount=100_000, type_="DEBIT",
                                                        desc=payment["transfer_code"]))
        assert res.status_code == 201 and res.json()["reconciliation"] is None
        assert await payment_state(payment["id"]) == ("PENDING", None)

    @pytest.mark.parametrize("amount,paid,result", [
        (259_000, 279_000, "UNDERPAID"), (300_000, 279_000, "OVERPAID"), (279_000, 279_000, "MATCHED")])
    async def test_same_algorithm_as_the_import(self, client, rs, amount, paid, result):
        payment = await pending(client, rs, paid)
        res = await post_manual(client, rs, manual_body(rs, amount=amount, desc=payment["transfer_code"]))
        assert res.status_code == 201 and res.json()["reconciliation"]["result"] == result
        rec = (await recon_rows(rs))[0]
        assert (rec["expected_amount"], rec["actual_amount"]) == (paid, amount)
        expected_state = ("PENDING", None) if result == "UNDERPAID" else ("CONFIRMED", "BANK_MATCH")
        assert await payment_state(payment["id"]) == expected_state
        assert await ledger_count(rs) == (0 if result == "UNDERPAID" else 1)       # OVERPAID: payment_amount only
        await assert_invariants_hold(rs)

    async def test_manual_confirmed_payment_gives_manual_confirmed(self, client, rs):
        payment = await pending(client, rs, 150_000)
        assert (await confirm_by_hand(client, rs, payment)).status_code == 200
        n = await ledger_count(rs)
        res = await post_manual(client, rs, manual_body(rs, amount=150_000, desc=payment["transfer_code"]))
        assert res.json()["reconciliation"]["result"] == "MANUAL_CONFIRMED" and await ledger_count(rs) == n

    async def test_second_transfer_for_a_manual_confirmed_payment_is_already_settled(self, client, rs):
        """Two bank lines for one MANUAL-confirmed payment: the second must not clash on uq_recon_payment_settled."""
        payment = await pending(client, rs, 150_000)
        assert (await confirm_by_hand(client, rs, payment)).status_code == 200
        first = await post_manual(client, rs, manual_body(rs, amount=150_000, desc=payment["transfer_code"]))
        second = await post_manual(client, rs, manual_body(rs, amount=150_000, desc=payment["transfer_code"]))
        assert first.status_code == second.status_code == 201, second.text
        assert second.json()["reconciliation"]["result"] == "UNMATCHED"
        assert second.json()["reconciliation"]["discrepancy_reason"] == "ALREADY_SETTLED"
        await assert_invariants_hold(rs)

    async def test_expired_payment_is_unmatched(self, client, rs):
        payment = await pending(client, rs, 100_000)
        await fetch_rows("SELECT 1")
        async with db_session() as db:
            await db.execute(text("UPDATE invoices SET pending_expires_at = now() - interval '1 minute' "
                                  "WHERE id = CAST(:i AS uuid)"), {"i": payment["invoice_id"]})
            await db.commit()
        res = await post_manual(client, rs, manual_body(rs, amount=100_000, desc=payment["transfer_code"]))
        assert res.json()["reconciliation"]["discrepancy_reason"] == "EXPIRED_PAYMENT"
        assert await payment_state(payment["id"]) == ("PENDING", None) and await ledger_count(rs) == 0

    async def test_audit_has_no_personal_data(self, client, rs, caplog):
        caplog.set_level(logging.DEBUG)
        body = manual_body(rs, desc="NGUYEN VAN KIEM THU chuyen", counterparty_name=PERSONAL[0],
                           counterparty_account=PERSONAL[2])
        assert (await post_manual(client, rs, body)).status_code == 201
        [row] = await audit_rows(rs, "CREATE_MANUAL_TRANSACTION")
        blob = f"{row[2]}{row[3]}{row[5]}"
        assert not any(p in blob for p in PERSONAL) and "chuyen" not in blob
        logs = "\n".join(r.getMessage() for r in caplog.records)
        assert not any(p in logs for p in PERSONAL) and "chuyen" not in logs and PERSONAL[2] not in logs
        assert PERSONAL[2] not in str(await stored(body["id"]))                    # only the masked number is stored

    async def test_manual_entry_is_not_part_of_the_statement_balance_chain(self, client, rs):
        assert (await post_manual(client, rs, manual_body(rs, amount=999_000, desc="khong ma"))).status_code == 201
        res = await import_rows(client, rs, [mb_row(50_000, "CK khong ma", ref="FT-CHAIN-1")])
        assert res.status_code == 200 and res.json()["balance_check"] == "PASSED"


# ------------------------------------------------------------------ input boundaries
class TestInput:
    @pytest.mark.parametrize("amount,status", [(0, 400), (-5, 400), (10_000_000_000_001, 400),
                                                (10_000_000_000_000, 201), (1, 201)])
    async def test_amount_bounds(self, client, rs, amount, status):
        n = len(await recon_rows(rs))
        res = await post_manual(client, rs, manual_body(rs, amount=amount, desc="khong ma"))
        assert res.status_code == status, res.text
        if status == 400:
            assert res.json()["code"] == "VALIDATION_FAILED"
            assert "amount" in [f["field"] for f in res.json()["details"]["fields"]]
            assert len(await recon_rows(rs)) == n

    @pytest.mark.parametrize("amount", [1.5, 100.0, "100", True, None, [1]])
    async def test_amount_must_be_a_whole_number(self, client, rs, amount):
        res = await post_manual(client, rs, manual_body(rs, amount=amount))
        assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"

    @pytest.mark.parametrize("desc,status", [("", 400), ("   ", 400), (None, 400), ("x", 201), ("x" * 1000, 201),
                                              ("x" * 1001, 400), ("  " + "x" * 1000 + "  ", 201)])
    async def test_description_of_a_credit(self, client, rs, desc, status):
        res = await post_manual(client, rs, manual_body(rs, desc=desc))
        assert res.status_code == status, res.text
        if status == 400:
            assert "description" in [f["field"] for f in res.json()["details"]["fields"]]

    @pytest.mark.parametrize("desc,status", [(None, 201), ("", 201), ("x" * 1001, 400)])
    async def test_description_of_a_debit_is_optional(self, client, rs, desc, status):
        res = await post_manual(client, rs, manual_body(rs, desc=desc, type_="DEBIT"))
        assert res.status_code == status, res.text

    async def test_time_window(self, client, rs):
        now = datetime.now(timezone.utc)
        cases = [(datetime(2019, 12, 31, 23, 59, 59, tzinfo=timezone(timedelta(hours=7))), 400),
                 (datetime(2020, 1, 1, 0, 0, 0, tzinfo=timezone(timedelta(hours=7))), 201),
                 (now + timedelta(minutes=6), 400), (now + timedelta(minutes=4), 201), (now - timedelta(days=30), 201)]
        for when, status in cases:
            res = await post_manual(client, rs, manual_body(rs, desc="khong ma", when=when))
            assert res.status_code == status, (when, res.text)
            if status == 400:
                assert [f["field"] for f in res.json()["details"]["fields"]] == ["transaction_time"]

    async def test_time_needs_an_offset(self, client, rs):
        body = manual_body(rs, desc="khong ma")
        body["transaction_time"] = "2026-11-03T09:00:00"
        res = await post_manual(client, rs, body)
        assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"

    async def test_utc_and_vn_offsets_are_the_same_instant(self, client, rs):
        moment = datetime.now(timezone.utc) - timedelta(hours=1)
        body = manual_body(rs, desc="khong ma", when=moment)
        body["transaction_time"] = moment.isoformat()
        res = await post_manual(client, rs, body)
        assert res.status_code == 201
        again = manual_body(rs, desc="khong ma", when=moment, txn_id=uuid.UUID(body["id"]))
        assert (await post_manual(client, rs, again)).status_code == 200      # +07:00 form of the same instant

    @pytest.mark.parametrize("patch", [
        {"transaction_type": "TRANSFER"}, {"transaction_type": "credit"}, {"id": "nope"}, {"account_id": "nope"},
        {"store_id": str(uuid.uuid4())}, {"status": "MATCHED"}, {"data_source": "STATEMENT_IMPORT"},
        {"balance_after_txn": 5}, {"counterparty_account": "12ab"}, {"counterparty_name": "n" * 256},
        {"source_transaction_id": "s" * 256}])
    async def test_invalid_fields(self, client, rs, patch):
        res = await post_manual(client, rs, manual_body(rs, desc="khong ma", **patch))
        assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED", res.text

    @pytest.mark.parametrize("missing", ["id", "account_id", "transaction_time", "amount", "transaction_type"])
    async def test_required_fields(self, client, rs, missing):
        body = manual_body(rs, desc="khong ma")
        body.pop(missing)
        res = await post_manual(client, rs, body)
        assert res.status_code == 400
        assert missing in [f["field"] for f in res.json()["details"]["fields"]]

    async def test_source_id_forms(self, client, rs):
        spaced = manual_body(rs, desc="khong ma", source_transaction_id="  FT 2615 9070  ")
        res = await post_manual(client, rs, spaced)
        assert res.status_code == 201 and res.json()["source_transaction_id"] == "FT26159070"
        blank = manual_body(rs, desc="khong ma", source_transaction_id="   ")
        res = await post_manual(client, rs, blank)
        assert res.status_code == 201 and res.json()["source_transaction_id"] == f"MANUAL-{blank['id']}"
        edge = manual_body(rs, desc="khong ma", source_transaction_id="s" * 255)
        assert (await post_manual(client, rs, edge)).status_code == 201

    async def test_account_rules(self, client, rs):
        cash = rs["cash"]
        res = await post_manual(client, rs, manual_body(rs, desc="khong ma", account=cash))
        assert res.status_code == 422 and res.json()["code"] == "IMPORT_ACCOUNT_NOT_BANK"
        res = await post_manual(client, rs, manual_body(rs, desc="khong ma", account={"id": str(uuid.uuid4())}))
        assert res.status_code == 404 and res.json()["code"] == "NOT_FOUND"
        other = await register_store(client, "m10man")
        foreign = await new_bank(client, other)
        n = await counts()
        res = await post_manual(client, rs, manual_body(rs, desc="khong ma", account=foreign))
        assert res.status_code == 404 and res.json()["code"] == "NOT_FOUND"
        assert await counts() == n


# ------------------------------------------------------------------ AC-M10-41
class TestIdempotency:
    async def test_same_id_same_content_replays(self, client, rs):
        payment = await pending(client, rs, 279_000)
        body = manual_body(rs, desc=f"CK {payment['transfer_code']}", amount=279_000)
        first = await post_manual(client, rs, body)
        n = await counts()
        again = await post_manual(client, rs, body)
        assert first.status_code == 201 and again.status_code == 200, again.text
        assert again.json()["replayed"] is True and again.json()["id"] == first.json()["id"]
        assert again.json()["reconciliation"] == first.json()["reconciliation"]
        assert await counts() == n and await ledger_count(rs) == 1

    async def test_replay_with_an_explicit_source_id_and_whitespace_differences(self, client, rs):
        body = manual_body(rs, desc="khong ma", source_transaction_id="FT-REPLAY-1")
        assert (await post_manual(client, rs, body)).status_code == 201
        same = {**body, "description": "  khong ma  "}
        assert (await post_manual(client, rs, same)).status_code == 200
        other_code = {**body, "source_transaction_id": "FT-REPLAY-2"}
        res = await post_manual(client, rs, other_code)
        assert res.status_code == 409 and res.json()["code"] == "DUPLICATE_REQUEST"

    @pytest.mark.parametrize("change", [{"amount": 1_000}, {"description": "khac"}, {"transaction_type": "DEBIT"}])
    async def test_same_id_other_content_is_409(self, client, rs, change):
        body = manual_body(rs, desc="khong ma", amount=5_000)
        assert (await post_manual(client, rs, body)).status_code == 201
        n = await counts()
        res = await post_manual(client, rs, {**body, **change})
        assert res.status_code == 409 and res.json()["code"] == "DUPLICATE_REQUEST", res.text
        assert await counts() == n

    async def test_same_id_other_time_or_account_is_409(self, client, rs):
        body = manual_body(rs, desc="khong ma")
        assert (await post_manual(client, rs, body)).status_code == 201
        later = {**body, "transaction_time": iso(datetime.now(timezone.utc) - timedelta(minutes=1))}
        assert (await post_manual(client, rs, later)).status_code == 409
        second_bank = await new_bank(client, {"headers": rs["admin"]})
        res = await post_manual(client, rs, {**body, "account_id": second_bank["id"]})
        assert res.status_code == 409 and res.json()["code"] == "DUPLICATE_REQUEST"

    async def test_id_of_another_store_is_409_and_leaks_nothing(self, client, rs):
        body = manual_body(rs, desc="khong ma")
        assert (await post_manual(client, rs, body)).status_code == 201
        other = await register_store(client, "m10idem")
        foreign = await new_bank(client, other)
        res = await client.post(BANK_TXNS, headers=other["headers"],
                                json={**body, "account_id": foreign["id"]})
        assert res.status_code == 409 and res.json()["code"] == "DUPLICATE_REQUEST"
        assert "khong ma" not in res.text and rs["store_id"] not in res.text

    async def test_source_id_already_used_by_another_row(self, client, rs):
        first = manual_body(rs, desc="khong ma", source_transaction_id="FT26159070560376")
        assert (await post_manual(client, rs, first)).status_code == 201
        n = await counts()
        res = await post_manual(client, rs, manual_body(rs, desc="khac", source_transaction_id="FT26159070560376"))
        assert res.status_code == 409 and res.json()["code"] == "DUPLICATE_REQUEST"
        assert res.json()["details"]["reason"] == "SOURCE_ID_EXISTS"
        assert await counts() == n

    async def test_same_source_id_on_another_account_is_fine(self, client, rs):
        second = await new_bank(client, {"headers": rs["admin"]})
        assert (await post_manual(client, rs, manual_body(rs, desc="a", source_transaction_id="FT-X"))).status_code == 201
        res = await post_manual(client, rs, manual_body(rs, desc="a", source_transaction_id="FT-X", account=second))
        assert res.status_code == 201

    async def test_manual_entry_then_statement_with_the_same_code_is_a_duplicate_row(self, client, rs):
        code = "FT26159070560376"
        assert (await post_manual(client, rs, manual_body(rs, amount=50_000, desc="khong ma",
                                                          source_transaction_id=code))).status_code == 201
        res = await import_rows(client, rs, [mb_row(50_000, "khong ma", ref=code), mb_row(20_000, "khac", minute=1)])
        assert res.status_code == 200, res.text
        assert res.json()["duplicate_rows"] == 1 and res.json()["new_rows"] == 1
        await assert_invariants_hold(rs)

    async def test_failed_request_leaves_no_row_and_the_id_stays_usable(self, client, rs):
        body = manual_body(rs, desc="khong ma", amount=0)
        assert (await post_manual(client, rs, body)).status_code == 400
        assert (await post_manual(client, rs, {**body, "amount": 5_000})).status_code == 201


# ------------------------------------------------------------------ concurrency
class TestConcurrency:
    async def test_account_busy_with_an_import_is_409_and_changes_nothing(self, client, rs):
        n = await counts()
        async with db_session() as db:
            await db.execute(text(LOCK_SQL), {"k": lock_key(rs["bank"]["id"])})
            res = await post_manual(client, rs, manual_body(rs, desc="khong ma"))
            await db.rollback()
        assert res.status_code == 409 and res.json()["code"] == "IMPORT_IN_PROGRESS", res.text
        assert await counts() == n
        res = await post_manual(client, rs, manual_body(rs, desc="khong ma"))       # released: works
        assert res.status_code == 201

    async def test_another_account_is_not_blocked(self, client, rs):
        second = await new_bank(client, {"headers": rs["admin"]})
        async with db_session() as db:
            await db.execute(text(LOCK_SQL), {"k": lock_key(rs["bank"]["id"])})
            res = await post_manual(client, rs, manual_body(rs, desc="khong ma", account=second))
            await db.rollback()
        assert res.status_code == 201

    async def test_lock_timeout_on_an_invoice_is_409_and_changes_nothing(self, client, rs):
        payment = await pending(client, rs, 279_000)
        n = await counts()
        async with db_session() as db:
            await db.execute(text("SELECT id FROM invoices WHERE id = CAST(:i AS uuid) FOR UPDATE"),
                             {"i": payment["invoice_id"]})
            res = await post_manual(client, rs, manual_body(rs, amount=279_000, desc=payment["transfer_code"]))
            await db.rollback()
        assert res.status_code == 409 and res.json()["code"] == "IMPORT_IN_PROGRESS"
        assert res.json()["details"] == {"reason": "LOCK_TIMEOUT"}
        assert await counts() == n and await payment_state(payment["id"]) == ("PENDING", None)

    @pytest.mark.parametrize("round_no", range(3))
    async def test_manual_entry_and_cashier_race_without_deadlock(self, client, rs, round_no):
        payments = [await pending(client, rs, 100_000 + i * 1_000) for i in range(3)]
        bodies = [manual_body(rs, amount=100_000 + i * 1_000, desc=p["transfer_code"]) for i, p in enumerate(payments)]
        results = await asyncio.wait_for(asyncio.gather(
            *[post_manual(client, rs, b) for b in bodies], *[confirm_by_hand(client, rs, p) for p in payments]),
            timeout=90)
        for res in results[:3]:
            assert res.status_code in (201, 409), res.text            # 409: another manual entry held the account
        assert all(r.status_code == 200 for r in results[3:])
        assert await ledger_count(rs) == 3                              # exactly one ledger row per payment
        await assert_invariants_hold(rs)

    async def test_same_id_twice_at_once_writes_one_row(self, client, rs):
        body = manual_body(rs, desc="khong ma")
        a, b = await asyncio.gather(post_manual(client, rs, body), post_manual(client, rs, body))
        assert sorted([a.status_code, b.status_code])[0] in (200, 201)
        assert {a.status_code, b.status_code} <= {200, 201, 409}
        rows = await fetch_rows("SELECT count(*) FROM bank_transactions WHERE id = CAST(:i AS uuid)", i=body["id"])
        assert rows[0][0] == 1
        again = await post_manual(client, rs, body)
        assert again.status_code == 200 and again.json()["replayed"] is True

    async def test_manual_entry_and_import_on_one_account_never_corrupt_the_data(self, client, rs):
        payments = [await pending(client, rs, 100_000 + i * 1_000) for i in range(4)]
        txns = [mb_row(100_000 + i * 1_000, p["transfer_code"], minute=i) for i, p in enumerate(payments[:2])]
        manual = [manual_body(rs, amount=100_000 + (i + 2) * 1_000, desc=p["transfer_code"])
                  for i, p in enumerate(payments[2:])]
        results = await asyncio.wait_for(asyncio.gather(
            import_rows(client, rs, txns), *[post_manual(client, rs, b) for b in manual]), timeout=90)
        assert results[0].status_code in (200, 409)
        assert all(r.status_code in (201, 409) for r in results[1:])
        for r in results:
            if r.status_code == 409:
                assert r.json()["code"] == "IMPORT_IN_PROGRESS"
        confirmed = (await fetch_rows("SELECT count(*) FROM invoice_payments WHERE confirmation_source = 'BANK_MATCH' "
                                      "AND store_id = CAST(:s AS uuid)", s=rs["store_id"]))[0][0]
        assert await ledger_count(rs) == confirmed
        await assert_invariants_hold(rs)


# ------------------------------------------------------------------ permissions, plan, expired
class TestAccess:
    @pytest.mark.parametrize("role", ["MANAGER", "STAFF"])
    async def test_only_admin(self, client, rs, role):
        user = await ready_staff(client, rs["admin"], role=role, label=role.lower())
        n = await counts()
        res = await post_manual(client, rs, manual_body(rs, desc="khong ma"), headers=user["headers"])
        assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED"
        assert await counts() == n

    async def test_no_token(self, client, rs):
        res = await client.post(BANK_TXNS, json=manual_body(rs))
        assert res.status_code == 401

    async def test_basic_plan(self, client, rs):
        await set_plan(rs["store_id"], "BASIC", "ACTIVE")
        n = await counts()
        res = await post_manual(client, rs, manual_body(rs, desc="khong ma"))
        assert res.status_code == 403 and res.json()["code"] == "ENTITLEMENT_REQUIRED"
        assert await counts() == n

    async def test_expired_subscription(self, client, rs, monkeypatch):
        monkeypatch.setattr(settings, "ENFORCE_SUBSCRIPTION_READ_ONLY", True)
        await set_plan(rs["store_id"], "TRIAL", "EXPIRED")
        n = await counts()
        res = await post_manual(client, rs, manual_body(rs, desc="khong ma"))
        assert res.status_code == 403 and res.json()["code"] == "SUBSCRIPTION_READ_ONLY"
        assert await counts() == n

    async def test_invariants_after_a_mixed_session(self, client, rs):
        payment = await pending(client, rs, 100_000)
        for body in (manual_body(rs, amount=100_000, desc=payment["transfer_code"]),
                     manual_body(rs, amount=7_000, desc="khong ma"), manual_body(rs, amount=3_000, type_="DEBIT")):
            assert (await post_manual(client, rs, body)).status_code == 201
        await assert_invariants_hold(rs)
