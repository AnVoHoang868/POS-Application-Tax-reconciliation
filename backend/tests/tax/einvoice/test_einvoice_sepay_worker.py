"""S10e: the worker with the REAL `SepayEinvoiceProvider` over `FakeSepay` (ADR-M11-0002 3.4-3.7, 8.1 row S10e).

Real PostgreSQL, real provider, fake SePay (httpx.MockTransport). Time is injected into `drain_outbox_once`,
`resolve_unknown_once` and `refresh_accounts_once`; nothing sleeps. One test per scenario of the S10e row:
 (1) lost answer, resend, 409, lookup -> ISSUED, SePay holds ONE invoice      (2) Pending 3 times, then Success (+ fast path)
 (3) Failed "chưa xác nhận" -> UNKNOWN, never resent, `resolve_unknown_once`   (4) more than 2 h -> UNKNOWN
 (5) quota -> the store is suspended, its documents stay PENDING, another store still sends, refresh resumes
 (6) retry after FAILED asks SePay first (RECOVERED / REQUEUED / 503)           (7) midnight: issued_date and notes
 plus: sales stay 201 while SePay is down, the check path survives a restart, the scanner is not starved by an invoice
 that cannot be built, and a seeded random run (200 scenarios) that never lets SePay hold two live invoices of one sale."""
from __future__ import annotations

import random
import re
import uuid
from collections import deque
from datetime import datetime, timedelta, timezone

import httpx
import pytest
import pytest_asyncio

from app.modules.tax.einvoice import secrets, setup, suspension
from app.modules.tax.einvoice.provider import ProviderTransient
from app.modules.tax.einvoice.scanner import scan_once
from app.modules.tax.einvoice.secrets import SecretValue, SepayCredentials
from app.modules.tax.einvoice.sepay.client import SepayClient
from app.modules.tax.einvoice.sepay.provider import SepayEinvoiceProvider, safe_tracking_path
from app.modules.tax.einvoice.worker import (
    RESOLVE_INTERVAL, RESOLVE_WINDOW, drain_outbox_once, resolve_unknown_once,
)
from tests.helpers import db_execute
from tests.tax.einvoice.einvoice_helpers import (
    einvoice_columns, outbox_polling_columns, register_sepay, sell_one, shop_with_tax_code, utcnow,
)
from tests.tax.einvoice.sepay_fake import (
    BASE, CLIENT_ID, CLIENT_SECRET, UNKNOWN_MESSAGE, FakeSepay, error_body, json_response,
)

BASE_URL = "/api/v1/tax/einvoices"
QUOTA_MESSAGE = "Tài khoản đã hết hạn ngạch hóa đơn"


async def no_sleep(_seconds: float) -> None:
    return None


class World:
    """One FakeSepay, one real provider (rebuildable: `restart` drops everything the provider remembers in memory)."""

    def __init__(self, session_factory, fake: FakeSepay | None = None, transport=None, loader=None):
        self.session_factory, self.loader = session_factory, loader
        self.fake = fake or FakeSepay()
        self.transport = transport or self.fake.transport()
        self.provider = self._build()
        self.providers = [self.provider]

    def _build(self) -> SepayEinvoiceProvider:
        loader = self.loader or secrets.credentials_loader(self.session_factory)
        client = SepayClient(BASE, loader, transport=self.transport, max_rps=100_000)
        return SepayEinvoiceProvider(client)

    def restart(self) -> SepayEinvoiceProvider:
        self.provider = self._build()
        self.providers.append(self.provider)
        return self.provider

    async def close(self) -> None:
        for provider in self.providers:
            await provider.aclose()


@pytest_asyncio.fixture
async def world(session_factory):
    instance = World(session_factory)
    yield instance
    await instance.close()


async def connect(shop, session_factory, fake: FakeSepay) -> str:
    """The store is registered with SePay (ACCEPTED, account/template/series) and holds the fake's credentials. The fake
    knows the store's account, so a refresh of the account sees it active, approved and with quota."""
    await register_sepay(shop["store_id"])
    account_id = (await db_execute("SELECT provider_account_id FROM einvoice_provider_configs WHERE store_id = :s",
                                   s=shop["store_id"]))[0][0]
    async with session_factory() as db:
        await secrets.save_credentials(db, uuid.UUID(shop["store_id"]), CLIENT_ID, CLIENT_SECRET)
        await db.commit()
    fake.accounts.append({"id": account_id, "provider": "MATBAO", "active": True,
                          "templates": [{"template_code": "2", "invoice_series": "C26TSE", "invoice_label": "Mẫu 2"}]})
    fake.usage.update({"quota_remaining": 50, "tax_authority_approved_date": "2020-01-05"})
    return account_id


async def queue(client, shop, session_factory, *, sales: int = 1) -> None:
    for _ in range(sales):
        await sell_one(client, shop)
    await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=uuid.UUID(shop["store_id"]))


async def drain(world: World, shop, now, *, fast_checks: int = 0, sleep=no_sleep, seed: int = 1):
    return await drain_outbox_once(world.session_factory, world.provider, now=now, batch_size=50,
                                   store_id=uuid.UUID(shop["store_id"]), rng=random.Random(seed), sleep=sleep,
                                   fast_checks=fast_checks)


async def outbox_rows(shop) -> list[dict]:
    rows = await db_execute(
        "SELECT id, state, attempt, tracking_code, tracking_path, submitted_at, next_attempt_at, last_error, "
        "unknown_since FROM einvoice_outbox WHERE store_id = :s ORDER BY created_at, id", s=shop["store_id"])
    keys = ("id", "state", "attempt", "tracking_code", "tracking_path", "submitted_at", "next_attempt_at", "last_error",
            "unknown_since")
    return [dict(zip(keys, r)) for r in rows]


