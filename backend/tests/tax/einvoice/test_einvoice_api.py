"""/api/v1/tax/einvoices: permission matrix, store isolation, registration, retry, list, detail, missing."""
import uuid
from datetime import timedelta

import httpx
import pytest

from app.core.config import settings
from app.modules.tax.einvoice.http_provider import HttpEinvoiceProvider
from app.modules.tax.einvoice.provider import ProviderRejected
from app.modules.tax.einvoice.scanner import scan_once
from app.modules.tax.einvoice.worker import drain_outbox_once
from tests.helpers import db_execute, ready_staff
from tests.returns.return_helpers import do_return, rline
from tests.tax.declaration_helpers import PERCENT
from tests.tax.einvoice.einvoice_helpers import (
    einvoices_of, outbox_of, register_directly, sell_one, shop_with_tax_code, utcnow,
)

BASE = "/api/v1/tax/einvoices"


async def _scan_and_drain(session_factory, fake, shop, *, drain_now=None):
    store = uuid.UUID(shop["store_id"])
    await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=store)
    return await drain_outbox_once(session_factory, fake, now=drain_now or utcnow() + timedelta(seconds=1),
                                   batch_size=50, store_id=store)


async def _failed(client, shop, session_factory, fake) -> dict:
    """A registered store with one FAILED original e-invoice."""
    await register_directly(shop["store_id"])
    invoice = await sell_one(client, shop)
    fake.will(ProviderRejected("INVALID_CONTENT", "Thiếu địa chỉ"))
    await _scan_and_drain(session_factory, fake, shop)
    (einvoice,) = await einvoices_of(shop["store_id"])
    assert einvoice["status"] == "FAILED"
    return {**einvoice, "invoice": invoice}


# ----------------------------------------------------------------------------------------------- permissions

def _calls(einvoice_id):
    return {
        "reads": [("GET", BASE), ("GET", f"{BASE}/missing"), ("GET", f"{BASE}/registration"),
                  ("GET", f"{BASE}/reconciliation?tax_year=2026&quarter=4"), ("GET", f"{BASE}/{einvoice_id}")],
        "writes": [("POST", f"{BASE}/registration"), ("POST", f"{BASE}/{einvoice_id}/retry")],
    }


@pytest.mark.parametrize("role", ["MANAGER", "STAFF"])
async def test_role_without_flag_is_denied_everywhere(client, shop, session_factory, fake, use_provider, role):
    use_provider(fake)
    failed = await _failed(client, shop, session_factory, fake)
    staff = await ready_staff(client, shop["admin"], role=role)
    calls = _calls(failed["id"])

    for method, url in calls["reads"] + calls["writes"]:
        res = await client.request(method, url, headers=staff["headers"])
        assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED", (method, url, res.text)


async def test_admin_and_delegated_flags(client, shop, session_factory, fake, use_provider):
    use_provider(fake)
    failed = await _failed(client, shop, session_factory, fake)
    calls = _calls(failed["id"])
    viewer = await ready_staff(client, shop["admin"], role="STAFF", permissions={"grant": ["tax.view"]})
    manager = await ready_staff(client, shop["admin"], role="STAFF", permissions={"grant": ["tax.manage"]})

    for method, url in calls["reads"]:
        for headers in (shop["admin"], viewer["headers"], manager["headers"]):
            res = await client.request(method, url, headers=headers)
            assert res.status_code == 200, (method, url, res.text)
    for method, url in calls["writes"]:
        denied = await client.request(method, url, headers=viewer["headers"])
        assert denied.status_code == 403 and denied.json()["code"] == "PERMISSION_DENIED", (method, url)
    assert (await client.post(f"{BASE}/registration", headers=manager["headers"])).status_code == 200
    assert (await client.post(f"{BASE}/{failed['id']}/retry", headers=manager["headers"])).status_code == 200


async def test_missing_token_is_401(client):
    for method, url in (("GET", BASE), ("POST", f"{BASE}/registration"), ("POST", f"{BASE}/{uuid.uuid4()}/retry")):
        assert (await client.request(method, url)).status_code == 401


