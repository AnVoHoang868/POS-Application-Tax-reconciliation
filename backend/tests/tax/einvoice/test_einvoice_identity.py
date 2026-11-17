"""Security round, item A: the e-invoice identity of a store is the tax code the provider ACCEPTED.

Covers `registered_tax_code` in every payload and in the reconciliation, TAX_CODE_LOCKED on `PATCH /store`, the MST
format check, TAX_CODE_TAKEN (pre-check and partial unique index), the audit row, and the attack in which store B puts
the tax code of store A on its own profile.
"""
import uuid
from datetime import timedelta

import pytest
from sqlalchemy.exc import IntegrityError

from app.modules.tax.einvoice.scanner import scan_once
from tests.helpers import db_execute
from tests.tax.einvoice.einvoice_helpers import (
    FakeProvider, einvoices_of, outbox_of, register_directly, sell_one, shop_with_tax_code, utcnow,
)

BASE = "/api/v1/tax/einvoices"
STORE = "/api/v1/store"


async def _scan(session_factory, shop):
    return await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=uuid.UUID(shop["store_id"]))


async def _patch_tax_code(client, shop, value):
    return await client.patch(STORE, headers=shop["admin"], json={"tax_code": value})


# ---------------------------------------------------------------------------------------------- format check

@pytest.mark.parametrize("value", [
    "abc", "123456789", "12345678901", "0312345678-01", "0312345678-0012", "٠٣١٢٣٤٥٦٧٨",
    "03123456 78", "0312345678-", "1234567890123"])
async def test_patch_store_rejects_a_malformed_tax_code(client, shop, value):
    res = await _patch_tax_code(client, shop, value)

    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED", res.text
    assert (await db_execute("SELECT tax_code FROM stores WHERE id = :s", s=shop["store_id"]))[0][0] == shop["tax_code"]


@pytest.mark.parametrize("value, stored", [
    ("0312345678", "0312345678"), ("0312345678-001", "0312345678-001"), ("031234567890", "031234567890"),
    ("  0312345678  ", "0312345678"), ("0312345678\n", "0312345678")])
async def test_patch_store_accepts_the_three_mst_formats_and_trims(client, shop, value, stored):
    res = await _patch_tax_code(client, shop, value)

    assert res.status_code == 200, res.text
    assert (await db_execute("SELECT tax_code FROM stores WHERE id = :s", s=shop["store_id"]))[0][0] == stored


async def test_patch_store_blank_tax_code_clears_it_while_not_registered(client, shop):
    res = await _patch_tax_code(client, shop, "   ")

    assert res.status_code == 200
    assert (await db_execute("SELECT tax_code FROM stores WHERE id = :s", s=shop["store_id"]))[0][0] is None


async def test_registration_refuses_a_malformed_tax_code_already_in_the_database(client, shop, fake, use_provider):
    use_provider(fake)
    await db_execute("UPDATE stores SET tax_code = 'abc' WHERE id = :s", s=shop["store_id"])

    res = await client.post(f"{BASE}/registration", headers=shop["admin"])

    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED" and fake.calls == []


# ---------------------------------------------------------------------------------------------- registered code

async def test_registration_stores_the_normalized_code_audits_it_and_sends_it_to_the_provider(client, fake, use_provider):
    use_provider(fake)
    shop = await shop_with_tax_code(client)
    await db_execute("UPDATE stores SET tax_code = :t WHERE id = :s", t=f" {shop['tax_code']} ", s=shop["store_id"])

    res = await client.post(f"{BASE}/registration", headers=shop["admin"])

    assert res.status_code == 200 and res.json()["registration_status"] == "ACCEPTED"
    assert fake.calls[0].payload["tax_code"] == shop["tax_code"]
    row = (await db_execute("SELECT registered_tax_code FROM einvoice_provider_configs WHERE store_id = :s",
                            s=shop["store_id"]))[0]
    assert row[0] == shop["tax_code"]
    audit = await db_execute("SELECT after_data FROM audit_logs WHERE store_id = :s AND action_type = 'EINVOICE_REGISTER'",
                             s=shop["store_id"])
    assert audit[0][0]["tax_code"] == shop["tax_code"] and audit[0][0]["registration_status"] == "ACCEPTED"