async def suspended_reason(shop) -> str | None:
    return (await db_execute("SELECT suspended_reason FROM einvoice_provider_configs WHERE store_id = :s",
                             s=shop["store_id"]))[0][0]


def creates(fake: FakeSepay) -> list:
    return [s for s in fake.seen if s.method == "POST" and s.path == "/v1/invoices/create"]


def only_reference(fake: FakeSepay) -> str:
    (reference,) = fake.documents
    return reference


def failed_check(message: str) -> httpx.Response:
    return json_response(200, {"success": True, "data": {"status": "Failed", "message": message}})


# ---------------------------------------------------------------------------------------- (1) lost answer, 409, lookup

async def test_lost_answer_then_resend_gets_409_then_lookup_and_sepay_holds_one_invoice(client, shop, session_factory, world):
    await connect(shop, session_factory, world.fake)
    await queue(client, shop, session_factory)
    world.fake.script.append("LOST")            # SePay stores the invoice, the answer never arrives
    sent = utcnow() + timedelta(seconds=1)

    first = await drain(world, shop, sent)
    reference = only_reference(world.fake)
    world.fake.succeed(reference)               # SePay finishes while we know nothing
    second = await drain(world, shop, sent + timedelta(hours=1))

    (einvoice,), (row,) = await einvoice_columns(shop["store_id"]), await outbox_rows(shop)
    assert first.retry == 1 and second.done == 1
    assert len(creates(world.fake)) == 2           # sent twice, same reference
    assert {s.json["reference_code"] for s in creates(world.fake)} == {reference} == {str(row["id"])}
    assert len(world.fake.documents) == 1 and world.fake.created[reference] == 1     # SePay holds ONE invoice
    assert einvoice["status"] == "ISSUED" and einvoice["provider_ref"] == reference and einvoice["tax_authority_code"] is None
    assert (row["state"], row["attempt"]) == ("DONE", 2)
    assert any(path.endswith(f"/v1/invoices/{reference}") for path in world.fake.paths("GET"))   # the lookup


async def test_lost_answer_then_resend_finding_it_still_pending_polls_and_ends_issued(client, shop, session_factory, world):
    await connect(shop, session_factory, world.fake)
    await queue(client, shop, session_factory)
    world.fake.script.append("LOST")
    sent = utcnow() + timedelta(seconds=1)
    await drain(world, shop, sent)

    again = await drain(world, shop, sent + timedelta(hours=1))        # 409, lookup: still processing

    (row,) = await outbox_rows(shop)
    assert again.polling == 1 and row["state"] == "POLLING" and row["tracking_code"].startswith("trk-")
    world.fake.succeed(only_reference(world.fake))
    done = await drain(world, shop, row["next_attempt_at"] + timedelta(seconds=1))

    assert done.done == 1 and (await einvoice_columns(shop["store_id"]))[0]["status"] == "ISSUED"
    assert len(world.fake.documents) == 1 and len(creates(world.fake)) == 2


# ---------------------------------------------------------------------------------------- (2) Pending, then Success

async def test_pending_three_times_then_success_on_the_schedule(client, shop, session_factory, world):
    await connect(shop, session_factory, world.fake)
    await queue(client, shop, session_factory)
    sent = utcnow() + timedelta(seconds=1)
    assert (await drain(world, shop, sent)).polling == 1
    (row,) = await outbox_rows(shop)
    submitted = row["submitted_at"]
    assert row["next_attempt_at"] - submitted == timedelta(seconds=3) and row["attempt"] == 1

    for elapsed, delay in ((4, 3), (40, 10), (200, 30)):                 # three Pending answers
        at = submitted + timedelta(seconds=elapsed)
        assert (await drain(world, shop, at)).polling == 1
        (row,) = await outbox_rows(shop)
        assert timedelta(seconds=delay) <= row["next_attempt_at"] - at < timedelta(seconds=delay + 5)
    assert world.fake.paths("GET").count(f"/v1/invoices/create/check/{row['tracking_code']}") == 3

    world.fake.succeed(only_reference(world.fake))
    done = await drain(world, shop, submitted + timedelta(seconds=400))

    (einvoice,), (row,) = await einvoice_columns(shop["store_id"]), await outbox_rows(shop)
    assert done.done == 1 and einvoice["status"] == "ISSUED" and (row["state"], row["attempt"]) == ("DONE", 1)
    assert einvoice["provider_total_amount"] == 100_000 and einvoice["tracking_code"] == row["tracking_code"]
    assert len(creates(world.fake)) == 1                                  # polling never resends


async def test_the_fast_path_asks_again_right_after_sending(client, shop, session_factory, world):
    await connect(shop, session_factory, world.fake)
    await db_execute("UPDATE einvoice_provider_configs SET config_json = '{\"tax_code_check\": {\"status\": \"VERIFIED\"}}'::jsonb WHERE store_id = :s", s=shop["store_id"])   # these tests count provider calls: the MST check has its own tests
    await queue(client, shop, session_factory, sales=2)
    waits: list[float] = []

    async def sleep(seconds: float) -> None:       # the second round: SePay has finished meanwhile
        waits.append(seconds)
        if len(waits) == 2:
            for reference in list(world.fake.documents):
                world.fake.succeed(reference)

    result = await drain(world, shop, utcnow() + timedelta(seconds=1), fast_checks=2, sleep=sleep)

    rows = await outbox_rows(shop)
    assert result.sent == 2 and result.done == 2 and result.polling == 0
    assert waits == [2.5, 2.5]                                             # two rounds for the whole batch, not per document
    assert [r["state"] for r in rows] == ["DONE", "DONE"] and {r["attempt"] for r in rows} == {1}
    assert {e["status"] for e in await einvoice_columns(shop["store_id"])} == {"ISSUED"}
    assert len(world.fake.paths("GET")) == 4                              # 2 documents x 2 rounds, no more


