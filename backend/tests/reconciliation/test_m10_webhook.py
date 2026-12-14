"""M10 - webhook biến động số dư SePay làm nguồn dữ liệu đối soát (BR-REC-01, BR-REC-07)."""
import itertools
import uuid
from datetime import datetime
from typing import Optional

from httpx import AsyncClient

from tests.m3_helpers import fetch_rows
from tests.pos.pos_helpers import get_invoice
from tests.reconciliation.m10_helpers import (
    VN, bank_rows, imported, ledger_count, line, only_result, transfer_of,
)
from tests.reconciliation.test_m10_reconciliation import shop_with_invoice

SETTINGS = "/api/v1/reconciliation/webhooks/sepay"
_sepay_ids = itertools.count(int(uuid.uuid4().int % 10**9))


async def enable_webhook(client: AsyncClient, headers: dict) -> dict:
    res = await client.post(SETTINGS, headers=headers)
    assert res.status_code == 200, res.text
    return res.json()


def sepay_body(account: dict, amount: int, content: str, *, transfer_type: str = "in",
               reference: Optional[str] = None, sepay_id: Optional[int] = None) -> dict:
    """Payload shaped like SePay's JSON webhook."""
    return {
        "id": sepay_id or next(_sepay_ids), "gateway": "MBBank",
        "transactionDate": datetime.now(VN).strftime("%Y-%m-%d %H:%M:%S"),
        "accountNumber": account["account_number"], "subAccount": None, "code": None, "content": content,
        "transferType": transfer_type, "description": f"BankAPINotify {content}", "transferAmount": amount,
        "accumulated": 0, "referenceCode": reference if reference is not None else f"SB{uuid.uuid4().hex[:10]}",
    }


async def deliver(client: AsyncClient, hook: dict, body: dict, *, secret: Optional[str] = None):
    return await client.post(hook["url_path"], json=body,
                             headers={"Authorization": f"Apikey {secret if secret is not None else hook['secret']}"})


# ------------------------------------------------------------------ khớp tự động qua webhook
async def test_webhook_confirms_transfer_and_redelivery_is_idempotent(client: AsyncClient):
    shop, invoice, transfer = await shop_with_invoice(client)
    hook = await enable_webhook(client, shop["admin"])
    body = sepay_body(shop["bank"], 279_000, f"{transfer['transfer_code']} chuyen tien")

    res = await deliver(client, hook, body)
    assert res.status_code == 200
    assert res.json() == {"success": True}  # SePay counts a delivery only with exactly this body

    paid = await get_invoice(client, shop["admin"], invoice["id"])
    assert paid["status"] == "COMPLETED"
    assert transfer_of(paid)["confirmation_source"] == "BANK_MATCH"
    rec = await only_result(client, shop["admin"])
    assert rec["result"] == "MATCHED"

    again = await deliver(client, hook, body)  # SePay retry / manual replay
    assert again.status_code == 200 and again.json() == {"success": True}
    assert await bank_rows(shop["store_id"]) == 1
    assert await ledger_count(shop["bank"], "PAYMENT_IN") == 1

    rows = await fetch_rows("SELECT data_source, imported_at IS NOT NULL FROM bank_transactions WHERE store_id = :s",
                            s=uuid.UUID(shop["store_id"]))
    assert rows == [("WEBHOOK", True)]
    config = (await client.get(SETTINGS, headers=shop["admin"])).json()
    assert config["last_received_at"] is not None and "secret" not in config


async def test_webhook_underpaid_waits_for_owner(client: AsyncClient):
    shop, invoice, transfer = await shop_with_invoice(client)
    hook = await enable_webhook(client, shop["admin"])
    res = await deliver(client, hook, sepay_body(shop["bank"], 259_000, transfer["transfer_code"]))
    assert res.status_code == 200
    rec = await only_result(client, shop["admin"])
    assert (rec["result"], rec["difference_amount"], rec["processing_status"]) == ("UNDERPAID", -20_000, "UNHANDLED")
    assert (await get_invoice(client, shop["admin"], invoice["id"]))["status"] == "PENDING_PAYMENT"


async def test_money_out_is_stored_without_matching(client: AsyncClient):
    shop, _, _ = await shop_with_invoice(client)
    hook = await enable_webhook(client, shop["admin"])
    res = await deliver(client, hook, sepay_body(shop["bank"], 50_000, "Phi SMS", transfer_type="out"))
    assert res.status_code == 200
    listed = (await client.get("/api/v1/bank-transactions", headers=shop["admin"])).json()["items"]
    assert [(t["transaction_type"], t["data_source"], t["reconciliation"]) for t in listed] == \
        [("DEBIT", "WEBHOOK", None)]


async def test_statement_imported_later_does_not_duplicate_webhook_line(client: AsyncClient):
    shop, _, transfer = await shop_with_invoice(client)
    hook = await enable_webhook(client, shop["admin"])
    await deliver(client, hook, sepay_body(shop["bank"], 279_000, transfer["transfer_code"], reference="FT2611200001"))

    summary = await imported(client, shop["admin"], shop["bank"],
                             line(279_000, transfer["transfer_code"], ref="FT2611200001"))
    assert (summary["new_rows"], summary["duplicate_rows"]) == (0, 1)
    assert await bank_rows(shop["store_id"]) == 1


