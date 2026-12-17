"""POST /tax/einvoices/{id}/adjust-info: queue an INFO_ADJUSTMENT (amount 0, corrected buyer) of an ISSUED sale e-invoice.

SePay rules (docs 2026-12 and sandbox): the original stays valid, the adjustment can repeat, a replacement cannot be
adjusted and an adjusted invoice cannot be replaced."""
import uuid
from datetime import timedelta

from app.core.ids import new_uuid7
from app.modules.tax.einvoice.scanner import scan_once
from app.modules.tax.einvoice.sepay import mapping
from app.modules.tax.einvoice.worker import drain_outbox_once
from tests.helpers import db_execute, ready_staff
from tests.tax.einvoice.einvoice_helpers import einvoices_of, outbox_of, register_directly, sell_one, utcnow

BASE = "/api/v1/tax/einvoices"
BUYER = {"type": "company", "name": "Công ty TNHH Khách Hàng", "tax_code": "0101234567", "address": "1 Lê Lợi, Hà Nội"}
NOTE = "Điều chỉnh tên và địa chỉ người mua"


async def _drain(session_factory, fake, shop, minutes=1):
    return await drain_outbox_once(session_factory, fake, now=utcnow() + timedelta(minutes=minutes), batch_size=50,
                                   store_id=uuid.UUID(shop["store_id"]))


async def _issued(client, shop, session_factory, fake) -> dict:
    await register_directly(shop["store_id"])
    invoice = await sell_one(client, shop)
    store = uuid.UUID(shop["store_id"])
    await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=store)
    await drain_outbox_once(session_factory, fake, now=utcnow() + timedelta(seconds=1), batch_size=50, store_id=store)
    (einvoice,) = await einvoices_of(shop["store_id"])
    assert einvoice["status"] == "ISSUED"
    return {**einvoice, "invoice": invoice}


def _body(**extra) -> dict:
    return {"id": str(new_uuid7()), "buyer": BUYER, "note": NOTE, **extra}


async def test_info_adjustment_is_issued_with_amount_zero_and_keeps_the_original_valid(
        client, shop, session_factory, fake, use_provider):
    use_provider(fake)
    original = await _issued(client, shop, session_factory, fake)
    body = _body()

    res = await client.post(f"{BASE}/{original['id']}/adjust-info", headers=shop["admin"], json=body)

    assert res.status_code == 201, res.text
    out = res.json()
    assert out["id"] == body["id"] and out["kind"] == "INFO_ADJUSTMENT" and out["status"] == "PENDING"
    assert out["original_id"] == str(original["id"])
    payload = [o for o in await outbox_of(shop["store_id"]) if str(o["einvoice_id"]) == body["id"]][0]["payload"]
    assert payload["adjustment_type"] == "info" and payload["total_amount"] == 0 and payload["lines"] == []
    assert payload["buyer"]["tax_code"] == "0101234567" and payload["info_text"] == NOTE

    drained = await _drain(session_factory, fake, shop)

    by_kind = {e["kind"]: e for e in await einvoices_of(shop["store_id"])}
    assert drained.done == 1 and by_kind["INFO_ADJUSTMENT"]["status"] == "ISSUED" and by_kind["ORIGINAL"]["status"] == "ISSUED"
    assert fake.ops("adjust")[0].ref == original["provider_ref"]
    audit = await db_execute("SELECT count(*) FROM audit_logs WHERE store_id = :s AND action_type = 'EINVOICE_ADJUST_INFO'",
                             s=shop["store_id"])
    assert audit[0][0] == 1


async def test_info_adjustment_is_idempotent_on_the_client_id(client, shop, session_factory, fake, use_provider):
    use_provider(fake)
    original = await _issued(client, shop, session_factory, fake)
    body = _body()
    url = f"{BASE}/{original['id']}/adjust-info"

    first = await client.post(url, headers=shop["admin"], json=body)
    again = await client.post(url, headers=shop["admin"], json=body)
    other = await client.post(url, headers=shop["admin"], json={**body, "note": "Nội dung khác"})

    assert first.status_code == 201 and again.status_code == 200 and again.json()["id"] == body["id"]
    assert other.status_code == 409 and other.json()["code"] == "DUPLICATE_REQUEST"
    assert len(await einvoices_of(shop["store_id"], "INFO_ADJUSTMENT")) == 1