async def test_the_fast_path_stops_after_its_rounds_and_leaves_the_row_polling(client, shop, session_factory, world):
    await connect(shop, session_factory, world.fake)
    await queue(client, shop, session_factory)

    result = await drain(world, shop, utcnow() + timedelta(seconds=1), fast_checks=2)

    (row,) = await outbox_rows(shop)
    assert result.polling == 1 and row["state"] == "POLLING" and len(world.fake.paths("GET")) == 2
    assert (await einvoice_columns(shop["store_id"]))[0]["status"] == "PENDING"


async def test_the_fast_path_is_off_by_default_and_for_providers_that_answer_at_once(client, shop, session_factory, world):
    await connect(shop, session_factory, world.fake)
    await queue(client, shop, session_factory)

    await drain(world, shop, utcnow() + timedelta(seconds=1))

    assert world.fake.paths("GET") == []


# ---------------------------------------------------------------------------------------- (3) UNKNOWN

async def _unknown(world, client, shop, session_factory):
    """One document accepted, then SePay says it cannot confirm: UNKNOWN. Returns the time of that answer."""
    await connect(shop, session_factory, world.fake)
    await queue(client, shop, session_factory)
    assert (await drain(world, shop, utcnow() + timedelta(seconds=1))).polling == 1
    (row,) = await outbox_rows(shop)
    world.fake.fail(only_reference(world.fake), UNKNOWN_MESSAGE)
    at = row["submitted_at"] + timedelta(seconds=5)
    assert (await drain(world, shop, at)).unknown == 1
    return at


async def test_failed_with_the_not_confirmed_wording_is_unknown_and_never_resent(client, shop, session_factory, world):
    at = await _unknown(world, client, shop, session_factory)

    (row,), (einvoice,) = await outbox_rows(shop), await einvoice_columns(shop["store_id"])
    assert row["state"] == "UNKNOWN" and row["unknown_since"] is not None
    assert row["next_attempt_at"] - row["unknown_since"] == RESOLVE_INTERVAL
    assert einvoice["status"] == "PENDING" and einvoice["error_code"] == "OUTCOME_UNKNOWN"
    for later in (timedelta(minutes=5), timedelta(days=1), timedelta(days=30)):
        assert (await drain(world, shop, at + later)).sent == 0           # the worker never takes an UNKNOWN row
    assert len(creates(world.fake)) == 1
    einvoice_id = (await db_execute("SELECT id FROM invoice_einvoices WHERE store_id = :s", s=shop["store_id"]))[0][0]
    retry = await client.post(f"{BASE_URL}/{einvoice_id}/retry", headers=shop["admin"])
    assert retry.status_code == 409 and retry.json()["code"] == "EINVOICE_OUTCOME_UNKNOWN"
    assert len(creates(world.fake)) == 1 and len(await outbox_rows(shop)) == 1


async def test_resolve_finds_the_invoice_at_sepay_and_turns_it_issued(client, shop, session_factory, world):
    at = await _unknown(world, client, shop, session_factory)
    reads = len(world.fake.seen)

    assert await resolve_unknown_once(session_factory, world.provider, now=at + timedelta(minutes=10)) == 0
    assert len(world.fake.seen) == reads                                   # not due yet: no call at all

    still = at + RESOLVE_INTERVAL + timedelta(seconds=1)                   # SePay still "processing": stays UNKNOWN
    assert await resolve_unknown_once(session_factory, world.provider, now=still, store_id=uuid.UUID(shop["store_id"])) == 0
    (row,) = await outbox_rows(shop)
    assert row["state"] == "UNKNOWN" and "vẫn đang xử lý" in row["last_error"]
    assert row["next_attempt_at"] == still + RESOLVE_INTERVAL

    world.fake.succeed(only_reference(world.fake))                         # SePay had issued it after all
    found = await resolve_unknown_once(session_factory, world.provider, now=row["next_attempt_at"],
                                       store_id=uuid.UUID(shop["store_id"]))

    (einvoice,), (row,) = await einvoice_columns(shop["store_id"]), await outbox_rows(shop)
    assert found == 1 and einvoice["status"] == "ISSUED" and einvoice["error_code"] is None
    assert einvoice["provider_ref"] == str(row["id"]) and row["state"] == "DONE"
    assert len(creates(world.fake)) == 1 and len(world.fake.documents) == 1


async def test_resolve_does_not_resend_when_sepay_has_no_such_invoice_and_stops_after_72_hours(client, shop, session_factory,
                                                                                               world):
    at = await _unknown(world, client, shop, session_factory)
    world.fake.documents.clear()                                           # SePay answers 404 for the reference
    store = uuid.UUID(shop["store_id"])

    later = at + RESOLVE_INTERVAL + timedelta(seconds=1)
    assert await resolve_unknown_once(session_factory, world.provider, now=later, store_id=store) == 0

    (row,) = await outbox_rows(shop)
    assert row["state"] == "UNKNOWN" and "không tìm thấy" in row["last_error"] and len(creates(world.fake)) == 1
    reads = len(world.fake.seen)
    past_window = row["unknown_since"] + RESOLVE_WINDOW + timedelta(minutes=1)
    assert await resolve_unknown_once(session_factory, world.provider, now=past_window, store_id=store) == 0
    assert len(world.fake.seen) == reads                                   # after 72 h nothing is looked up any more
    assert (await outbox_rows(shop))[0]["state"] == "UNKNOWN" and len(creates(world.fake)) == 1