async def test_expired_subscription_reads_but_cannot_write(client, shop, session_factory, fake, use_provider, monkeypatch):
    use_provider(fake)
    failed = await _failed(client, shop, session_factory, fake)
    monkeypatch.setattr(settings, "ENFORCE_SUBSCRIPTION_READ_ONLY", True)
    await db_execute("UPDATE store_subscriptions SET status = 'EXPIRED' WHERE store_id = :s", s=shop["store_id"])

    assert (await client.get(BASE, headers=shop["admin"])).status_code == 200
    res = await client.post(f"{BASE}/{failed['id']}/retry", headers=shop["admin"])
    assert res.status_code == 403 and res.json()["code"] == "SUBSCRIPTION_READ_ONLY"
    # ADR-M11-0002 O-06: registration is a legal duty from earlier sales, so it stays open when the plan has expired
    assert (await client.post(f"{BASE}/registration", headers=shop["admin"])).status_code == 200


async def test_other_store_gets_404_and_sees_nothing(client, shop, session_factory, fake, use_provider):
    use_provider(fake)
    failed = await _failed(client, shop, session_factory, fake)
    other = await shop_with_tax_code(client)

    assert (await client.get(f"{BASE}/{failed['id']}", headers=other["admin"])).status_code == 404
    assert (await client.post(f"{BASE}/{failed['id']}/retry", headers=other["admin"])).status_code == 404
    assert (await client.get(BASE, headers=other["admin"])).json()["items"] == []
    assert (await client.get(f"{BASE}/missing", headers=other["admin"])).json()["items"] == []
    assert (await einvoices_of(shop["store_id"]))[0]["status"] == "FAILED"  # untouched by the 404 retry


# ----------------------------------------------------------------------------------------------- registration

async def test_registration_flow_audit_and_idempotence(client, shop, fake, use_provider):
    use_provider(fake)
    before = await client.get(f"{BASE}/registration", headers=shop["admin"])
    assert before.json()["registration_status"] == "NONE" and before.json()["tax_code_present"] is True

    first = await client.post(f"{BASE}/registration", headers=shop["admin"], json=None)
    second = await client.post(f"{BASE}/registration", headers=shop["admin"])

    body = first.json()
    assert first.status_code == 200 and body["registration_status"] == "ACCEPTED" and body["registered_at"]
    assert body["registration_ref"] == "FAKE-REG" and body["einvoice_status"] == "OPTIONAL_REGISTERED"
    assert second.status_code == 200 and second.json()["registered_at"] == body["registered_at"]
    assert [c.op for c in fake.calls] == ["register"]  # the provider is called once
    assert fake.calls[0].payload["tax_code"] == shop["tax_code"]
    audit = await db_execute("SELECT count(*) FROM audit_logs WHERE store_id = :s AND action_type = 'EINVOICE_REGISTER'",
                             s=shop["store_id"])
    assert audit[0][0] == 1


async def test_registration_needs_a_tax_code(client, fake, use_provider):
    use_provider(fake)
    shop = await shop_with_tax_code(client)
    await db_execute("UPDATE stores SET tax_code = NULL WHERE id = :s", s=shop["store_id"])

    res = await client.post(f"{BASE}/registration", headers=shop["admin"])

    assert res.status_code == 422 and res.json()["code"] == "TAX_CODE_REQUIRED" and fake.calls == []


async def test_registration_without_provider_is_503(client, shop):
    res = await client.post(f"{BASE}/registration", headers=shop["admin"])  # EINVOICE_PROVIDER=NONE in tests

    assert res.status_code == 503 and res.json()["code"] == "EINVOICE_PROVIDER_UNAVAILABLE"


async def test_registration_with_unreachable_provider_is_503_and_stores_nothing(client, shop, use_provider):
    def down(request):
        raise httpx.ConnectError("down")
    http = httpx.AsyncClient(transport=httpx.MockTransport(down), base_url="http://x")
    use_provider(HttpEinvoiceProvider("http://x", "k", client=http))

    res = await client.post(f"{BASE}/registration", headers=shop["admin"])

    assert res.status_code == 503 and res.json()["code"] == "EINVOICE_PROVIDER_UNAVAILABLE"
    assert (await client.get(f"{BASE}/registration", headers=shop["admin"])).json()["registration_status"] == "NONE"
    await http.aclose()


