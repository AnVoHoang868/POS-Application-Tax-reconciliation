"""M10 round B2a: POST /reconciliation/{id}/resolve on real PostgreSQL.

Covers AC-M10-12, 30, 33..39, 53, 56 (resolve side), 58 and BR-M10-19..21, 25, 26, 28, ADR 8.1 / 8.3 (lock order,
`lock_timeout`). Fixtures are synthetic: reconciliation rows are inserted with SQL, payments / invoices / ledger are real.
"""
from __future__ import annotations

import asyncio
import uuid
from datetime import datetime, timedelta, timezone

import pytest

from app.core.ids import new_uuid7
from tests.helpers import db_execute, ready_staff, register_store
from tests.m3_helpers import db_session, fetch_rows
from tests.pos.pos_helpers import API, balance_of, get_invoice, item, make_product, new_shop, pay, sell

from m10_b2a_helpers import (
    RECON, assert_invariants_hold, audit_rows, confirm_by_hand, ledger_count, make_category, payment_state,
    pending_payment, recon_row,
    resolve, seed_result,
)
from m10_helpers import counts, make_bank_account


def code_of(res) -> str | None:
    return res.json().get("code")


# ------------------------------------------------------------------ IGNORE, one resolve only, note (AC-12, AC-39)
async def test_ignore_resolves_once_and_writes_one_operation_history(client, rs):
    rec = await seed_result(rs, amount=100_000)
    res = await resolve(client, rs["admin"], rec["recon_id"], "IGNORE", note="Chuyển nội bộ")
    assert res.status_code == 200, res.text
    body = res.json()
    assert body["processing_status"] == "IGNORED" and body["allowed_actions"] == []
    assert body["resolution"]["action"] == "IGNORE" and body["resolution"]["note"] == "Chuyển nội bộ"
    assert body["resolution"]["processed_by"]["id"] == str(rs["admin_id"])
    assert body["resolution"]["processed_by"]["display_name"]
    row = await recon_row(rec["recon_id"])
    assert (row["processing_status"], row["resolution_action"], row["processed_by"] is not None,
            row["processed_at"] is not None) == ("IGNORED", "IGNORE", True, True)

    logs = await audit_rows(rs)
    assert len(logs) == 1 and logs[0][0] == "RESOLVE" and logs[0][1] == rec["recon_id"]
    assert logs[0][2]["processing_status"] == "UNHANDLED" and logs[0][3]["processing_status"] == "IGNORED"
    assert logs[0][3]["resolution_note"] == "Chuyển nội bộ" and str(logs[0][4]) == str(rs["admin_id"])
    assert "KHACH THU NGHIEM" not in str(logs[0][2]) + str(logs[0][3])             # no counterparty data

    again = await resolve(client, rs["admin"], rec["recon_id"], "IGNORE", note="Chuyển nội bộ")
    assert again.status_code == 409 and code_of(again) == "RECONCILIATION_ALREADY_RESOLVED"
    assert len(await audit_rows(rs)) == 1
    await assert_invariants_hold(rs)


@pytest.mark.parametrize("result", ["MATCHED", "MANUAL_CONFIRMED"])
async def test_results_born_resolved_cannot_be_resolved(client, rs, result):
    rec = await seed_result(rs, amount=1_000, result=result, reason=None)
    res = await resolve(client, rs["admin"], rec["recon_id"], "IGNORE")
    assert res.status_code == 409 and code_of(res) == "RECONCILIATION_ALREADY_RESOLVED"
    assert await audit_rows(rs) == []


