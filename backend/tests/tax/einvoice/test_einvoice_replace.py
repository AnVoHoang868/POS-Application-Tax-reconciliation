"""POST /tax/einvoices/{id}/replace: queue a REPLACEMENT of an ISSUED sale e-invoice (spec: ND123, SePay replace rules)."""
import uuid
from datetime import timedelta

import pytest

from app.core.ids import new_uuid7
from app.modules.tax.einvoice.provider import ProviderRejected
from app.modules.tax.einvoice.scanner import scan_once
from app.modules.tax.einvoice.worker import drain_outbox_once
from tests.helpers import db_execute, ready_staff
from tests.returns.return_helpers import do_return, rline
from tests.tax.einvoice.einvoice_helpers import einvoices_of, outbox_of, register_directly, sell_one, utcnow

BASE = "/api/v1/tax/einvoices"
BUYER = {"type": "company", "name": "Công ty TNHH Khách Hàng", "tax_code": "0101234567", "address": "1 Lê Lợi, Hà Nội"}


async def _scan_and_drain(session_factory, fake, shop, *, seconds=1):
    store = uuid.UUID(shop["store_id"])
    await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=store)
    return await drain_outbox_once(session_factory, fake, now=utcnow() + timedelta(seconds=seconds), batch_size=50,
                                   store_id=store)


async def _issued(client, shop, session_factory, fake) -> dict:
    """A registered store with one ISSUED original e-invoice."""
    await register_directly(shop["store_id"])
    invoice = await sell_one(client, shop)
    await _scan_and_drain(session_factory, fake, shop)
    (einvoice,) = await einvoices_of(shop["store_id"])
    assert einvoice["status"] == "ISSUED"
    return {**einvoice, "invoice": invoice}


async def test_replace_with_a_corrected_buyer_is_issued_and_cancels_the_original(
        client, shop, session_factory, fake, use_provider):
    use_provider(fake)
    original = await _issued(client, shop, session_factory, fake)
    new_id = str(new_uuid7())

    res = await client.post(f"{BASE}/{original['id']}/replace", headers=shop["admin"], json={"id": new_id, "buyer": BUYER})

    assert res.status_code == 201, res.text
    body = res.json()
    assert body["id"] == new_id and body["kind"] == "REPLACEMENT" and body["status"] == "PENDING"
    assert body["original_id"] == str(original["id"])
    payload = [o for o in await outbox_of(shop["store_id"]) if str(o["einvoice_id"]) == new_id][0]["payload"]
    assert payload["kind"] == "REPLACEMENT" and payload["buyer"]["tax_code"] == "0101234567"
    assert payload["total_amount"] == int(original["amount_total"])

    drained = await drain_outbox_once(session_factory, fake, now=utcnow() + timedelta(minutes=1), batch_size=50,
                                      store_id=uuid.UUID(shop["store_id"]))

    by_kind = {e["kind"]: e for e in await einvoices_of(shop["store_id"])}
    assert drained.done == 1 and by_kind["REPLACEMENT"]["status"] == "ISSUED" and by_kind["ORIGINAL"]["status"] == "CANCELLED"
    assert fake.ops("replace")[0].ref == original["provider_ref"]
    audit = await db_execute("SELECT count(*) FROM audit_logs WHERE store_id = :s AND action_type = 'EINVOICE_REPLACE'",
                             s=shop["store_id"])
    assert audit[0][0] == 1


async def test_replace_is_idempotent_on_the_client_id(client, shop, session_factory, fake, use_provider):
    use_provider(fake)
    original = await _issued(client, shop, session_factory, fake)
    new_id = str(new_uuid7())
    url = f"{BASE}/{original['id']}/replace"

    first = await client.post(url, headers=shop["admin"], json={"id": new_id, "buyer": BUYER})
    again = await client.post(url, headers=shop["admin"], json={"id": new_id, "buyer": BUYER})
    other = await client.post(url, headers=shop["admin"], json={"id": new_id, "buyer": {**BUYER, "name": "Công ty khác"}})

    assert first.status_code == 201 and again.status_code == 200 and again.json()["id"] == new_id
    assert other.status_code == 409 and other.json()["code"] == "DUPLICATE_REQUEST"
    assert len(await einvoices_of(shop["store_id"], "REPLACEMENT")) == 1


