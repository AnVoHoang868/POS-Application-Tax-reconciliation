"""Shared helpers of the M10 API tests (synthetic data only)."""
from __future__ import annotations

import random
import uuid

from tests.helpers import db_execute
from statement_builders import FAKE_ACCOUNT_MB

URL = "/api/v1/reconciliation/imports"
XLSX_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

TABLES = ("bank_statement_imports", "bank_transactions", "reconciliations", "account_transactions",
          "invoice_payments", "audit_logs")


async def counts() -> dict[str, int]:
    out = {}
    for t in TABLES:
        out[t] = (await db_execute(f"SELECT count(*) FROM {t}"))[0][0]
    return out


async def make_bank_account(client, store: dict, number: str | None = None, account_type: str = "BANK") -> dict:
    number = number or FAKE_ACCOUNT_MB
    body = {"name": f"Acc {uuid.uuid4().hex[:8]}", "account_type": account_type}
    if account_type == "BANK":
        body.update(bank_code=f"B{random.randint(100, 999)}", account_number=number)
    res = await client.post("/api/v1/accounts", json=body, headers=store["headers"])
    assert res.status_code == 201, res.text
    return res.json()


async def insert_bank_txn(store: dict, account: dict, source_transaction_id: str) -> None:
    """A stored manual bank transaction (new schema, ADR-M10-0001 6.2) to test duplicate detection against."""
    await db_execute(
        "INSERT INTO bank_transactions (id, store_id, account_id, source_transaction_id, provider, amount, "
        "description, transaction_time, imported_at, transaction_type, data_source) "
        "VALUES (:id, :s, :a, :src, 'MANUAL', 1, 'x', now(), now(), 'CREDIT', 'MANUAL')",
        id=uuid.uuid4(), s=uuid.UUID(store["store_id"]), a=uuid.UUID(account["id"]), src=source_transaction_id)


def upload(client, headers, account_id, data: bytes, filename="sao_ke.xlsx", **form):
    form = {"account_id": str(account_id), **{k: str(v) for k, v in form.items()}}
    return client.post(URL, headers=headers, data=form, files={"file": (filename, data, XLSX_TYPE)})