async def test_note_and_shape_validation(client, rs):
    rec = await seed_result(rs, amount=100_000)
    rid = rec["recon_id"]
    n0 = await counts()
    bad_notes = ["abcd", "  abcd  ", "     ", "", "x" * 501, "   " + "x" * 501 + "   ", "\t\n"]
    for note in bad_notes:
        res = await resolve(client, rs["admin"], rid, "IGNORE", note=note)
        assert res.status_code == 400 and code_of(res) == "VALIDATION_FAILED", note
        assert res.json()["details"]["fields"][0]["field"] == "note"
    missing = await client.post(f"{RECON}/{rid}/resolve", headers=rs["admin"], json={"action": "IGNORE"})
    assert missing.status_code == 400 and missing.json()["details"]["fields"][0]["field"] == "note"
    bad_action = await resolve(client, rs["admin"], rid, "DELETE_EVERYTHING")
    assert bad_action.status_code == 400 and code_of(bad_action) == "VALIDATION_FAILED"
    unknown = await client.post(f"{RECON}/{rid}/resolve", headers=rs["admin"],
                                json={"action": "IGNORE", "note": "abcde", "stock_quantity": 1})
    assert unknown.status_code == 400
    stray_payment = await resolve(client, rs["admin"], rid, "IGNORE", payment_id=str(uuid.uuid4()))
    stray_category = await resolve(client, rs["admin"], rid, "IGNORE", category_id=str(uuid.uuid4()))
    assert stray_payment.status_code == 400 and stray_payment.json()["details"]["fields"][0]["field"] == "payment_id"
    assert stray_category.status_code == 400 and stray_category.json()["details"]["fields"][0]["field"] == "category_id"
    no_payment = await resolve(client, rs["admin"], rid, "MATCH_TO_PAYMENT")
    no_category = await resolve(client, rs["admin"], rid, "RECORD_OTHER_INCOME")
    assert no_payment.json()["details"]["fields"][0]["field"] == "payment_id"
    assert no_category.json()["details"]["fields"][0]["field"] == "category_id"
    assert await counts() == n0 and (await recon_row(rid))["processing_status"] == "UNHANDLED"

    # boundaries that are valid: 5 characters after trimming, and exactly 500
    assert (await resolve(client, rs["admin"], rid, "IGNORE", note="  Phí NH ")).status_code == 200
    rec2 = await seed_result(rs, amount=100_000)
    ok = await resolve(client, rs["admin"], rec2["recon_id"], "IGNORE", note="y" * 500)
    assert ok.status_code == 200 and len(ok.json()["resolution"]["note"]) == 500


@pytest.mark.parametrize("bad_id", ["ledgers", "exceptions", "not-a-uuid", "123"])
async def test_id_that_is_not_a_uuid_is_404(client, rs, bad_id):
    assert (await client.get(f"{RECON}/{bad_id}", headers=rs["admin"])).status_code == 404
    res = await resolve(client, rs["admin"], bad_id, "IGNORE")
    assert res.status_code == 404 and code_of(res) == "NOT_FOUND"


# ------------------------------------------------------------------ MATCH_TO_PAYMENT (AC-34, 35, 30, 33)
async def test_match_to_payment_confirms_through_m5(client, rs):
    payment = await pending_payment(client, rs, 279_000)
    rec = await seed_result(rs, amount=279_000)
    detail = (await client.get(f"{RECON}/{rec['recon_id']}", headers=rs["admin"])).json()
    assert [s["payment_id"] for s in detail["suggestions"]] == [payment["id"]]
    assert detail["allowed_actions"] == ["MATCH_TO_PAYMENT", "RECORD_OTHER_INCOME", "IGNORE"]
    before = await balance_of(client, rs["admin"], rs["bank"])

    res = await resolve(client, rs["admin"], rec["recon_id"], "MATCH_TO_PAYMENT", note="Khách ghi sai nội dung",
                        payment_id=payment["id"])
    assert res.status_code == 200, res.text
    body = res.json()
    assert (body["result"], body["processing_status"], body["expected_amount"], body["actual_amount"],
            body["difference_amount"]) == ("MATCHED", "RESOLVED", 279_000, 279_000, 0)
    assert body["discrepancy_reason"] is None and body["suggestions"] == [] and body["allowed_actions"] == []
    assert body["related_payment"]["payment_id"] == payment["id"]
    assert await payment_state(payment["id"]) == ("CONFIRMED", "BANK_MATCH")
    assert (await get_invoice(client, rs["admin"], payment["invoice_id"]))["status"] == "COMPLETED"
    rows = await fetch_rows("SELECT signed_amount FROM account_transactions WHERE account_id = CAST(:a AS uuid) "
                            "AND txn_type = 'PAYMENT_IN'", a=rs["bank"]["id"])
    assert [r[0] for r in rows] == [279_000]
    assert await balance_of(client, rs["admin"], rs["bank"]) == before + 279_000
    row = await recon_row(rec["recon_id"])
    assert (str(row["payment_id"]), row["resolution_action"]) == (payment["id"], "MATCH_TO_PAYMENT")
    await assert_invariants_hold(rs)
    assert len(await audit_rows(rs)) == 1