# ------------------------------------------------------------------ xác thực và định tuyến
async def test_webhook_rejects_bad_credentials(client: AsyncClient):
    shop, _, transfer = await shop_with_invoice(client)
    hook = await enable_webhook(client, shop["admin"])
    body = sepay_body(shop["bank"], 279_000, transfer["transfer_code"])

    assert (await deliver(client, hook, body, secret="sai-khoa")).status_code == 401
    assert (await client.post(hook["url_path"], json=body)).status_code == 401  # no header
    bogus = {**hook, "url_path": hook["url_path"].rsplit("/", 1)[0] + "/khong-ton-tai"}
    assert (await deliver(client, bogus, body)).status_code == 401
    assert await bank_rows(shop["store_id"]) == 0


async def test_account_of_another_store_is_rejected(client: AsyncClient):
    shop, _, transfer = await shop_with_invoice(client)
    other, _, _ = await shop_with_invoice(client)
    hook = await enable_webhook(client, shop["admin"])

    res = await deliver(client, hook, sepay_body(other["bank"], 279_000, transfer["transfer_code"]))
    assert res.status_code == 404
    assert res.json()["details"] == {"account_number_last4": other["bank"]["account_number"][-4:]}
    assert await bank_rows(shop["store_id"]) == 0 and await bank_rows(other["store_id"]) == 0


async def test_same_reference_with_other_amount_is_a_conflict(client: AsyncClient):
    shop, _, transfer = await shop_with_invoice(client)
    hook = await enable_webhook(client, shop["admin"])
    first = sepay_body(shop["bank"], 279_000, transfer["transfer_code"], reference="FT2611200002")
    assert (await deliver(client, hook, first)).status_code == 200
    res = await deliver(client, hook, {**first, "transferAmount": 300_000})
    assert res.status_code == 409 and res.json()["code"] == "DUPLICATE_REQUEST"


async def test_bad_transaction_date_is_rejected(client: AsyncClient):
    shop, _, transfer = await shop_with_invoice(client)
    hook = await enable_webhook(client, shop["admin"])
    res = await deliver(client, hook, {**sepay_body(shop["bank"], 279_000, transfer["transfer_code"]),
                                       "transactionDate": "20/11/2026"})
    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"


# ------------------------------------------------------------------ cấu hình của chủ cửa hàng
async def test_rotate_and_disable_secret(client: AsyncClient):
    shop, _, transfer = await shop_with_invoice(client)
    assert (await client.get(SETTINGS, headers=shop["admin"])).json() is None

    first = await enable_webhook(client, shop["admin"])
    rotated = await enable_webhook(client, shop["admin"])
    assert rotated["url_path"] == first["url_path"] and rotated["secret"] != first["secret"]
    assert rotated["secret_hint"] == rotated["secret"][-4:]

    body = sepay_body(shop["bank"], 279_000, transfer["transfer_code"])
    assert (await deliver(client, first, body)).status_code == 401  # old secret no longer works
    assert (await deliver(client, rotated, body)).status_code == 200

    assert (await client.delete(SETTINGS, headers=shop["admin"])).status_code == 204
    assert (await deliver(client, rotated, sepay_body(shop["bank"], 1_000, "x"))).status_code == 401
    assert (await client.delete(SETTINGS, headers=shop["admin"])).status_code == 404

    audited = await fetch_rows(
        "SELECT count(*) FROM audit_logs WHERE store_id = :s AND target_entity = 'BankWebhook'",
        s=uuid.UUID(shop["store_id"]))
    assert audited[0][0] == 3  # create, rotate, delete


async def test_staff_cannot_manage_webhook(client: AsyncClient):
    shop, _, _ = await shop_with_invoice(client)
    assert (await client.post(SETTINGS, headers=shop["staff"])).status_code == 403
    assert (await client.get(SETTINGS, headers=shop["staff"])).status_code == 403


async def test_webhook_needs_bank_reconciliation_in_the_plan(client: AsyncClient, monkeypatch):
    from app.services import entitlements

    shop, invoice, transfer = await shop_with_invoice(client)
    hook = await enable_webhook(client, shop["admin"])

    async def basic_plan(db, store_id):
        return frozenset({"POS"})

    monkeypatch.setattr(entitlements, "plan_features", basic_plan)
    res = await deliver(client, hook, sepay_body(shop["bank"], 279_000, transfer["transfer_code"]))
    assert res.status_code == 403 and res.json()["details"] == {"feature": "BANK_RECONCILIATION"}
    assert await bank_rows(shop["store_id"]) == 0  # nothing recorded, nothing confirmed
    assert (await get_invoice(client, shop["admin"], invoice["id"]))["status"] == "PENDING_PAYMENT"
    settings = await client.get(SETTINGS, headers=shop["admin"])
    assert settings.status_code == 403 and settings.json()["code"] == "ENTITLEMENT_REQUIRED"


async def _review_notifications(client: AsyncClient, headers: dict) -> list[dict]:
    res = await client.get("/api/v1/notifications", headers=headers)
    assert res.status_code == 200, res.text
    return [i for i in res.json()["items"] if i["event_type"] == "BANK_TRANSFER_REVIEW"]


async def test_webhook_line_needing_review_notifies_the_owner_once(client: AsyncClient):
    shop, invoice, transfer = await shop_with_invoice(client)
    hook = await enable_webhook(client, shop["admin"])

    matched = await deliver(client, hook, sepay_body(shop["bank"], 279_000, transfer["transfer_code"]))
    assert matched.status_code == 200
    assert await _review_notifications(client, shop["admin"]) == []  # matched by itself: nothing to review

    stray = sepay_body(shop["bank"], 150_000, "khach chuyen nham")
    assert (await deliver(client, hook, stray)).status_code == 200
    assert (await deliver(client, hook, stray)).status_code == 200  # SePay retry: still one notification
    items = await _review_notifications(client, shop["admin"])
    assert len(items) == 1 and items[0]["entity_type"] == "bank_transaction" and items[0]["data"]["count"] == 1