async def test_rejected_registration_keeps_no_registered_code(client, shop, mock, use_provider):
    use_provider(mock.provider)
    await db_execute("UPDATE stores SET address = '' WHERE id = :s", s=shop["store_id"])

    res = await client.post(f"{BASE}/registration", headers=shop["admin"])

    assert res.json()["registration_status"] == "REJECTED"
    assert (await db_execute("SELECT registered_tax_code FROM einvoice_provider_configs WHERE store_id = :s",
                             s=shop["store_id"]))[0][0] is None


async def test_payloads_use_the_registered_code_even_if_the_store_column_is_tampered_with(client, shop, session_factory):
    await register_directly(shop["store_id"])
    await sell_one(client, shop)
    await db_execute("UPDATE stores SET tax_code = '9999999999' WHERE id = :s", s=shop["store_id"])  # bypasses PATCH

    await _scan(session_factory, shop)

    (outbox,) = await outbox_of(shop["store_id"])
    assert outbox["payload"]["store_tax_code"] == shop["tax_code"]
    assert outbox["payload"]["seller"]["tax_code"] == shop["tax_code"]


async def test_adjustment_payload_uses_the_registered_code_too(client, shop, session_factory):
    from tests.returns.return_helpers import do_return, rline
    await register_directly(shop["store_id"])
    sale = await sell_one(client, shop, quantity="2")
    await _scan(session_factory, shop)
    await db_execute("UPDATE invoice_einvoices SET status = 'ISSUED', issued_at = now(), provider_ref = 'MOCK-' || replace(gen_random_uuid()::text, '-', ''), "
                     "tax_authority_code = 'C' WHERE store_id = :s", s=shop["store_id"])
    await do_return(client, shop["staff"], sale, [rline(sale["lines"][0]["id"], "1")], shop["cash"])
    await db_execute("UPDATE stores SET tax_code = '9999999999' WHERE id = :s", s=shop["store_id"])

    await _scan(session_factory, shop)

    adjust = [o for o in await outbox_of(shop["store_id"]) if o["operation"] == "ADJUST"]
    assert len(adjust) == 1 and adjust[0]["payload"]["store_tax_code"] == shop["tax_code"]
    assert adjust[0]["payload"]["seller"]["tax_code"] == shop["tax_code"]


async def test_scanner_skips_a_store_that_is_accepted_without_a_registered_code(client, shop, session_factory):
    await register_directly(shop["store_id"])
    await db_execute("UPDATE einvoice_provider_configs SET registered_tax_code = NULL WHERE store_id = :s",
                     s=shop["store_id"])
    await sell_one(client, shop)

    result = await _scan(session_factory, shop)

    assert result.originals == 0 and await einvoices_of(shop["store_id"]) == []


