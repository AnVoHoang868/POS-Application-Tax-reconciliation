"""M10 round B1: POST /reconciliation/imports with dry_run=false on real PostgreSQL.

Covers AC-M10-1..6, 7, 9, 11, 15, 17, 24, 25, 26, 30, 32, 52 (write part), 56, 57 and the I-M10-a..h invariants
(`invariants.sql`). Statements are synthetic; two real connections are used for locks and races.
"""
from __future__ import annotations

import asyncio
import logging
import pathlib
import time
import uuid
from datetime import datetime, timedelta, timezone

import pytest
from sqlalchemy import text

from app.core.config import settings
from app.core.ids import new_uuid7
from app.modules.pos import bank_match
from tests.helpers import db_execute, ready_staff, register_store
from tests.m3_helpers import db_session, fetch_rows
from tests.pos.pos_helpers import API, balance_of, get_invoice, item, make_product, new_shop, pay, sell

from m10_helpers import counts, make_bank_account, upload
from statement_builders import Txn, big_csv, generic_grid, mb_grid, to_csv, to_xlsx

INVARIANTS = pathlib.Path(__file__).with_name("invariants.sql")


# ------------------------------------------------------------------ helpers
@pytest.fixture
async def rs(client):
    """Shop of the M5 helpers (cash + bank account with QR data, ADMIN, STAFF) and a cheap product."""
    shop = await new_shop(client)
    shop["product"] = await make_product(client, shop["admin"], price=1_000, stock="1000000")
    shop["number"] = shop["bank"]["account_number"]
    return shop


