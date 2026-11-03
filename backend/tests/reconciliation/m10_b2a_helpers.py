"""Helpers of the round B2a tests (resolve and read APIs). Synthetic data only: bank transactions and reconciliation
rows are inserted with SQL so that every result / reason / amount combination can be reached; payments, invoices and
the ledger are real (built through the POS API)."""
from __future__ import annotations

import json
import uuid
from datetime import datetime, timedelta, timezone

from app.core.ids import new_uuid7
from tests.helpers import db_execute
from tests.m3_helpers import fetch_rows
from tests.pos.pos_helpers import API, item, pay, sell

RECON = "/api/v1/reconciliation"
BANK_TXNS = "/api/v1/bank-transactions"
SETTLED_RESULTS = ("MATCHED", "MANUAL_CONFIRMED")          # created RESOLVED by the import
VN = timezone(timedelta(hours=7))


async def pending_payment(client, shop, amount: int, *, bank=None, with_extra: int = 0) -> dict:
    """A PENDING_PAYMENT invoice with a VietQR payment of `amount` (multiple of 1,000), optionally a second VietQR
    payment of `with_extra`. Returns the first payment dict with `invoice_id`."""
    payments = [pay("VIETQR", bank or shop["bank"], amount)]
    qty = amount // 1000
    if with_extra:
        payments.append(pay("VIETQR", bank or shop["bank"], with_extra))
        qty += with_extra // 1000
    invoice = await sell(client, shop["admin"], [item(shop["product"], str(qty))], payments)
    payment = invoice["payments"][0]
    payment["invoice_id"] = invoice["id"]
    payment["all_payments"] = invoice["payments"]
    return payment


async def seed_result(shop, *, amount: int, result: str = "UNMATCHED", reason: str | None = "NO_CODE",
                      payment_id: str | None = None, expected: int = 0, desc: str = "chuyen khoan thu nghiem",
                      when: datetime | None = None, account: dict | None = None, status: str | None = None,
                      name: str | None = "KHACH THU NGHIEM", masked: str | None = "******1234",
                      balance_after: int | None = None, store_id: str | None = None,
                      batch: uuid.UUID | None = None, source: str | None = None) -> dict:
    """Insert one CREDIT bank transaction and its reconciliation row; returns {recon_id, txn_id, time}."""
    store = uuid.UUID(store_id or shop["store_id"])
    acc = uuid.UUID((account or shop["bank"])["id"])
    when = when or datetime.now(timezone.utc)
    txn_id, recon_id = new_uuid7(), new_uuid7()
    status = status or ("RESOLVED" if result in SETTLED_RESULTS else "UNHANDLED")
    await db_execute(
        "INSERT INTO bank_transactions (id, store_id, account_id, source_transaction_id, provider, transaction_time, "
        "imported_at, amount, balance_after_txn, description, counterparty_name, counterparty_account, "
        "transaction_type, data_source, import_batch_id) VALUES (:id, :s, :a, :src, :prov, :t, now(), :amt, :bal, "
        ":d, :n, :m, 'CREDIT', :ds, :b)",
        id=txn_id, s=store, a=acc, src=source or f"SRC-{txn_id.hex[:12]}", prov="GENERIC" if batch else "MANUAL",
        t=when, amt=amount, bal=balance_after, d=desc, n=name, m=masked, ds="STATEMENT_IMPORT" if batch else "MANUAL",
        b=batch)
    await db_execute(
        "INSERT INTO reconciliations (id, store_id, bank_transaction_id, payment_id, reconciliation_time, result, "
        "discrepancy_reason, expected_amount, actual_amount, processing_status) VALUES "
        "(:id, :s, :tx, :p, now(), :r, :why, :e, :act, :st)",
        id=recon_id, s=store, tx=txn_id, p=uuid.UUID(payment_id) if payment_id else None, r=result, why=reason,
        e=expected, act=amount, st=status)
    return {"recon_id": str(recon_id), "txn_id": str(txn_id), "time": when}


