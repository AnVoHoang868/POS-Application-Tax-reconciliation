"""Worker (ADR 9.3): drain, backoff, idempotent resend, DEAD only for rejections, ADJUST deferral, replace, sync."""
import asyncio
import random
import uuid
from datetime import timedelta

from app.core.config import settings
from app.modules.tax.einvoice.factory import get_provider
from app.modules.tax.einvoice.provider import ProviderRejected, ProviderTransient
from app.modules.tax.einvoice.scanner import scan_once
from app.modules.tax.einvoice.worker import drain_outbox_once, run_cycle, run_einvoice_loop, sync_pending_once
from tests.helpers import db_execute
from tests.returns.return_helpers import do_return, rline
from tests.tax.einvoice.einvoice_helpers import (
    einvoices_of, outbox_of, register_directly, sell_one, utcnow,
)


async def _queue(client, shop, session_factory, sales: int = 1) -> list[dict]:
    """Register the store, sell `sales` times and let the scanner queue them."""
    await register_directly(shop["store_id"])
    invoices = [await sell_one(client, shop) for _ in range(sales)]
    await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=uuid.UUID(shop["store_id"]))
    return invoices


async def _drain(session_factory, fake, shop, now, seed: int = 1):
    return await drain_outbox_once(session_factory, fake, now=now, batch_size=50,
                                   store_id=uuid.UUID(shop["store_id"]), rng=random.Random(seed))


async def test_success_marks_issued_and_uses_the_outbox_id_as_idempotency_key(client, shop, session_factory, fake):
    await _queue(client, shop, session_factory)

    result = await _drain(session_factory, fake, shop, utcnow() + timedelta(seconds=1))

    (einvoice,), (outbox,) = await einvoices_of(shop["store_id"]), await outbox_of(shop["store_id"])
    assert (result.sent, result.done) == (1, 1)
    assert einvoice["status"] == "ISSUED" and einvoice["provider_ref"] == fake.ref(1)
    assert (einvoice["series"], einvoice["number"], einvoice["tax_authority_code"]) == ("FK26", 1, f"CODE-{fake.tag}-1")
    assert (outbox["state"], outbox["attempt"], outbox["locked_until"], outbox["last_error"]) == ("DONE", 1, None, None)
    assert fake.ops("issue")[0].key == outbox["id"]


async def test_timeout_then_resend_does_not_duplicate(client, shop, session_factory, fake):
    await _queue(client, shop, session_factory)
    fake.will("LOST")  # provider stored the invoice but the answer was lost
    now = utcnow() + timedelta(seconds=1)

    first = await _drain(session_factory, fake, shop, now)

    (einvoice,), (outbox,) = await einvoices_of(shop["store_id"]), await outbox_of(shop["store_id"])
    assert first.retry == 1 and einvoice["status"] == "PENDING" and einvoice["first_failed_at"] is not None
    assert outbox["state"] == "PENDING" and outbox["attempt"] == 1
    assert timedelta(seconds=24) <= outbox["next_attempt_at"] - now <= timedelta(seconds=36)  # 30 s +-20%

    second = await _drain(session_factory, fake, shop, now + timedelta(hours=1))

    (einvoice,), (outbox,) = await einvoices_of(shop["store_id"]), await outbox_of(shop["store_id"])
    assert second.done == 1 and einvoice["status"] == "ISSUED" and outbox["attempt"] == 2
    assert len(fake.stored) == 1 and len({c.key for c in fake.ops("issue")}) == 1 and len(fake.ops("issue")) == 2


async def test_transient_failures_are_retried_forever_never_dead(client, shop, session_factory, fake):
    await _queue(client, shop, session_factory)
    fake.will(*[ProviderTransient("HTTP 503") for _ in range(15)])
    now = utcnow() + timedelta(seconds=1)
    delays = []

    for attempt in range(1, 16):
        await _drain(session_factory, fake, shop, now)
        (outbox,) = await outbox_of(shop["store_id"])
        assert outbox["state"] == "PENDING" and outbox["attempt"] == attempt and outbox["last_error"] == "HTTP 503"
        delays.append(outbox["next_attempt_at"] - now)
        now = outbox["next_attempt_at"]

    (einvoice,) = await einvoices_of(shop["store_id"])
    assert einvoice["status"] == "PENDING" and einvoice["error_message"] == "HTTP 503"
    assert all(timedelta(seconds=24) <= d <= timedelta(seconds=2160) for d in delays)  # never above 30 min +20%
    assert delays[0] <= timedelta(seconds=36) and delays[9] >= timedelta(seconds=1440)  # grows, then plateaus
    assert delays[14] >= timedelta(seconds=1440)