async def test_a_poll_that_sepay_answers_with_an_unknown_wording_that_has_chua_xac_nhan_is_unknown(client, shop,
                                                                                                    session_factory, world):
    await connect(shop, session_factory, world.fake)
    await queue(client, shop, session_factory)
    await drain(world, shop, utcnow() + timedelta(seconds=1))
    (row,) = await outbox_rows(shop)
    world.fake.fail(only_reference(world.fake), "Kết quả chưa xác nhận do nhà cung cấp bận")   # new wording, same marker

    await drain(world, shop, row["submitted_at"] + timedelta(seconds=5))

    assert (await outbox_rows(shop))[0]["state"] == "UNKNOWN" and len(creates(world.fake)) == 1


# ---------------------------------------------------------------------------------------- (4) more than 2 hours

async def test_more_than_two_hours_pending_is_unknown_and_not_resent(client, shop, session_factory, world):
    await connect(shop, session_factory, world.fake)
    await queue(client, shop, session_factory)
    await drain(world, shop, utcnow() + timedelta(seconds=1))
    (row,) = await outbox_rows(shop)

    assert (await drain(world, shop, row["submitted_at"] + timedelta(hours=1, minutes=59))).unknown == 0
    late = await drain(world, shop, row["submitted_at"] + timedelta(hours=2, minutes=5))

    (row,), (einvoice,) = await outbox_rows(shop), await einvoice_columns(shop["store_id"])
    assert late.unknown == 1 and row["state"] == "UNKNOWN" and "Quá thời gian" in row["last_error"]
    assert einvoice["status"] == "PENDING" and einvoice["error_code"] == "OUTCOME_UNKNOWN"
    assert len(creates(world.fake)) == 1


# ---------------------------------------------------------------------------------------- (5) quota -> suspension

async def test_quota_suspends_the_store_keeps_its_documents_pending_and_another_store_still_sends(client, shop,
                                                                                              session_factory, world):
    other = await shop_with_tax_code(client)
    await connect(shop, session_factory, world.fake)
    await connect(other, session_factory, world.fake)
    await queue(client, shop, session_factory, sales=3)
    await queue(client, other, session_factory)
    world.fake.script.append(json_response(500, error_body("QUOTA_HAS_BEEN_USERD_UP", QUOTA_MESSAGE)))
    now = utcnow() + timedelta(seconds=1)

    blocked = await drain(world, shop, now)
    healthy = await drain(world, other, now)

    rows = await outbox_rows(shop)
    assert blocked.blocked == 3 and len(creates(world.fake)) == 2           # one call for the blocked store, one for the other
    assert [(r["state"], r["attempt"]) for r in rows] == [("PENDING", 0)] * 3
    assert {e["status"] for e in await einvoice_columns(shop["store_id"])} == {"PENDING"}
    assert await suspended_reason(shop) == "QUOTA_EXHAUSTED" and await suspended_reason(other) is None
    assert healthy.polling == 1 and (await outbox_rows(other))[0]["state"] == "POLLING"
    again = await drain(world, shop, now + timedelta(hours=1))               # suspended: nothing is claimed
    assert again.sent == 0 and len(creates(world.fake)) == 2


async def test_the_refresh_ends_the_suspension_and_the_same_documents_go_out(client, shop, session_factory, world):
    await connect(shop, session_factory, world.fake)
    await queue(client, shop, session_factory, sales=2)
    store = uuid.UUID(shop["store_id"])
    world.fake.script.append(json_response(500, error_body("QUOTA_HAS_BEEN_USERD_UP", QUOTA_MESSAGE)))
    now = utcnow() + timedelta(seconds=1)
    await drain(world, shop, now)
    assert await suspended_reason(shop) == "QUOTA_EXHAUSTED"

    world.fake.usage["quota_remaining"] = 0                                  # still no quota: stays suspended
    assert await setup.refresh_accounts_once(session_factory, world.provider, now=now, store_id=store) == 0
    assert await suspended_reason(shop) == "QUOTA_EXHAUSTED"
    world.fake.usage["quota_remaining"] = 40                                 # the household bought a package
    assert await setup.refresh_accounts_once(session_factory, world.provider, now=now, store_id=store) == 1
    assert await suspended_reason(shop) is None

    result = await drain(world, shop, now + timedelta(minutes=2))

    assert result.polling == 2 and len(world.fake.documents) == 2
    assert [r["attempt"] for r in await outbox_rows(shop)] == [1, 1]           # the blocked attempt was not counted


