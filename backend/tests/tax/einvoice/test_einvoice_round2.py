"""Review round 2 for the e-invoice slice: worker fairness and locks, deferral reasons, retry throttle, reconciliation
limits, zero-value returns, adjustment amount, provider hardening, digest, lifespan fail-fast."""
import random
import types
import uuid
from datetime import timedelta

import pytest

from app.core.config import settings
from app.modules.tax.einvoice import factory, reconciliation, worker
from app.modules.tax.einvoice.provider import ProviderTransient
from app.modules.tax.einvoice.scanner import scan_once
from app.modules.tax.einvoice.worker import drain_outbox_once
from tests.helpers import db_execute
from tests.returns.return_helpers import do_return, rline
from tests.tax.einvoice.einvoice_helpers import (
    FakeProvider, einvoices_of, outbox_of, register_directly, sell_one, shop_with_tax_code, utcnow,
)

BASE = "/api/v1/tax/einvoices"


def _sid(shop) -> uuid.UUID:
    return uuid.UUID(shop["store_id"])


async def _scan(session_factory, shop):
    return await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=_sid(shop))


async def _drain(session_factory, provider, shop, now=None, **kwargs):
    return await drain_outbox_once(session_factory, provider, now=now or utcnow() + timedelta(seconds=1),
                                   batch_size=kwargs.pop("batch", 50), store_id=_sid(shop),
                                   rng=kwargs.pop("rng", random.Random(1)))


async def _queued(client, shop, session_factory, sales: int = 1, quantity: str = "1"):
    await register_directly(shop["store_id"])
    invoices = [await sell_one(client, shop, quantity=quantity) for _ in range(sales)]
    await _scan(session_factory, shop)
    return invoices[0] if sales == 1 else invoices


