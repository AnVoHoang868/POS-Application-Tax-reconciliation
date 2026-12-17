"""Scanner (ADR 9.2, D-07): who gets an e-invoice record, amounts, outbox, idempotent re-scan, VAT-reduction flag."""
import re
import uuid
from datetime import timedelta
from pathlib import Path

from app.core.ids import new_uuid7
from app.modules.tax.einvoice.scanner import scan_once
from tests.helpers import db_execute
from tests.returns.return_helpers import do_return, item, make_product, pay, rline, sell
from tests.tax.einvoice.einvoice_helpers import (
    einvoices_of, outbox_of, register_directly, sell_one, shop_with_tax_code, utcnow,
)

PRODUCTS = "/api/v1/products"


async def _scan(session_factory, shop, now=None):
    return await scan_once(session_factory, now=now or utcnow(), batch_size=50, store_id=uuid.UUID(shop["store_id"]))


async def test_registered_store_gets_original_and_outbox_for_a_completed_sale(client, shop, session_factory):
    await register_directly(shop["store_id"])
    invoice = await sell_one(client, shop, quantity="2")
    now = utcnow()

    result = await _scan(session_factory, shop, now)

    (einvoice,) = await einvoices_of(shop["store_id"])
    (outbox,) = await outbox_of(shop["store_id"])
    assert (result.originals, result.adjustments) == (1, 0)
    assert einvoice["kind"] == "ORIGINAL" and einvoice["status"] == "PENDING"
    assert str(einvoice["invoice_id"]) == invoice["id"] and einvoice["amount_total"] == invoice["payment_amount"]
    assert einvoice["original_id"] is None and einvoice["vat_reduction_noted"] is False
    assert (outbox["operation"], outbox["state"], outbox["attempt"]) == ("ISSUE", "PENDING", 0)
    assert outbox["next_attempt_at"] == now and outbox["einvoice_id"] == einvoice["id"]


async def test_payload_follows_the_provider_contract_and_totals_the_payment_even_with_a_voucher(client, shop, session_factory):
    await register_directly(shop["store_id"])
    product = await make_product(client, shop["admin"], price=100_000, stock="20")
    res = await client.post("/api/v1/vouchers", headers=shop["admin"], json={
        "code": "GIAM10", "name": "Giảm", "discount_type": "PERCENT", "discount_value": 10,
        "start_date": "2026-01-01T00:00:00+00:00", "end_date": "2099-01-01T00:00:00+00:00"})
    assert res.status_code == 201, res.text
    invoice = await sell(client, shop["staff"], [item(product, "3")], [pay("CASH", shop["cash"], 270_000)],
                         voucher_code="GIAM10")
    assert invoice["discount_amount"] == 30_000

    await _scan(session_factory, shop)

    payload = (await outbox_of(shop["store_id"]))[0]["payload"]
    assert payload["schema"] == "einvoice.v2" and payload["kind"] == "ORIGINAL"
    assert payload["pos_invoice_id"] == invoice["id"] and payload["pos_invoice_code"] == invoice["invoice_code"]
    assert payload["seller"] == {"name": "Hộ kinh doanh Test", "address": "1 Lê Lợi, Hà Nội",
                                 "tax_code": shop["tax_code"]}
    # einvoice.v2: lines are BEFORE the invoice-level discounts; lines - discounts = total = payment (ADR-0002 4.2)
    assert payload["total_amount"] == invoice["payment_amount"] == 270_000
    assert payload["invoice_discounts"] == [{"type": "VOUCHER", "amount": 30_000}]
    assert (sum(line["amount"] for line in payload["lines"]) - sum(d["amount"] for d in payload["invoice_discounts"])
            == payload["total_amount"])
    assert payload["lines"][0]["quantity"] == "3.000" and payload["lines"][0]["vat_reduced"] is False


async def test_rescan_never_duplicates(client, shop, session_factory):
    await register_directly(shop["store_id"])
    await sell_one(client, shop)

    first = await _scan(session_factory, shop)
    second = await _scan(session_factory, shop)

    assert (first.originals, second.originals) == (1, 0)
    assert len(await einvoices_of(shop["store_id"])) == 1 and len(await outbox_of(shop["store_id"])) == 1


async def test_store_that_is_not_registered_gets_no_record(client, shop, session_factory):
    await sell_one(client, shop)

    result = await _scan(session_factory, shop)

    assert (result.originals, result.adjustments) == (0, 0) and await einvoices_of(shop["store_id"]) == []


async def test_rejected_registration_creates_nothing(client, shop, session_factory):
    await db_execute("INSERT INTO einvoice_provider_configs (store_id, provider_code, config_json, "
                     "registration_status) VALUES (:s, 'MOCK', '{}'::jsonb, 'REJECTED')", s=shop["store_id"])
    await sell_one(client, shop)

    assert (await _scan(session_factory, shop)).originals == 0


async def test_sale_completed_before_registration_is_ignored(client, shop, session_factory):
    old = await sell_one(client, shop)
    await db_execute("UPDATE invoices SET completed_at = :t WHERE id = :i", t=utcnow().replace(year=2026, month=1),
                     i=old["id"])
    await register_directly(shop["store_id"])
    new = await sell_one(client, shop)

    await _scan(session_factory, shop)

    assert [str(e["invoice_id"]) for e in await einvoices_of(shop["store_id"])] == [new["id"]]


async def test_pending_payment_invoice_is_not_scanned(client, shop, session_factory):
    await register_directly(shop["store_id"])
    product = await make_product(client, shop["admin"], price=50_000, stock="5")
    pending = await sell(client, shop["staff"], [item(product)], [pay("VIETQR", shop["bank"], 50_000)])
    assert pending["status"] == "PENDING_PAYMENT"

    assert (await _scan(session_factory, shop)).originals == 0


