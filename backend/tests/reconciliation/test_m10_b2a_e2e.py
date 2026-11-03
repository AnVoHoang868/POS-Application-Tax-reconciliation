"""M10 round B2a, end to end: a statement is written by the real import, then each result is resolved through the API and
shown by the read APIs (list, detail, dashboard). Synthetic data only."""
from __future__ import annotations

import uuid
from datetime import datetime, timezone

from app.core.ids import new_uuid7
from tests.pos.pos_helpers import balance_of, get_invoice

from m10_b2a_helpers import (
    BANK_TXNS, RECON, VN, assert_invariants_hold, audit_rows, make_category, payment_state, pending_payment, resolve,
)
from m10_helpers import upload
from statement_builders import Txn, mb_grid, to_xlsx

DASH = f"{RECON}/dashboard"


def row(amount: int, desc: str, minute: int) -> Txn:
    return Txn(f"05/11/2026 09:{minute:02d}:00", credit=amount, desc=desc, name="NGUYEN VAN TEST",
               acct="1234567890123", ref=f"FT{uuid.uuid4().hex[:12].upper()}")


async def test_import_then_resolve_every_kind_of_difference(client, rs):
    p_manual = await pending_payment(client, rs, 279_000)
    p_under = await pending_payment(client, rs, 279_000)
    p_over = await pending_payment(client, rs, 279_000)
    txns = [row(279_000, "chuyen khoan khong ma", 1), row(259_000, f"CK {p_under['transfer_code']}", 2),
            row(300_000, f"CK {p_over['transfer_code']}", 3), row(150_000, "khach le", 4)]
    res = await upload(client, rs["admin"], rs["bank"]["id"], to_xlsx(mb_grid(txns, account=rs["number"])),
                       import_batch_id=new_uuid7(), dry_run="false")
    assert res.status_code == 200, res.text
    assert res.json()["results"] == {"matched": 0, "manual_confirmed": 0, "underpaid": 1, "overpaid": 1, "unmatched": 2}

    listing = (await client.get(f"{RECON}?processing_status=UNHANDLED&limit=200", headers=rs["admin"])).json()
    by_amount = {i["actual_amount"]: i for i in listing["items"]}
    assert set(by_amount) == {279_000, 259_000, 300_000, 150_000}
    dash = (await client.get(DASH, headers=rs["admin"])).json()
    assert dash["counts_by_status"]["unhandled"] == 4
    assert dash["pending"] == {"count": 4, "amount": 279_000 + 259_000 + 21_000 + 150_000}
    mb = next(a for a in dash["accounts"] if a["account_id"] == rs["bank"]["id"])
    assert mb["statement_balance"] == 1_000_000 + 279_000 + 259_000 + 300_000 + 150_000     # file's final balance
    assert mb["statement_balance_at"] == datetime(2026, 11, 5, 9, 4, tzinfo=VN).isoformat()
    assert mb["import_overdue"] is False and mb["last_import_at"] is not None
    book_before = await balance_of(client, rs["admin"], rs["bank"])
    assert mb["book_balance"] == book_before == 300_000 - 21_000                           # only the OVERPAID payment

    unmatched = by_amount[279_000]["id"]
    suggestions = (await client.get(f"{RECON}/{unmatched}", headers=rs["admin"])).json()["suggestions"]
    assert p_manual["id"] in [s["payment_id"] for s in suggestions]                         # same amount, same account

    cat = await make_category(client, rs["admin"])
    steps = [
        (unmatched, "MATCH_TO_PAYMENT", {"payment_id": p_manual["id"]}),
        (by_amount[259_000]["id"], "COLLECT_REMAINDER", {}),
        (by_amount[300_000]["id"], "REFUND_CUSTOMER", {}),
        (by_amount[150_000]["id"], "RECORD_OTHER_INCOME", {"category_id": cat["id"]}),
    ]
    for rid, action, extra in steps:
        out = await resolve(client, rs["admin"], rid, action, note=f"Xu ly {action}", **extra)
        assert out.status_code == 200, (action, out.text)
        assert out.json()["processing_status"] == "RESOLVED" and out.json()["allowed_actions"] == []

    assert await payment_state(p_manual["id"]) == ("CONFIRMED", "BANK_MATCH")
    assert await payment_state(p_under["id"]) == ("CANCELLED", None)
    assert (await get_invoice(client, rs["admin"], p_manual["invoice_id"]))["status"] == "COMPLETED"
    assert (await get_invoice(client, rs["admin"], p_under["invoice_id"]))["status"] == "PENDING_PAYMENT"
    # ledger: OVERPAID payment 279,000 (import) + MATCH 279,000 + COLLECT 259,000 + income 150,000
    assert await balance_of(client, rs["admin"], rs["bank"]) == 279_000 + 279_000 + 259_000 + 150_000

    after = (await client.get(DASH, headers=rs["admin"])).json()
    assert after["counts_by_status"] == {"unhandled": 0, "resolved": 4, "ignored": 0}
    assert after["pending"] == {"count": 0, "amount": 0}
    assert after["counts_by_result"] == {"matched": 1, "manual_confirmed": 0, "underpaid": 1, "overpaid": 1,
                                         "unmatched": 1}
    same_statement = next(a for a in after["accounts"] if a["account_id"] == rs["bank"]["id"])
    assert same_statement["statement_balance"] == mb["statement_balance"]                  # resolving never changes it
    assert len(await audit_rows(rs, action="RESOLVE")) == 4
    shown = (await client.get(f"{BANK_TXNS}?status=MATCHED&limit=200", headers=rs["admin"])).json()["items"]
    assert [i["reconciliation"]["processing_status"] for i in shown] == ["RESOLVED"]
    await assert_invariants_hold(rs)
