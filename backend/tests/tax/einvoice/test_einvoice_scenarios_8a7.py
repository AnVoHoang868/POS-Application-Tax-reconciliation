"""Spec 8A.7 scenarios 1 to 5, end to end: real POS sales and returns, scanner, worker, HttpEinvoiceProvider and the
real einvoice-mock app (in-process). Time is injected into the worker; the POS flow never waits for the provider."""
import uuid
from datetime import timedelta

from app.modules.tax.einvoice.scanner import scan_once
from app.modules.tax.einvoice.worker import drain_outbox_once
from app.modules.tax.engine.periods import quarter_of
from app.services.ledger import vn_date
from tests.returns.return_helpers import do_return, rline
from tests.tax.declaration_helpers import PERCENT
from tests.tax.einvoice.einvoice_helpers import einvoices_of, outbox_of, register_directly, sell_one, utcnow

BASE = "/api/v1/tax/einvoices"


async def _registered_with_mock(client, shop, mock, use_provider):
    use_provider(mock.provider)
    res = await client.post(f"{BASE}/registration", headers=shop["admin"])
    assert res.status_code == 200 and res.json()["registration_status"] == "ACCEPTED", res.text


async def _run(session_factory, mock, shop, now=None):
    """One scan + one drain pass of the shop (worker cycle without the sleeping loop)."""
    store = uuid.UUID(shop["store_id"])
    now = now or utcnow() + timedelta(seconds=1)
    await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=store)
    return await drain_outbox_once(session_factory, mock.provider, now=now, batch_size=50, store_id=store)


async def test_1_provider_down_keeps_selling_then_recovers_without_duplicates(client, shop, session_factory, mock, use_provider):
    await _registered_with_mock(client, shop, mock, use_provider)
    await mock.faults(error_rate=1.0)

    invoice = await sell_one(client, shop)                      # POS sale is 201 (asserted inside) while the provider is down
    for hours in (1, 2, 3):
        await _run(session_factory, mock, shop, utcnow() + timedelta(hours=hours))

    (pending,) = await einvoices_of(shop["store_id"])
    (outbox,) = await outbox_of(shop["store_id"])
    assert invoice["status"] == "COMPLETED" and pending["status"] == "PENDING" and pending["provider_ref"] is None
    assert outbox["state"] == "PENDING" and outbox["attempt"] == 3 and await mock.invoices() == []

    await mock.faults()                                         # failure switched off
    await _run(session_factory, mock, shop, utcnow() + timedelta(days=1))

    (issued,) = await einvoices_of(shop["store_id"])
    docs = await mock.invoices()
    assert issued["status"] == "ISSUED" and issued["tax_authority_code"].startswith("MOCK-")
    assert len(docs) == 1 and docs[0]["provider_ref"] == issued["provider_ref"]
    assert docs[0]["pos_invoice_id"] == invoice["id"] and docs[0]["total_amount"] == invoice["payment_amount"]


async def test_2_return_of_an_issued_invoice_issues_a_negative_adjustment(client, shop, session_factory, mock, use_provider):
    await _registered_with_mock(client, shop, mock, use_provider)
    invoice = await sell_one(client, shop, quantity="3")
    await _run(session_factory, mock, shop)
    ret = await do_return(client, shop["staff"], invoice, [rline(invoice["lines"][0]["id"], "1")], shop["cash"])

    await _run(session_factory, mock, shop, utcnow() + timedelta(minutes=2))

    original, adjustment = await einvoices_of(shop["store_id"])
    docs = {d["provider_ref"]: d for d in await mock.invoices()}
    assert original["status"] == "ISSUED" and adjustment["status"] == "ISSUED" and adjustment["kind"] == "ADJUSTMENT"
    assert adjustment["amount_total"] == -ret["total_refund_amount"] < 0
    assert docs[adjustment["provider_ref"]]["total_amount"] == -ret["total_refund_amount"]
    assert docs[adjustment["provider_ref"]]["original_ref"] == original["provider_ref"]
    assert docs[original["provider_ref"]]["status"] == "ADJUSTED"           # the mock marks it; the POS row stays ISSUED
    listing = (await client.get(BASE, headers=shop["admin"], params={"kind": "ORIGINAL"})).json()["items"]
    assert listing[0]["status"] == "ISSUED" and listing[0]["needs_adjustment"] is False