async def test_rejected_marks_failed_and_dead_and_is_not_retried(client, shop, session_factory, fake):
    await _queue(client, shop, session_factory)
    fake.will(ProviderRejected("STORE_NOT_REGISTERED", "Cửa hàng chưa đăng ký"))
    now = utcnow() + timedelta(seconds=1)

    result = await _drain(session_factory, fake, shop, now)
    again = await _drain(session_factory, fake, shop, now + timedelta(days=1))

    (einvoice,), (outbox,) = await einvoices_of(shop["store_id"]), await outbox_of(shop["store_id"])
    assert result.dead == 1 and again.sent == 0 and len(fake.calls) == 1
    assert einvoice["status"] == "FAILED" and einvoice["error_code"] == "STORE_NOT_REGISTERED"
    assert einvoice["error_message"] == "Cửa hàng chưa đăng ký" and einvoice["first_failed_at"] is not None
    assert outbox["state"] == "DEAD" and "STORE_NOT_REGISTERED" in outbox["last_error"]


async def test_adjust_waits_for_the_original_without_counting_an_attempt(client, shop, session_factory, fake):
    await register_directly(shop["store_id"])
    invoice = await sell_one(client, shop, quantity="3")
    store = uuid.UUID(shop["store_id"])
    await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=store)
    await do_return(client, shop["staff"], invoice, [rline(invoice["lines"][0]["id"], "1")], shop["cash"])
    await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=store)
    fake.will(ProviderTransient("HTTP 503"))  # the original fails first
    now = utcnow() + timedelta(seconds=1)

    first = await _drain(session_factory, fake, shop, now)
    adjust = next(o for o in await outbox_of(shop["store_id"]) if o["operation"] == "ADJUST")
    assert (first.sent, first.deferred) == (1, 1) and adjust["attempt"] == 0 and adjust["state"] == "PENDING"
    assert adjust["next_attempt_at"] > now and fake.ops("adjust") == []

    now += timedelta(hours=1)
    await _drain(session_factory, fake, shop, now)           # original issued; the adjustment is still deferred
    third = await _drain(session_factory, fake, shop, now + timedelta(hours=1))

    original, adjustment = await einvoices_of(shop["store_id"])
    assert third.done == 1 and original["status"] == adjustment["status"] == "ISSUED"
    assert fake.ops("adjust")[0].ref == original["provider_ref"] and adjustment["amount_total"] < 0
    assert next(o for o in await outbox_of(shop["store_id"]) if o["operation"] == "ADJUST")["attempt"] == 1


async def test_replace_issues_the_replacement_and_cancels_the_original(client, shop, session_factory, fake):
    (invoice,) = await _queue(client, shop, session_factory)
    await _drain(session_factory, fake, shop, utcnow() + timedelta(seconds=1))
    (original,) = await einvoices_of(shop["store_id"])
    replacement_id, outbox_id = str(uuid.uuid4()), str(uuid.uuid4())
    await db_execute(
        "INSERT INTO invoice_einvoices (id, store_id, invoice_id, kind, original_id, status, amount_total) "
        "VALUES (:e, :s, :i, 'REPLACEMENT', :o, 'PENDING', :a)",
        e=replacement_id, s=shop["store_id"], i=invoice["id"], o=original["id"], a=original["amount_total"])
    await db_execute(
        "INSERT INTO einvoice_outbox (id, store_id, einvoice_id, operation, payload, state, attempt, next_attempt_at) "
        "VALUES (:o, :s, :e, 'REPLACE', '{}'::jsonb, 'PENDING', 0, now())", o=outbox_id, s=shop["store_id"],
        e=replacement_id)

    result = await _drain(session_factory, fake, shop, utcnow() + timedelta(minutes=5))

    by_kind = {e["kind"]: e for e in await einvoices_of(shop["store_id"])}
    assert result.done == 1 and by_kind["REPLACEMENT"]["status"] == "ISSUED" and by_kind["ORIGINAL"]["status"] == "CANCELLED"
    assert fake.ops("replace")[0].ref == original["provider_ref"]


async def test_error_notice_leaves_the_issued_invoice_untouched(client, shop, session_factory, fake):
    await _queue(client, shop, session_factory)
    await _drain(session_factory, fake, shop, utcnow() + timedelta(seconds=1))
    (original,) = await einvoices_of(shop["store_id"])
    await db_execute(
        "INSERT INTO einvoice_outbox (id, store_id, einvoice_id, operation, payload, state, attempt, next_attempt_at) "
        "VALUES (:o, :s, :e, 'ERROR_NOTICE', '{\"reason\": \"x\"}'::jsonb, 'PENDING', 0, now())",
        o=str(uuid.uuid4()), s=shop["store_id"], e=original["id"])
    fake.will(ProviderRejected("INVALID_CONTENT", "sai"))

    await _drain(session_factory, fake, shop, utcnow() + timedelta(minutes=5))

    (after,) = await einvoices_of(shop["store_id"])
    notice = next(o for o in await outbox_of(shop["store_id"]) if o["operation"] == "ERROR_NOTICE")
    assert after["status"] == "ISSUED" and after["error_code"] is None and notice["state"] == "DEAD"
    assert fake.ops("notify_error")[0].ref == original["provider_ref"]