async def test_match_to_payment_errors_change_nothing(client, rs):
    other_shop = await new_shop(client, with_staff=False)
    other_shop["product"] = await make_product(client, other_shop["admin"], price=1_000, stock="1000")
    foreign = await pending_payment(client, other_shop, 5_000)
    rec = await seed_result(rs, amount=5_000)
    rid = rec["recon_id"]

    # another store's payment is "not found" (404), not 403
    res = await resolve(client, rs["admin"], rid, "MATCH_TO_PAYMENT", payment_id=foreign["id"])
    assert res.status_code == 404 and code_of(res) == "NOT_FOUND"
    res = await resolve(client, rs["admin"], rid, "MATCH_TO_PAYMENT", payment_id=str(uuid.uuid4()))
    assert res.status_code == 404

    confirmed = await pending_payment(client, rs, 5_000)
    assert (await confirm_by_hand(client, rs, confirmed)).status_code == 200
    ledger_before = await ledger_count(rs)
    res = await resolve(client, rs["admin"], rid, "MATCH_TO_PAYMENT", payment_id=confirmed["id"])
    assert res.status_code == 409 and code_of(res) == "PAYMENT_NOT_PENDING"

    expired = await pending_payment(client, rs, 5_000)
    await db_execute("UPDATE invoices SET pending_expires_at = now() - interval '1 minute' WHERE id = CAST(:i AS uuid)",
                     i=expired["invoice_id"])
    res = await resolve(client, rs["admin"], rid, "MATCH_TO_PAYMENT", payment_id=expired["id"])
    assert res.status_code == 409 and code_of(res) == "PAYMENT_NOT_PENDING"         # overdue, not yet swept
    assert await payment_state(expired["id"]) == ("PENDING", None)                   # M10 does not cancel (D-10)
    await get_invoice(client, rs["admin"], expired["invoice_id"])                    # sweep on access: now EXPIRED
    res = await resolve(client, rs["admin"], rid, "MATCH_TO_PAYMENT", payment_id=expired["id"])
    assert res.status_code == 409 and code_of(res) == "PAYMENT_NOT_PENDING"

    assert await ledger_count(rs) == ledger_before
    assert (await recon_row(rid))["processing_status"] == "UNHANDLED" and await audit_rows(rs) == []


async def test_match_to_payment_amount_mismatch_is_422_even_inside_one_percent(client, rs):
    payment = await pending_payment(client, rs, 280_000)
    rec = await seed_result(rs, amount=279_000)
    res = await resolve(client, rs["admin"], rec["recon_id"], "MATCH_TO_PAYMENT", payment_id=payment["id"])
    assert res.status_code == 422 and code_of(res) == "RESOLUTION_NOT_ALLOWED"
    assert res.json()["details"] == {"reason": "AMOUNT_MISMATCH", "expected": 280_000, "actual": 279_000}
    assert await payment_state(payment["id"]) == ("PENDING", None)
    assert (await recon_row(rec["recon_id"]))["processing_status"] == "UNHANDLED"
    assert await audit_rows(rs) == [] and await ledger_count(rs) == 0


async def test_match_to_payment_refuses_a_payment_of_another_account(client, rs):
    other = await make_bank_account(client, {"headers": rs["admin"]}, "7700112233445")
    payment = await pending_payment(client, rs, 279_000)                    # payment belongs to rs["bank"]
    rec = await seed_result(rs, amount=279_000, account=other, result="UNMATCHED", reason="ACCOUNT_MISMATCH",
                            payment_id=payment["id"])
    res = await resolve(client, rs["admin"], rec["recon_id"], "MATCH_TO_PAYMENT", payment_id=payment["id"])
    assert res.status_code == 422 and res.json()["details"]["reason"] == "PAYMENT_ACCOUNT_MISMATCH"
    assert await payment_state(payment["id"]) == ("PENDING", None)
    assert await ledger_count(rs) == 0 and await ledger_count(rs, other) == 0


