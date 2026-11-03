"""M10 round B2a: the read APIs on real PostgreSQL (GET /reconciliation, /reconciliation/{id}, /bank-transactions,
/reconciliation/unverified-payments, /reconciliation/dashboard). Covers AC-M10-9 (dashboard part), 10, 19 (GET), 27, 31
(`/ledgers` stays 404), 43..46, 52 (GET), 58 (GETs write nothing) and BR-M10-33, 35, Q-M10-26, 27, 29.

Fixtures are synthetic: rows are inserted with SQL so every state can be reached.
"""
from __future__ import annotations

import logging
import uuid
from datetime import datetime, timedelta, timezone

import pytest

from app.core.log_redact import RedactSearchQuery, redact_q
from app.modules.reconciliation import queries
from tests.helpers import db_execute, ready_staff, register_store
from tests.m3_helpers import db_session, fetch_rows
from tests.pos.pos_helpers import balance_of

from m10_b2a_helpers import (
    BANK_TXNS, RECON, VN, confirm_by_hand, pending_payment, resolve, seed_debit, seed_import, seed_result,
)
from m10_helpers import counts, make_bank_account

DASH = f"{RECON}/dashboard"
UNVERIFIED = f"{RECON}/unverified-payments"


def code_of(res) -> str | None:
    return res.json().get("code")


async def bulk_seed(shop, n: int, unhandled: int, start: datetime) -> None:
    """`n` CREDIT transactions one minute apart from `start`: the first `unhandled` are UNMATCHED / UNHANDLED, the
    rest MATCHED / RESOLVED (payment_id NULL: the partial unique index ignores NULLs)."""
    await db_execute(
        """
        WITH t AS (
          INSERT INTO bank_transactions (id, store_id, account_id, source_transaction_id, provider, transaction_time,
              imported_at, amount, description, counterparty_name, counterparty_account, transaction_type, data_source)
          SELECT gen_random_uuid(), :s, :a, 'BULK-' || g, 'MANUAL', CAST(:t0 AS timestamptz) + make_interval(mins => g),
              now(), 1000 + g, 'bulk ' || g, 'KHACH BULK', '******0000', 'CREDIT', 'MANUAL'
          FROM generate_series(1, :n) g RETURNING id, amount)
        INSERT INTO reconciliations (id, store_id, bank_transaction_id, reconciliation_time, result, discrepancy_reason,
            expected_amount, actual_amount, processing_status)
        SELECT gen_random_uuid(), :s, id, now(),
               CASE WHEN amount - 1000 <= :u THEN 'UNMATCHED' ELSE 'MATCHED' END,
               CASE WHEN amount - 1000 <= :u THEN 'NO_CODE' END,
               CASE WHEN amount - 1000 <= :u THEN 0 ELSE amount END, amount,
               CASE WHEN amount - 1000 <= :u THEN 'UNHANDLED' ELSE 'RESOLVED' END
        FROM t
        """, s=uuid.UUID(shop["store_id"]), a=uuid.UUID(shop["bank"]["id"]), t0=start, n=n, u=unhandled)


# ------------------------------------------------------------------ GET /reconciliation (AC-43)
async def test_list_paginates_by_cursor_and_sorts_newest_first(client, rs):
    await bulk_seed(rs, 130, 70, datetime(2026, 10, 1, tzinfo=timezone.utc))
    url = f"{RECON}?processing_status=UNHANDLED&limit=50"
    page1 = (await client.get(url, headers=rs["admin"])).json()
    assert len(page1["items"]) == 50 and page1["next_cursor"] and page1["total"] is None
    page2 = (await client.get(f"{url}&cursor={page1['next_cursor']}", headers=rs["admin"])).json()
    assert len(page2["items"]) == 20 and page2["next_cursor"] is None
    items = page1["items"] + page2["items"]
    times = [i["bank_transaction"]["transaction_time"] for i in items]
    assert times == sorted(times, reverse=True) and len({i["id"] for i in items}) == 70
    assert all(i["processing_status"] == "UNHANDLED" and i["result"] == "UNMATCHED" for i in items)
    first = items[0]
    assert first["difference_amount"] == first["actual_amount"] - first["expected_amount"] == 1070
    assert first["bank_transaction"]["transaction_time"].endswith("+07:00")
    assert first["bank_transaction"]["counterparty_account"] == "******0000"
    assert first["bank_transaction"]["account_name"] == rs["bank"]["name"]
    assert "raw_payload" not in str(items)

    everything = (await client.get(f"{RECON}?limit=200", headers=rs["admin"])).json()
    assert len(everything["items"]) == 130 and everything["next_cursor"] is None