async def test_a_failed_check_that_names_the_quota_requeues_with_a_new_reference_after_a_lookup(client, shop,
                                                                                                 session_factory, world):
    await connect(shop, session_factory, world.fake)
    await queue(client, shop, session_factory)
    store = uuid.UUID(shop["store_id"])
    await drain(world, shop, utcnow() + timedelta(seconds=1))
    (old,) = await outbox_rows(shop)
    old_reference = only_reference(world.fake)
    world.fake.fail(old_reference, QUOTA_MESSAGE)                             # SePay accepted it, then ran out of quota

    result = await drain(world, shop, old["submitted_at"] + timedelta(seconds=5))

    rows, (einvoice,) = await outbox_rows(shop), await einvoice_columns(shop["store_id"])
    assert result.blocked == 1 and [r["state"] for r in rows] == ["DEAD", "PENDING"]
    assert str(rows[1]["id"]) != old_reference and rows[1]["attempt"] == 0
    assert einvoice["status"] == "PENDING" and einvoice["tracking_code"] is None
    assert await suspended_reason(shop) == "QUOTA_EXHAUSTED"
    assert world.fake.paths("GET")[-1].endswith(f"/v1/invoices/{old_reference}")   # asked SePay before replacing the row

    world.fake.dead.add(old_reference)
    await suspension.resume_store(session_factory, store)
    await drain(world, shop, old["submitted_at"] + timedelta(minutes=5))
    assert len(world.fake.documents) == 2 and len(creates(world.fake)) == 2     # a new reference for the new document


async def test_a_failed_check_that_names_the_quota_but_a_lookup_finds_it_issued_is_issued_not_resent(client, shop,
                                                                                                      session_factory, world):
    await connect(shop, session_factory, world.fake)
    await queue(client, shop, session_factory)
    await drain(world, shop, utcnow() + timedelta(seconds=1))
    (old,) = await outbox_rows(shop)
    world.fake.succeed(only_reference(world.fake))
    world.fake.check_script["*"] = deque([failed_check(QUOTA_MESSAGE)])

    result = await drain(world, shop, old["submitted_at"] + timedelta(seconds=5))

    assert result.done == 1 and (await einvoice_columns(shop["store_id"]))[0]["status"] == "ISSUED"
    assert len(await outbox_rows(shop)) == 1 and len(creates(world.fake)) == 1


# ---------------------------------------------------------------------------------------- (6) retry after FAILED

async def _failed_document(world, client, shop, session_factory):
    """A document SePay accepted and then failed for good (FAILED, outbox DEAD). Returns (einvoice id, reference)."""
    await connect(shop, session_factory, world.fake)
    await queue(client, shop, session_factory)
    await drain(world, shop, utcnow() + timedelta(seconds=1))
    (row,) = await outbox_rows(shop)
    reference = only_reference(world.fake)
    world.fake.fail(reference, "Hóa đơn không hợp lệ")
    assert (await drain(world, shop, row["submitted_at"] + timedelta(seconds=5))).dead == 1
    einvoice_id = (await db_execute("SELECT id FROM invoice_einvoices WHERE store_id = :s", s=shop["store_id"]))[0][0]
    return einvoice_id, reference


async def test_retry_after_failed_records_the_invoice_when_sepay_already_issued_it(client, shop, session_factory, world,
                                                                                    use_provider):
    use_provider(world.provider)
    einvoice_id, reference = await _failed_document(world, client, shop, session_factory)
    assert (await einvoice_columns(shop["store_id"]))[0]["status"] == "FAILED"
    world.fake.succeed(reference)                                              # it was issued all the same

    res = await client.post(f"{BASE_URL}/{einvoice_id}/retry", headers=shop["admin"])

    (einvoice,), rows = await einvoice_columns(shop["store_id"]), await outbox_rows(shop)
    assert res.status_code == 200 and res.json() == {"id": str(einvoice_id), "action": "RECOVERED"}, res.text
    assert einvoice["status"] == "ISSUED" and einvoice["provider_ref"] == reference and einvoice["error_code"] is None
    assert len(rows) == 1 and rows[0]["state"] == "DEAD"                      # no new outbox row
    assert len(creates(world.fake)) == 1 and len(world.fake.documents) == 1
    audit = await db_execute("SELECT count(*) FROM audit_logs WHERE store_id = :s AND action_type = 'EINVOICE_RETRY'",
                             s=shop["store_id"])
    assert audit[0][0] == 1


async def test_retry_after_failed_queues_a_new_reference_when_sepay_did_not_issue_it(client, shop, session_factory, world,
                                                                                      use_provider):
    use_provider(world.provider)
    einvoice_id, reference = await _failed_document(world, client, shop, session_factory)

    res = await client.post(f"{BASE_URL}/{einvoice_id}/retry", headers=shop["admin"])

    rows = await outbox_rows(shop)
    assert res.status_code == 200 and res.json()["action"] == "REQUEUED"
    assert [r["state"] for r in rows] == ["DEAD", "PENDING"] and str(rows[1]["id"]) != reference
    assert world.fake.paths("GET")[-1].endswith(f"/v1/invoices/{reference}")  # the lookup came first
    assert (await einvoice_columns(shop["store_id"]))[0]["status"] == "PENDING"


async def test_retry_after_failed_answers_503_and_queues_nothing_when_sepay_cannot_be_asked(client, shop, session_factory,
                                                                                             world, use_provider):
    einvoice_id, _reference = await _failed_document(world, client, shop, session_factory)

    class Down:
        async def lookup(self, ctx, reference_code):
            return ProviderTransient("SePay không trả lời")
    use_provider(Down())

    res = await client.post(f"{BASE_URL}/{einvoice_id}/retry", headers=shop["admin"])

    assert res.status_code == 503 and res.json()["code"] == "EINVOICE_PROVIDER_UNAVAILABLE", res.text
    assert len(await outbox_rows(shop)) == 1 and (await einvoice_columns(shop["store_id"]))[0]["status"] == "FAILED"