async def test_registration_rejected_by_the_mock_is_recorded_then_can_be_fixed(client, shop, mock, use_provider):
    use_provider(mock.provider)
    await db_execute("UPDATE stores SET address = '' WHERE id = :s", s=shop["store_id"])  # the mock refuses a blank address

    rejected = await client.post(f"{BASE}/registration", headers=shop["admin"])

    assert rejected.status_code == 200 and rejected.json()["registration_status"] == "REJECTED"
    assert rejected.json()["registered_at"] is None and "Không tiếp nhận" in rejected.json()["message"]
    await db_execute("UPDATE stores SET address = '1 Lê Lợi, Hà Nội' WHERE id = :s", s=shop["store_id"])

    accepted = await client.post(f"{BASE}/registration", headers=shop["admin"])

    assert accepted.json()["registration_status"] == "ACCEPTED" and accepted.json()["message"] is None
    assert accepted.json()["registration_ref"].startswith("MOCK-DK-")


# ----------------------------------------------------------------------------------------------- retry

async def test_retry_failed_requeues_with_a_new_key_and_rebuilt_payload(client, shop, session_factory, fake, use_provider):
    use_provider(fake)
    failed = await _failed(client, shop, session_factory, fake)
    (dead,) = await outbox_of(shop["store_id"])
    await db_execute("UPDATE stores SET address = 'Địa chỉ mới' WHERE id = :s", s=shop["store_id"])

    res = await client.post(f"{BASE}/{failed['id']}/retry", headers=shop["admin"])

    assert res.status_code == 200 and res.json() == {"id": failed["id"].__str__(), "action": "REQUEUED"}
    (einvoice,) = await einvoices_of(shop["store_id"])
    new = [o for o in await outbox_of(shop["store_id"]) if o["state"] == "PENDING"]
    assert einvoice["status"] == "PENDING" and einvoice["error_code"] is None and einvoice["error_message"] is None
    assert einvoice["first_failed_at"] is not None  # kept as evidence (ND254 Dieu 14)
    assert len(new) == 1 and new[0]["id"] != dead["id"] and new[0]["payload"]["seller"]["address"] == "Địa chỉ mới"
    audit = await db_execute("SELECT count(*) FROM audit_logs WHERE store_id = :s AND action_type = 'EINVOICE_RETRY'",
                             s=shop["store_id"])
    assert audit[0][0] == 1

    drained = await drain_outbox_once(session_factory, fake, now=utcnow() + timedelta(minutes=1), batch_size=50,
                                      store_id=uuid.UUID(shop["store_id"]))

    assert drained.done == 1 and (await einvoices_of(shop["store_id"]))[0]["status"] == "ISSUED"
    assert [c.key for c in fake.ops("issue")][0] != [c.key for c in fake.ops("issue")][1]


async def test_retry_pending_makes_it_due_now_without_a_second_outbox(client, shop, session_factory, fake, use_provider):
    use_provider(fake)
    failed = await _failed(client, shop, session_factory, fake)
    await client.post(f"{BASE}/{failed['id']}/retry", headers=shop["admin"])  # now PENDING
    await db_execute("UPDATE einvoice_outbox SET next_attempt_at = now() + interval '1 hour' WHERE state = 'PENDING' "
                     "AND store_id = :s", s=shop["store_id"])

    res = await client.post(f"{BASE}/{failed['id']}/retry", headers=shop["admin"])

    live = [o for o in await outbox_of(shop["store_id"]) if o["state"] in ("PENDING", "SENDING")]
    assert res.json()["action"] == "DUE_NOW" and len(live) == 1 and live[0]["next_attempt_at"] <= utcnow()


async def test_retry_of_issued_or_cancelled_is_409(client, shop, session_factory, fake, use_provider):
    use_provider(fake)
    await register_directly(shop["store_id"])
    await sell_one(client, shop)
    await _scan_and_drain(session_factory, fake, shop)
    (einvoice,) = await einvoices_of(shop["store_id"])

    issued = await client.post(f"{BASE}/{einvoice['id']}/retry", headers=shop["admin"])
    await db_execute("UPDATE invoice_einvoices SET status = 'CANCELLED' WHERE id = :i", i=str(einvoice["id"]))
    cancelled = await client.post(f"{BASE}/{einvoice['id']}/retry", headers=shop["admin"])

    for res in (issued, cancelled):
        assert res.status_code == 409 and res.json()["code"] == "EINVOICE_RETRY_NOT_ALLOWED"


