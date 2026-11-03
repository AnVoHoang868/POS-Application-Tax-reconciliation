"""Helpers of the round B2b tests (plan, import-mapping, manual entry, rematch, timeouts). Synthetic data only."""
from __future__ import annotations

import json
import uuid
from datetime import datetime, timedelta, timezone

from sqlalchemy import text

from app.core.ids import new_uuid7
from tests.helpers import db_execute
from tests.m3_helpers import db_session, fetch_rows
from tests.pos.pos_helpers import item, pay, sell

from m10_helpers import upload
from statement_builders import Txn, mb_grid, to_xlsx

RECON = "/api/v1/reconciliation"
BANK_TXNS = "/api/v1/bank-transactions"
VN = timezone(timedelta(hours=7))


def iso(moment: datetime) -> str:
    return moment.astimezone(VN).isoformat()


async def set_plan(store_id: str, plan_code: str, status: str | None = None) -> None:
    sql = "UPDATE store_subscriptions SET plan_code = :p" + (", status = :s" if status else "") \
          + " WHERE store_id = CAST(:st AS uuid)"
    params = {"p": plan_code, "st": store_id}
    if status:
        params["s"] = status
    await db_execute(sql, **params)


async def pending(client, shop, amount: int, *, bank=None) -> dict:
    """A PENDING_PAYMENT invoice with one VietQR payment of `amount` (a multiple of 1,000). Returns the payment."""
    invoice = await sell(client, shop["staff"], [item(shop["product"], str(amount // 1000))],
                         [pay("VIETQR", bank or shop["bank"], amount)])
    payment = invoice["payments"][0]
    payment["invoice_id"] = invoice["id"]
    return payment


def manual_body(shop, *, amount: int = 279_000, desc: str | None = "chuyen khoan thu nghiem", type_: str = "CREDIT",
                when: datetime | None = None, account: dict | None = None, txn_id: uuid.UUID | None = None,
                **extra) -> dict:
    body = {"id": str(txn_id or new_uuid7()), "account_id": (account or shop["bank"])["id"],
            "transaction_time": iso(when or datetime.now(timezone.utc) - timedelta(minutes=10)),
            "amount": amount, "transaction_type": type_}
    if desc is not None:
        body["description"] = desc
    body.update(extra)
    return body


async def post_manual(client, shop, body: dict, headers: dict | None = None):
    return await client.post(BANK_TXNS, headers=headers or shop["admin"], json=body)


def mb_row(amount: int, desc: str, *, minute: int = 0, ref: str | None = None, debit: int = 0) -> Txn:
    return Txn(f"05/11/2026 09:{minute:02d}:00", credit=0 if debit else amount, debit=debit, desc=desc,
               name="NGUYEN VAN TEST", acct="1234567890123", ref=ref or f"FT{uuid.uuid4().hex[:12].upper()}")


async def import_rows(client, shop, txns: list[Txn], *, dry_run: bool = False, batch=None, bank=None, **form):
    bank = bank or shop["bank"]
    data = to_xlsx(mb_grid(txns, account=bank["account_number"]))
    extra = {} if dry_run else {"import_batch_id": batch or new_uuid7()}
    return await upload(client, shop["admin"], bank["id"], data, dry_run="true" if dry_run else "false",
                        **extra, **form)


async def recon_rows(shop) -> list[dict]:
    cols = ("id", "result", "discrepancy_reason", "payment_id", "expected_amount", "actual_amount",
            "processing_status", "reconciliation_time", "updated_at")
    rows = await fetch_rows(
        f"SELECT {', '.join('r.' + c for c in cols)} FROM reconciliations r JOIN bank_transactions t "
        "ON t.id = r.bank_transaction_id WHERE r.store_id = CAST(:s AS uuid) ORDER BY t.transaction_time, r.id",
        s=shop["store_id"])
    return [dict(zip(cols, r)) for r in rows]


async def audit_rows(shop, action: str) -> list[tuple]:
    return await fetch_rows(
        "SELECT action_type, target_id, before_data, after_data, user_id, changes_summary FROM audit_logs "
        "WHERE store_id = CAST(:s AS uuid) AND function_module = 'RECONCILIATION' AND action_type = :a",
        s=shop["store_id"], a=action)


LOCK_SQL = "SELECT pg_advisory_xact_lock(hashtextextended(:k, 0))"


def lock_key(account_id: str) -> str:
    return f"m10:account:{account_id}"


async def row_lock(db, table: str, row_id: str) -> None:
    await db.execute(text(f"SELECT id FROM {table} WHERE id = CAST(:i AS uuid) FOR UPDATE"), {"i": row_id})


def dumps(value) -> str:
    return json.dumps(value, ensure_ascii=False)


async def new_bank(client, store: dict) -> dict:
    """Another BANK account for `store` (a dict with `headers`) with a random invented number (numbers are unique)."""
    import random
    from m10_helpers import make_bank_account
    return await make_bank_account(client, store, "".join(random.choices("0123456789", k=13)))