async def test_retry_after_failed_answers_503_when_no_provider_is_configured_for_a_sepay_store(client, shop,
                                                                                                session_factory, world,
                                                                                                use_provider):
    einvoice_id, _reference = await _failed_document(world, client, shop, session_factory)
    use_provider(None)

    res = await client.post(f"{BASE_URL}/{einvoice_id}/retry", headers=shop["admin"])

    assert res.status_code == 503 and len(await outbox_rows(shop)) == 1


# ---------------------------------------------------------------------------------------- (7) midnight

async def _payload_sold_at(shop, sold_at: str) -> None:
    await db_execute("UPDATE einvoice_outbox SET payload = jsonb_set(payload, '{sold_at}', to_jsonb(CAST(:t AS text))) "
                     "WHERE store_id = :s", t=sold_at, s=shop["store_id"])


async def test_payload_built_at_23_59_and_sent_at_00_01_gets_the_new_day_and_the_sale_day_in_the_notes(
        client, shop, session_factory, world):
    await connect(shop, session_factory, world.fake)
    await queue(client, shop, session_factory)
    await _payload_sold_at(shop, "2027-03-09T16:59:00+00:00")                  # 23:59 on 9 March, Vietnam time
    sending = datetime(2027, 3, 9, 17, 1, tzinfo=timezone.utc)                  # 00:01 on 10 March

    await drain(world, shop, sending)

    (body,) = [s.json for s in creates(world.fake)]
    assert body["issued_date"].startswith("2027-03-10 00:01:")
    assert "Lập cho giao dịch ngày 09/03/2027" in body["notes"] and "Mã giao dịch POS: " in body["notes"]


async def test_sent_on_the_day_of_the_sale_has_no_late_note(client, shop, session_factory, world):
    await connect(shop, session_factory, world.fake)
    await queue(client, shop, session_factory)
    await _payload_sold_at(shop, "2027-03-09T16:50:00+00:00")
    await drain(world, shop, datetime(2027, 3, 9, 16, 59, tzinfo=timezone.utc))

    (body,) = [s.json for s in creates(world.fake)]
    assert body["issued_date"].startswith("2027-03-09 23:59:") and "Lập cho" not in body["notes"]


# ---------------------------------------------------------------------------------------- SePay down: sales go on

async def test_sales_stay_201_while_sepay_is_down_and_the_invoices_go_out_afterwards(client, shop, session_factory, world):
    await connect(shop, session_factory, world.fake)
    down = httpx.ConnectError("SePay không kết nối được")
    world.fake.script.extend([down, down, down])
    sold = [await sell_one(client, shop) for _ in range(3)]                    # `sell` asserts 201 and COMPLETED
    assert {s["status"] for s in sold} == {"COMPLETED"}
    await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=uuid.UUID(shop["store_id"]))
    now = utcnow() + timedelta(seconds=1)

    failing = await drain(world, shop, now)

    rows = await outbox_rows(shop)
    assert failing.retry == 3 and {r["state"] for r in rows} == {"PENDING"} and {r["attempt"] for r in rows} == {1}
    assert all(r["next_attempt_at"] > now for r in rows)                      # backoff
    assert await suspended_reason(shop) is None                               # a dead network is not an account problem

    later = max(r["next_attempt_at"] for r in rows) + timedelta(seconds=1)
    recovered = await drain(world, shop, later)

    assert recovered.polling == 3 and len(world.fake.documents) == 3


# ---------------------------------------------------------------------------------------- check path survives a restart

async def test_the_check_path_sepay_gave_is_stored_and_followed_after_a_restart(client, shop, session_factory, world):
    await connect(shop, session_factory, world.fake)
    await queue(client, shop, session_factory)
    await drain(world, shop, utcnow() + timedelta(seconds=1))
    (row,) = await outbox_rows(shop)
    assert row["tracking_path"] == f"/v1/invoices/create/check/{row['tracking_code']}"       # path only, no host

    await db_execute("UPDATE einvoice_outbox SET tracking_path = :p WHERE store_id = :s",
                     p=f"{row['tracking_path']}?via=stored", s=shop["store_id"])
    world.restart()                                                             # the new provider remembers nothing
    await drain(world, shop, row["submitted_at"] + timedelta(seconds=5))

    last = [s for s in world.fake.seen if "/check/" in s.path][-1]
    assert last.params == {"via": "stored"}                                     # the stored path was used as it is


async def test_an_unsafe_stored_path_is_ignored_and_the_composed_path_is_used(client, shop, session_factory, world):
    await connect(shop, session_factory, world.fake)
    await queue(client, shop, session_factory)
    await drain(world, shop, utcnow() + timedelta(seconds=1))
    (row,) = await outbox_rows(shop)
    await db_execute("UPDATE einvoice_outbox SET tracking_path = '//evil.example/steal' WHERE store_id = :s",
                     s=shop["store_id"])
    world.restart()

    await drain(world, shop, row["submitted_at"] + timedelta(seconds=5))

    assert {s.host for s in world.fake.seen} == {"einvoice-api-sandbox.sepay.vn"}
    assert world.fake.paths("GET")[-1] == f"/v1/invoices/create/check/{row['tracking_code']}"


def test_safe_tracking_path_accepts_only_plain_api_paths():
    assert safe_tracking_path("/v1/invoices/adjust/check/trk-1") == "/v1/invoices/adjust/check/trk-1"
    assert safe_tracking_path("/v1/invoices/check-adjust/check/t?x=1") == "/v1/invoices/check-adjust/check/t?x=1"
    for bad in (None, "", "v1/x", "//evil.example/v1/x", "https://evil.example/v1/x", "/v2/x", "/v1/../admin",
                "/v1/x\\y", "/v1/x y", "/v1/x\n", "/v1/" + "a" * 300):
        assert safe_tracking_path(bad) is None


