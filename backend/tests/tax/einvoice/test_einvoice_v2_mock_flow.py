"""`einvoice.v2` end to end on real POS data: scanner payload (voucher, payment method, SKU), and the real einvoice-mock
reached through `MockEinvoiceAdapter` (the frozen mock client is not changed). Also: the scanner stamps the provider code
on the e-invoice, and an inconsistent invoice is skipped without blocking the others."""
import uuid
from datetime import timedelta

from app.modules.tax.einvoice.mock_adapter import MockEinvoiceAdapter
from app.modules.tax.einvoice.scanner import scan_once
from app.modules.tax.einvoice.worker import drain_outbox_once
from tests.helpers import db_execute
from tests.returns.return_helpers import item, make_product, pay, sell
from tests.tax.einvoice.einvoice_helpers import (
    einvoice_columns, einvoices_of, outbox_of, register_directly, register_sepay, sell_one, utcnow,
)

BASE = "/api/v1/tax/einvoices"


async def _voucher(client, shop, code="GIAM10"):
    res = await client.post("/api/v1/vouchers", headers=shop["admin"], json={
        "code": code, "name": "Giảm", "discount_type": "PERCENT", "discount_value": 10,
        "start_date": "2026-01-01T00:00:00+00:00", "end_date": "2099-01-01T00:00:00+00:00"})
    assert res.status_code == 201, res.text


async def _scan(session_factory, shop):
    return await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=uuid.UUID(shop["store_id"]))


async def test_payload_lists_the_sku_the_payment_method_and_the_voucher_apart(client, shop, session_factory):
    await register_directly(shop["store_id"])
    await _voucher(client, shop)
    product = await make_product(client, shop["admin"], price=100_000, stock="20")
    invoice = await sell(client, shop["staff"], [item(product, "3")], [pay("CASH", shop["cash"], 270_000)],
                         voucher_code="GIAM10")
    await _scan(session_factory, shop)

    payload = (await outbox_of(shop["store_id"]))[0]["payload"]

    line = payload["lines"][0]
    assert line["item_code"] == product["sku"] and line["line_type"] == "GOODS" and line["gross_amount"] == 300_000
    assert line["invoice_discount_share"] == 30_000 and line["discount_amount"] == 0
    assert payload["payment_methods"] == ["CASH"] and payload["payment_method"] == "TM"
    assert payload["invoice_discounts"] == [{"type": "VOUCHER", "amount": 30_000}]
    assert payload["total_amount"] == invoice["payment_amount"] == 270_000 and payload["sold_at"]
    assert "store_tax_code" not in payload and payload["buyer"] is None and payload["late_reason"] is None


async def test_the_scanner_stamps_the_provider_code_of_the_store(client, shop, session_factory):
    await register_sepay(shop["store_id"])
    await sell_one(client, shop)
    await _scan(session_factory, shop)

    (row,) = await einvoice_columns(shop["store_id"])

    assert row["provider_code"] == "SEPAY"


async def test_an_inconsistent_invoice_is_recorded_failed_and_the_others_are_still_queued(client, shop, session_factory):
    await register_directly(shop["store_id"])
    broken = await sell_one(client, shop)
    good = await sell_one(client, shop)
    await db_execute("UPDATE invoice_details SET discount_amount = 5000 WHERE invoice_id = :i", i=broken["id"])

    result = await _scan(session_factory, shop)

    rows = await einvoices_of(shop["store_id"])
    queued = [str(e["invoice_id"]) for e in rows if e["status"] == "PENDING"]
    assert (result.originals, result.unbuildable) == (1, 1) and queued == [good["id"]]
    (failed,) = [e for e in rows if e["status"] == "FAILED"]            # recorded (S10e): never queued, never rescanned
    assert str(failed["invoice_id"]) == broken["id"] and failed["error_code"] == "EINVOICE_PAYLOAD_INVALID"


async def test_mock_issues_a_voucher_sale_through_the_adapter_with_matching_totals(client, shop, session_factory, mock,
                                                                                   use_provider):
    use_provider(mock.provider)
    res = await client.post(f"{BASE}/registration", headers=shop["admin"])
    assert res.status_code == 200 and res.json()["registration_status"] == "ACCEPTED", res.text
    issuing = (await db_execute("SELECT issuing_since, registered_at FROM einvoice_provider_configs "
                                "WHERE store_id = :s", s=shop["store_id"]))[0]
    assert issuing[0] is not None and issuing[0] == issuing[1]          # the mock registration records both moments
    await _voucher(client, shop)
    product = await make_product(client, shop["admin"], price=100_000, stock="20")
    invoice = await sell(client, shop["staff"], [item(product, "3")], [pay("CASH", shop["cash"], 270_000)],
                         voucher_code="GIAM10")
    store = uuid.UUID(shop["store_id"])
    await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=store)

    result = await drain_outbox_once(session_factory, MockEinvoiceAdapter(mock.provider),
                                     now=utcnow() + timedelta(seconds=1), batch_size=50, store_id=store)

    (issued,) = await einvoices_of(shop["store_id"])
    (doc,) = await mock.invoices()
    assert result.done == 1 and issued["status"] == "ISSUED" and issued["tax_authority_code"].startswith("MOCK-")
    assert doc["pos_invoice_id"] == invoice["id"] and doc["total_amount"] == 270_000
    assert (await einvoice_columns(shop["store_id"]))[0]["provider_code"] == "MOCK"