# ------------------------------------------------------------------ actions that do not fit the result (AC-33, 36)
async def test_actions_outside_the_table_are_422_and_write_nothing(client, rs):
    payment = await pending_payment(client, rs, 279_000)
    over = await seed_result(rs, amount=300_000, result="OVERPAID", reason=None, payment_id=payment["id"],
                             expected=279_000)
    plain = await seed_result(rs, amount=50_000)
    expired = await seed_result(rs, amount=50_000, reason="EXPIRED_PAYMENT")
    under = await seed_result(rs, amount=100_000, result="UNDERPAID", reason=None, payment_id=payment["id"],
                              expected=279_000)
    cat = await make_category(client, rs["admin"])
    extra = {"MATCH_TO_PAYMENT": {"payment_id": payment["id"]}, "RECORD_OTHER_INCOME": {"category_id": cat["id"]}}
    cases = [
        (over, "MATCH_TO_PAYMENT"), (over, "COLLECT_REMAINDER"),
        (plain, "REFUND_CUSTOMER"), (plain, "COLLECT_REMAINDER"),
        (expired, "MATCH_TO_PAYMENT"), (expired, "COLLECT_REMAINDER"),
        (under, "MATCH_TO_PAYMENT"), (under, "REFUND_CUSTOMER"), (under, "RECORD_OTHER_INCOME"),
    ]
    n0 = await counts()
    for rec, action in cases:
        res = await resolve(client, rs["admin"], rec["recon_id"], action, **extra.get(action, {}))
        assert res.status_code == 422 and code_of(res) == "RESOLUTION_NOT_ALLOWED", (rec["recon_id"], action)
        assert res.json()["details"] == {"reason": "ACTION_NOT_ALLOWED_FOR_RESULT"}
    assert await counts() == n0
    assert (await recon_row(over["recon_id"]))["processing_status"] == "UNHANDLED"
    detail = (await client.get(f"{RECON}/{over['recon_id']}", headers=rs["admin"])).json()
    assert detail["allowed_actions"] == ["REFUND_CUSTOMER", "RECORD_OTHER_INCOME", "IGNORE"]
    assert detail["suggestions"] == []


# ------------------------------------------------------------------ REFUND_CUSTOMER (AC-36)
@pytest.mark.parametrize("kind", ["overpaid", "expired"])
async def test_refund_customer_is_a_decision_only(client, rs, kind):
    if kind == "overpaid":
        payment = await pending_payment(client, rs, 279_000)
        assert (await confirm_by_hand(client, rs, payment)).status_code == 200
        rec = await seed_result(rs, amount=300_000, result="OVERPAID", reason=None, payment_id=payment["id"],
                                expected=279_000)
    else:
        rec = await seed_result(rs, amount=279_000, reason="EXPIRED_PAYMENT")
    ledger, balance = await ledger_count(rs), await balance_of(client, rs["admin"], rs["bank"])
    expenses = (await fetch_rows("SELECT count(*) FROM expenses WHERE store_id = CAST(:s AS uuid)",
                                 s=rs["store_id"]))[0][0]
    res = await resolve(client, rs["admin"], rec["recon_id"], "REFUND_CUSTOMER", note="Hoàn 21.000 cho khách")
    assert res.status_code == 200, res.text
    assert res.json()["processing_status"] == "RESOLVED" and res.json()["resolution"]["action"] == "REFUND_CUSTOMER"
    assert await ledger_count(rs) == ledger and await balance_of(client, rs["admin"], rs["bank"]) == balance
    assert (await fetch_rows("SELECT count(*) FROM expenses WHERE store_id = CAST(:s AS uuid)",
                             s=rs["store_id"]))[0][0] == expenses
    assert len(await audit_rows(rs)) == 1
    await assert_invariants_hold(rs)