async def seed_debit(shop, *, amount: int = 5_000, desc: str = "phi dich vu", when: datetime | None = None,
                     account: dict | None = None, name: str | None = None) -> str:
    """A DEBIT transaction (stored only, no reconciliation row)."""
    txn_id = new_uuid7()
    await db_execute(
        "INSERT INTO bank_transactions (id, store_id, account_id, source_transaction_id, provider, transaction_time, "
        "imported_at, amount, description, counterparty_name, transaction_type, data_source) VALUES "
        "(:id, :s, :a, :src, 'MANUAL', :t, now(), :amt, :d, :n, 'DEBIT', 'MANUAL')",
        id=txn_id, s=uuid.UUID(shop["store_id"]), a=uuid.UUID((account or shop["bank"])["id"]),
        src=f"DEB-{txn_id.hex[:12]}", t=when or datetime.now(timezone.utc) - timedelta(hours=2), amt=amount,
        d=desc, n=name)
    return str(txn_id)


async def seed_import(shop, account: dict, *, imported_at: datetime, end_balance: int | None,
                      end_time: datetime | None, batch: uuid.UUID | None = None) -> uuid.UUID:
    """A stored statement import with the summary the writer keeps (Q-M10-27): statement_end_balance / _time."""
    batch = batch or new_uuid7()
    summary = {"statement_end_balance": end_balance,
               "statement_end_time": end_time.astimezone(VN).isoformat() if end_time else None}
    await db_execute(
        "INSERT INTO bank_statement_imports (id, store_id, account_id, profile_code, request_hash, result_summary, "
        "imported_by, imported_at) VALUES (:id, :s, :a, 'MB', :h, CAST(:j AS jsonb), "
        "(SELECT id FROM users WHERE store_id = :s LIMIT 1), :t)",
        id=batch, s=uuid.UUID(shop["store_id"]), a=uuid.UUID(account["id"]), h=uuid.uuid4().hex + uuid.uuid4().hex,
        j=json.dumps(summary), t=imported_at)
    return batch


async def resolve(client, headers, recon_id: str, action: str, note: str = "Xu ly thu nghiem", **extra):
    return await client.post(f"{RECON}/{recon_id}/resolve", headers=headers,
                             json={"action": action, "note": note, **extra})


async def audit_rows(shop, module: str = "RECONCILIATION", action: str | None = None) -> list[tuple]:
    sql = ("SELECT action_type, target_id, before_data, after_data, user_id FROM audit_logs "
           "WHERE store_id = CAST(:s AS uuid) AND function_module = :m")
    params = {"s": shop["store_id"], "m": module}
    if action:
        sql += " AND action_type = :a"
        params["a"] = action
    return await fetch_rows(sql, **params)


async def ledger_count(shop, account: dict | None = None) -> int:
    return (await fetch_rows("SELECT count(*) FROM account_transactions WHERE account_id = CAST(:a AS uuid)",
                             a=(account or shop["bank"])["id"]))[0][0]


async def recon_row(recon_id: str) -> dict:
    cols = ("result", "discrepancy_reason", "processing_status", "resolution_action", "resolution_note", "payment_id",
            "expected_amount", "actual_amount", "processed_by", "processed_at")
    row = (await fetch_rows(f"SELECT {', '.join(cols)} FROM reconciliations WHERE id = CAST(:i AS uuid)",
                            i=recon_id))[0]
    return dict(zip(cols, row))


async def payment_state(payment_id: str) -> tuple:
    return (await fetch_rows("SELECT status, confirmation_source FROM invoice_payments WHERE id = CAST(:p AS uuid)",
                             p=payment_id))[0]


async def confirm_by_hand(client, shop, payment: dict):
    return await client.post(f"{API}/invoices/{payment['invoice_id']}/payments/{payment['id']}/confirm",
                             headers=shop["admin"], json={"note": "khach dua man hinh"})


async def make_category(client, headers, type_: str = "OTHER_INCOME", name: str | None = None) -> dict:
    res = await client.post("/api/v1/expense-categories", headers=headers, json={
        "name": name or f"Cat {uuid.uuid4().hex[:8]}", "type": type_, "is_tax_deductible": False})
    assert res.status_code == 201, res.text
    return res.json()


async def assert_invariants_hold(shop) -> None:
    """Run `invariants.sql` (I-M10-a..k, I-05a/b) for one store; every violation count must be 0."""
    import pathlib
    sql = pathlib.Path(__file__).with_name("invariants.sql").read_text(encoding="utf-8")
    sql = sql.replace("name LIKE 'qa-test-m10%'", "id = CAST(:s AS uuid)")
    sql = "\n".join(line for line in sql.splitlines() if not line.lstrip().startswith("--")).rstrip().rstrip(";")
    bad = [(name, bad, total) for name, bad, total in await fetch_rows(sql, s=shop["store_id"]) if bad]
    assert not bad, bad