async def test_the_adjust_check_path_is_remembered_across_a_restart(session_factory):
    from tests.tax.einvoice.test_sepay_provider import CTX, adjust_doc
    async def loader(_store_id):
        return SepayCredentials(CLIENT_ID, SecretValue(CLIENT_SECRET))
    world = World(session_factory, loader=loader)
    try:
        accepted = await world.provider.adjust(CTX, "orig-ref", adjust_doc(), str(uuid.uuid4()))
        assert accepted.tracking_path == f"/v1/invoices/check-adjust/check/{accepted.tracking_code}"   # SePay's own path
        restarted = world.restart()

        await restarted.check(CTX, "ADJUST", accepted.tracking_code, accepted.tracking_path)
        await restarted.check(CTX, "ADJUST", accepted.tracking_code)               # nothing stored: the composed path

        paths = [s.path for s in world.fake.seen if "/check/" in s.path]
        assert paths == [accepted.tracking_path, f"/v1/invoices/adjust/check/{accepted.tracking_code}"]
    finally:
        await world.close()


# ---------------------------------------------------------------------------------------- scanner starvation

async def _corrupt(invoice_id: str) -> None:
    await db_execute("UPDATE invoice_details SET discount_amount = 5000 WHERE invoice_id = :i", i=invoice_id)


async def test_an_invoice_that_cannot_be_built_is_recorded_failed_and_does_not_starve_the_scanner(client, shop,
                                                                                                    session_factory):
    await register_sepay(shop["store_id"])
    first = await sell_one(client, shop)                  # the oldest: it heads every batch
    await sell_one(client, shop)
    await sell_one(client, shop)
    await _corrupt(first["id"])
    store = uuid.UUID(shop["store_id"])

    one = await scan_once(session_factory, now=utcnow(), batch_size=1, store_id=store)
    two = await scan_once(session_factory, now=utcnow(), batch_size=1, store_id=store)
    three = await scan_once(session_factory, now=utcnow(), batch_size=1, store_id=store)
    four = await scan_once(session_factory, now=utcnow(), batch_size=1, store_id=store)

    assert (one.originals, one.unbuildable) == (0, 1)                          # recorded, not queued
    assert (two.originals, three.originals, four.originals) == (1, 1, 0)       # the valid ones behind it were reached
    rows = {e["status"]: e for e in await einvoice_columns(shop["store_id"])}
    assert [e["status"] for e in await einvoice_columns(shop["store_id"])] == ["FAILED", "PENDING", "PENDING"]
    failed = rows["FAILED"]
    assert failed["error_code"] == "EINVOICE_PAYLOAD_INVALID" and failed["first_failed_at"] is not None
    assert len(await outbox_rows(shop)) == 2                                    # no outbox row for the unbuildable one
    again = await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=store)
    assert (again.originals, again.unbuildable) == (0, 0)                       # not looked at (and logged) again


async def test_the_unbuildable_document_is_rebuilt_by_retry_once_the_data_is_fixed(client, shop, session_factory):
    await register_sepay(shop["store_id"])
    sale = await sell_one(client, shop)
    await _corrupt(sale["id"])
    await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=uuid.UUID(shop["store_id"]))
    einvoice_id = (await db_execute("SELECT id FROM invoice_einvoices WHERE store_id = :s", s=shop["store_id"]))[0][0]

    broken = await client.post(f"{BASE_URL}/{einvoice_id}/retry", headers=shop["admin"])
    assert broken.status_code == 500 and broken.json()["code"] == "EINVOICE_PAYLOAD_INVALID"
    missing = await client.get(f"{BASE_URL}/missing", headers=shop["admin"])
    assert missing.status_code == 200 and "FAILED" in missing.text

    await db_execute("UPDATE invoice_details SET discount_amount = 0 WHERE invoice_id = :i", i=sale["id"])
    fixed = await client.post(f"{BASE_URL}/{einvoice_id}/retry", headers=shop["admin"])

    assert fixed.status_code == 200 and fixed.json()["action"] == "REQUEUED"
    assert [r["state"] for r in await outbox_rows(shop)] == ["PENDING"]


# ---------------------------------------------------------------------------------------- never a duplicate (200 runs)

class Chaos(httpx.AsyncBaseTransport):
    """FakeSepay behind a seeded fault injector: a refused connection, a 503, an answer lost AFTER SePay stored the
    invoice, a timeout on a read, a quota error on a send. The token call is left alone."""

    def __init__(self, fake: FakeSepay, rng: random.Random):
        self.inner, self.rng, self.on = fake.transport(), rng, True

    async def handle_async_request(self, request: httpx.Request) -> httpx.Response:
        post = request.method == "POST" and request.url.path.startswith("/v1/invoices/")
        if self.on and request.url.path != "/v1/token":
            roll = self.rng.random()
            if roll < 0.06:
                raise httpx.ConnectError("refused", request=request)
            if roll < 0.12:
                return httpx.Response(503, json=error_body("SERVICE_UNAVAILABLE", "bận"))
            if roll < 0.20 and post:
                response = await self.inner.handle_async_request(request)
                await response.aread()
                raise httpx.ReadTimeout("answer lost", request=request)
            if roll < 0.24 and not post:
                raise httpx.ReadTimeout("slow", request=request)
            if roll < 0.28 and post:
                return httpx.Response(500, json=error_body("QUOTA_HAS_BEEN_USERD_UP", QUOTA_MESSAGE))
        return await self.inner.handle_async_request(request)