def _quarter_params():
    today = utcnow()
    return {"tax_year": today.year, "quarter": (today.month - 1) // 3 + 1}


# ======================================================================================================== C worker

async def test_claim_is_fair_between_stores_and_interleaved(client, session_factory, fake, monkeypatch):
    monkeypatch.setattr(worker, "PER_STORE_LIMIT", 2)
    a, b = await shop_with_tax_code(client), await shop_with_tax_code(client)
    await _queued(client, a, session_factory, sales=5)
    await _queued(client, b, session_factory, sales=2)
    await db_execute("UPDATE einvoice_outbox SET next_attempt_at = now() - interval '1 hour' WHERE store_id = :s",
                     s=a["store_id"])                                        # A's backlog is the OLDER one
    await db_execute("UPDATE einvoice_outbox SET next_attempt_at = now() + interval '1 year' "
                     "WHERE store_id NOT IN (:a, :b)", a=a["store_id"], b=b["store_id"])   # leftovers of other tests

    result = await drain_outbox_once(session_factory, fake, now=utcnow() + timedelta(seconds=1), batch_size=10)

    states = {s: sorted(o["state"] for o in await outbox_of(shop["store_id"])) for s, shop in (("a", a), ("b", b))}
    assert result.sent == 4 and states["a"] == ["DONE", "DONE", "PENDING", "PENDING", "PENDING"]
    assert states["b"] == ["DONE", "DONE"]                                   # B is not starved by A's backlog
    owners = [c.payload["seller"]["tax_code"] for c in fake.calls]
    assert owners[0] != owners[1] and set(owners) == {a["tax_code"], b["tax_code"]}   # round robin, not A A B B


async def test_claim_locks_each_job_long_enough_for_the_jobs_sent_before_it(client, shop, session_factory):
    await _queued(client, shop, session_factory, sales=3)
    now = utcnow() + timedelta(seconds=1)

    async with session_factory() as db:
        jobs, _ = await worker._claim(db, now, 10, _sid(shop))

    locks = [o["locked_until"] for o in sorted(await outbox_of(shop["store_id"]), key=lambda o: o["locked_until"])]
    assert len(jobs) == 3
    assert [(lock - now).total_seconds() for lock in locks] == [
        worker.LOCK_SECONDS + i * worker.SEND_BUDGET_SECONDS for i in range(3)]


async def test_result_is_stamped_with_the_real_time_of_the_answer_not_the_start_of_the_pass(
        client, shop, session_factory, use_provider):
    fake = FakeProvider(delay=0.3)
    await _queued(client, shop, session_factory)
    fake.will(ProviderTransient("HTTP 503"))

    class NoJitter:
        @staticmethod
        def uniform(_a, _b):
            return 0.0

    now = utcnow() + timedelta(seconds=1)
    await _drain(session_factory, fake, shop, now, rng=NoJitter())

    (outbox,) = await outbox_of(shop["store_id"])
    waited = (outbox["next_attempt_at"] - now).total_seconds()
    assert 30.25 <= waited < 32                                              # 30 s backoff + the 0.3 s the call took


async def test_adjustment_waits_with_a_reason_while_the_original_is_not_issued_and_while_it_is_failed(
        client, shop, session_factory, fake):
    sale = await _queued(client, shop, session_factory, quantity="3")
    await _drain(session_factory, fake, shop)                                # original ISSUED
    await do_return(client, shop["staff"], sale, [rline(sale["lines"][0]["id"], "1")], shop["cash"])
    await _scan(session_factory, shop)
    await db_execute("UPDATE invoice_einvoices SET status = 'FAILED', error_code = 'X', error_message = 'Sai', "
                     "first_failed_at = now() WHERE store_id = :s AND kind = 'ORIGINAL'", s=shop["store_id"])

    first = await _drain(session_factory, fake, shop, utcnow() + timedelta(seconds=5))

    adjust = [o for o in await outbox_of(shop["store_id"]) if o["operation"] == "ADJUST"][0]
    assert first.sent == 0 and first.deferred == 1 and adjust["attempt"] == 0 and adjust["state"] == "PENDING"
    assert adjust["last_error"] == worker.ORIGINAL_FAILED and fake.ops("adjust") == []
    await db_execute("UPDATE invoice_einvoices SET status = 'PENDING' WHERE store_id = :s AND kind = 'ORIGINAL'",
                     s=shop["store_id"])
    second = await _drain(session_factory, fake, shop, utcnow() + timedelta(minutes=5))
    adjust = [o for o in await outbox_of(shop["store_id"]) if o["operation"] == "ADJUST"][0]
    assert second.deferred == 1 and adjust["last_error"] == worker.WAITING_FOR_ORIGINAL


# ======================================================================================================== J retry

async def test_retry_of_a_pending_invoice_is_throttled_per_hour_and_audited_only_when_it_acts(
        client, shop, session_factory, fake, use_provider):
    use_provider(fake)
    sale = await _queued(client, shop, session_factory)
    (einvoice,) = await einvoices_of(shop["store_id"])
    await db_execute("UPDATE einvoice_outbox SET next_attempt_at = now() + interval '1 day' WHERE store_id = :s",
                     s=shop["store_id"])

    actions = [(await client.post(f"{BASE}/{einvoice['id']}/retry", headers=shop["admin"])).json()["action"]
               for _ in range(8)]

    assert actions[:6] == ["DUE_NOW"] * 6 and actions[6:] == ["NONE", "NONE"]
    audits = await db_execute("SELECT count(*) FROM audit_logs WHERE store_id = :s AND action_type = 'EINVOICE_RETRY'",
                              s=shop["store_id"])
    assert audits[0][0] == 6 and sale["id"]                                  # the two NONE answers wrote nothing


async def test_retry_of_a_pending_invoice_with_no_live_outbox_is_a_none_and_not_audited(client, shop, session_factory,
                                                                                         fake, use_provider):
    use_provider(fake)
    await _queued(client, shop, session_factory)
    (einvoice,) = await einvoices_of(shop["store_id"])
    await db_execute("UPDATE einvoice_outbox SET state = 'DEAD' WHERE store_id = :s", s=shop["store_id"])

    res = await client.post(f"{BASE}/{einvoice['id']}/retry", headers=shop["admin"])

    assert res.json()["action"] == "NONE"
    audits = await db_execute("SELECT count(*) FROM audit_logs WHERE store_id = :s AND action_type = 'EINVOICE_RETRY'",
                              s=shop["store_id"])
    assert audits[0][0] == 0


# ======================================================================================================== D reconciliation

async def test_no_transaction_is_open_while_the_provider_is_called(client, shop, use_provider):
    seen = []

    class Probe(FakeProvider):
        async def list_issued(self, store_tax_code, start, end, limit=5000):
            rows = await db_execute("SELECT count(*) FROM pg_stat_activity WHERE datname = current_database() "
                                    "AND state LIKE 'idle in transaction%'")
            seen.append(rows[0][0])
            return []

    use_provider(Probe())
    await register_directly(shop["store_id"])

    res = await client.get(f"{BASE}/reconciliation", headers=shop["admin"], params=_quarter_params())

    assert res.status_code == 200 and seen == [0]


async def test_a_cut_provider_list_says_truncated_and_does_not_claim_a_total(client, shop, fake, use_provider, monkeypatch):
    use_provider(fake)
    monkeypatch.setattr(reconciliation, "DOCUMENT_LIMIT", 3)
    await register_directly(shop["store_id"])
    fake.listing = [{"provider_ref": f"MOCK-{i}", "total_amount": 1000, "pos_invoice_code": f"X{i}"} for i in range(3)]

    body = (await client.get(f"{BASE}/reconciliation", headers=shop["admin"], params=_quarter_params())).json()

    assert body["truncated"] is True and body["einvoice_total"] is None and body["difference"] is None
    assert body["pos_revenue"] == 0 and body["item_count"] == 3


async def test_a_complete_list_is_not_truncated(client, shop, fake, use_provider, monkeypatch):
    use_provider(fake)
    monkeypatch.setattr(reconciliation, "DOCUMENT_LIMIT", 3)
    await register_directly(shop["store_id"])
    fake.listing = [{"provider_ref": f"MOCK-{i}", "total_amount": 1000, "pos_invoice_code": f"X{i}"} for i in range(2)]

    body = (await client.get(f"{BASE}/reconciliation", headers=shop["admin"], params=_quarter_params())).json()

    assert body["truncated"] is False and body["einvoice_total"] == 2000 and body["difference"] == -2000


async def test_item_limit_covers_every_kind_of_mismatch_and_keeps_the_totals_exact(
        client, shop, session_factory, fake, use_provider, monkeypatch):
    use_provider(fake)
    monkeypatch.setattr(reconciliation, "ITEM_LIMIT", 3)
    await register_directly(shop["store_id"])
    for _ in range(2):
        await sell_one(client, shop)                                         # 2 sales without an ISSUED invoice
    fake.listing = [{"provider_ref": f"MOCK-{i}", "total_amount": 500, "pos_invoice_code": f"X{i}"} for i in range(4)]

    body = (await client.get(f"{BASE}/reconciliation", headers=shop["admin"], params=_quarter_params())).json()

    assert body["item_count"] == 3 and len(body["items"]) == 3 and body["truncated"] is True
    assert body["einvoice_total"] == 2000 and body["difference"] == 200_000 - 2000   # sums are not affected by the cut


async def test_reconciliation_is_rate_limited_per_store(client, shop, fake, use_provider):
    use_provider(fake)
    await register_directly(shop["store_id"])

    codes = [(await client.get(f"{BASE}/reconciliation", headers=shop["admin"], params=_quarter_params())).status_code
             for _ in range(reconciliation.RATE_CALLS + 1)]

    assert codes == [200] * reconciliation.RATE_CALLS + [429]
    other = await shop_with_tax_code(client)
    await register_directly(other["store_id"])
    assert (await client.get(f"{BASE}/reconciliation", headers=other["admin"], params=_quarter_params())).status_code == 200


async def test_a_malformed_provider_list_is_503_not_500(client, shop, fake, use_provider):
    use_provider(fake)
    await register_directly(shop["store_id"])
    fake.listing = [{"provider_ref": "MOCK-1", "total_amount": "12"}]

    res = await client.get(f"{BASE}/reconciliation", headers=shop["admin"], params=_quarter_params())

    assert res.status_code == 503 and res.json()["code"] == "EINVOICE_PROVIDER_UNAVAILABLE"


# ======================================================================================================== zero / adjustment

async def test_a_return_with_nothing_to_adjust_is_skipped_and_never_reported_missing(
        client, shop, session_factory, fake, use_provider):
    use_provider(fake)
    sale = await _queued(client, shop, session_factory, quantity="2")
    await _drain(session_factory, fake, shop)
    ret = await do_return(client, shop["staff"], sale, [rline(sale["lines"][0]["id"], "1")], shop["cash"])
    await db_execute("UPDATE return_order_details SET amount = 0 WHERE return_order_id = :r", r=ret["id"])

    scanned = await _scan(session_factory, shop)
    body = (await client.get(f"{BASE}/reconciliation", headers=shop["admin"], params=_quarter_params())).json()

    assert scanned.adjustments == 0 and [e["kind"] for e in await einvoices_of(shop["store_id"])] == ["ORIGINAL"]
    assert [i for i in body["items"] if i["reason"] == "ADJUSTMENT_NOT_ISSUED"] == []


async def test_adjustment_total_is_minus_the_sum_of_return_lines_not_the_refund_amount(
        client, shop, session_factory, fake):
    sale = await _queued(client, shop, session_factory, quantity="3")
    await _drain(session_factory, fake, shop)
    ret = await do_return(client, shop["staff"], sale, [rline(sale["lines"][0]["id"], "1")], shop["cash"])
    await db_execute("UPDATE return_orders SET total_refund_amount = total_refund_amount - 7 WHERE id = :r", r=ret["id"])

    await _scan(session_factory, shop)

    (adjust,) = [o for o in await outbox_of(shop["store_id"]) if o["operation"] == "ADJUST"]
    payload = adjust["payload"]
    assert payload["total_amount"] == sum(line["amount"] for line in payload["lines"]) == -100_000
    assert (await einvoices_of(shop["store_id"], "ADJUSTMENT"))[0]["amount_total"] == -100_000


# ======================================================================================================== lifespan

async def test_lifespan_builds_the_provider_even_when_the_worker_is_off_and_closes_it(monkeypatch):
    from fastapi import FastAPI
    from app import server

    class Closing(FakeProvider):
        closed = False

        async def aclose(self):
            Closing.closed = True

    built = []
    monkeypatch.setattr(server, "get_provider", lambda: built.append(1) or Closing())
    monkeypatch.setattr(settings, "EINVOICE_WORKER_ENABLED", False)

    async def noop(*_args, **_kwargs):
        return None

    monkeypatch.setattr(server, "seed_tax_categories", noop)
    monkeypatch.setattr(server.settings, "POS_EXPIRY_SWEEP_ENABLED", False)
    monkeypatch.setattr(server.settings, "TAX_ALERT_ENABLED", False)
    monkeypatch.setattr(server, "engine", types.SimpleNamespace(dispose=noop))
    async with server.lifespan(FastAPI()):
        assert built == [1]
    assert Closing.closed is True


async def test_lifespan_fails_fast_on_a_bad_provider_configuration(monkeypatch):
    from fastapi import FastAPI
    from app import server

    async def noop(*_args, **_kwargs):
        return None

    monkeypatch.setattr(server, "seed_tax_categories", noop)
    monkeypatch.setattr(factory, "_built", False)
    monkeypatch.setattr(settings, "EINVOICE_PROVIDER", "MOCK")
    monkeypatch.setattr(settings, "ENVIRONMENT", "production")
    monkeypatch.setattr(settings, "EINVOICE_MOCK_API_KEY", None)
    monkeypatch.setattr(settings, "EINVOICE_WORKER_ENABLED", False)   # must fail even with the worker off
    with pytest.raises(RuntimeError, match="MOCK bị cấm"):   # ADR-M11-0002 D-0002-01: the mock never runs in production
        async with server.lifespan(FastAPI()):
            pass
    monkeypatch.setattr(factory, "_built", False)


async def test_get_provider_is_built_once(monkeypatch):
    monkeypatch.setattr(factory, "_built", False)
    monkeypatch.setattr(settings, "EINVOICE_PROVIDER", "NONE")

    assert factory.get_provider() is None and factory.get_provider() is None
    monkeypatch.setattr(factory, "_built", False)
    monkeypatch.setattr(factory, "_cached", None)