async def test_replace_is_refused_unless_the_original_is_issued_and_not_yet_replaced(
        client, shop, session_factory, fake, use_provider):
    use_provider(fake)
    original = await _issued(client, shop, session_factory, fake)
    url = f"{BASE}/{original['id']}/replace"

    queued = await client.post(url, headers=shop["admin"], json={"id": str(new_uuid7())})
    second = await client.post(url, headers=shop["admin"], json={"id": str(new_uuid7())})
    await db_execute("UPDATE invoice_einvoices SET status = 'FAILED' WHERE id = :i", i=str(original["id"]))
    failed = await client.post(url, headers=shop["admin"], json={"id": str(new_uuid7())})
    unknown = await client.post(f"{BASE}/{uuid.uuid4()}/replace", headers=shop["admin"], json={"id": str(new_uuid7())})

    assert queued.status_code == 201
    for res in (second, failed):
        assert res.status_code == 409 and res.json()["code"] == "EINVOICE_REPLACE_NOT_ALLOWED", res.text
    assert unknown.status_code == 404


async def test_replace_is_refused_when_the_sale_has_a_return(client, shop, session_factory, fake, use_provider):
    """Adjusting and replacing exclude each other at the provider: a sale with a return is adjusted, never replaced."""
    use_provider(fake)
    original = await _issued(client, shop, session_factory, fake)
    invoice = original["invoice"]
    await do_return(client, shop["staff"], invoice, [rline(invoice["lines"][0]["id"], "1")], shop["cash"])

    res = await client.post(f"{BASE}/{original['id']}/replace", headers=shop["admin"], json={"id": str(new_uuid7())})

    assert res.status_code == 409 and res.json()["code"] == "EINVOICE_REPLACE_NOT_ALLOWED"
    assert await einvoices_of(shop["store_id"], "REPLACEMENT") == []


async def test_replace_needs_tax_manage_and_a_uuid7_id(client, shop, session_factory, fake, use_provider):
    use_provider(fake)
    original = await _issued(client, shop, session_factory, fake)
    url = f"{BASE}/{original['id']}/replace"
    staff = await ready_staff(client, shop["admin"], role="STAFF")
    viewer = await ready_staff(client, shop["admin"], role="STAFF", permissions={"grant": ["tax.view"]})

    for headers in (staff["headers"], viewer["headers"]):
        res = await client.post(url, headers=headers, json={"id": str(new_uuid7())})
        assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED"
    bad_id = await client.post(url, headers=shop["admin"], json={"id": str(uuid.uuid4())})
    assert bad_id.status_code in (400, 422)
    assert await einvoices_of(shop["store_id"], "REPLACEMENT") == []


async def test_failed_replacement_is_retried_with_the_buyer_it_was_asked_with(
        client, shop, session_factory, fake, use_provider):
    use_provider(fake)
    original = await _issued(client, shop, session_factory, fake)
    new_id = str(new_uuid7())
    await client.post(f"{BASE}/{original['id']}/replace", headers=shop["admin"], json={"id": new_id, "buyer": BUYER})
    fake.will(ProviderRejected("INVALID_CONTENT", "Thiếu địa chỉ"))
    await drain_outbox_once(session_factory, fake, now=utcnow() + timedelta(minutes=1), batch_size=50,
                            store_id=uuid.UUID(shop["store_id"]))
    (failed,) = await einvoices_of(shop["store_id"], "REPLACEMENT")
    assert failed["status"] == "FAILED"

    res = await client.post(f"{BASE}/{new_id}/retry", headers=shop["admin"])

    assert res.status_code == 200 and res.json()["action"] == "REQUEUED"
    live = [o for o in await outbox_of(shop["store_id"]) if str(o["einvoice_id"]) == new_id and o["state"] == "PENDING"]
    assert len(live) == 1 and live[0]["operation"] == "REPLACE" and live[0]["payload"]["buyer"]["tax_code"] == "0101234567"