def _sale_code(body: dict) -> str:
    return re.search(r"Mã giao dịch POS: ([^;]+)", body["notes"]).group(1).strip()


def _flip_documents(fake: FakeSepay, rng: random.Random) -> None:
    """SePay finishes (or fails) some of the documents it holds."""
    for reference, doc in fake.documents.items():
        if doc.state != "Pending":
            continue
        roll = rng.random()
        if roll < 0.25:
            fake.succeed(reference)
        elif roll < 0.30:
            fake.fail(reference, UNKNOWN_MESSAGE)           # cannot confirm: stays live as far as we are concerned
        elif roll < 0.33:
            fake.fail(reference, QUOTA_MESSAGE)
            fake.dead.add(reference)
        elif roll < 0.36:
            fake.fail(reference, "Hóa đơn không hợp lệ")
            fake.dead.add(reference)


async def test_two_hundred_random_runs_never_leave_two_live_invoices_for_one_sale(client, shop, session_factory):
    """Seeded and repeatable. 25 rounds x 8 sales = 200 documents, each driven through random faults, restarts, time jumps,
    suspensions and lookups. Invariants: SePay creates a reference at most once; SePay never holds two invoices of one sale
    that are not failed for good; UNKNOWN rows are never sent again. Then the network heals and nothing stays live."""
    rng = random.Random(20261120)
    store = uuid.UUID(shop["store_id"])
    fake_for_account = FakeSepay()
    await connect(shop, session_factory, fake_for_account)
    account = fake_for_account.accounts[0]
    for _ in range(8):
        await sell_one(client, shop)
    totals = {"issued": 0, "unknown": 0, "failed": 0}

    for round_no in range(25):
        await db_execute("DELETE FROM einvoice_outbox WHERE store_id = :s", s=shop["store_id"])
        await db_execute("DELETE FROM invoice_einvoices WHERE store_id = :s", s=shop["store_id"])
        await db_execute("UPDATE einvoice_provider_configs SET suspended_reason = NULL, suspended_at = NULL "
                         "WHERE store_id = :s", s=shop["store_id"])
        fake = FakeSepay(accounts=[account], usage={"quota_remaining": 50, "tax_authority_approved_date": "2020-01-05"})
        chaos = Chaos(fake, rng)
        world = World(session_factory, fake, chaos)
        try:
            await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=store)
            now = utcnow() + timedelta(seconds=1)
            sent_unknown: dict[str, int] = {}
            for _step in range(22):
                now += timedelta(seconds=rng.choice((2, 3, 5, 12, 40, 150, 700, 2400, 7500)))
                if rng.random() < 0.10:
                    world.restart()
                if rng.random() < 0.10:
                    fake.expire_tokens()
                _flip_documents(fake, rng)
                if rng.random() < 0.5:
                    await suspension.resume_store(session_factory, store, now)
                await drain_outbox_once(session_factory, world.provider, now=now, batch_size=50, store_id=store,
                                        rng=random.Random(rng.random()), sleep=no_sleep, fast_checks=rng.choice((0, 0, 2)))
                if rng.random() < 0.4:
                    await resolve_unknown_once(session_factory, world.provider, now=now, store_id=store)
                for row in await outbox_rows(shop):             # an UNKNOWN row must never be sent again
                    if row["state"] == "UNKNOWN":
                        before = sent_unknown.setdefault(str(row["id"]), fake.created.get(str(row["id"]), 0)
                                                         + sum(1 for s in creates(fake) if s.json["reference_code"] == str(row["id"])))
                        now_sent = fake.created.get(str(row["id"]), 0) + sum(
                            1 for s in creates(fake) if s.json["reference_code"] == str(row["id"]))
                        assert now_sent == before, f"round {round_no}: UNKNOWN row {row['id']} was sent again"

            # the network heals, the account has quota: the rest must settle (no live row may stay)
            chaos.on = False
            fake.usage["quota_remaining"] = 50
            await suspension.resume_store(session_factory, store, now)
            for _step in range(8):
                now += timedelta(hours=3)
                _flip_documents(fake, rng)
                await drain_outbox_once(session_factory, world.provider, now=now, batch_size=50, store_id=store,
                                        rng=random.Random(1), sleep=no_sleep)
                await resolve_unknown_once(session_factory, world.provider, now=now, store_id=store)

            for reference in fake.created:
                assert fake.created[reference] == 1, f"round {round_no}: {reference} created {fake.created[reference]} times"
            live_by_sale: dict[str, list[str]] = {}
            for reference, doc in fake.documents.items():
                if reference not in fake.dead:
                    live_by_sale.setdefault(_sale_code(doc.body), []).append(reference)
            assert all(len(refs) == 1 for refs in live_by_sale.values()), f"round {round_no}: {live_by_sale}"
            rows = await outbox_rows(shop)
            assert not [r for r in rows if r["state"] in ("PENDING", "SENDING", "POLLING")], \
                f"round {round_no}: still live {[(r['state'], r['last_error']) for r in rows]}"
            for einvoice in await einvoice_columns(shop["store_id"]):
                key = {"ISSUED": "issued", "FAILED": "failed"}.get(einvoice["status"], "unknown")
                totals[key] += 1
        finally:
            await world.close()

    assert sum(totals.values()) == 200 and totals["issued"] > 50, totals       # the runs really exercised the happy path
    assert totals["unknown"] > 0 and totals["failed"] > 0, totals              # ... and the unhappy ones