async def test_list_validation_and_filters(client, rs):
    for bad in ("limit=0", "limit=201", "cursor=abc", "result=FOO", "processing_status=NOPE", "from=2026-13-40",
                "from=2026-10-02&to=2026-10-01", "result=UNMATCHED,FOO"):
        res = await client.get(f"{RECON}?{bad}", headers=rs["admin"])
        assert res.status_code == 400 and code_of(res) == "VALIDATION_FAILED", bad
    assert (await client.get(f"{RECON}?cursor=abc", headers=rs["admin"])).json()["details"]["fields"][0]["field"] \
        == "cursor"

    under = await seed_result(rs, amount=259_000, result="UNDERPAID", reason=None, expected=279_000)
    over = await seed_result(rs, amount=300_000, result="OVERPAID", reason=None, expected=279_000)
    plain = await seed_result(rs, amount=1_000)
    done = await seed_result(rs, amount=2_000)
    assert (await resolve(client, rs["admin"], done["recon_id"], "IGNORE")).status_code == 200

    async def ids(query: str) -> set[str]:
        res = await client.get(f"{RECON}?{query}", headers=rs["admin"])
        assert res.status_code == 200, res.text
        return {i["id"] for i in res.json()["items"]}

    assert await ids("result=UNDERPAID,OVERPAID") == {under["recon_id"], over["recon_id"]}
    assert await ids("result=UNMATCHED") == {plain["recon_id"], done["recon_id"]}
    assert await ids("processing_status=IGNORED") == {done["recon_id"]}
    assert await ids("processing_status=RESOLVED,IGNORED") == {done["recon_id"]}
    assert await ids("processing_status=UNHANDLED&result=UNMATCHED") == {plain["recon_id"]}
    assert await ids("processing_status=UNHANDLED,IGNORED") == {under["recon_id"], over["recon_id"],
                                                                  plain["recon_id"], done["recon_id"]}
    resolved = (await client.get(f"{RECON}?processing_status=IGNORED", headers=rs["admin"])).json()["items"][0]
    assert resolved["resolution_action"] == "IGNORE"


async def test_list_date_filter_uses_vietnam_days_inclusive(client, rs):
    def at(day, hh, mm, ss):
        return datetime(2026, 10, day, hh, mm, ss, tzinfo=VN)

    inside_start = await seed_result(rs, amount=1_000, when=at(1, 0, 0, 0))
    inside_end = await seed_result(rs, amount=2_000, when=at(31, 23, 59, 59))
    before = await seed_result(rs, amount=3_000, when=at(1, 0, 0, 0) - timedelta(seconds=1))
    after = await seed_result(rs, amount=4_000, when=at(31, 23, 59, 59) + timedelta(seconds=1))
    res = await client.get(f"{RECON}?from=2026-10-01&to=2026-10-31&limit=200", headers=rs["admin"])
    got = {i["id"] for i in res.json()["items"]}
    assert got == {inside_start["recon_id"], inside_end["recon_id"]}
    assert before["recon_id"] not in got and after["recon_id"] not in got
    one_day = await client.get(f"{RECON}?from=2026-10-31&to=2026-10-31", headers=rs["admin"])
    assert {i["id"] for i in one_day.json()["items"]} == {inside_end["recon_id"]}


async def test_list_never_shows_another_stores_results_or_debits(client, rs):
    mine = await seed_result(rs, amount=1_000)
    await seed_debit(rs)
    stranger = await new_stranger(client)
    theirs = await seed_result(stranger, amount=2_000)
    got = {i["id"] for i in (await client.get(f"{RECON}?limit=200", headers=rs["admin"])).json()["items"]}
    assert got == {mine["recon_id"]}                                  # DEBIT has no result; the other store is invisible
    assert (await client.get(f"{RECON}/{theirs['recon_id']}", headers=rs["admin"])).status_code == 404


async def new_stranger(client) -> dict:
    from tests.pos.pos_helpers import make_product, new_shop
    other = await new_shop(client, with_staff=False)
    other["product"] = await make_product(client, other["admin"], price=1_000, stock="100000")
    return other


