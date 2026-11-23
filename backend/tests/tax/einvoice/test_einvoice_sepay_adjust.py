"""S10f: adjustment of an issued SePay invoice by a return (ADR-M11-0002 3.4, 4.5, 8.1 row S10f).

Real PostgreSQL, real `SepayEinvoiceProvider`, `FakeSepay`. One test per point of the row: the ADJUST body (original reference,
`decrease`, amount signs), both returns of one invoice issued, an original of the mock is never adjusted through SePay,
`INVALID_ORIGIN_INVOICE` -> FAILED with advice, the adjust check path survives from the stored `tracking_path`, and
`ERROR_NOTICE` is refused for SePay without touching the invoice."""
from __future__ import annotations

import uuid
from datetime import timedelta

from app.modules.tax.einvoice.scanner import scan_once
from tests.helpers import db_execute
from tests.returns.return_helpers import do_return, rline
from tests.tax.einvoice.einvoice_helpers import (
    einvoices_of, outbox_of, register_directly, register_sepay, sell_one, utcnow,
)
from tests.tax.einvoice.sepay_fake import error_body, json_response
from tests.tax.einvoice.test_einvoice_sepay_worker import (  # noqa: F401  (`world` is a fixture)
    connect, drain, outbox_rows, queue, world,
)


async def scan(session_factory, shop):
    return await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=uuid.UUID(shop["store_id"]))


async def issue_original(world, shop) -> str:
    """Send the original, let SePay finish it, poll once: the original becomes ISSUED. Returns its reference code."""
    sent = utcnow() + timedelta(seconds=1)
    await drain(world, shop, sent)
    (reference,) = [r for r, d in world.fake.documents.items() if d.operation == "create"]
    world.fake.succeed(reference)
    (row,) = await outbox_rows(shop)
    await drain(world, shop, row["next_attempt_at"] + timedelta(seconds=1))
    return reference


def adjusts(world) -> list:
    return [s for s in world.fake.seen if s.method == "POST" and s.path == "/v1/invoices/adjust"]


async def finish_adjusts(world, shop) -> None:
    """SePay finishes every adjust document; the worker polls once more."""
    for reference, doc in world.fake.documents.items():
        if doc.operation == "adjust":
            world.fake.succeed(reference)
    rows = [r for r in await outbox_rows(shop) if r["state"] == "POLLING"]
    await drain(world, shop, max(r["next_attempt_at"] for r in rows) + timedelta(seconds=1))


async def test_return_sends_a_decrease_adjustment_pointing_at_the_original(client, shop, session_factory, world):
    await connect(shop, session_factory, world.fake)
    invoice = await sell_one(client, shop, quantity="3")
    await scan(session_factory, shop)
    original_reference = await issue_original(world, shop)
    ret = await do_return(client, shop["staff"], invoice, [rline(invoice["lines"][0]["id"], "1")], shop["cash"])
    assert (await scan(session_factory, shop)).adjustments == 1

    await drain(world, shop, utcnow() + timedelta(hours=1))
    (sent,) = adjusts(world)
    body = sent.json
    assert body["original_invoice_reference_code"] == original_reference
    assert body["adjustment_type"] == "decrease" and "payment_method" not in body
    assert body["total_amount"] == ret["total_refund_amount"] > 0          # amounts go positive, the type gives the direction
    assert all(item["before_discount_and_tax_amount"] >= 0 for item in body["items"])
    assert body["reference_code"] != original_reference

    adjust_outbox = next(r for r in await outbox_rows(shop) if r["state"] == "POLLING")
    # the check goes to the path SePay returned for the adjust (the fake uses `check-adjust`), taken from the stored path
    assert adjust_outbox["tracking_path"] == f"/v1/invoices/check-adjust/check/{adjust_outbox['tracking_code']}"
    await finish_adjusts(world, shop)
    assert f"/v1/invoices/check-adjust/check/{adjust_outbox['tracking_code']}" in world.fake.paths("GET")
    adjustment = next(e for e in await einvoices_of(shop["store_id"]) if e["kind"] == "ADJUSTMENT")
    original = next(e for e in await einvoices_of(shop["store_id"]) if e["kind"] == "ORIGINAL")
    assert adjustment["status"] == "ISSUED" and original["status"] == "ISSUED"