async def test_retry_of_unregistered_store_is_422(client, shop, session_factory, fake, use_provider):
    use_provider(fake)
    failed = await _failed(client, shop, session_factory, fake)
    await db_execute("DELETE FROM einvoice_provider_configs WHERE store_id = :s", s=shop["store_id"])

    res = await client.post(f"{BASE}/{failed['id']}/retry", headers=shop["admin"])

    assert res.status_code == 422 and res.json()["code"] == "EINVOICE_NOT_REGISTERED"


async def test_retry_unknown_id_is_404(client, shop):
    assert (await client.post(f"{BASE}/{uuid.uuid4()}/retry", headers=shop["admin"])).status_code == 404


# ----------------------------------------------------------------------------------------------- list and detail

async def test_list_filters_pagination_and_computed_fields(client, shop, session_factory, fake):
    await register_directly(shop["store_id"])
    store = uuid.UUID(shop["store_id"])
    invoice = await sell_one(client, shop, quantity="3")
    await sell_one(client, shop)
    await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=store)
    await do_return(client, shop["staff"], invoice, [rline(invoice["lines"][0]["id"], "1")], shop["cash"])
    await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=store)

    everything = (await client.get(BASE, headers=shop["admin"])).json()["items"]
    adjustments = (await client.get(BASE, headers=shop["admin"], params={"kind": "ADJUSTMENT"})).json()["items"]
    issued = (await client.get(BASE, headers=shop["admin"], params={"status": "ISSUED"})).json()["items"]

    assert len(everything) == 3 and len(adjustments) == 1 and issued == []
    assert adjustments[0]["amount_total"] < 0 and adjustments[0]["attempt"] == 0 and adjustments[0]["outbox_state"] == "PENDING"
    assert adjustments[0]["next_attempt_at"] is not None and adjustments[0]["invoice_code"] == invoice["invoice_code"]
    original = next(i for i in everything if i["invoice_id"] == invoice["id"] and i["kind"] == "ORIGINAL")
    assert original["needs_adjustment"] is True  # has an ADJUSTMENT that is not ISSUED yet

    seen, cursor = [], None
    while True:
        page = (await client.get(BASE, headers=shop["admin"], params={"limit": 1, **({"cursor": cursor} if cursor else {})})).json()
        seen += [i["id"] for i in page["items"]]
        cursor = page["next_cursor"]
        if cursor is None:
            break
    assert sorted(seen) == sorted(i["id"] for i in everything) and len(set(seen)) == 3


@pytest.mark.parametrize("params", [{"limit": 201}, {"limit": 0}, {"status": "BOGUS"}, {"kind": "BOGUS"}, {"cursor": "xx"}])
async def test_list_rejects_bad_parameters(client, shop, params):
    res = await client.get(BASE, headers=shop["admin"], params=params)

    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"


async def test_detail_shows_outbox_history_and_missing_warning(client, shop, session_factory, fake):
    failed = await _failed(client, shop, session_factory, fake)

    res = await client.get(f"{BASE}/{failed['id']}", headers=shop["admin"])

    body = res.json()
    assert res.status_code == 200 and body["status"] == "FAILED" and body["warning"] == "EINVOICE_MISSING"
    assert body["error_code"] == "INVALID_CONTENT" and [o["state"] for o in body["outbox"]] == ["DEAD"]
    assert body["outbox"][0]["operation"] == "ISSUE" and (await client.get(f"{BASE}/{uuid.uuid4()}",
                                                                             headers=shop["admin"])).status_code == 404