# ------------------------------------------------------------------ GET /reconciliation/{id} (AC-44)
async def test_detail_suggestions_are_capped_ranked_and_bounded(client, rs):
    amount = 1_010_000
    when = datetime.now(timezone.utc)
    spec = [  # (amount, hours before the transaction); created_at is set explicitly below
        (1_010_000, 1), (1_010_000, 2), (1_010_000, 3),    # same amount
        (1_011_000, 1), (1_012_000, 2), (1_013_000, 3),    # inside 1%
        (1_000_000, 1),                                    # exactly 1.00%: not a suggestion (Q-M10-23)
    ]
    created = []
    for pay_amount, hours in spec:
        created.append((await pending_payment(client, rs, pay_amount), hours, pay_amount))
    old = await pending_payment(client, rs, amount)       # same amount but older than 7 days before the transaction
    for payment, hours, _ in created:
        await db_execute("UPDATE invoice_payments SET created_at = CAST(:t AS timestamptz) WHERE id = CAST(:i AS uuid)",
                         t=when - timedelta(hours=hours), i=payment["id"])
    await db_execute("UPDATE invoice_payments SET created_at = CAST(:t AS timestamptz) WHERE id = CAST(:i AS uuid)",
                     t=when - timedelta(days=7, minutes=1), i=old["id"])
    rec = await seed_result(rs, amount=amount, when=when)
    n0 = await counts()
    res = await client.get(f"{RECON}/{rec['recon_id']}", headers=rs["admin"])
    assert res.status_code == 200, res.text
    body = res.json()
    sug = body["suggestions"]
    assert len(sug) == 5
    assert [s["payment_amount"] for s in sug] == [1_010_000] * 3 + [1_011_000, 1_012_000]
    assert [s["same_amount"] for s in sug] == [True, True, True, False, False]
    assert [s["difference_bp"] for s in sug] == [0, 0, 0, 1000 * 10000 // 1_011_000, 2000 * 10000 // 1_012_000]
    ids = {s["payment_id"] for s in sug}
    assert created[6][0]["id"] not in ids and old["id"] not in ids
    first = sug[0]
    assert first["invoice_code"] and first["transfer_code"] and first["created_at"].endswith("+07:00")
    assert body["allowed_actions"] == ["MATCH_TO_PAYMENT", "RECORD_OTHER_INCOME", "IGNORE"]
    assert body["related_payment"] is None and body["resolution"] is None
    assert body["bank_transaction"]["provider"] == "MANUAL" and body["bank_transaction"]["data_source"] == "MANUAL"
    assert "raw_payload" not in str(body)
    assert await counts() == n0                                        # a GET changes nothing (AC-58)


async def test_detail_of_underpaid_and_resolved(client, rs):
    payment = await pending_payment(client, rs, 279_000)
    rec = await seed_result(rs, amount=259_000, result="UNDERPAID", reason=None, payment_id=payment["id"],
                            expected=279_000)
    body = (await client.get(f"{RECON}/{rec['recon_id']}", headers=rs["admin"])).json()
    rp = body["related_payment"]
    assert (rp["payment_id"], rp["invoice_status"], rp["payment_status"], rp["payment_amount"]) == (
        payment["id"], "PENDING_PAYMENT", "PENDING", 279_000)
    assert rp["account_id"] == rs["bank"]["id"] and rp["transfer_code"] == payment["transfer_code"]
    assert rp["pending_expires_at"].endswith("+07:00") and rp["confirmed_at"] is None
    assert body["suggestions"] == [] and body["difference_amount"] == -20_000
    assert body["allowed_actions"] == ["COLLECT_REMAINDER", "IGNORE"]
    assert (await resolve(client, rs["admin"], rec["recon_id"], "IGNORE", note="Bỏ qua")).status_code == 200
    done = (await client.get(f"{RECON}/{rec['recon_id']}", headers=rs["admin"])).json()
    assert done["allowed_actions"] == [] and done["resolution"]["note"] == "Bỏ qua"
    assert done["resolution"]["processed_by"]["display_name"] and done["resolution"]["processed_at"].endswith("+07:00")


async def test_detail_404_for_unknown_foreign_and_non_uuid_ids(client, rs):
    other = await new_stranger(client)
    theirs = await seed_result(other, amount=1_000)
    for bad in (str(uuid.uuid4()), theirs["recon_id"], "ledgers", "exceptions", "x"):
        res = await client.get(f"{RECON}/{bad}", headers=rs["admin"])
        assert res.status_code == 404 and code_of(res) == "NOT_FOUND", bad
    old = await client.post(f"{RECON}/exceptions/1/resolve", headers=rs["admin"], json={})
    assert old.status_code == 404


# ------------------------------------------------------------------ GET /bank-transactions
async def test_bank_transactions_filters_and_shape(client, rs):
    other_account = await make_bank_account(client, {"headers": rs["admin"]}, "5500112233445")
    credit = await seed_result(rs, amount=279_000, result="UNMATCHED", desc="Khach Nguyen chuyen khoan",
                               name="NGUYEN VAN A", when=datetime(2026, 10, 5, 9, 0, tzinfo=VN))
    paid = await seed_result(rs, amount=100_000, result="MATCHED", reason=None, desc="PT cam on",
                             when=datetime(2026, 10, 6, 9, 0, tzinfo=VN))
    elsewhere = await seed_result(rs, amount=50_000, account=other_account, desc="100% giam_gia",
                                  when=datetime(2026, 10, 7, 9, 0, tzinfo=VN))
    debit = await seed_debit(rs, amount=7_000, desc="phi duy tri", when=datetime(2026, 10, 8, 9, 0, tzinfo=VN))

    async def ids(query: str) -> list[str]:
        res = await client.get(f"{BANK_TXNS}?{query}", headers=rs["admin"])
        assert res.status_code == 200, res.text
        return [i["id"] for i in res.json()["items"]]

    assert await ids("limit=200") == [debit, elsewhere["txn_id"], paid["txn_id"], credit["txn_id"]]
    assert await ids(f"account_id={other_account['id']}") == [elsewhere["txn_id"]]
    assert await ids("transaction_type=DEBIT") == [debit]
    assert await ids("status=NOT_APPLICABLE") == [debit]
    assert await ids("status=MATCHED") == [paid["txn_id"]]
    assert await ids("status=UNMATCHED") == [elsewhere["txn_id"], credit["txn_id"]]
    assert await ids("from=2026-10-06&to=2026-10-07") == [elsewhere["txn_id"], paid["txn_id"]]
    assert await ids("q=nguyen") == [credit["txn_id"]]                       # description, case-insensitive
    assert await ids("q=NGUYEN%20VAN") == [credit["txn_id"]]                 # counterparty name
    assert await ids("q=%25") == [elsewhere["txn_id"]]                       # '%' is literal, not a wildcard
    assert await ids("q=_") == [elsewhere["txn_id"]]                         # '_' is literal as well
    assert await ids("q=khong%20co") == []

    item = (await client.get(f"{BANK_TXNS}?transaction_type=CREDIT&from=2026-10-05&to=2026-10-05",
                             headers=rs["admin"])).json()["items"][0]
    assert item["account_name"] == rs["bank"]["name"] and item["provider"] == "MANUAL"
    assert item["counterparty_account"] == "******1234" and item["transaction_type"] == "CREDIT"
    assert item["data_source"] == "MANUAL" and item["import_batch_id"] is None
    assert item["reconciliation"] == {"id": credit["recon_id"], "result": "UNMATCHED",
                                      "discrepancy_reason": "NO_CODE", "processing_status": "UNHANDLED"}
    assert "raw_payload" not in str(item)
    deb = (await client.get(f"{BANK_TXNS}?transaction_type=DEBIT", headers=rs["admin"])).json()["items"][0]
    assert deb["reconciliation"] is None


async def test_bank_transactions_import_batch_filter_cursor_and_errors(client, rs):
    batch = await seed_import(rs, rs["bank"], imported_at=datetime.now(timezone.utc), end_balance=1, end_time=None)
    for _ in range(3):
        await seed_result(rs, amount=1_000, batch=batch)
    await seed_result(rs, amount=1_000)
    page1 = (await client.get(f"{BANK_TXNS}?import_batch_id={batch}&limit=2", headers=rs["admin"])).json()
    assert len(page1["items"]) == 2 and page1["next_cursor"] and page1["total"] is None
    page2 = (await client.get(f"{BANK_TXNS}?import_batch_id={batch}&limit=2&cursor={page1['next_cursor']}",
                              headers=rs["admin"])).json()
    assert len(page2["items"]) == 1 and page2["next_cursor"] is None
    assert {i["import_batch_id"] for i in page1["items"] + page2["items"]} == {str(batch)}
    assert page1["items"][0]["data_source"] == "STATEMENT_IMPORT"

    for bad in ("limit=0", "limit=201", "cursor=zzz", "status=FOO", "transaction_type=X", "q=", f"q={'a' * 101}",
                "from=2026-10-02&to=2026-10-01", "account_id=notauuid"):
        res = await client.get(f"{BANK_TXNS}?{bad}", headers=rs["admin"])
        assert res.status_code == 400 and code_of(res) == "VALIDATION_FAILED", bad
    assert (await client.get(f"{BANK_TXNS}?q={'a' * 100}", headers=rs["admin"])).status_code == 200
    foreign = await new_stranger(client)
    res = await client.get(f"{BANK_TXNS}?account_id={foreign['bank']['id']}", headers=rs["admin"])
    assert res.status_code == 404 and code_of(res) == "NOT_FOUND"
    nothing = await client.get(f"{BANK_TXNS}?account_id={uuid.uuid4()}", headers=rs["admin"])
    assert nothing.status_code == 404


async def test_search_text_never_reaches_the_logs(client, rs, caplog):
    await seed_result(rs, amount=1_000, desc="CK NGUYEN SECRETNAME")
    with caplog.at_level(logging.DEBUG):
        res = await client.get(f"{BANK_TXNS}?q=SECRETNAME", headers=rs["admin"])
    assert res.status_code == 200 and len(res.json()["items"]) == 1
    app_logs = " ".join(r.getMessage() for r in caplog.records if not r.name.startswith("httpx"))
    assert "SECRETNAME" not in app_logs and "NGUYEN" not in app_logs


def test_access_log_filter_masks_q():
    assert redact_q("/api/v1/bank-transactions?q=Nguyen%20Van&limit=5") == "/api/v1/bank-transactions?q=[REDACTED]&limit=5"
    assert redact_q("/x?limit=1&q=abc") == "/x?limit=1&q=[REDACTED]" and redact_q("/x?seq=1") == "/x?seq=1"
    record = logging.LogRecord("uvicorn.access", logging.INFO, "", 0, '%s - "%s %s HTTP/%s" %d',
                               ("1.2.3.4:5", "GET", "/api/v1/bank-transactions?q=secret", "1.1", 200), None)
    assert RedactSearchQuery().filter(record) is True
    assert "secret" not in record.getMessage() and "[REDACTED]" in record.getMessage()


def test_access_log_filter_masks_percent_encoded_key_and_variants():
    assert redact_q("/api/v1/bank-transactions?%71=Nguyen&limit=5") == "/api/v1/bank-transactions?%71=[REDACTED]&limit=5"
    assert redact_q("/x?%51=abc") == "/x?%51=[REDACTED]"          # decoded key is Q: same field name, any case
    assert redact_q("/x?limit=1&q=a&q=b#frag") == "/x?limit=1&q=[REDACTED]&q=[REDACTED]#frag"
    assert redact_q("/x?q=&limit=2") == "/x?q=[REDACTED]&limit=2"
    assert redact_q("/x?%2571=keep") == "/x?%2571=keep"           # one decode, like the server: this key is "%71"
    assert redact_q("/x/q=1") == "/x/q=1" and redact_q("/x?qq=1&sq=2") == "/x?qq=1&sq=2"


# ------------------------------------------------------------------ GET /reconciliation/unverified-payments (AC-46)
async def manual_payment(client, shop, age: timedelta, amount: int = 10_000) -> dict:
    payment = await pending_payment(client, shop, amount)
    assert (await confirm_by_hand(client, shop, payment)).status_code == 200
    await db_execute("UPDATE invoice_payments SET confirmed_at = now() - make_interval(secs => :s) "
                     "WHERE id = CAST(:i AS uuid)", s=age.total_seconds(), i=payment["id"])
    return payment


async def test_unverified_manual_confirmations(client, rs):
    fresh = await manual_payment(client, rs, timedelta(hours=47, minutes=50))
    stale = await manual_payment(client, rs, timedelta(hours=48, minutes=10))
    older = await manual_payment(client, rs, timedelta(hours=55, minutes=30), amount=12_000)
    matched = await manual_payment(client, rs, timedelta(hours=60))
    await seed_result(rs, amount=10_000, result="MANUAL_CONFIRMED", reason=None, payment_id=matched["id"],
                      expected=10_000)
    res = await client.get(UNVERIFIED, headers=rs["admin"])
    assert res.status_code == 200, res.text
    body = res.json()
    assert body["grace_hours"] == 48 and body["next_cursor"] is None and body["total"] is None
    assert [i["payment_id"] for i in body["items"]] == [older["id"], stale["id"]]      # oldest first
    first = body["items"][0]
    assert first["overdue_hours"] == 7 and body["items"][1]["overdue_hours"] == 0
    assert first["payment_amount"] == 12_000 and first["invoice_code"] and first["transfer_code"]
    assert first["account_id"] == rs["bank"]["id"] and first["account_name"] == rs["bank"]["name"]
    assert first["confirmed_by"]["id"] == str(rs["admin_id"]) and first["confirmed_by"]["display_name"]
    assert first["confirmed_at"].endswith("+07:00")

    page = (await client.get(f"{UNVERIFIED}?limit=1", headers=rs["admin"])).json()
    assert [i["payment_id"] for i in page["items"]] == [older["id"]] and page["next_cursor"]
    nxt = (await client.get(f"{UNVERIFIED}?limit=1&cursor={page['next_cursor']}", headers=rs["admin"])).json()
    assert [i["payment_id"] for i in nxt["items"]] == [stale["id"]] and nxt["next_cursor"] is None

    await db_execute("UPDATE stores SET settings = jsonb_set(coalesce(settings, '{}'), "
                     "'{manual_confirm_review_hours}', '1') WHERE id = CAST(:s AS uuid)", s=rs["store_id"])
    after = (await client.get(UNVERIFIED, headers=rs["admin"])).json()
    assert after["grace_hours"] == 1 and fresh["id"] in [i["payment_id"] for i in after["items"]]
    assert matched["id"] not in [i["payment_id"] for i in after["items"]]

    await seed_result(rs, amount=10_000, result="MANUAL_CONFIRMED", reason=None, payment_id=stale["id"],
                      expected=10_000)                                       # the statement caught up with it
    ids = [i["payment_id"] for i in (await client.get(UNVERIFIED, headers=rs["admin"])).json()["items"]]
    assert stale["id"] not in ids and older["id"] in ids
    assert (await client.get(f"{UNVERIFIED}?limit=201", headers=rs["admin"])).status_code == 400


async def test_unverified_boundary_is_strict_at_exactly_the_grace_period(client, rs):
    payment = await pending_payment(client, rs, 10_000)
    assert (await confirm_by_hand(client, rs, payment)).status_code == 200
    confirmed = datetime(2026, 11, 1, 8, 0, 0, tzinfo=timezone.utc)
    await db_execute("UPDATE invoice_payments SET confirmed_at = CAST(:t AS timestamptz) WHERE id = CAST(:i AS uuid)",
                     t=confirmed, i=payment["id"])
    store = uuid.UUID(rs["store_id"])
    async with db_session() as db:
        exactly = await queries.list_unverified(db, store, limit=10, cursor=None, now=confirmed + timedelta(hours=48))
        late = await queries.list_unverified(db, store, limit=10, cursor=None,
                                             now=confirmed + timedelta(hours=48, seconds=1))
    assert exactly.items == [] and [str(i.payment_id) for i in late.items] == [payment["id"]]
    assert late.items[0].overdue_hours == 0


# ------------------------------------------------------------------ GET /reconciliation/dashboard (AC-9, AC-45)
async def test_dashboard_numbers_and_statement_balance_from_the_import(client, rs):
    mb1 = rs["bank"]
    mb2 = await make_bank_account(client, {"headers": rs["admin"]}, "5500998877665")
    now = datetime.now(timezone.utc)
    for amount, result, reason, expected, status in [
        (1_000, "MATCHED", None, 1_000, None), (2_000, "MATCHED", None, 2_000, None),
        (3_000, "MANUAL_CONFIRMED", None, 3_000, None),
        (259_000, "UNDERPAID", None, 279_000, None),
        (300_000, "UNMATCHED", "NO_CODE", 0, None), (200_000, "UNMATCHED", "NO_CODE", 0, None),
        (100_000, "UNMATCHED", "NO_CODE", 0, None),
        (300_000, "OVERPAID", None, 279_000, None),
        (999_000, "UNMATCHED", "NO_CODE", 0, "IGNORED"), (888_000, "UNMATCHED", "NO_CODE", 0, "RESOLVED"),
    ]:
        rec = await seed_result(rs, amount=amount, result=result, reason=reason, expected=expected, status=status)
        if status in ("IGNORED", "RESOLVED"):          # processed rows carry the three processing columns together
            await db_execute(
                "UPDATE reconciliations SET resolution_action = :a, resolution_note = 'xu ly', processed_at = now(), "
                "processed_by = (SELECT id FROM users WHERE store_id = CAST(:s AS uuid) LIMIT 1) "
                "WHERE id = CAST(:i AS uuid)", a="IGNORE" if status == "IGNORED" else "REFUND_CUSTOMER",
                s=rs["store_id"], i=rec["recon_id"])
    # MB1: two imports; the LATEST (8 days ago) decides. An older one carries another balance.
    await seed_import(rs, mb1, imported_at=now - timedelta(days=20), end_balance=111, end_time=now - timedelta(days=21))
    end_time = datetime(2026, 10, 30, 17, 5, tzinfo=timezone.utc)
    await seed_import(rs, mb1, imported_at=now - timedelta(days=8), end_balance=2_520_696, end_time=end_time)
    book = await balance_of(client, rs["admin"], mb1)
    n0 = await counts()

    res = await client.get(DASH, headers=rs["admin"])
    assert res.status_code == 200, res.text
    body = res.json()
    assert body["counts_by_result"] == {"matched": 2, "manual_confirmed": 1, "underpaid": 1, "overpaid": 1,
                                        "unmatched": 5}
    assert body["counts_by_status"] == {"unhandled": 5, "resolved": 4, "ignored": 1}
    assert body["pending"] == {"count": 5, "amount": 259_000 + 300_000 + 200_000 + 100_000 + 21_000}
    assert body["unverified_payments"] == {"count": 0, "grace_hours": 48}
    assert body["import_warning_days"] == 7 and body["period"] == {"from": None, "to": None}
    accounts = {a["account_id"]: a for a in body["accounts"]}
    assert set(accounts) == {mb1["id"], mb2["id"]}                        # BANK accounts only (not the cash account)
    one, two = accounts[mb1["id"]], accounts[mb2["id"]]
    assert (one["book_balance"], one["statement_balance"], one["difference"]) == (book, 2_520_696, 2_520_696 - book)
    assert one["statement_balance_at"] == end_time.astimezone(VN).isoformat() and one["import_overdue"] is True
    assert one["last_import_at"].endswith("+07:00") and one["account_status"] == "ACTIVE"
    assert one["account_name"] == mb1["name"]
    assert two["last_import_at"] is None and two["statement_balance"] is None and two["difference"] is None
    assert two["statement_balance_at"] is None and two["import_overdue"] is True
    assert await counts() == n0 and await balance_of(client, rs["admin"], mb1) == book   # reads write nothing


async def test_dashboard_statement_balance_comes_from_the_latest_import_not_per_row_balances(client, rs):
    mb1 = rs["bank"]
    now = datetime.now(timezone.utc)
    # per-row balances exist but must be ignored: only the import summary counts (Q-M10-27)
    await seed_result(rs, amount=1_000, balance_after=777, when=now - timedelta(days=1))
    await seed_import(rs, mb1, imported_at=now - timedelta(days=3), end_balance=5_000, end_time=now - timedelta(days=4))
    body = (await client.get(DASH, headers=rs["admin"])).json()
    acc = next(a for a in body["accounts"] if a["account_id"] == mb1["id"])
    assert acc["statement_balance"] == 5_000
    # a later import whose file had no balance column: no value (the older balance is NOT reused)
    await seed_import(rs, mb1, imported_at=now - timedelta(days=1), end_balance=None, end_time=None)
    acc = next(a for a in (await client.get(DASH, headers=rs["admin"])).json()["accounts"]
               if a["account_id"] == mb1["id"])
    assert acc["statement_balance"] is None and acc["difference"] is None and acc["statement_balance_at"] is None
    assert acc["import_overdue"] is False


@pytest.mark.parametrize("age,overdue", [(timedelta(days=7) - timedelta(minutes=10), False),
                                         (timedelta(days=7) + timedelta(minutes=10), True)])
async def test_dashboard_import_overdue_boundary(client, rs, age, overdue):
    await seed_import(rs, rs["bank"], imported_at=datetime.now(timezone.utc) - age, end_balance=1, end_time=None)
    acc = next(a for a in (await client.get(DASH, headers=rs["admin"])).json()["accounts"]
               if a["account_id"] == rs["bank"]["id"])
    assert acc["import_overdue"] is overdue


async def test_dashboard_period_filter_and_validation(client, rs):
    await seed_result(rs, amount=1_000, when=datetime(2026, 10, 5, 9, 0, tzinfo=VN))
    await seed_result(rs, amount=2_000, when=datetime(2026, 10, 20, 9, 0, tzinfo=VN))
    await seed_result(rs, amount=3_000, when=datetime(2026, 11, 2, 9, 0, tzinfo=VN), result="OVERPAID", reason=None,
                      expected=1_000)
    res = await client.get(f"{DASH}?from=2026-10-01&to=2026-10-31", headers=rs["admin"])
    body = res.json()
    assert body["period"] == {"from": "2026-10-01", "to": "2026-10-31"}
    assert body["counts_by_result"]["unmatched"] == 2 and body["counts_by_result"]["overpaid"] == 0
    assert body["pending"] == {"count": 2, "amount": 3_000}
    whole = (await client.get(DASH, headers=rs["admin"])).json()
    assert whole["pending"] == {"count": 3, "amount": 3_000 + 2_000}          # the OVERPAID counts its excess only
    for bad in ("from=2026-11-02&to=2026-11-01", "from=nope"):
        res = await client.get(f"{DASH}?{bad}", headers=rs["admin"])
        assert res.status_code == 400 and code_of(res) == "VALIDATION_FAILED"


async def test_dashboard_counts_unverified_and_is_store_scoped(client, rs):
    await manual_payment(client, rs, timedelta(hours=60))
    other = await register_store(client, "m10dash")
    mine = (await client.get(DASH, headers=rs["admin"])).json()
    assert mine["unverified_payments"] == {"count": 1, "grace_hours": 48}
    theirs = (await client.get(DASH, headers=other["headers"])).json()
    assert theirs["unverified_payments"]["count"] == 0 and theirs["accounts"] == []
    assert theirs["counts_by_result"] == {"matched": 0, "manual_confirmed": 0, "underpaid": 0, "overpaid": 0,
                                          "unmatched": 0}


# ------------------------------------------------------------------ permissions for every GET (AC-10, AC-27, AC-52)
@pytest.mark.parametrize("role", ["MANAGER", "STAFF"])
async def test_every_get_is_admin_only(client, rs, role):
    rec = await seed_result(rs, amount=1_000)
    user = await ready_staff(client, rs["admin"], role=role, label=role.lower())
    for url in (RECON, f"{RECON}/{rec['recon_id']}", BANK_TXNS, UNVERIFIED, DASH):
        res = await client.get(url, headers=user["headers"])
        assert res.status_code == 403 and code_of(res) == "PERMISSION_DENIED", url


async def test_every_get_needs_a_token_and_works_for_the_admin(client, rs):
    rec = await seed_result(rs, amount=1_000)
    for url in (RECON, f"{RECON}/{rec['recon_id']}", BANK_TXNS, UNVERIFIED, DASH):
        assert (await client.get(url)).status_code == 401, url
        assert (await client.get(url, headers=rs["admin"])).status_code == 200, url


async def test_reads_still_work_when_the_subscription_is_read_only(client, rs, monkeypatch):
    from app.core.config import settings
    monkeypatch.setattr(settings, "ENFORCE_SUBSCRIPTION_READ_ONLY", True)
    await db_execute("UPDATE store_subscriptions SET status = 'EXPIRED' WHERE store_id = CAST(:s AS uuid)",
                     s=rs["store_id"])
    rec = await seed_result(rs, amount=1_000)
    for url in (RECON, f"{RECON}/{rec['recon_id']}", BANK_TXNS, UNVERIFIED, DASH):
        assert (await client.get(url, headers=rs["admin"])).status_code == 200, url