async def test_two_returns_of_one_invoice_both_issue(client, shop, session_factory, world):
    await connect(shop, session_factory, world.fake)
    invoice = await sell_one(client, shop, quantity="3")
    await scan(session_factory, shop)
    original_reference = await issue_original(world, shop)
    first = await do_return(client, shop["staff"], invoice, [rline(invoice["lines"][0]["id"], "1")], shop["cash"])
    second = await do_return(client, shop["staff"], invoice, [rline(invoice["lines"][0]["id"], "1")], shop["cash"])
    assert (await scan(session_factory, shop)).adjustments == 2

    await drain(world, shop, utcnow() + timedelta(hours=1))
    await finish_adjusts(world, shop)

    sent = adjusts(world)
    assert len(sent) == 2 and {s.json["original_invoice_reference_code"] for s in sent} == {original_reference}
    assert len({s.json["reference_code"] for s in sent}) == 2
    adjustments = [e for e in await einvoices_of(shop["store_id"]) if e["kind"] == "ADJUSTMENT"]
    assert {str(e["return_order_id"]) for e in adjustments} == {first["id"], second["id"]}
    assert [e["status"] for e in adjustments] == ["ISSUED", "ISSUED"]
    assert all(r["state"] == "DONE" for r in await outbox_rows(shop))


async def test_an_original_of_the_mock_is_never_adjusted_through_sepay(client, shop, session_factory, world):
    await register_directly(shop["store_id"])               # the sale is issued through the mock
    invoice = await sell_one(client, shop, quantity="2")
    await scan(session_factory, shop)
    await do_return(client, shop["staff"], invoice, [rline(invoice["lines"][0]["id"], "1")], shop["cash"])
    await db_execute("DELETE FROM einvoice_provider_configs WHERE store_id = :s", s=shop["store_id"])
    await connect(shop, session_factory, world.fake)         # the store moves to SePay afterwards

    result = await scan(session_factory, shop)

    assert result.adjustments == 0
    assert [e["kind"] for e in await einvoices_of(shop["store_id"])] == ["ORIGINAL"]
    assert adjusts(world) == []


async def test_invalid_origin_invoice_fails_the_adjustment_with_advice(client, shop, session_factory, world):
    await connect(shop, session_factory, world.fake)
    invoice = await sell_one(client, shop, quantity="2")
    await scan(session_factory, shop)
    await issue_original(world, shop)
    await do_return(client, shop["staff"], invoice, [rline(invoice["lines"][0]["id"], "1")], shop["cash"])
    await scan(session_factory, shop)
    world.fake.script.append(json_response(422, error_body("INVALID_ORIGIN_INVOICE", "Original invoice not found")))

    await drain(world, shop, utcnow() + timedelta(hours=1))

    adjustment = next(e for e in await einvoices_of(shop["store_id"]) if e["kind"] == "ADJUSTMENT")
    row = next(o for o in await outbox_of(shop["store_id"]) if o["operation"] == "ADJUST")
    assert adjustment["status"] == "FAILED" and adjustment["error_code"] == "INVALID_ORIGIN_INVOICE"
    assert "hóa đơn gốc" in adjustment["error_message"] and "my.sepay.vn" in adjustment["error_message"]
    assert row["state"] == "DEAD"
    assert next(e for e in await einvoices_of(shop["store_id"]) if e["kind"] == "ORIGINAL")["status"] == "ISSUED"


async def test_error_notice_is_refused_for_sepay_and_the_invoice_is_untouched(client, shop, session_factory, world):
    await connect(shop, session_factory, world.fake)
    await sell_one(client, shop)
    await scan(session_factory, shop)
    await issue_original(world, shop)
    (original,) = await einvoices_of(shop["store_id"])
    await db_execute(
        "INSERT INTO einvoice_outbox (id, store_id, einvoice_id, operation, payload, state, attempt, next_attempt_at) "
        "VALUES (:o, :s, :e, 'ERROR_NOTICE', '{\"reason\": \"x\"}'::jsonb, 'PENDING', 0, now())",
        o=str(uuid.uuid4()), s=shop["store_id"], e=original["id"])
    seen_before = len(world.fake.seen)

    await drain(world, shop, utcnow() + timedelta(minutes=5))

    (after,) = await einvoices_of(shop["store_id"])
    notice = next(o for o in await outbox_of(shop["store_id"]) if o["operation"] == "ERROR_NOTICE")
    assert after["status"] == "ISSUED" and after["error_code"] is None and notice["state"] == "DEAD"
    assert "EINVOICE_OPERATION_UNSUPPORTED" in notice["last_error"]
    assert len(world.fake.seen) == seen_before                 # nothing was sent to SePay