async def test_reconciliation_asks_the_provider_for_the_registered_code(client, shop, fake, use_provider):
    use_provider(fake)
    await register_directly(shop["store_id"])
    await db_execute("UPDATE stores SET tax_code = '9999999999' WHERE id = :s", s=shop["store_id"])
    today = utcnow()

    res = await client.get(f"{BASE}/reconciliation", headers=shop["admin"],
                           params={"tax_year": today.year, "quarter": (today.month - 1) // 3 + 1})

    assert res.status_code == 200 and fake.listed_with == [shop["tax_code"]]


async def test_reconciliation_of_an_unregistered_store_never_calls_the_provider(client, shop, fake, use_provider):
    use_provider(fake)
    today = utcnow()

    res = await client.get(f"{BASE}/reconciliation", headers=shop["admin"],
                           params={"tax_year": today.year, "quarter": (today.month - 1) // 3 + 1})

    assert res.status_code == 200 and fake.listed_with == [] and res.json()["einvoice_total"] == 0


# ---------------------------------------------------------------------------------------------- locked

async def test_registered_store_cannot_change_or_clear_its_tax_code(client, shop):
    await register_directly(shop["store_id"])

    other = await _patch_tax_code(client, shop, "0399999999")
    cleared = await _patch_tax_code(client, shop, "")
    same = await _patch_tax_code(client, shop, f" {shop['tax_code']} ")
    unrelated = await client.patch(STORE, headers=shop["admin"], json={"name": "Tên mới của cửa hàng"})

    assert other.status_code == 409 and other.json()["code"] == "TAX_CODE_LOCKED"
    assert cleared.status_code == 409 and cleared.json()["code"] == "TAX_CODE_LOCKED"
    assert same.status_code == 200 and unrelated.status_code == 200
    assert (await db_execute("SELECT tax_code FROM stores WHERE id = :s", s=shop["store_id"]))[0][0] == shop["tax_code"]


async def test_a_rejected_registration_does_not_lock_the_tax_code(client, shop):
    await db_execute(
        "INSERT INTO einvoice_provider_configs (store_id, provider_code, config_json, registration_status) "
        "VALUES (:s, 'MOCK', '{}'::jsonb, 'REJECTED')", s=shop["store_id"])

    assert (await _patch_tax_code(client, shop, "0399999999")).status_code == 200


# ---------------------------------------------------------------------------------------------- taken

async def test_registering_a_tax_code_that_another_store_registered_is_409_and_never_reaches_the_provider(
        client, fake, use_provider):
    use_provider(fake)
    a, b = await shop_with_tax_code(client), await shop_with_tax_code(client)
    await register_directly(a["store_id"])
    await db_execute("UPDATE stores SET tax_code = :t WHERE id = :s", t=a["tax_code"], s=b["store_id"])

    res = await client.post(f"{BASE}/registration", headers=b["admin"])

    assert res.status_code == 409 and res.json()["code"] == "TAX_CODE_TAKEN" and fake.calls == []
    assert (await client.get(f"{BASE}/registration", headers=b["admin"])).json()["registration_status"] == "NONE"


async def test_unique_index_stops_two_accepted_registrations_of_one_code(client):
    a, b = await shop_with_tax_code(client), await shop_with_tax_code(client)
    await register_directly(a["store_id"])
    await db_execute("UPDATE stores SET tax_code = :t WHERE id = :s", t=a["tax_code"], s=b["store_id"])

    with pytest.raises(IntegrityError, match="uq_einvoice_provider_configs_tax_code"):
        await register_directly(b["store_id"])


async def test_concurrent_registrations_of_one_code_leave_exactly_one_winner(client, use_provider):
    import asyncio
    use_provider(FakeProvider(delay=0))
    a, b = await shop_with_tax_code(client), await shop_with_tax_code(client)
    await db_execute("UPDATE stores SET tax_code = :t WHERE id = :s", t=a["tax_code"], s=b["store_id"])

    results = await asyncio.gather(client.post(f"{BASE}/registration", headers=a["admin"]),
                                   client.post(f"{BASE}/registration", headers=b["admin"]))

    assert sorted(r.status_code for r in results) in ([200, 200], [200, 409]), [r.text for r in results]
    accepted = await db_execute("SELECT count(*) FROM einvoice_provider_configs WHERE registered_tax_code = :t "
                                "AND registration_status = 'ACCEPTED'", t=a["tax_code"])
    assert accepted[0][0] == 1
    losers = [r for r in results if r.status_code == 409]
    assert all(r.json()["code"] == "TAX_CODE_TAKEN" for r in losers)


# ---------------------------------------------------------------------------------------------- the attack

async def test_store_b_cannot_read_or_reuse_the_identity_of_store_a(client, fake, use_provider):
    """B puts A's MST on its own profile (first through PATCH, then straight in the database) and tries every door."""
    use_provider(fake)
    a, b = await shop_with_tax_code(client), await shop_with_tax_code(client)
    await register_directly(a["store_id"])
    sale_a = await sell_one(client, a)
    fake.listing = [{"provider_ref": "MOCK-A-SECRET", "total_amount": 123_456, "pos_invoice_code": "HD-CUA-A"}]
    today = utcnow()
    params = {"tax_year": today.year, "quarter": (today.month - 1) // 3 + 1}

    patched = await _patch_tax_code(client, b, a["tax_code"])                       # allowed: B is not registered
    registered = await client.post(f"{BASE}/registration", headers=b["admin"])      # but B cannot register it
    await db_execute("UPDATE stores SET tax_code = :t WHERE id = :s", t=a["tax_code"], s=b["store_id"])
    recon = await client.get(f"{BASE}/reconciliation", headers=b["admin"], params=params)
    lst = await client.get(BASE, headers=b["admin"])
    detail = await client.get(f"{BASE}/{sale_a['id']}", headers=b["admin"])

    assert patched.status_code == 200
    assert registered.status_code == 409 and registered.json()["code"] == "TAX_CODE_TAKEN"
    assert recon.status_code == 200 and fake.listed_with == []                      # the provider was never asked for A
    assert recon.json()["einvoice_total"] == 0 and recon.json()["items"] == []
    assert "MOCK-A-SECRET" not in recon.text and "HD-CUA-A" not in recon.text
    assert lst.json()["items"] == [] and detail.status_code == 404
    assert fake.calls == []


async def test_store_b_registered_under_its_own_code_keeps_it_after_a_database_tamper(client, fake, use_provider, session_factory):
    use_provider(fake)
    a, b = await shop_with_tax_code(client), await shop_with_tax_code(client)
    await register_directly(a["store_id"])
    await register_directly(b["store_id"])
    await db_execute("UPDATE stores SET tax_code = :t WHERE id = :s", t=a["tax_code"], s=b["store_id"])
    today = utcnow()

    res = await client.get(f"{BASE}/reconciliation", headers=b["admin"],
                           params={"tax_year": today.year, "quarter": (today.month - 1) // 3 + 1})

    assert res.status_code == 200 and fake.listed_with == [b["tax_code"]]
    assert utcnow() - today < timedelta(minutes=1)


# ---------------------------------------------------------------------------------------------- legacy rows, race

async def test_accepted_row_without_a_registered_code_counts_as_not_registered(client, shop, fake, use_provider):
    use_provider(fake)
    await db_execute(
        "INSERT INTO einvoice_provider_configs (store_id, provider_code, config_json, registration_status, "
        "registered_at, registration_ref) VALUES (:s, 'MOCK', '{}'::jsonb, 'ACCEPTED', now(), 'REG-OLD')",
        s=shop["store_id"])

    view = await client.get(f"{BASE}/registration", headers=shop["admin"])
    patched = await _patch_tax_code(client, shop, "0399999999")                     # not locked
    registered = await client.post(f"{BASE}/registration", headers=shop["admin"])   # registers again

    assert view.json()["registration_status"] == "NONE"
    assert patched.status_code == 200
    assert registered.status_code == 200 and len(fake.calls) == 1 and fake.calls[0].payload["tax_code"] == "0399999999"
    row = (await db_execute("SELECT registration_status, registered_tax_code FROM einvoice_provider_configs "
                            "WHERE store_id = :s", s=shop["store_id"]))[0]
    assert tuple(row) == ("ACCEPTED", "0399999999")


async def test_tax_code_edited_while_the_provider_call_is_in_flight_is_not_bound(client, shop, use_provider):
    """LOW-D: the provider accepted code X, but the store profile now says Y: roll back, 409 TAX_CODE_LOCKED."""
    class EditingProvider(FakeProvider):
        async def register(self, store_tax_code, payload):
            await db_execute("UPDATE stores SET tax_code = '0399999999' WHERE id = :s", s=shop["store_id"])
            return await super().register(store_tax_code, payload)

    use_provider(EditingProvider())

    res = await client.post(f"{BASE}/registration", headers=shop["admin"])

    assert res.status_code == 409 and res.json()["code"] == "TAX_CODE_LOCKED", res.text
    assert (await client.get(f"{BASE}/registration", headers=shop["admin"])).json()["registration_status"] == "NONE"
    audits = await db_execute("SELECT count(*) FROM audit_logs WHERE store_id = :s AND action_type = "
                              "'EINVOICE_REGISTER'", s=shop["store_id"])
    assert audits[0][0] == 0