# ------------------------------------------------------------------ RECORD_OTHER_INCOME (AC-37)
async def test_record_other_income_posts_one_ledger_row(client, rs):
    cat = await make_category(client, rs["admin"])
    when = datetime.now(timezone.utc) - timedelta(days=3, hours=2)
    rec = await seed_result(rs, amount=500_000, when=when)
    before = await balance_of(client, rs["admin"], rs["bank"])
    res = await resolve(client, rs["admin"], rec["recon_id"], "RECORD_OTHER_INCOME", note="Khoản thu lẻ",
                        category_id=cat["id"])
    assert res.status_code == 200, res.text
    assert res.json()["processing_status"] == "RESOLVED"
    assert await balance_of(client, rs["admin"], rs["bank"]) == before + 500_000
    rows = await fetch_rows(
        "SELECT t.txn_type, t.signed_amount, t.ref_type FROM account_transactions t "
        "WHERE t.account_id = CAST(:a AS uuid)", a=rs["bank"]["id"])
    assert rows == [("INCOME_IN", 500_000, "EXPENSE")]
    [exp] = await fetch_rows("SELECT amount, expense_time, description, account_id, category_id FROM expenses "
                             "WHERE store_id = CAST(:s AS uuid)", s=rs["store_id"])
    assert exp[0] == 500_000 and abs((exp[1] - when).total_seconds()) < 1 and exp[2] == "Khoản thu lẻ"
    assert str(exp[3]) == rs["bank"]["id"] and str(exp[4]) == cat["id"]
    logs = await audit_rows(rs)
    assert len(logs) == 1 and logs[0][3]["recorded_amount"] == 500_000 and logs[0][3]["expense_id"]
    assert len(await audit_rows(rs, module="EXPENSE")) == 1                       # M9's own domain record
    await assert_invariants_hold(rs)


async def test_record_other_income_on_overpaid_books_only_the_excess(client, rs):
    payment = await pending_payment(client, rs, 279_000)
    assert (await confirm_by_hand(client, rs, payment)).status_code == 200
    rec = await seed_result(rs, amount=300_000, result="OVERPAID", reason=None, payment_id=payment["id"],
                            expected=279_000)
    cat = await make_category(client, rs["admin"])
    before = await balance_of(client, rs["admin"], rs["bank"])
    res = await resolve(client, rs["admin"], rec["recon_id"], "RECORD_OTHER_INCOME", category_id=cat["id"])
    assert res.status_code == 200, res.text
    assert await balance_of(client, rs["admin"], rs["bank"]) == before + 21_000
    assert (await fetch_rows("SELECT amount FROM expenses WHERE store_id = CAST(:s AS uuid)",
                             s=rs["store_id"]))[0][0] == 21_000


async def test_record_other_income_category_errors_write_nothing(client, rs):
    rec = await seed_result(rs, amount=500_000)
    rid = rec["recon_id"]
    other = await register_store(client, "m10cat")
    foreign = await make_category(client, other["headers"])
    expense_cat = await make_category(client, rs["admin"], type_="EXPENSE")
    inactive = await make_category(client, rs["admin"])
    patch = await client.patch(f"/api/v1/expense-categories/{inactive['id']}", headers=rs["admin"],
                               json={"status": "INACTIVE"})
    assert patch.status_code == 200, patch.text
    n0 = await counts()

    res = await resolve(client, rs["admin"], rid, "RECORD_OTHER_INCOME", category_id=foreign["id"])
    assert res.status_code == 404 and code_of(res) == "NOT_FOUND"
    res = await resolve(client, rs["admin"], rid, "RECORD_OTHER_INCOME", category_id=str(uuid.uuid4()))
    assert res.status_code == 404
    res = await resolve(client, rs["admin"], rid, "RECORD_OTHER_INCOME", category_id=expense_cat["id"])
    assert res.status_code == 400 and res.json()["details"]["fields"][0]["field"] == "category_id"
    res = await resolve(client, rs["admin"], rid, "RECORD_OTHER_INCOME", category_id=inactive["id"])
    assert res.status_code == 422 and code_of(res) == "EXPENSE_CATEGORY_INACTIVE"
    assert await counts() == n0 and (await recon_row(rid))["processing_status"] == "UNHANDLED"