async def test_alert_after_ten_attempts_on_a_pending_invoice(client, shop, session_factory, fake):
    await register_directly(shop["store_id"])
    await sell_one(client, shop)
    await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=uuid.UUID(shop["store_id"]))
    quiet = (await client.get(BASE, headers=shop["admin"])).json()["items"][0]
    await db_execute("UPDATE einvoice_outbox SET attempt = 10 WHERE store_id = :s", s=shop["store_id"])

    alert = (await client.get(BASE, headers=shop["admin"])).json()["items"][0]

    assert quiet["warning"] is None and alert["warning"] == "EINVOICE_MISSING" and alert["attempt"] == 10


# ----------------------------------------------------------------------------------------------- missing

async def _required(client, shop):
    """Prior-year revenue above 1 billion: e-invoices are mandatory from the start of the year."""
    res = await client.put("/api/v1/tax/profiles/2026", headers=shop["admin"],
                           json={**PERCENT, "prior_year_revenue": 2_000_000_000})
    assert res.status_code == 200, res.text


async def test_missing_is_empty_for_a_store_without_the_obligation(client, shop):
    await sell_one(client, shop)

    body = (await client.get(f"{BASE}/missing", headers=shop["admin"])).json()

    assert body["einvoice_status"] == "NOT_REQUIRED" and body["items"] == [] and body["count"] == 0


async def test_missing_reasons_follow_the_einvoice_state(client, shop, session_factory, fake):
    await _required(client, shop)
    unregistered = await sell_one(client, shop)

    body = (await client.get(f"{BASE}/missing", headers=shop["admin"])).json()
    assert body["einvoice_status"] == "REQUIRED_PENDING_REGISTRATION" and body["count"] == 1
    item = body["items"][0]
    assert item["invoice_id"] == unregistered["id"] and item["reason"] == "NO_EINVOICE"
    assert item["invoice_code"] == unregistered["invoice_code"] and item["warning"] == "EINVOICE_MISSING"
    assert item["payment_amount"] == unregistered["payment_amount"]

    await register_directly(shop["store_id"], utcnow() - timedelta(seconds=5))
    await db_execute("UPDATE invoices SET completed_at = completed_at - interval '1 hour' WHERE store_id = :s",
                     s=shop["store_id"])  # the first sale predates the registration
    pending = await sell_one(client, shop)
    await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=uuid.UUID(shop["store_id"]))
    reasons = {i["invoice_id"]: i["reason"] for i in (await client.get(f"{BASE}/missing", headers=shop["admin"])).json()["items"]}
    assert reasons[pending["id"]] == "PENDING"

    fake.will(ProviderRejected("INVALID_CONTENT", "x"))
    await drain_outbox_once(session_factory, fake, now=utcnow() + timedelta(seconds=1), batch_size=50,
                            store_id=uuid.UUID(shop["store_id"]))
    reasons = {i["invoice_id"]: i["reason"] for i in (await client.get(f"{BASE}/missing", headers=shop["admin"])).json()["items"]}
    assert reasons[pending["id"]] == "FAILED"

    await client.post(f"{BASE}/{(await einvoices_of(shop['store_id']))[0]['id']}/retry", headers=shop["admin"])
    await drain_outbox_once(session_factory, fake, now=utcnow() + timedelta(minutes=1), batch_size=50,
                            store_id=uuid.UUID(shop["store_id"]))
    body = (await client.get(f"{BASE}/missing", headers=shop["admin"])).json()
    reasons = {i["invoice_id"] for i in body["items"]}
    assert pending["id"] not in reasons                                    # issued ones leave the list
    assert unregistered["id"] not in reasons                               # no e-invoice was due before the registration
    assert body["before_registration_count"] == 1 and body["registered_since"] is not None


async def test_missing_date_filters_and_validation(client, shop):
    await _required(client, shop)
    await sell_one(client, shop)

    empty = await client.get(f"{BASE}/missing", headers=shop["admin"], params={"from": "2026-01-01", "to": "2026-01-31"})
    reversed_ = await client.get(f"{BASE}/missing", headers=shop["admin"], params={"from": "2026-02-01", "to": "2026-01-01"})
    too_long = await client.get(f"{BASE}/missing", headers=shop["admin"], params={"from": "2024-01-01", "to": "2026-01-01"})

    assert empty.json()["items"] == []
    assert reversed_.status_code == 400 and too_long.status_code == 400
    assert reversed_.json()["code"] == too_long.json()["code"] == "VALIDATION_FAILED"