async def test_info_adjustment_can_repeat_once_the_previous_one_is_settled(client, shop, session_factory, fake, use_provider):
    use_provider(fake)
    original = await _issued(client, shop, session_factory, fake)
    url = f"{BASE}/{original['id']}/adjust-info"

    first = await client.post(url, headers=shop["admin"], json=_body())
    waiting = await client.post(url, headers=shop["admin"], json=_body())
    await _drain(session_factory, fake, shop)
    second = await client.post(url, headers=shop["admin"], json=_body())

    assert first.status_code == 201 and second.status_code == 201
    assert waiting.status_code == 409 and waiting.json()["code"] == "EINVOICE_ADJUST_NOT_ALLOWED"


async def test_info_adjustment_and_replacement_exclude_each_other(client, shop, session_factory, fake, use_provider):
    use_provider(fake)
    original = await _issued(client, shop, session_factory, fake)
    replace_url = f"{BASE}/{original['id']}/replace"
    info_url = f"{BASE}/{original['id']}/adjust-info"

    assert (await client.post(info_url, headers=shop["admin"], json=_body())).status_code == 201
    await _drain(session_factory, fake, shop)
    replace = await client.post(replace_url, headers=shop["admin"], json={"id": str(new_uuid7())})
    assert replace.status_code == 409 and replace.json()["code"] == "EINVOICE_REPLACE_NOT_ALLOWED"

    other = await _issued_second(client, shop, session_factory, fake)
    assert (await client.post(f"{BASE}/{other['id']}/replace", headers=shop["admin"], json={"id": str(new_uuid7())})).status_code == 201
    await _drain(session_factory, fake, shop, minutes=2)
    after = await client.post(f"{BASE}/{other['id']}/adjust-info", headers=shop["admin"], json=_body())
    assert after.status_code == 409 and after.json()["code"] == "EINVOICE_ADJUST_NOT_ALLOWED"
    replacement = (await einvoices_of(shop["store_id"], "REPLACEMENT"))[0]
    on_replacement = await client.post(f"{BASE}/{replacement['id']}/adjust-info", headers=shop["admin"], json=_body())
    assert on_replacement.status_code == 409 and on_replacement.json()["code"] == "EINVOICE_ADJUST_NOT_ALLOWED"


async def _issued_second(client, shop, session_factory, fake) -> dict:
    """A second sale of the same shop, issued."""
    await sell_one(client, shop)
    store = uuid.UUID(shop["store_id"])
    await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=store)
    await drain_outbox_once(session_factory, fake, now=utcnow() + timedelta(seconds=30), batch_size=50, store_id=store)
    originals = [e for e in await einvoices_of(shop["store_id"], "ORIGINAL") if e["status"] == "ISSUED"]
    return [e for e in originals if not any(
        i["original_id"] == e["id"] for i in await einvoices_of(shop["store_id"], "INFO_ADJUSTMENT"))][0]


async def test_info_adjustment_is_refused_unless_the_original_is_issued(client, shop, session_factory, fake, use_provider):
    use_provider(fake)
    original = await _issued(client, shop, session_factory, fake)
    url = f"{BASE}/{original['id']}/adjust-info"
    await db_execute("UPDATE invoice_einvoices SET status = 'FAILED' WHERE id = :i", i=str(original["id"]))

    failed = await client.post(url, headers=shop["admin"], json=_body())
    unknown = await client.post(f"{BASE}/{uuid.uuid4()}/adjust-info", headers=shop["admin"], json=_body())

    assert failed.status_code == 409 and failed.json()["code"] == "EINVOICE_ADJUST_NOT_ALLOWED"
    assert unknown.status_code == 404
    assert await einvoices_of(shop["store_id"], "INFO_ADJUSTMENT") == []