# ------------------------------------------------------------------ COLLECT_REMAINDER (AC-38)
async def test_collect_remainder_confirms_the_received_amount_and_keeps_the_invoice_pending(client, rs):
    payment = await pending_payment(client, rs, 279_000)
    rec = await seed_result(rs, amount=259_000, result="UNDERPAID", reason=None, payment_id=payment["id"],
                            expected=279_000)
    detail = (await client.get(f"{RECON}/{rec['recon_id']}", headers=rs["admin"])).json()
    assert detail["allowed_actions"] == ["COLLECT_REMAINDER", "IGNORE"]
    assert detail["related_payment"]["invoice_status"] == "PENDING_PAYMENT" and detail["suggestions"] == []
    before = await balance_of(client, rs["admin"], rs["bank"])

    res = await resolve(client, rs["admin"], rec["recon_id"], "COLLECT_REMAINDER", note="Khách sẽ trả nốt tiền mặt")
    assert res.status_code == 200, res.text
    body = res.json()
    assert (body["result"], body["processing_status"], body["actual_amount"]) == ("UNDERPAID", "RESOLVED", 259_000)
    assert body["resolution"]["action"] == "COLLECT_REMAINDER"

    invoice = await get_invoice(client, rs["admin"], payment["invoice_id"])
    assert invoice["status"] == "PENDING_PAYMENT" and invoice["paid_amount"] == 259_000
    assert await payment_state(payment["id"]) == ("CANCELLED", None)
    fresh = [p for p in invoice["payments"] if p["id"] != payment["id"]]
    assert len(fresh) == 1 and fresh[0]["method"] == "BANK_TRANSFER" and fresh[0]["payment_amount"] == 259_000
    assert await payment_state(fresh[0]["id"]) == ("CONFIRMED", "BANK_MATCH")
    assert body["related_payment"]["payment_id"] == fresh[0]["id"]               # the payment this transaction confirmed
    rows = await fetch_rows("SELECT signed_amount FROM account_transactions WHERE account_id = CAST(:a AS uuid) "
                            "AND txn_type = 'PAYMENT_IN'", a=rs["bank"]["id"])
    assert [r[0] for r in rows] == [259_000]
    assert await balance_of(client, rs["admin"], rs["bank"]) == before + 259_000
    assert len(await audit_rows(rs)) == 1

    # the missing 20,000 is still collectable by the cashier (M5-R10) and then completes the invoice
    res = await client.post(f"{API}/invoices/{payment['invoice_id']}/payments", headers=rs["admin"],
                            json={"id": str(new_uuid7()), "method": "CASH", "account_id": rs["cash"]["id"],
                                  "amount": 20_000, "tendered_amount": 20_000})
    assert res.status_code == 201, res.text
    assert res.json()["status"] == "COMPLETED"
    await assert_invariants_hold(rs)


async def test_collect_remainder_needs_a_pending_invoice(client, rs):
    payment = await pending_payment(client, rs, 279_000)
    rec = await seed_result(rs, amount=259_000, result="UNDERPAID", reason=None, payment_id=payment["id"],
                            expected=279_000)
    cancelled = await client.post(f"{API}/invoices/{payment['invoice_id']}/cancel-pending", headers=rs["admin"],
                                  json={"reason": "Khách huỷ đơn"})
    assert cancelled.status_code == 200, cancelled.text
    detail = (await client.get(f"{RECON}/{rec['recon_id']}", headers=rs["admin"])).json()
    assert "COLLECT_REMAINDER" not in detail["allowed_actions"] and "IGNORE" in detail["allowed_actions"]
    n0 = await counts()
    res = await resolve(client, rs["admin"], rec["recon_id"], "COLLECT_REMAINDER")
    assert res.status_code == 422 and res.json()["details"] == {"reason": "INVOICE_NOT_PENDING"}
    assert await counts() == n0