async def test_3_tax_system_down_then_recovery_drains_the_queue_without_loss_or_duplicates(
        client, shop, session_factory, mock, use_provider):
    await _registered_with_mock(client, shop, mock, use_provider)
    await mock.faults(tax_system_down=True, tax_system_scope="Cục Thuế", expected_recovery_at="2026-11-17T09:00:00Z")
    invoices = [await sell_one(client, shop) for _ in range(3)]
    await _run(session_factory, mock, shop)
    await _run(session_factory, mock, shop, utcnow() + timedelta(hours=1))
    assert {e["status"] for e in await einvoices_of(shop["store_id"])} == {"PENDING"} and await mock.invoices() == []
    assert all("TAX_SYSTEM_DOWN" in (o["last_error"] or "") or o["last_error"] for o in await outbox_of(shop["store_id"]))

    await mock.faults()                                         # the tax system is back
    result = await _run(session_factory, mock, shop, utcnow() + timedelta(days=1))

    docs = await mock.invoices()
    assert result.done == 3 and {e["status"] for e in await einvoices_of(shop["store_id"])} == {"ISSUED"}
    assert sorted(d["pos_invoice_id"] for d in docs) == sorted(i["id"] for i in invoices)   # none lost, none twice
    assert sorted(d["number"] for d in docs) == [1, 2, 3]


async def test_4_reconciliation_reports_the_missing_invoice(client, shop, session_factory, mock, use_provider):
    await _registered_with_mock(client, shop, mock, use_provider)
    issued = await sell_one(client, shop)
    await _run(session_factory, mock, shop)
    await mock.faults(error_rate=1.0)
    missing = await sell_one(client, shop)                      # this one never reaches the provider
    await _run(session_factory, mock, shop, utcnow() + timedelta(hours=1))
    await mock.faults()
    today = vn_date(utcnow())
    params = {"tax_year": today.year, "quarter": quarter_of(today)}

    res = await client.get(f"{BASE}/reconciliation", headers=shop["admin"], params=params)

    body = res.json()
    assert res.status_code == 200
    assert body["pos_revenue"] == issued["payment_amount"] + missing["payment_amount"]
    assert body["einvoice_total"] == issued["payment_amount"] and body["difference"] == missing["payment_amount"]
    assert [(i["reason"], i["invoice_id"], i["pos_amount"]) for i in body["items"]] == [
        ("NOT_ISSUED", missing["id"], missing["payment_amount"])]

    await _run(session_factory, mock, shop, utcnow() + timedelta(days=1))   # recovered: queue drains
    fixed = (await client.get(f"{BASE}/reconciliation", headers=shop["admin"], params=params)).json()
    assert fixed["difference"] == 0 and fixed["items"] == [] and fixed["einvoice_total"] == fixed["pos_revenue"]


async def test_4c_sales_before_the_registration_are_counted_but_left_out_of_the_comparison(client, shop, session_factory, mock, use_provider):
    res = await client.put("/api/v1/tax/profiles/2026", headers=shop["admin"],
                           json={**PERCENT, "prior_year_revenue": 2_000_000_000})
    assert res.status_code == 200, res.text
    old = await sell_one(client, shop)                          # sold before the store registered: no e-invoice is due
    await _registered_with_mock(client, shop, mock, use_provider)
    current = await sell_one(client, shop)
    await _run(session_factory, mock, shop)
    today = vn_date(utcnow())

    body = (await client.get(f"{BASE}/reconciliation", headers=shop["admin"],
                             params={"tax_year": today.year, "quarter": quarter_of(today)})).json()
    missing = (await client.get(f"{BASE}/missing", headers=shop["admin"])).json()

    assert body["pos_revenue"] == current["payment_amount"] and body["difference"] == 0 and body["items"] == []
    assert body["registered_since"] is not None
    assert missing["count"] == 0 and missing["items"] == []
    assert missing["before_registration_count"] == 1 and missing["registered_since"] is not None
    assert old["payment_amount"] > 0