async def test_return_makes_a_negative_adjustment_linked_to_the_original(client, shop, session_factory):
    await register_directly(shop["store_id"])
    invoice = await sell_one(client, shop, quantity="3")
    await _scan(session_factory, shop)
    ret = await do_return(client, shop["staff"], invoice, [rline(invoice["lines"][0]["id"], "1")], shop["cash"])

    result = await _scan(session_factory, shop)

    original, adjustment = await einvoices_of(shop["store_id"])
    assert result.adjustments == 1 and adjustment["kind"] == "ADJUSTMENT"
    assert adjustment["original_id"] == original["id"] and str(adjustment["return_order_id"]) == ret["id"]
    assert str(adjustment["invoice_id"]) == invoice["id"] and adjustment["amount_total"] == -ret["total_refund_amount"]
    outbox = {o["operation"]: o for o in await outbox_of(shop["store_id"])}
    assert outbox["ADJUST"]["payload"]["total_amount"] == -ret["total_refund_amount"]
    assert outbox["ADJUST"]["payload"]["pos_return_id"] == ret["id"]
    assert (await _scan(session_factory, shop)).adjustments == 0  # one adjustment per return


async def test_return_of_a_replaced_invoice_is_not_adjusted(client, shop, session_factory):
    """SePay does not adjust a replacement and the replaced original is cancelled, so no adjustment is queued; the
    return stays in the reconciliation as ADJUSTMENT_NOT_ISSUED for a person to settle."""
    await register_directly(shop["store_id"])
    invoice = await sell_one(client, shop, quantity="3")
    await _scan(session_factory, shop)
    (original,) = await einvoices_of(shop["store_id"])
    await db_execute(
        "INSERT INTO invoice_einvoices (id, store_id, invoice_id, kind, original_id, status, amount_total, "
        "vat_reduction_noted, provider_code) VALUES (:id, :s, :inv, 'REPLACEMENT', :o, 'PENDING', :amt, false, :prov)",
        id=new_uuid7(), s=shop["store_id"], inv=invoice["id"], o=original["id"], amt=original["amount_total"],
        prov="MOCK")
    await do_return(client, shop["staff"], invoice, [rline(invoice["lines"][0]["id"], "1")], shop["cash"])

    result = await _scan(session_factory, shop)

    assert result.adjustments == 0
    assert [e["kind"] for e in await einvoices_of(shop["store_id"])].count("ADJUSTMENT") == 0


async def test_return_of_an_invoice_without_original_is_not_adjusted(client, shop, session_factory):
    invoice = await sell_one(client, shop, quantity="2")  # sold before registration
    await do_return(client, shop["staff"], invoice, [rline(invoice["lines"][0]["id"], "1")], shop["cash"])
    await register_directly(shop["store_id"], utcnow() + timedelta(hours=1))

    await _scan(session_factory, shop)

    assert await einvoices_of(shop["store_id"]) == []


async def test_vat_reduction_noted_only_when_profile_enabled_and_line_eligible(client, shop, session_factory):
    await register_directly(shop["store_id"])
    eligible = await make_product(client, shop["admin"], price=100_000, stock="20")
    res = await client.patch(f"{PRODUCTS}/{eligible['id']}", headers=shop["admin"],
                             json={"vat_reduction_status": "ELIGIBLE"})
    assert res.status_code == 200, res.text
    plain = await make_product(client, shop["admin"], price=100_000, stock="20")
    year = utcnow().year
    off = await sell_one(client, shop, eligible)
    await _scan(session_factory, shop)                                 # no profile row yet: reduction is off
    await db_execute("INSERT INTO tax_profiles (id, store_id, tax_year, pit_method, method_source, provisional_mode, "
                     "vat_reduction_enabled, pit_reduction_enabled) VALUES (:i, :s, :y, 'REVENUE_PERCENT', 'CHOSEN', "
                     "'INDUSTRY_RATE_ON_REVENUE', true, true)", i=str(uuid.uuid4()), s=shop["store_id"], y=year)
    on = await sell_one(client, shop, eligible)
    not_eligible = await sell_one(client, shop, plain)

    await _scan(session_factory, shop)

    by_invoice = {str(e["invoice_id"]): e for e in await einvoices_of(shop["store_id"])}
    assert by_invoice[off["id"]]["vat_reduction_noted"] is False
    assert by_invoice[on["id"]]["vat_reduction_noted"] is True
    assert by_invoice[not_eligible["id"]]["vat_reduction_noted"] is False
    payloads = {o["payload"]["pos_invoice_id"]: o["payload"] for o in await outbox_of(shop["store_id"])}
    assert "20%" in payloads[on["id"]]["vat_reduction_note"] and payloads[on["id"]]["lines"][0]["vat_reduced"] is True
    assert payloads[off["id"]]["vat_reduction_note"] is None


async def test_scan_is_isolated_per_store(client, session_factory):
    a, b = await shop_with_tax_code(client), await shop_with_tax_code(client)
    await register_directly(a["store_id"])
    await register_directly(b["store_id"])
    await sell_one(client, a)

    await _scan(session_factory, a)

    assert len(await einvoices_of(a["store_id"])) == 1 and await einvoices_of(b["store_id"]) == []


def test_pos_modules_do_not_import_m11():
    """D-07: selling never depends on the tax module or on any HTTP client."""
    root = Path(__file__).resolve().parents[3] / "app" / "modules"
    offenders = []
    for package in ("pos", "returns"):
        for path in (root / package).rglob("*.py"):
            text = path.read_text(encoding="utf-8")
            if re.search(r"modules\.tax|einvoice|import httpx|from httpx", text):
                offenders.append(path.name)
    assert offenders == []