async def test_info_adjustment_needs_tax_manage_a_uuid7_id_a_buyer_and_a_note(client, shop, session_factory, fake, use_provider):
    use_provider(fake)
    original = await _issued(client, shop, session_factory, fake)
    url = f"{BASE}/{original['id']}/adjust-info"
    staff = await ready_staff(client, shop["admin"], role="STAFF")

    denied = await client.post(url, headers=staff["headers"], json=_body())
    assert denied.status_code == 403 and denied.json()["code"] == "PERMISSION_DENIED"
    for bad in ({**_body(), "id": str(uuid.uuid4())}, {k: v for k, v in _body().items() if k != "buyer"},
                {k: v for k, v in _body().items() if k != "note"}, _body(note="   ")):
        res = await client.post(url, headers=shop["admin"], json=bad)
        assert res.status_code in (400, 422), res.text
    assert await einvoices_of(shop["store_id"], "INFO_ADJUSTMENT") == []


def test_info_body_sent_to_sepay_has_the_buyer_a_printed_line_and_a_zero_total():
    from app.modules.tax.einvoice.provider import ProviderContext
    ctx = ProviderContext(store_id=uuid.uuid4(), provider_code="SEPAY", registered_tax_code="0102030405",
                          provider_account_id="acc", template_code="1", invoice_series="C26TAA", sent_at=utcnow())
    doc = {"schema": "einvoice.v2", "adjustment_type": "info", "buyer": dict(BUYER), "lines": [], "total_amount": 0,
           "info_text": NOTE, "pos_invoice_code": "HD-1", "sold_at": utcnow().isoformat()}

    body = mapping.build_adjust_body(ctx, "original-ref", doc, "ref-1")

    assert body["adjustment_type"] == "info" and body["original_invoice_reference_code"] == "original-ref"
    assert body["buyer"] == BUYER and body["total_amount"] == 0
    assert [(i["line_type"], i["item_name"]) for i in body["items"]] == [(4, NOTE)]


def test_contact_name_becomes_the_buyer_name_and_the_company_goes_to_legal_name():
    from app.modules.tax.einvoice.provider import ProviderContext
    ctx = ProviderContext(store_id=uuid.uuid4(), provider_code="SEPAY", registered_tax_code="0102030405",
                          provider_account_id="acc", template_code="1", invoice_series="C26TAA", sent_at=utcnow())
    buyer = {**BUYER, "contact_name": "Nguyễn Văn A", "phone": "0901234567"}
    doc = {"schema": "einvoice.v2", "adjustment_type": "info", "buyer": buyer, "lines": [], "total_amount": 0,
           "info_text": NOTE, "pos_invoice_code": "HD-1", "sold_at": utcnow().isoformat()}

    body = mapping.build_adjust_body(ctx, "original-ref", doc, "ref-1")["buyer"]

    assert body["name"] == "Nguyễn Văn A" and body["legal_name"] == BUYER["name"] and body["phone"] == "0901234567"
    assert "contact_name" not in body and buyer["name"] == BUYER["name"]          # the stored block is not changed


async def test_new_buyer_fields_are_stored_and_the_detail_returns_the_buyer(client, shop, session_factory, fake, use_provider):
    use_provider(fake)
    original = await _issued(client, shop, session_factory, fake)
    assert (await client.get(f"{BASE}/{original['id']}", headers=shop["admin"])).json()["buyer"] is None   # retail sale
    buyer = {**BUYER, "contact_name": "  Nguyễn Văn A ", "phone": "0901234567", "email": "ketoan@example.com"}
    body = _body(buyer=buyer)

    res = await client.post(f"{BASE}/{original['id']}/adjust-info", headers=shop["admin"], json=body)

    assert res.status_code == 201, res.text
    out = res.json()["buyer"]
    assert out["contact_name"] == "Nguyễn Văn A" and out["phone"] == "0901234567" and out["tax_code"] == "0101234567"
    again = (await client.get(f"{BASE}/{body['id']}", headers=shop["admin"])).json()["buyer"]
    assert again == out
    for bad_phone in ("abc", "123", "09-0123"):
        res = await client.post(f"{BASE}/{original['id']}/adjust-info", headers=shop["admin"],
                                json=_body(buyer={**BUYER, "phone": bad_phone}))
        assert res.status_code in (400, 422), (bad_phone, res.text)