async def test_4b_reconciliation_nets_returns_and_flags_provider_only_documents(client, shop, session_factory, mock, use_provider):
    await _registered_with_mock(client, shop, mock, use_provider)
    invoice = await sell_one(client, shop, quantity="3")
    await _run(session_factory, mock, shop)
    ret = await do_return(client, shop["staff"], invoice, [rline(invoice["lines"][0]["id"], "1")], shop["cash"])
    await _run(session_factory, mock, shop, utcnow() + timedelta(minutes=2))
    stray = await mock.provider.issue({
        "store_tax_code": shop["tax_code"], "kind": "ORIGINAL", "pos_invoice_id": str(uuid.uuid4()),
        "pos_invoice_code": "NGOAI-POS", "sold_at": utcnow().isoformat(),
        "seller": {"name": "Hộ kinh doanh Test", "address": "1 Lê Lợi, Hà Nội", "tax_code": shop["tax_code"]},
        "lines": [{"line_no": 1, "name": "Bán ngoài POS", "unit": "cái", "quantity": "1.000", "unit_price": 5_000,
                   "amount": 5_000}], "total_amount": 5_000}, uuid.uuid4())
    today = vn_date(utcnow())

    body = (await client.get(f"{BASE}/reconciliation", headers=shop["admin"],
                             params={"tax_year": today.year, "quarter": quarter_of(today)})).json()

    assert body["pos_revenue"] == invoice["payment_amount"] - ret["total_refund_amount"]
    assert body["difference"] == -5_000
    assert [(i["reason"], i["provider_ref"], i["provider_amount"]) for i in body["items"]] == [
        ("PROVIDER_ONLY", stray.provider_ref, 5_000)]


async def test_5_store_not_registered_gets_no_record_and_is_listed_as_missing(client, shop, session_factory, mock, use_provider):
    use_provider(mock.provider)
    res = await client.put("/api/v1/tax/profiles/2026", headers=shop["admin"],
                           json={**PERCENT, "prior_year_revenue": 2_000_000_000})
    assert res.status_code == 200, res.text
    invoice = await sell_one(client, shop)

    result = await _run(session_factory, mock, shop)

    missing = (await client.get(f"{BASE}/missing", headers=shop["admin"])).json()
    assert result.sent == 0 and await einvoices_of(shop["store_id"]) == [] and await mock.invoices() == []
    assert [(i["invoice_id"], i["reason"]) for i in missing["items"]] == [(invoice["id"], "NO_EINVOICE")]
    assert missing["einvoice_status"] == "REQUIRED_PENDING_REGISTRATION"


async def test_5b_provider_rejects_a_store_it_does_not_know_so_it_fails_without_retrying(
        client, shop, session_factory, mock, use_provider):
    use_provider(mock.provider)
    await register_directly(shop["store_id"])                   # the POS thinks it is registered; the mock does not
    await sell_one(client, shop)

    await _run(session_factory, mock, shop)
    again = await _run(session_factory, mock, shop, utcnow() + timedelta(days=1))

    (failed,), (outbox,) = await einvoices_of(shop["store_id"]), await outbox_of(shop["store_id"])
    assert failed["status"] == "FAILED" and failed["error_code"] == "STORE_NOT_REGISTERED"
    assert outbox["state"] == "DEAD" and outbox["attempt"] == 1 and again.sent == 0
    listing = (await client.get(BASE, headers=shop["admin"])).json()["items"][0]
    assert listing["error_message"] and listing["warning"] == "EINVOICE_MISSING"      # the app can show the error