async def pending(client, shop, amount: int, *, bank=None) -> dict:
    """A PENDING_PAYMENT invoice with one VietQR payment of `amount` (a multiple of 1,000). Returns the payment."""
    invoice = await sell(client, shop["staff"], [item(shop["product"], str(amount // 1000))],
                         [pay("VIETQR", bank or shop["bank"], amount)])
    payment = invoice["payments"][0]
    payment["invoice_id"] = invoice["id"]
    return payment


def row(amount: int, desc: str, *, minute: int = 0, debit: int = 0, ref: str | None = None, acct="1234567890123",
        name="NGUYEN VAN TEST") -> Txn:
    return Txn(f"05/11/2026 09:{minute:02d}:00", credit=0 if debit else amount, debit=debit, desc=desc, name=name,
               acct=acct, ref=ref or f"FT{uuid.uuid4().hex[:12].upper()}")


def xlsx_of(shop, txns: list[Txn], account_number=None) -> bytes:
    return to_xlsx(mb_grid(txns, account=account_number or shop["number"]))


async def write(client, shop, txns: list[Txn], *, batch=None, bank=None, headers=None, data=None, **form):
    bank = bank or shop["bank"]
    return await upload(client, headers or shop["admin"], bank["id"],
                        data if data is not None else xlsx_of(shop, txns, bank["account_number"]),
                        import_batch_id=batch or new_uuid7(), dry_run="false", **form)


async def preview(client, shop, txns: list[Txn], **form):
    return await upload(client, shop["admin"], shop["bank"]["id"], xlsx_of(shop, txns), dry_run="true", **form)


async def recons(shop) -> list[dict]:
    rows = await fetch_rows(
        "SELECT r.result, r.discrepancy_reason, r.expected_amount, r.actual_amount, r.processing_status, "
        "r.payment_id, t.source_transaction_id, t.transaction_type FROM reconciliations r "
        "JOIN bank_transactions t ON t.id = r.bank_transaction_id WHERE r.store_id = CAST(:s AS uuid) "
        "ORDER BY t.transaction_time, t.source_transaction_id", s=shop["store_id"])
    return [dict(zip(("result", "reason", "expected", "actual", "status", "payment_id", "source", "type"), r))
            for r in rows]


async def payment_in_rows(shop, account=None) -> list[tuple]:
    return await fetch_rows(
        "SELECT signed_amount, ref_id FROM account_transactions WHERE account_id = CAST(:a AS uuid) "
        "AND txn_type = 'PAYMENT_IN'", a=(account or shop["bank"])["id"])


async def payment_state(payment_id: str) -> tuple:
    return (await fetch_rows("SELECT status, confirmation_source FROM invoice_payments WHERE id = CAST(:p AS uuid)",
                             p=payment_id))[0]


async def confirm_by_hand(client, shop, payment: dict):
    return await client.post(f"{API}/invoices/{payment['invoice_id']}/payments/{payment['id']}/confirm",
                             headers=shop["admin"], json={"note": "khach dua man hinh"})


async def run_invariants(store_id: str) -> list[tuple]:
    sql = INVARIANTS.read_text(encoding="utf-8").replace("name LIKE 'qa-test-m10%'", "id = CAST(:s AS uuid)")
    sql = "\n".join(line for line in sql.splitlines() if not line.lstrip().startswith("--")).rstrip().rstrip(";")
    return await fetch_rows(sql, s=store_id)


async def assert_invariants_hold(shop) -> None:
    bad = [(name, bad, total) for name, bad, total in await run_invariants(shop["store_id"]) if bad]
    assert not bad, bad


# ------------------------------------------------------------------ AC-M10-1: MATCHED
@pytest.mark.parametrize("variant", [
    lambda c: c, lambda c: c.lower(), lambda c: f"{c[:4]} {c[4:8]} {c[8:]}", lambda c: f"Chuyen khoan {c} cam on",
])
async def test_matched_confirms_the_payment_and_completes_the_invoice(client, rs, variant):
    payment = await pending(client, rs, 279_000)
    before = await balance_of(client, rs["admin"], rs["bank"])
    res = await write(client, rs, [row(279_000, variant(payment["transfer_code"]))])
    assert res.status_code == 200, res.text
    body = res.json()
    assert body["dry_run"] is False and body["replayed"] is False
    assert body["results"] == {"matched": 1, "manual_confirmed": 0, "underpaid": 0, "overpaid": 0, "unmatched": 0}
    assert "expected_results" not in body

    assert await payment_state(payment["id"]) == ("CONFIRMED", "BANK_MATCH")
    assert (await get_invoice(client, rs["admin"], payment["invoice_id"]))["status"] == "COMPLETED"
    assert [r[0] for r in await payment_in_rows(rs)] == [279_000]
    assert await balance_of(client, rs["admin"], rs["bank"]) == before + 279_000
    [rec] = await recons(rs)
    assert (rec["result"], rec["reason"], rec["expected"], rec["actual"], rec["status"]) == (
        "MATCHED", None, 279_000, 279_000, "RESOLVED")
    assert str(rec["payment_id"]) == payment["id"]
    await assert_invariants_hold(rs)


# ------------------------------------------------------------------ AC-M10-2: UNDERPAID / OVERPAID
async def test_underpaid_keeps_the_payment_pending_and_posts_nothing(client, rs):
    payment = await pending(client, rs, 279_000)
    res = await write(client, rs, [row(259_000, payment["transfer_code"])])
    assert res.json()["results"]["underpaid"] == 1
    [rec] = await recons(rs)
    assert (rec["result"], rec["expected"], rec["actual"], rec["status"]) == ("UNDERPAID", 279_000, 259_000,
                                                                              "UNHANDLED")
    assert await payment_state(payment["id"]) == ("PENDING", None)
    assert (await get_invoice(client, rs["admin"], payment["invoice_id"]))["status"] == "PENDING_PAYMENT"
    assert await payment_in_rows(rs) == []
    await assert_invariants_hold(rs)


async def test_overpaid_confirms_exactly_the_payment_amount(client, rs):
    payment = await pending(client, rs, 279_000)
    res = await write(client, rs, [row(300_000, payment["transfer_code"])])
    assert res.json()["results"]["overpaid"] == 1
    [rec] = await recons(rs)
    assert (rec["result"], rec["expected"], rec["actual"], rec["status"]) == ("OVERPAID", 279_000, 300_000,
                                                                              "UNHANDLED")
    assert await payment_state(payment["id"]) == ("CONFIRMED", "BANK_MATCH")
    assert [r[0] for r in await payment_in_rows(rs)] == [279_000]            # not 300,000
    assert await balance_of(client, rs["admin"], rs["bank"]) == 279_000
    await assert_invariants_hold(rs)


# ------------------------------------------------------------------ AC-M10-3: confirmed by hand earlier
@pytest.mark.parametrize("amount,result", [(279_000, "MANUAL_CONFIRMED"), (278_000, "UNDERPAID"),
                                           (280_000, "OVERPAID")])
async def test_manual_confirmed_never_posts_a_second_ledger_row(client, rs, amount, result):
    payment = await pending(client, rs, 279_000)
    assert (await confirm_by_hand(client, rs, payment)).status_code == 200
    ledger_before = await payment_in_rows(rs)
    balance = await balance_of(client, rs["admin"], rs["bank"])
    res = await write(client, rs, [row(amount, payment["transfer_code"])])
    assert res.status_code == 200
    [rec] = await recons(rs)
    assert rec["result"] == result and rec["reason"] is None
    assert rec["status"] == ("RESOLVED" if result == "MANUAL_CONFIRMED" else "UNHANDLED")
    assert await payment_in_rows(rs) == ledger_before and len(ledger_before) == 1
    assert await balance_of(client, rs["admin"], rs["bank"]) == balance == 279_000
    assert await payment_state(payment["id"]) == ("CONFIRMED", "MANUAL")
    await assert_invariants_hold(rs)


# ------------------------------------------------------------------ AC-M10-4 / 32: expired
async def test_money_for_an_expired_payment_does_not_revive_the_invoice(client, rs):
    payment = await pending(client, rs, 279_000)
    await db_execute("UPDATE invoices SET pending_expires_at = now() - interval '1 minute' WHERE id = CAST(:i AS uuid)",
                     i=payment["invoice_id"])
    assert (await get_invoice(client, rs["admin"], payment["invoice_id"]))["status"] == "CANCELLED"   # swept on access
    res = await write(client, rs, [row(279_000, payment["transfer_code"])])
    assert res.json()["results"]["unmatched"] == 1
    [rec] = await recons(rs)
    assert (rec["result"], rec["reason"], str(rec["payment_id"]), rec["status"]) == (
        "UNMATCHED", "EXPIRED_PAYMENT", payment["id"], "UNHANDLED")
    assert (await get_invoice(client, rs["admin"], payment["invoice_id"]))["status"] == "CANCELLED"
    assert await payment_in_rows(rs) == []
    await assert_invariants_hold(rs)


async def test_overdue_but_not_yet_swept_invoice_is_left_alone_by_m10(client, rs):
    payment = await pending(client, rs, 279_000)
    await db_execute("UPDATE invoices SET pending_expires_at = now() - interval '10 minutes' WHERE id = CAST(:i AS uuid)",
                     i=payment["invoice_id"])
    res = await write(client, rs, [row(279_000, payment["transfer_code"])])
    assert res.status_code == 200
    [rec] = await recons(rs)
    assert (rec["result"], rec["reason"]) == ("UNMATCHED", "EXPIRED_PAYMENT")
    # M10 must not cancel it (D-10): invoice and payment keep their state in the database
    assert (await fetch_rows("SELECT status FROM invoices WHERE id = CAST(:i AS uuid)",
                             i=payment["invoice_id"]))[0][0] == "PENDING_PAYMENT"
    assert await payment_state(payment["id"]) == ("PENDING", None)
    assert await payment_in_rows(rs) == []


async def test_expiry_boundary_one_second_before_matches(client, rs):
    payment = await pending(client, rs, 279_000)
    await db_execute("UPDATE invoices SET pending_expires_at = now() + interval '30 seconds' WHERE id = CAST(:i AS uuid)",
                     i=payment["invoice_id"])
    res = await write(client, rs, [row(279_000, payment["transfer_code"])])
    assert res.json()["results"]["matched"] == 1


# ------------------------------------------------------------------ AC-M10-5: two invoices, two codes
async def test_two_invoices_are_matched_by_the_amount_of_the_payment_that_has_the_code(client, rs):
    p1, p2 = await pending(client, rs, 279_000), await pending(client, rs, 150_000)
    res = await write(client, rs, [row(150_000, f"CK {p1['transfer_code']}")])
    assert res.json()["results"]["underpaid"] == 1
    [rec] = await recons(rs)
    assert (rec["result"], rec["expected"], rec["actual"], str(rec["payment_id"])) == (
        "UNDERPAID", 279_000, 150_000, p1["id"])
    assert await payment_state(p2["id"]) == ("PENDING", None)


# ------------------------------------------------------------------ AC-M10-30: account mismatch
async def test_payment_of_another_account_is_account_mismatch(client, rs):
    other = await make_bank_account(client, {"headers": rs["admin"]}, "7700112233445")
    foreign = await pending(client, rs, 279_000, bank=rs["bank"])
    # payment belongs to rs bank; the statement is imported into `other`
    res = await write(client, rs, [row(279_000, foreign["transfer_code"])], bank=other)
    assert res.status_code == 200, res.text
    [rec] = await recons(rs)
    assert (rec["result"], rec["reason"], str(rec["payment_id"])) == ("UNMATCHED", "ACCOUNT_MISMATCH", foreign["id"])
    assert await payment_state(foreign["id"]) == ("PENDING", None)
    assert await payment_in_rows(rs) == [] and await payment_in_rows(rs, other) == []


# ------------------------------------------------------------------ AC-M10-57 / I-M10-5: same code twice
async def test_same_code_twice_in_one_file_settles_once(client, rs):
    payment = await pending(client, rs, 279_000)
    code = payment["transfer_code"]
    res = await write(client, rs, [row(279_000, code, minute=20), row(279_000, f"lai {code}", minute=10)])
    assert res.json()["results"] == {"matched": 1, "manual_confirmed": 0, "underpaid": 0, "overpaid": 0,
                                     "unmatched": 1}
    recs = await recons(rs)                       # ordered by transaction_time
    assert [(r["result"], r["reason"]) for r in recs] == [("MATCHED", None), ("UNMATCHED", "ALREADY_SETTLED")]
    assert len(await payment_in_rows(rs)) == 1
    again = await write(client, rs, [row(279_000, code, minute=45)])
    assert again.json()["results"]["unmatched"] == 1
    assert [r["reason"] for r in await recons(rs)][-1] == "ALREADY_SETTLED" and len(await payment_in_rows(rs)) == 1
    await assert_invariants_hold(rs)


# ------------------------------------------------------------------ AC-M10-9: statement balance never overwrites
async def test_statement_balance_never_overwrites_the_book_balance(client, rs):
    book = await balance_of(client, rs["admin"], rs["bank"])
    res = await write(client, rs, [row(500_000, "khach A chuyen khoan")])
    assert res.json()["statement_end_balance"] == 1_500_000       # 1,000,000 opening in the file + 500,000
    assert await balance_of(client, rs["admin"], rs["bank"]) == book == 0
    payment = await pending(client, rs, 279_000)
    await write(client, rs, [row(279_000, payment["transfer_code"], minute=5)])
    assert await balance_of(client, rs["admin"], rs["bank"]) == 279_000       # only the M5 document moved it
    await assert_invariants_hold(rs)


# ------------------------------------------------------------------ AC-M10-6: duplicates
async def test_importing_the_same_file_twice_and_overlapping_files(client, rs):
    rows = [row(1_000 * (i + 1), f"gd {i}", minute=i, ref=f"FT{i:012d}") for i in range(6)]
    first = await write(client, rs, rows)
    assert first.json()["new_rows"] == 6 and first.json()["duplicate_rows"] == 0
    n_txn = (await fetch_rows("SELECT count(*) FROM bank_transactions WHERE store_id = CAST(:s AS uuid)",
                              s=rs["store_id"]))[0][0]
    again = await write(client, rs, rows)                      # new batch id, same rows
    body = again.json()
    assert (body["duplicate_rows"], body["new_rows"]) == (6, 0) and body["results"] == {
        "matched": 0, "manual_confirmed": 0, "underpaid": 0, "overpaid": 0, "unmatched": 0}
    overlap = rows[3:] + [row(7_000, "moi", minute=30, ref="FT000000000099")]
    third = await write(client, rs, overlap)
    assert (third.json()["duplicate_rows"], third.json()["new_rows"]) == (3, 1)
    after = (await fetch_rows("SELECT count(*) FROM bank_transactions WHERE store_id = CAST(:s AS uuid)",
                              s=rs["store_id"]))[0][0]
    assert after == n_txn + 1
    assert not [r for r in await recons(rs) if r["result"] == "DUPLICATE"]
    imports = (await fetch_rows("SELECT count(*) FROM bank_statement_imports WHERE store_id = CAST(:s AS uuid)",
                                s=rs["store_id"]))[0][0]
    assert imports == 3                                        # an all-duplicate import still leaves its own row
    await assert_invariants_hold(rs)


async def test_duplicate_row_does_not_change_the_earlier_result(client, rs):
    payment = await pending(client, rs, 279_000)
    line = row(279_000, payment["transfer_code"], ref="FT00000000AAAA")
    await write(client, rs, [line])
    before = await recons(rs)
    res = await write(client, rs, [line])
    assert res.json()["duplicate_rows"] == 1 and res.json()["results"]["unmatched"] == 0
    assert await recons(rs) == before and len(await payment_in_rows(rs)) == 1


# ------------------------------------------------------------------ DEBIT stored, no reconciliation; masking (AC-17)
async def test_debit_rows_are_stored_without_a_result_and_counterparty_is_masked(client, rs):
    payment = await pending(client, rs, 279_000)
    txns = [row(279_000, payment["transfer_code"], minute=1), row(0, "tra tien dien", debit=120_000, minute=2,
                                                                 acct="9876543210123", name="CONG TY GIA LAP")]
    res = await write(client, rs, txns)
    body = res.json()
    assert (body["credit_rows"], body["debit_rows"], body["new_rows"]) == (1, 1, 2)
    assert sum(body["results"].values()) == 1                       # only the credit row has a result
    rows = await fetch_rows(
        "SELECT transaction_type, counterparty_account, counterparty_name, provider, data_source, import_batch_id "
        "FROM bank_transactions WHERE store_id = CAST(:s AS uuid) ORDER BY transaction_type", s=rs["store_id"])
    assert [r[0] for r in rows] == ["CREDIT", "DEBIT"]
    assert all(r[1] == "******0123" for r in rows)
    assert all(r[3] == "MB" and r[4] == "STATEMENT_IMPORT" and r[5] is not None for r in rows)
    assert not [r for r in await recons(rs) if r["type"] == "DEBIT"]
    cols = {c[0] for c in await fetch_rows(
        "SELECT column_name FROM information_schema.columns WHERE table_name = 'bank_transactions'")}
    assert "raw_payload" not in cols
    await assert_invariants_hold(rs)


async def test_logs_and_responses_carry_no_personal_data(client, rs, caplog):
    caplog.set_level(logging.DEBUG)
    secret_name, secret_desc, secret_acct = "TRAN THI GIA LAP", "NOTE 0911222333", "5566778899001"
    txns = [Txn("05/11/2026 09:00:00", credit=1_000, ref="FT26SECRET00001", desc=secret_desc, name=secret_name,
                acct=secret_acct)]
    res = await write(client, rs, txns)
    assert res.status_code == 200
    blob = res.text + caplog.text
    for secret in (secret_name, secret_desc, "0911222333", secret_acct, "8899001", "FT26SECRET00001"):
        assert secret not in blob
    summary = (await fetch_rows("SELECT result_summary::text FROM bank_statement_imports "
                                "WHERE store_id = CAST(:s AS uuid)", s=rs["store_id"]))[0][0]
    assert secret_name not in summary and secret_desc not in summary
    audit_blob = " ".join(str(c) for r in await fetch_rows(
        "SELECT changes_summary, after_data::text FROM audit_logs WHERE store_id = CAST(:s AS uuid) "
        "AND function_module = 'RECONCILIATION'", s=rs["store_id"]) for c in r)
    assert secret_name not in audit_blob and secret_desc not in audit_blob and "FT26SECRET" not in audit_blob


# ------------------------------------------------------------------ AC-M10-7: dry run is real and writes nothing
async def test_dry_run_reports_real_expected_results_and_writes_nothing(client, rs):
    p1 = await pending(client, rs, 279_000)
    p2 = await pending(client, rs, 150_000)
    p3 = await pending(client, rs, 100_000)
    await confirm_by_hand(client, rs, p3)
    txns = [row(279_000, p1["transfer_code"], minute=1),                       # matched
            row(100_000, p2["transfer_code"], minute=2),                       # underpaid
            row(100_000, p3["transfer_code"], minute=3),                       # manual confirmed
            row(500, "khong ma", minute=4),                                    # unmatched
            row(0, "chi", debit=1_000, minute=5)]
    n0 = await counts()
    balance = await balance_of(client, rs["admin"], rs["bank"])
    res = await preview(client, rs, txns)
    assert res.status_code == 200, res.text
    assert res.json()["expected_results"] == {"matched": 1, "manual_confirmed": 1, "underpaid": 1, "overpaid": 0,
                                              "unmatched": 1}
    assert "results" not in res.json() and res.json()["dry_run"] is True
    assert await counts() == n0
    assert await balance_of(client, rs["admin"], rs["bank"]) == balance
    assert await payment_state(p1["id"]) == ("PENDING", None)
    written = await write(client, rs, txns)
    assert written.json()["results"] == res.json()["expected_results"]        # same algorithm, same numbers


async def test_dry_run_expected_results_follow_duplicates_and_in_file_repeats(client, rs):
    payment = await pending(client, rs, 279_000)
    same = row(279_000, payment["transfer_code"], ref="FT00000000BBBB")
    await write(client, rs, [same])
    res = await preview(client, rs, [same, row(1_000, "moi", minute=9)])
    assert res.json()["expected_results"]["matched"] == 0 and res.json()["expected_results"]["unmatched"] == 1
    assert res.json()["duplicate_rows"] == 1


# ------------------------------------------------------------------ AC-M10-25 / 26: idempotency
async def test_replay_returns_the_stored_result_without_writing(client, rs):
    payment = await pending(client, rs, 279_000)
    txns = [row(279_000, payment["transfer_code"]), row(0, "chi", debit=5_000, minute=3)]
    data = xlsx_of(rs, txns)
    batch = new_uuid7()
    first = await write(client, rs, txns, batch=batch, data=data)
    assert first.status_code == 200 and first.json()["replayed"] is False
    n1, balance = await counts(), await balance_of(client, rs["admin"], rs["bank"])
    again = await write(client, rs, txns, batch=batch, data=data)
    assert again.status_code == 200 and again.json()["replayed"] is True and again.json()["dry_run"] is False
    expected = {**first.json(), "replayed": True}
    assert again.json() == expected
    assert await counts() == n1 and await balance_of(client, rs["admin"], rs["bank"]) == balance
    peek = await upload(client, rs["admin"], rs["bank"]["id"], data, import_batch_id=batch, dry_run="true")
    assert peek.json()["replayed"] is True and "results" in peek.json() and "expected_results" not in peek.json()
    assert await counts() == n1


async def test_same_id_with_other_content_is_409(client, rs):
    batch = new_uuid7()
    rows = [row(1_000, "a", ref="FT00000000CCC1")]
    assert (await write(client, rs, rows, batch=batch)).status_code == 200
    n1 = await counts()
    other = await write(client, rs, [row(1_000, "a", ref="FT00000000CCC1"), row(2_000, "b", minute=2)], batch=batch)
    assert other.status_code == 409 and other.json()["code"] == "DUPLICATE_REQUEST"
    assert other.json()["details"] == {"import_batch_id": str(batch)}
    mapped = await write(client, rs, rows, batch=batch, mapping='{"profile": "MB"}')
    assert mapped.status_code == 409 and mapped.json()["code"] == "DUPLICATE_REQUEST"
    assert await counts() == n1


async def test_batch_id_of_another_store_is_409_and_leaks_nothing(client, rs):
    batch = new_uuid7()
    rows = [row(1_000, "a", ref="FT00000000DDD1")]
    assert (await write(client, rs, rows, batch=batch)).status_code == 200
    other = await new_shop(client, with_staff=False)
    other["number"] = other["bank"]["account_number"]
    res = await write(client, other, rows, batch=batch)
    assert res.status_code == 409 and res.json()["code"] == "DUPLICATE_REQUEST"
    assert str(rs["store_id"]) not in res.text and rs["bank"]["id"] not in res.text
    assert (await fetch_rows("SELECT count(*) FROM bank_transactions WHERE store_id = CAST(:s AS uuid)",
                             s=other["store_id"]))[0][0] == 0


async def test_failed_write_leaves_no_trace_and_the_same_id_can_be_reused(client, rs):
    batch = new_uuid7()
    bad = to_xlsx(mb_grid([row(1_000, "a", ref="FT00000000EEE1")], account=rs["number"], tamper_balance_row=1))
    n0 = await counts()
    res = await write(client, rs, [], batch=batch, data=bad)
    assert res.status_code == 422 and res.json()["code"] == "IMPORT_BALANCE_MISMATCH"
    assert await counts() == n0
    ok = await write(client, rs, [row(1_000, "a", ref="FT00000000EEE1")], batch=batch)
    assert ok.status_code == 200 and ok.json()["replayed"] is False


async def test_write_requires_import_batch_id(client, rs):
    n0 = await counts()
    res = await upload(client, rs["admin"], rs["bank"]["id"], xlsx_of(rs, [row(1_000, "a")]), dry_run="false")
    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"
    assert await counts() == n0


# ------------------------------------------------------------------ AC-M10-11: rollback on a mid-way failure
async def test_failure_midway_rolls_everything_back(client, rs, monkeypatch):
    payments = [await pending(client, rs, 100_000 + i * 1_000) for i in range(3)]
    txns = [row(100_000 + i * 1_000, p["transfer_code"], minute=i)
            for i, p in enumerate(payments)] + [row(0, "chi", debit=1_000, minute=9)]
    n0 = await counts()
    balance = await balance_of(client, rs["admin"], rs["bank"])
    real = bank_match.confirm_by_bank_match
    calls = {"n": 0}

    async def flaky(*args, **kwargs):
        calls["n"] += 1
        if calls["n"] == 2:
            raise RuntimeError("simulated failure on the second confirmation")
        return await real(*args, **kwargs)

    monkeypatch.setattr(bank_match, "confirm_by_bank_match", flaky)
    batch = new_uuid7()
    try:
        res = await write(client, rs, txns, batch=batch)
        assert res.status_code == 500
    except RuntimeError:
        pass                                              # the ASGI test transport re-raises server errors
    assert calls["n"] == 2
    assert await counts() == n0                           # no bank_transactions, reconciliations, ledger, audit, batch
    assert await balance_of(client, rs["admin"], rs["bank"]) == balance
    for p in payments:
        assert await payment_state(p["id"]) == ("PENDING", None)
    monkeypatch.setattr(bank_match, "confirm_by_bank_match", real)
    ok = await write(client, rs, txns, batch=batch)       # same id and file: processed like the first time
    assert ok.status_code == 200 and ok.json()["replayed"] is False and ok.json()["results"]["matched"] == 3
    await assert_invariants_hold(rs)


# ------------------------------------------------------------------ AC-M10-15: one write per account at a time
async def test_a_second_write_on_the_same_account_is_409_at_once(client, rs):
    key = f"m10:account:{rs['bank']['id']}"
    other = await make_bank_account(client, {"headers": rs["admin"]}, "6600112233445")
    async with db_session() as db:
        await db.execute(text("SELECT pg_advisory_xact_lock(hashtextextended(:k, 0))"), {"k": key})
        n0 = await counts()
        started = time.monotonic()
        res = await write(client, rs, [row(1_000, "a")])
        assert res.status_code == 409 and res.json()["code"] == "IMPORT_IN_PROGRESS"
        assert time.monotonic() - started < 3                                  # no waiting
        assert await counts() == n0
        free = await write(client, rs, [row(1_000, "a")], bank=other)           # another account is not blocked
        assert free.status_code == 200
        n_free = await counts()
        await db.rollback()
    same_id = new_uuid7()
    again = await write(client, rs, [row(1_000, "a")], batch=same_id)
    assert again.status_code == 200
    assert n_free != n0


async def test_two_concurrent_writes_of_the_same_file_never_double_write(client, rs):
    payment = await pending(client, rs, 279_000)
    txns = [row(279_000, payment["transfer_code"], ref="FT00000000FFF1"), row(2_000, "b", minute=1)]
    data = xlsx_of(rs, txns)
    a, b = await asyncio.gather(write(client, rs, txns, data=data), write(client, rs, txns, data=data))
    # 429 IMPORT_STORE_BUSY (round C, R2-02): one analysis per store, so the second request may be refused before it
    # reaches the account lock; 409 when it does. Either way nothing is written twice.
    assert {a.status_code, b.status_code} <= {200, 409, 429} and 200 in {a.status_code, b.status_code}
    assert (await fetch_rows("SELECT count(*) FROM bank_transactions WHERE store_id = CAST(:s AS uuid)",
                             s=rs["store_id"]))[0][0] == 2
    assert len(await payment_in_rows(rs)) == 1
    await assert_invariants_hold(rs)


# ------------------------------------------------------------------ AC-M10-24 / 56: cashier races
async def test_cashier_confirms_by_hand_before_the_import_locks_the_invoice(client, rs, monkeypatch):
    """The cashier's confirmation lands after M10 decided MATCHED but before it locks the invoice (AC-M10-56)."""
    payment = await pending(client, rs, 279_000)
    real = bank_match.lock_invoices_of

    async def cashier_first(*args, **kwargs):
        res = await confirm_by_hand(client, rs, payment)          # own session and transaction, committed
        assert res.status_code == 200
        return await real(*args, **kwargs)

    monkeypatch.setattr(bank_match, "lock_invoices_of", cashier_first)
    res = await write(client, rs, [row(279_000, payment["transfer_code"])])
    assert res.status_code == 200, res.text
    assert res.json()["results"]["manual_confirmed"] == 1 and res.json()["results"]["matched"] == 0
    [rec] = await recons(rs)
    assert rec["result"] == "MANUAL_CONFIRMED"
    assert len(await payment_in_rows(rs)) == 1                     # one ledger row, written by M5's manual path
    assert await payment_state(payment["id"]) == ("CONFIRMED", "MANUAL")
    await assert_invariants_hold(rs)


@pytest.mark.parametrize("round_no", range(3))
async def test_import_and_cashier_race_without_deadlock(client, rs, round_no):
    payments = [await pending(client, rs, 100_000 + i * 1_000) for i in range(4)]
    txns = [row(100_000 + i * 1_000, p["transfer_code"], minute=i) for i, p in enumerate(payments)]
    results = await asyncio.wait_for(asyncio.gather(
        write(client, rs, txns),
        *[confirm_by_hand(client, rs, p) for p in reversed(payments)]), timeout=60)
    assert results[0].status_code == 200, results[0].text
    assert all(r.status_code == 200 for r in results[1:])
    assert len(await payment_in_rows(rs)) == 4                      # exactly one ledger row per payment
    outcomes = {r["result"] for r in await recons(rs)}
    assert outcomes <= {"MATCHED", "MANUAL_CONFIRMED"}
    await assert_invariants_hold(rs)


async def test_lock_timeout_gives_409_and_changes_nothing(client, rs):
    payment = await pending(client, rs, 279_000)
    n0 = await counts()
    async with db_session() as db:
        await db.execute(text("SELECT id FROM invoices WHERE id = CAST(:i AS uuid) FOR UPDATE"),
                         {"i": payment["invoice_id"]})
        started = time.monotonic()
        res = await write(client, rs, [row(279_000, payment["transfer_code"])])
        waited = time.monotonic() - started
        await db.rollback()
    assert res.status_code == 409 and res.json()["code"] == "IMPORT_IN_PROGRESS"
    assert res.json()["details"] == {"reason": "LOCK_TIMEOUT"}
    assert 4 <= waited < 15
    assert await counts() == n0


async def test_cashier_is_not_blocked_by_a_running_write_for_another_invoice(client, rs):
    """The advisory lock is only for M10 writers: M5 manual confirmation of an unrelated invoice still works."""
    key = f"m10:account:{rs['bank']['id']}"
    other_payment = await pending(client, rs, 50_000)
    async with db_session() as db:
        await db.execute(text("SELECT pg_advisory_xact_lock(hashtextextended(:k, 0))"), {"k": key})
        started = time.monotonic()
        res = await confirm_by_hand(client, rs, other_payment)
        assert res.status_code == 200 and time.monotonic() - started < 1
        await db.rollback()


# ------------------------------------------------------------------ statement balance of the import (Q-M10-27)
async def test_result_summary_keeps_the_statement_end_balance_and_time(client, rs):
    txns = [row(10_000, "a", minute=1), row(0, "b", debit=2_000, minute=2), row(5_000, "c", minute=3)]
    res = await write(client, rs, txns)
    assert res.json()["statement_end_balance"] == 1_000_000 + 10_000 - 2_000 + 5_000
    summary = (await fetch_rows("SELECT result_summary FROM bank_statement_imports WHERE store_id = CAST(:s AS uuid)",
                                s=rs["store_id"]))[0][0]
    assert summary["statement_end_balance"] == 1_013_000
    assert datetime.fromisoformat(summary["statement_end_time"]) == datetime(2026, 11, 5, 9, 3, tzinfo=timezone(
        timedelta(hours=7)))
    assert summary["results"] == res.json()["results"] and summary["dry_run"] is False
    assert summary["date_range"] == {"from": "2026-11-05", "to": "2026-11-05"}


# ------------------------------------------------------------------ chunked insert and bigger files
async def test_a_file_larger_than_one_insert_chunk(client, rs):
    data = big_csv(1_250)
    res = await upload(client, rs["admin"], rs["bank"]["id"], data, filename="x.csv", import_batch_id=new_uuid7(),
                       dry_run="false")
    assert res.status_code == 200, res.text
    assert res.json()["new_rows"] == 1_250 and res.json()["results"]["unmatched"] == 1_250
    assert (await fetch_rows("SELECT count(*) FROM reconciliations WHERE store_id = CAST(:s AS uuid)",
                             s=rs["store_id"]))[0][0] == 1_250
    again = await upload(client, rs["admin"], rs["bank"]["id"], data, filename="x.csv", import_batch_id=new_uuid7(),
                         dry_run="false")
    assert again.json()["duplicate_rows"] == 1_250 and again.json()["new_rows"] == 0


# ------------------------------------------------------------------ permissions, stores, read-only (AC-M10-10, 19, 52)
@pytest.mark.parametrize("role", ["MANAGER", "STAFF"])
async def test_only_admin_can_write(client, rs, role):
    user = await ready_staff(client, rs["admin"], role=role, label=role.lower())
    n0 = await counts()
    res = await write(client, rs, [row(1_000, "a")], headers=user["headers"])
    assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED"
    assert await counts() == n0


async def test_admin_of_another_store_gets_404_for_the_account(client, rs):
    other = await register_store(client, "m10other")
    n0 = await counts()
    res = await upload(client, other["headers"], rs["bank"]["id"], xlsx_of(rs, [row(1_000, "a")]),
                       import_batch_id=new_uuid7(), dry_run="false")
    assert res.status_code == 404 and res.json()["code"] == "NOT_FOUND"
    assert await counts() == n0


async def test_a_cash_account_is_refused_for_write(client, rs):
    n0 = await counts()
    res = await upload(client, rs["admin"], rs["cash"]["id"], xlsx_of(rs, [row(1_000, "a")]),
                       import_batch_id=new_uuid7(), dry_run="false")
    assert res.status_code == 422 and res.json()["code"] == "IMPORT_ACCOUNT_NOT_BANK"
    assert await counts() == n0


async def test_read_only_subscription_blocks_write_and_preview(client, rs, monkeypatch):
    monkeypatch.setattr(settings, "ENFORCE_SUBSCRIPTION_READ_ONLY", True)
    await db_execute("UPDATE store_subscriptions SET status = 'EXPIRED' WHERE store_id = CAST(:s AS uuid)",
                     s=rs["store_id"])
    n0 = await counts()
    for dry in ("false", "true"):
        res = await upload(client, rs["admin"], rs["bank"]["id"], xlsx_of(rs, [row(1_000, "a")]),
                           import_batch_id=new_uuid7(), dry_run=dry)
        assert res.status_code == 403 and res.json()["code"] == "SUBSCRIPTION_READ_ONLY"
    assert await counts() == n0


async def test_write_records_one_operation_history_without_content(client, rs):
    payment = await pending(client, rs, 279_000)
    batch = new_uuid7()
    data = xlsx_of(rs, [row(279_000, payment["transfer_code"])])
    await write(client, rs, [], batch=batch, data=data)
    await write(client, rs, [], batch=batch, data=data)                     # replay: no second record
    await preview(client, rs, [row(1_000, "x")])                            # dry run: no record
    logs = await fetch_rows(
        "SELECT action_type, target_entity, target_id, after_data FROM audit_logs "
        "WHERE store_id = CAST(:s AS uuid) AND function_module = 'RECONCILIATION'", s=rs["store_id"])
    assert len(logs) == 1 and logs[0][:3] == ("IMPORT_STATEMENT", "BankStatementImport", str(batch))
    assert logs[0][3]["results"]["matched"] == 1 and logs[0][3]["profile_code"] == "MB"


# ------------------------------------------------------------------ every flag-off scenario in one mixed file
async def test_mixed_file_matches_the_spec_example_counts(client, rs):
    live = [await pending(client, rs, 10_000 + i * 1_000) for i in range(5)]
    manual = [await pending(client, rs, 20_000), await pending(client, rs, 21_000)]
    for p in manual:
        await confirm_by_hand(client, rs, p)
    txns = [row(10_000 + i * 1_000, live[i]["transfer_code"], minute=i) for i in range(5)]
    txns += [row(20_000, manual[0]["transfer_code"], minute=10), row(21_000, manual[1]["transfer_code"], minute=11)]
    txns += [row(777, "khong co ma", minute=20), row(0, "tra", debit=500, minute=21)]
    res = await write(client, rs, txns)
    body = res.json()
    assert body["results"] == {"matched": 5, "manual_confirmed": 2, "underpaid": 0, "overpaid": 0, "unmatched": 1}
    assert body["credit_rows"] + body["debit_rows"] + len(body["invalid_rows"]) == body["total_rows"] == 9
    assert sum(body["results"].values()) == body["credit_rows"] == 8 and body["new_rows"] == 9
    assert len(await payment_in_rows(rs)) == 7                  # 5 BANK_MATCH + 2 earlier manual rows
    await assert_invariants_hold(rs)