async def test_collect_remainder_refuses_a_payment_already_confirmed_by_hand(client, rs):
    first = await pending_payment(client, rs, 279_000, with_extra=100_000)   # one invoice, two payments: stays pending
    assert (await confirm_by_hand(client, rs, first)).status_code == 200
    assert (await get_invoice(client, rs["admin"], first["invoice_id"]))["status"] == "PENDING_PAYMENT"
    rec = await seed_result(rs, amount=259_000, result="UNDERPAID", reason=None, payment_id=first["id"],
                            expected=279_000)
    detail = (await client.get(f"{RECON}/{rec['recon_id']}", headers=rs["admin"])).json()
    assert detail["allowed_actions"] == ["IGNORE"]
    res = await resolve(client, rs["admin"], rec["recon_id"], "COLLECT_REMAINDER")
    assert res.status_code == 422 and res.json()["details"]["reason"] == "ACTION_NOT_ALLOWED_FOR_RESULT"
    assert await payment_state(first["id"]) == ("CONFIRMED", "MANUAL")


# ------------------------------------------------------------------ permissions, isolation (AC-10, AC-27)
async def test_roles_and_store_isolation(client, rs):
    rec = await seed_result(rs, amount=100_000)
    manager = await ready_staff(client, rs["admin"], role="MANAGER", label="mgr")
    staff = await ready_staff(client, rs["admin"], role="STAFF", label="stf")
    for who in (manager, staff):
        res = await resolve(client, who["headers"], rec["recon_id"], "IGNORE")
        assert res.status_code == 403 and code_of(res) == "PERMISSION_DENIED"
    anonymous = await client.post(f"{RECON}/{rec['recon_id']}/resolve", json={"action": "IGNORE", "note": "abcde"})
    assert anonymous.status_code == 401
    stranger = await register_store(client, "m10other")
    res = await resolve(client, stranger["headers"], rec["recon_id"], "IGNORE")
    assert res.status_code == 404 and code_of(res) == "NOT_FOUND"
    assert (await recon_row(rec["recon_id"]))["processing_status"] == "UNHANDLED" and await audit_rows(rs) == []
    assert (await resolve(client, rs["admin"], rec["recon_id"], "IGNORE")).status_code == 200


async def test_read_only_subscription_blocks_resolve(client, rs, monkeypatch):
    from app.core.config import settings
    monkeypatch.setattr(settings, "ENFORCE_SUBSCRIPTION_READ_ONLY", True)
    await db_execute("UPDATE store_subscriptions SET status = 'EXPIRED' WHERE store_id = CAST(:s AS uuid)",
                     s=rs["store_id"])
    rec = await seed_result(rs, amount=100_000)
    res = await resolve(client, rs["admin"], rec["recon_id"], "IGNORE")
    assert res.status_code == 403 and code_of(res) == "SUBSCRIPTION_READ_ONLY"
    assert (await client.get(f"{RECON}/{rec['recon_id']}", headers=rs["admin"])).status_code == 200   # reading is fine
    assert (await recon_row(rec["recon_id"]))["processing_status"] == "UNHANDLED"


# ------------------------------------------------------------------ concurrency (AC-53, AC-56, ADR 8.1, Q-M10-30)
async def test_two_admins_resolving_at_once_one_wins(client, rs):
    rec = await seed_result(rs, amount=100_000)
    results = await asyncio.gather(
        resolve(client, rs["admin"], rec["recon_id"], "IGNORE", note="Chuyển nội bộ A"),
        resolve(client, rs["admin"], rec["recon_id"], "RECORD_OTHER_INCOME", note="Thu lẻ B",
                category_id=(await make_category(client, rs["admin"]))["id"]))
    assert sorted(r.status_code for r in results) == [200, 409]
    loser = next(r for r in results if r.status_code == 409)
    assert code_of(loser) == "RECONCILIATION_ALREADY_RESOLVED"
    winner = next(r for r in results if r.status_code == 200)
    row = await recon_row(rec["recon_id"])
    assert row["resolution_action"] == winner.json()["resolution"]["action"]
    assert len(await audit_rows(rs)) == 1
    income = await fetch_rows("SELECT count(*) FROM expenses WHERE store_id = CAST(:s AS uuid)", s=rs["store_id"])
    assert income[0][0] == (1 if row["resolution_action"] == "RECORD_OTHER_INCOME" else 0)
    assert await ledger_count(rs) == income[0][0]