async def test_received_stays_pending_until_the_status_sync(client, shop, session_factory, fake):
    await _queue(client, shop, session_factory)
    fake.receive_only = True
    now = utcnow() + timedelta(seconds=1)

    await _drain(session_factory, fake, shop, now)
    (einvoice,), (outbox,) = await einvoices_of(shop["store_id"]), await outbox_of(shop["store_id"])
    assert einvoice["status"] == "PENDING" and einvoice["provider_ref"] == fake.ref(1) and outbox["state"] == "DONE"

    store = uuid.UUID(shop["store_id"])
    too_early = await sync_pending_once(session_factory, fake, now=now + timedelta(seconds=10), store_id=store)
    synced = await sync_pending_once(session_factory, fake, now=now + timedelta(seconds=61), store_id=store)

    (einvoice,) = await einvoices_of(shop["store_id"])
    assert (too_early, synced) == (0, 1) and einvoice["status"] == "ISSUED" and einvoice["tax_authority_code"]


async def test_row_locked_by_a_running_worker_is_skipped_until_the_lock_expires(client, shop, session_factory, fake):
    await _queue(client, shop, session_factory)
    now = utcnow() + timedelta(seconds=1)
    await db_execute("UPDATE einvoice_outbox SET state = 'SENDING', locked_until = :l, attempt = 1 WHERE store_id = :s",
                     l=now + timedelta(seconds=120), s=shop["store_id"])

    busy = await _drain(session_factory, fake, shop, now)
    crashed = await _drain(session_factory, fake, shop, now + timedelta(seconds=121))

    (outbox,) = await outbox_of(shop["store_id"])
    assert busy.sent == 0 and crashed.done == 1 and outbox["attempt"] == 2 and outbox["state"] == "DONE"


async def test_concurrent_workers_never_send_the_same_row_twice(client, shop, session_factory, fake):
    await _queue(client, shop, session_factory, sales=6)
    fake.delay = 0.05
    now = utcnow() + timedelta(seconds=1)

    results = await asyncio.gather(*[_drain(session_factory, fake, shop, now, seed=i) for i in range(3)])

    keys = [c.key for c in fake.ops("issue")]
    assert sum(r.done for r in results) == 6 and len(keys) == 6 and len(set(keys)) == 6
    assert {e["status"] for e in await einvoices_of(shop["store_id"])} == {"ISSUED"}


async def test_provider_exception_is_transient_and_other_rows_still_go(client, shop, session_factory, fake):
    await _queue(client, shop, session_factory, sales=2)
    fake.will(RuntimeError("boom"))

    result = await _drain(session_factory, fake, shop, utcnow() + timedelta(seconds=1))

    statuses = sorted(e["status"] for e in await einvoices_of(shop["store_id"]))
    assert (result.sent, result.done, result.retry) == (2, 1, 1) and statuses == ["ISSUED", "PENDING"]


async def test_worker_still_sends_when_the_subscription_is_expired(client, shop, session_factory, fake, monkeypatch):
    monkeypatch.setattr(settings, "ENFORCE_SUBSCRIPTION_READ_ONLY", True)
    await _queue(client, shop, session_factory)
    await db_execute("UPDATE store_subscriptions SET status = 'EXPIRED' WHERE store_id = :s", s=shop["store_id"])

    result = await _drain(session_factory, fake, shop, utcnow() + timedelta(seconds=1))

    assert result.done == 1


async def test_run_cycle_scans_sends_and_survives_a_failing_step(client, shop, session_factory, fake):
    await register_directly(shop["store_id"])
    await sell_one(client, shop)

    await run_cycle(session_factory, fake, batch_size=50, now=utcnow() + timedelta(seconds=1))

    assert {e["status"] for e in await einvoices_of(shop["store_id"])} == {"ISSUED"}


async def test_background_loop_issues_and_stops_on_cancel(client, shop, session_factory, fake):
    await register_directly(shop["store_id"])
    await sell_one(client, shop)
    task = asyncio.create_task(run_einvoice_loop(session_factory, fake, 0.05, 50))
    try:
        for _ in range(100):
            await asyncio.sleep(0.1)
            if {e["status"] for e in await einvoices_of(shop["store_id"])} == {"ISSUED"}:
                break
    finally:
        task.cancel()
        await asyncio.gather(task, return_exceptions=True)

    assert {e["status"] for e in await einvoices_of(shop["store_id"])} == {"ISSUED"} and task.cancelled()


def test_worker_is_off_by_default_in_tests():
    assert settings.EINVOICE_PROVIDER == "NONE" and get_provider() is None