@pytest.mark.parametrize("round_no", range(4))
async def test_resolve_racing_a_manual_confirmation_does_not_deadlock(client, rs, round_no):
    payment = await pending_payment(client, rs, 279_000)
    rec = await seed_result(rs, amount=279_000)
    resolved, confirmed = await asyncio.wait_for(asyncio.gather(
        resolve(client, rs["admin"], rec["recon_id"], "MATCH_TO_PAYMENT", payment_id=payment["id"]),
        confirm_by_hand(client, rs, payment)), timeout=30)
    assert confirmed.status_code == 200 and resolved.status_code in (200, 409)
    if resolved.status_code == 409:
        assert code_of(resolved) == "PAYMENT_NOT_PENDING"                           # the cashier was first
        assert await payment_state(payment["id"]) == ("CONFIRMED", "MANUAL")
        assert (await recon_row(rec["recon_id"]))["processing_status"] == "UNHANDLED"
    else:
        assert await payment_state(payment["id"]) == ("CONFIRMED", "BANK_MATCH")
        assert (await recon_row(rec["recon_id"]))["result"] == "MATCHED"
    rows = await fetch_rows("SELECT count(*) FROM account_transactions WHERE account_id = CAST(:a AS uuid) "
                            "AND txn_type = 'PAYMENT_IN'", a=rs["bank"]["id"])
    assert rows[0][0] == 1                                                          # one PAYMENT_IN, never two


async def test_lock_timeout_on_the_invoice_answers_409_state_conflict(client, rs):
    payment = await pending_payment(client, rs, 279_000)
    rec = await seed_result(rs, amount=279_000)
    n0 = await counts()
    async with db_session() as holder:                                              # a cashier holding the invoice
        await holder.execute(__import__("sqlalchemy").text("SELECT id FROM invoices WHERE id = CAST(:i AS uuid) "
                                                           "FOR UPDATE"), {"i": payment["invoice_id"]})
        res = await asyncio.wait_for(
            resolve(client, rs["admin"], rec["recon_id"], "MATCH_TO_PAYMENT", payment_id=payment["id"]), timeout=30)
        await holder.rollback()
    assert res.status_code == 409 and code_of(res) == "STATE_CONFLICT"
    assert res.json()["details"] == {"reason": "LOCK_TIMEOUT"}
    assert await counts() == n0 and (await recon_row(rec["recon_id"]))["processing_status"] == "UNHANDLED"
    ok = await resolve(client, rs["admin"], rec["recon_id"], "MATCH_TO_PAYMENT", payment_id=payment["id"])
    assert ok.status_code == 200                                                    # nothing was left locked


async def test_collect_remainder_on_a_cancelled_payment_is_409(client, rs):
    first = await pending_payment(client, rs, 279_000, with_extra=100_000)     # two payments: the invoice stays pending
    cancelled = await client.post(f"{API}/invoices/{first['invoice_id']}/payments/{first['id']}/cancel",
                                  headers=rs["admin"])
    assert cancelled.status_code == 200, cancelled.text
    rec = await seed_result(rs, amount=259_000, result="UNDERPAID", reason=None, payment_id=first["id"],
                            expected=279_000)
    detail = (await client.get(f"{RECON}/{rec['recon_id']}", headers=rs["admin"])).json()
    assert detail["allowed_actions"] == ["IGNORE"]
    n0 = await counts()
    res = await resolve(client, rs["admin"], rec["recon_id"], "COLLECT_REMAINDER")
    assert res.status_code == 409 and code_of(res) == "PAYMENT_NOT_PENDING"
    assert await counts() == n0 and (await recon_row(rec["recon_id"]))["processing_status"] == "UNHANDLED"
