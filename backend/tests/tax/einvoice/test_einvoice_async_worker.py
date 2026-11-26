"""Worker with an asynchronous provider (ADR-M11-0002 slice S10a): ProviderAccepted, POLLING, UNKNOWN, account-level
suspension, resends. `FakeProvider(async_mode=True)` plays SePay; time is injected, nothing sleeps.

Rules checked: Accepted -> POLLING -> Success -> ISSUED without a tax-authority code (SePay documents); the polling
schedule 3 s / 10 s / 30 s / 2 min and the 2 h limit; UNKNOWN is never resent and `POST /retry` answers 409; an
account-level answer keeps the attempt count, suspends only that store and leaves POLLING rows alone; a lost answer
followed by a resend never stores the document twice."""
import dataclasses
import random
import uuid
from collections import deque
from datetime import timedelta

import pytest

from app.core.config import settings
from app.modules.tax.einvoice.provider import (
    Capabilities, ProviderAccepted, ProviderAccountBlocked, ProviderContext, ProviderPending, ProviderRejected,
    ProviderTransient, ProviderUnknown,
)
from app.modules.tax.einvoice.scanner import scan_once
from app.modules.tax.einvoice.suspension import resume_store, suspend_store
from app.modules.tax.einvoice.worker import (
    POLL_SLOW_SECONDS, _Job, _send, drain_outbox_once, next_poll_at, poll_delay,
)
from tests.helpers import db_execute
from tests.tax.einvoice.einvoice_helpers import (
    FakeProvider, einvoice_columns, outbox_polling_columns, register_directly, register_sepay, sell_one, utcnow,
)

BASE = "/api/v1/tax/einvoices"


@pytest.fixture
def sepay_fake():
    return FakeProvider(async_mode=True)


async def _queue(client, shop, session_factory, *, sales: int = 1, register=register_sepay) -> list[dict]:
    await register(shop["store_id"])
    invoices = [await sell_one(client, shop) for _ in range(sales)]
    await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=uuid.UUID(shop["store_id"]))
    return invoices


async def _drain(session_factory, provider, shop, now, seed: int = 1):
    return await drain_outbox_once(session_factory, provider, now=now, batch_size=50,
                                   store_id=uuid.UUID(shop["store_id"]), rng=random.Random(seed))


async def _one_polling(client, shop, session_factory, provider, *, now=None) -> tuple[dict, object]:
    """A SePay store with one document accepted by the provider (POLLING). Returns (outbox row, send time)."""
    await _queue(client, shop, session_factory)
    sent = now or utcnow() + timedelta(seconds=1)
    result = await _drain(session_factory, provider, shop, sent)
    assert result.polling == 1, result
    (outbox,) = await outbox_polling_columns(shop["store_id"])
    return outbox, sent


# ---------------------------------------------------------------------------------------------- the happy path

async def test_accepted_goes_polling_then_success_issues_without_an_authority_code(client, shop, session_factory,
                                                                                    sepay_fake):
    outbox, sent = await _one_polling(client, shop, session_factory, sepay_fake)

    (einvoice,) = await einvoice_columns(shop["store_id"])
    assert (outbox["state"], outbox["attempt"], outbox["locked_until"]) == ("POLLING", 1, None)
    assert outbox["tracking_code"] == sepay_fake.tracking_codes()[0] == einvoice["tracking_code"]
    assert outbox["next_attempt_at"] - outbox["submitted_at"] == timedelta(seconds=3)    # first poll after 3 s
    assert (einvoice["status"], einvoice["provider_code"], einvoice["provider_ref"]) == ("PENDING", "SEPAY", None)
    assert sepay_fake.ops("issue")[0].reference_code == str(outbox["id"])                 # reference = outbox id

    quiet = await _drain(session_factory, sepay_fake, shop, sent + timedelta(seconds=2))   # not due yet
    assert quiet.sent == 0 and sepay_fake.ops("check") == []

    done = await _drain(session_factory, sepay_fake, shop, sent + timedelta(seconds=5))

    (einvoice,), (outbox,) = await einvoice_columns(shop["store_id"]), await outbox_polling_columns(shop["store_id"])
    assert (done.sent, done.done) == (1, 1) and sepay_fake.ops("check")[0].payload["operation"] == "ISSUE"
    assert einvoice["status"] == "ISSUED" and einvoice["provider_ref"] == str(outbox["id"])
    assert einvoice["tax_authority_code"] is None and einvoice["provider_total_amount"] == 100_000
    assert (outbox["state"], outbox["attempt"]) == ("DONE", 1)                            # polling is not an attempt
    assert len(sepay_fake.ops("issue")) == 1


async def test_the_context_carries_the_store_account_and_the_send_time(client, shop, session_factory, sepay_fake):
    _outbox, sent = await _one_polling(client, shop, session_factory, sepay_fake)

    ctx = sepay_fake.ops("issue")[0].ctx
    assert str(ctx.store_id) == shop["store_id"] and ctx.provider_code == "SEPAY"
    assert ctx.registered_tax_code == shop["tax_code"] and ctx.template_code == "2" and ctx.invoice_series == "C26TSE"
    assert ctx.provider_account_id.startswith("acc-")
    assert sent <= ctx.sent_at < sent + timedelta(seconds=30)                              # injected `now` + real time


async def test_a_mock_registered_store_keeps_the_mock_authority_code_rule(client, shop, session_factory):
    mock_like = FakeProvider(async_mode=True)
    await _queue(client, shop, session_factory, register=register_directly)
    sent = utcnow() + timedelta(seconds=1)
    await _drain(session_factory, mock_like, shop, sent)

    await _drain(session_factory, mock_like, shop, sent + timedelta(seconds=5))

    (einvoice,) = await einvoice_columns(shop["store_id"])
    # MOCK documents still need a tax-authority code to be ISSUED (ck_invoice_einvoices_issued): none came, so PENDING
    assert einvoice["provider_code"] == "MOCK" and einvoice["status"] == "PENDING" and einvoice["provider_ref"]


# ---------------------------------------------------------------------------------------------- polling schedule

@pytest.mark.parametrize("seconds, delay", [(0, 3), (29, 3), (30, 10), (119, 10), (120, 30), (599, 30), (600, 120),
                                            (7_000, 120)])
def test_poll_delay_follows_the_time_elapsed(seconds, delay):
    assert poll_delay(timedelta(seconds=seconds)) == timedelta(seconds=delay)
    assert POLL_SLOW_SECONDS == 120


def test_the_provider_hint_wins_only_when_it_is_later():
    now = utcnow()
    assert next_poll_at(now, now) == now + timedelta(seconds=3)
    assert next_poll_at(now, now, now + timedelta(seconds=60)) == now + timedelta(seconds=60)
    assert next_poll_at(now, now, now + timedelta(seconds=1)) == now + timedelta(seconds=3)


async def test_still_pending_is_asked_again_on_the_schedule_without_counting_attempts(client, shop, session_factory,
                                                                                       sepay_fake):
    outbox, sent = await _one_polling(client, shop, session_factory, sepay_fake)
    submitted = outbox["submitted_at"]
    tracking = outbox["tracking_code"]
    sepay_fake.will_check(tracking, *[ProviderPending() for _ in range(4)])

    for elapsed, delay in ((4, 3), (40, 10), (200, 30), (700, 120)):
        at = submitted + timedelta(seconds=elapsed)
        result = await _drain(session_factory, sepay_fake, shop, at)
        (row,) = await outbox_polling_columns(shop["store_id"])
        assert result.polling == 1 and row["state"] == "POLLING" and row["attempt"] == 1
        wait = row["next_attempt_at"] - at
        assert timedelta(seconds=delay) <= wait < timedelta(seconds=delay + 5), (elapsed, wait)   # + real time spent

    assert len(sepay_fake.ops("check")) == 4 and len(sepay_fake.ops("issue")) == 1


async def test_the_provider_next_check_hint_is_respected(client, shop, session_factory, sepay_fake):
    outbox, _sent = await _one_polling(client, shop, session_factory, sepay_fake)
    at = outbox["submitted_at"] + timedelta(seconds=5)
    sepay_fake.will_check(outbox["tracking_code"], ProviderPending(next_check_at=at + timedelta(minutes=10)))

    await _drain(session_factory, sepay_fake, shop, at)

    (row,) = await outbox_polling_columns(shop["store_id"])
    assert row["next_attempt_at"] == at + timedelta(minutes=10)


async def test_a_transient_failure_of_a_poll_is_not_a_failed_attempt(client, shop, session_factory, sepay_fake):
    outbox, _sent = await _one_polling(client, shop, session_factory, sepay_fake)
    at = outbox["submitted_at"] + timedelta(seconds=5)
    sepay_fake.will_check(outbox["tracking_code"], ProviderTransient("HTTP 503"))

    result = await _drain(session_factory, sepay_fake, shop, at)

    (row,) = await outbox_polling_columns(shop["store_id"])
    (einvoice,) = await einvoice_columns(shop["store_id"])
    assert result.polling == 1 and (row["state"], row["attempt"], row["last_error"]) == ("POLLING", 1, "HTTP 503")
    assert einvoice["status"] == "PENDING" and einvoice["error_code"] is None


async def test_polling_gives_up_after_two_hours_as_unknown(client, shop, session_factory, sepay_fake):
    assert settings.EINVOICE_POLL_MAX_HOURS == 2
    outbox, _sent = await _one_polling(client, shop, session_factory, sepay_fake)
    tracking = outbox["tracking_code"]
    sepay_fake.will_check(tracking, ProviderPending(), ProviderPending())

    just_before = await _drain(session_factory, sepay_fake, shop, outbox["submitted_at"] + timedelta(hours=1, minutes=59))
    assert just_before.unknown == 0 and (await outbox_polling_columns(shop["store_id"]))[0]["state"] == "POLLING"

    late = await _drain(session_factory, sepay_fake, shop, outbox["submitted_at"] + timedelta(hours=2, minutes=5))

    (row,) = await outbox_polling_columns(shop["store_id"])
    (einvoice,) = await einvoice_columns(shop["store_id"])
    assert late.unknown == 1 and row["state"] == "UNKNOWN" and "Quá thời gian" in row["last_error"]
    assert einvoice["status"] == "PENDING" and einvoice["error_code"] == "OUTCOME_UNKNOWN"
    assert einvoice["first_failed_at"] is not None                                    # incident time (ND254 Dieu 14)


async def test_a_transient_failure_after_the_limit_also_becomes_unknown(client, shop, session_factory, sepay_fake):
    outbox, _sent = await _one_polling(client, shop, session_factory, sepay_fake)
    sepay_fake.will_check(outbox["tracking_code"], ProviderTransient("timeout"))

    await _drain(session_factory, sepay_fake, shop, outbox["submitted_at"] + timedelta(hours=3))

    assert (await outbox_polling_columns(shop["store_id"]))[0]["state"] == "UNKNOWN"


async def test_a_definitive_failure_after_acceptance_marks_the_document_failed(client, shop, session_factory,
                                                                               sepay_fake):
    outbox, _sent = await _one_polling(client, shop, session_factory, sepay_fake)
    sepay_fake.will_check(outbox["tracking_code"], ProviderRejected("PROVIDER_FAILED", "Hóa đơn không hợp lệ"))

    result = await _drain(session_factory, sepay_fake, shop, outbox["submitted_at"] + timedelta(seconds=5))

    (einvoice,), (row,) = await einvoice_columns(shop["store_id"]), await outbox_polling_columns(shop["store_id"])
    assert result.dead == 1 and einvoice["status"] == "FAILED" and einvoice["error_code"] == "PROVIDER_FAILED"
    assert row["state"] == "DEAD" and einvoice["first_failed_at"] is not None


# ---------------------------------------------------------------------------------------------- UNKNOWN

async def _headers_for_unknown(client, shop, session_factory, sepay_fake):
    await _queue(client, shop, session_factory)
    sepay_fake.will(ProviderUnknown("Hệ thống chưa xác nhận được kết quả phát hành"))
    sent = utcnow() + timedelta(seconds=1)
    result = await _drain(session_factory, sepay_fake, shop, sent)
    assert result.unknown == 1
    return sent


async def test_unknown_on_send_is_never_resent_and_retry_answers_409(client, shop, session_factory, sepay_fake):
    sent = await _headers_for_unknown(client, shop, session_factory, sepay_fake)

    (row,) = await outbox_polling_columns(shop["store_id"])
    (einvoice,) = await einvoice_columns(shop["store_id"])
    assert (row["state"], row["attempt"], row["locked_until"]) == ("UNKNOWN", 1, None)
    assert einvoice["status"] == "PENDING" and einvoice["error_code"] == "OUTCOME_UNKNOWN"
    assert einvoice["provider_ref"] is None

    for later in (timedelta(minutes=5), timedelta(days=1), timedelta(days=30)):
        again = await _drain(session_factory, sepay_fake, shop, sent + later)
        assert again.sent == 0
    assert len(sepay_fake.ops("issue")) == 1 and sepay_fake.ops("check") == [] and sepay_fake.ops("lookup") == []

    einvoice_id = (await db_execute("SELECT id FROM invoice_einvoices WHERE store_id = :s", s=shop["store_id"]))[0][0]
    res = await client.post(f"{BASE}/{einvoice_id}/retry", headers=shop["admin"])
    assert res.status_code == 409 and res.json()["code"] == "EINVOICE_OUTCOME_UNKNOWN", res.text
    assert len(await outbox_polling_columns(shop["store_id"])) == 1                     # nothing was queued
    assert len(sepay_fake.ops("issue")) == 1


async def test_unknown_is_shown_in_the_list_the_detail_and_the_missing_list(client, shop, session_factory, sepay_fake):
    await _headers_for_unknown(client, shop, session_factory, sepay_fake)
    listing = (await client.get(BASE, headers=shop["admin"])).json()["items"]

    assert listing[0]["outbox_state"] == "UNKNOWN" and listing[0]["warning"] == "EINVOICE_MISSING"
    assert listing[0]["error_code"] == "OUTCOME_UNKNOWN" and listing[0]["status"] == "PENDING"
    detail = (await client.get(f"{BASE}/{listing[0]['id']}", headers=shop["admin"])).json()
    assert [o["state"] for o in detail["outbox"]] == ["UNKNOWN"]


async def test_unknown_answered_by_a_poll_stops_the_document(client, shop, session_factory, sepay_fake):
    outbox, _sent = await _one_polling(client, shop, session_factory, sepay_fake)
    sepay_fake.will_check(outbox["tracking_code"], ProviderUnknown("Hệ thống chưa xác nhận được kết quả phát hành"))
    at = outbox["submitted_at"] + timedelta(seconds=5)

    await _drain(session_factory, sepay_fake, shop, at)
    again = await _drain(session_factory, sepay_fake, shop, at + timedelta(days=2))

    (row,) = await outbox_polling_columns(shop["store_id"])
    assert row["state"] == "UNKNOWN" and again.sent == 0
    assert len(sepay_fake.ops("check")) == 1 and len(sepay_fake.ops("issue")) == 1


async def test_accepted_without_a_tracking_code_cannot_be_asked_so_it_is_unknown(client, shop, session_factory,
                                                                                 sepay_fake):
    await _queue(client, shop, session_factory)
    sepay_fake.will(ProviderAccepted("ref", ""))

    result = await _drain(session_factory, sepay_fake, shop, utcnow() + timedelta(seconds=1))

    assert result.unknown == 1 and (await outbox_polling_columns(shop["store_id"]))[0]["state"] == "UNKNOWN"


# ---------------------------------------------------------------------------------------------- resend and duplicates

async def test_lost_answer_then_resend_finds_the_document_pending_and_never_stores_it_twice(
        client, shop, session_factory, sepay_fake):
    await _queue(client, shop, session_factory)
    sepay_fake.will("LOST")                           # SePay stored the document, the answer was lost
    sent = utcnow() + timedelta(seconds=1)

    first = await _drain(session_factory, sepay_fake, shop, sent)
    second = await _drain(session_factory, sepay_fake, shop, sent + timedelta(hours=1))   # resend: 409 then lookup: pending

    (row,) = await outbox_polling_columns(shop["store_id"])
    assert first.retry == 1 and second.polling == 1
    assert (row["state"], row["attempt"], row["tracking_code"]) == ("POLLING", 2, "")
    assert len(sepay_fake.stored) == 1 and len({c.reference_code for c in sepay_fake.ops("issue")}) == 1

    sepay_fake.confirm()
    done = await _drain(session_factory, sepay_fake, shop, row["next_attempt_at"] + timedelta(seconds=1))

    (einvoice,) = await einvoice_columns(shop["store_id"])
    assert done.done == 1 and einvoice["status"] == "ISSUED" and einvoice["provider_ref"] == str(row["id"])
    assert len(sepay_fake.ops("lookup")) == 1 and sepay_fake.ops("check") == [] and len(sepay_fake.ops("issue")) == 2


async def test_lost_answer_then_resend_finding_the_document_issued_finishes_at_once(client, shop, session_factory,
                                                                                    sepay_fake):
    await _queue(client, shop, session_factory)
    sepay_fake.will("LOST")
    sent = utcnow() + timedelta(seconds=1)
    await _drain(session_factory, sepay_fake, shop, sent)
    sepay_fake.confirm()

    result = await _drain(session_factory, sepay_fake, shop, sent + timedelta(hours=1))

    (einvoice,) = await einvoice_columns(shop["store_id"])
    assert result.done == 1 and einvoice["status"] == "ISSUED" and len(sepay_fake.stored) == 1


async def test_a_polled_reference_the_provider_no_longer_has_is_unknown_never_resent(client, shop, session_factory,
                                                                                     sepay_fake):
    await _queue(client, shop, session_factory)
    sepay_fake.will("LOST")
    sent = utcnow() + timedelta(seconds=1)
    await _drain(session_factory, sepay_fake, shop, sent)
    await _drain(session_factory, sepay_fake, shop, sent + timedelta(hours=1))        # now POLLING without tracking
    (row,) = await outbox_polling_columns(shop["store_id"])
    sepay_fake.lookup_script[str(row["id"])] = deque([None])

    await _drain(session_factory, sepay_fake, shop, row["next_attempt_at"] + timedelta(seconds=1))

    assert (await outbox_polling_columns(shop["store_id"]))[0]["state"] == "UNKNOWN"
    assert len(sepay_fake.ops("issue")) == 2


# ---------------------------------------------------------------------------------------------- account-level answers

async def test_account_blocked_keeps_the_attempt_count_and_suspends_only_that_store(client, shop, session_factory,
                                                                                    sepay_fake):
    await _queue(client, shop, session_factory)
    sepay_fake.will(ProviderAccountBlocked("QUOTA_EXHAUSTED", "Đã hết hạn ngạch hóa đơn"))
    sent = utcnow() + timedelta(seconds=1)

    result = await _drain(session_factory, sepay_fake, shop, sent)

    (row,) = await outbox_polling_columns(shop["store_id"])
    (einvoice,) = await einvoice_columns(shop["store_id"])
    cfg = (await db_execute("SELECT suspended_reason, suspended_at FROM einvoice_provider_configs WHERE store_id = :s",
                            s=shop["store_id"]))[0]
    assert result.blocked == 1 and (row["state"], row["attempt"], row["locked_until"]) == ("PENDING", 0, None)
    assert "QUOTA_EXHAUSTED" in row["last_error"] and einvoice["status"] == "PENDING"
    assert cfg[0] == "QUOTA_EXHAUSTED" and cfg[1] is not None
    audit = await db_execute("SELECT user_id, action_type, changes_summary FROM audit_logs WHERE store_id = :s "
                             "AND action_type = 'EINVOICE_SUSPEND'", s=shop["store_id"])
    assert len(audit) == 1 and audit[0][0] is None and "hạn ngạch" in audit[0][2]


async def test_a_suspended_store_sends_nothing_but_keeps_asking_about_accepted_documents(client, shop, session_factory,
                                                                                         sepay_fake):
    outbox, sent = await _one_polling(client, shop, session_factory, sepay_fake)
    await sell_one(client, shop)                      # a second sale: PENDING, never sent while suspended
    await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=uuid.UUID(shop["store_id"]))
    assert await suspend_store(session_factory, uuid.UUID(shop["store_id"]), "BILLING_UNPAID", "Chưa thanh toán", sent)

    result = await _drain(session_factory, sepay_fake, shop, outbox["submitted_at"] + timedelta(seconds=10))

    rows = {r["state"]: r for r in await outbox_polling_columns(shop["store_id"])}
    assert result.sent == 1 and result.done == 1                                         # only the poll ran
    assert set(rows) == {"DONE", "PENDING"} and rows["PENDING"]["attempt"] == 0
    assert len(sepay_fake.ops("issue")) == 1 and len(sepay_fake.ops("check")) == 1


async def test_a_suspended_store_does_not_stop_another_store(client, shop, session_factory, sepay_fake):
    from tests.tax.einvoice.einvoice_helpers import shop_with_tax_code
    healthy = await shop_with_tax_code(client)
    await _queue(client, shop, session_factory)
    await _queue(client, healthy, session_factory)
    await suspend_store(session_factory, uuid.UUID(shop["store_id"]), "QUOTA_EXHAUSTED", "x", utcnow())
    now = utcnow() + timedelta(seconds=1)

    blocked_store = await _drain(session_factory, sepay_fake, shop, now)
    other_store = await _drain(session_factory, sepay_fake, healthy, now)

    assert blocked_store.sent == 0 and other_store.polling == 1
    assert {str(c.ctx.store_id) for c in sepay_fake.ops("issue")} == {healthy["store_id"]}


async def test_resume_lets_the_stored_documents_go_out_with_their_first_attempt(client, shop, session_factory,
                                                                                sepay_fake):
    await _queue(client, shop, session_factory)
    store = uuid.UUID(shop["store_id"])
    await suspend_store(session_factory, store, "BILLING_UNPAID", "Chưa thanh toán", utcnow())
    now = utcnow() + timedelta(seconds=1)
    assert (await _drain(session_factory, sepay_fake, shop, now)).sent == 0

    assert await resume_store(session_factory, store) is True and await resume_store(session_factory, store) is False
    result = await _drain(session_factory, sepay_fake, shop, now)

    (row,) = await outbox_polling_columns(shop["store_id"])
    assert result.polling == 1 and (row["state"], row["attempt"]) == ("POLLING", 1)
    audit = await db_execute("SELECT count(*) FROM audit_logs WHERE store_id = :s AND action_type = 'EINVOICE_SUSPEND'",
                             s=shop["store_id"])
    assert audit[0][0] == 2                                                                # suspend and resume


async def test_the_same_suspension_is_written_once(client, shop, session_factory):
    await register_sepay(shop["store_id"])
    store = uuid.UUID(shop["store_id"])

    first = await suspend_store(session_factory, store, "BILLING_UNPAID", "a", utcnow())
    again = await suspend_store(session_factory, store, "BILLING_UNPAID", "a", utcnow())
    changed = await suspend_store(session_factory, store, "QUOTA_EXHAUSTED", "b", utcnow())

    assert (first, again, changed) == (True, False, True)
    assert await suspend_store(session_factory, uuid.uuid4(), "BILLING_UNPAID", "x", utcnow()) is False   # no config row


async def test_an_account_blocked_poll_suspends_but_never_resends(client, shop, session_factory, sepay_fake):
    outbox, _sent = await _one_polling(client, shop, session_factory, sepay_fake)
    sepay_fake.will_check(outbox["tracking_code"], ProviderAccountBlocked("INVALID_CREDENTIALS", "Khóa sai"))

    await _drain(session_factory, sepay_fake, shop, outbox["submitted_at"] + timedelta(seconds=5))

    (row,) = await outbox_polling_columns(shop["store_id"])
    reason = (await db_execute("SELECT suspended_reason FROM einvoice_provider_configs WHERE store_id = :s",
                               s=shop["store_id"]))[0][0]
    assert row["state"] == "POLLING" and row["attempt"] == 1 and reason == "INVALID_CREDENTIALS"
    assert len(sepay_fake.ops("issue")) == 1


# ---------------------------------------------------------------------------------------------- capabilities

class _NoErrorNotice(FakeProvider):
    @property
    def capabilities(self) -> Capabilities:
        return Capabilities(async_issue=True, error_notice=False, replace=False, sync_registration=False, files=True)


async def test_operations_the_provider_cannot_do_are_rejected_without_a_call():
    provider = _NoErrorNotice(async_mode=True)
    ctx = ProviderContext(store_id=uuid.uuid4(), provider_code="SEPAY", registered_tax_code="0312345678")
    job = _Job(uuid.uuid4(), uuid.uuid4(), ctx.store_id, "ERROR_NOTICE", {}, 1, "REF", ctx)
    replace = dataclasses.replace(job, operation="REPLACE")

    notice_result, replace_result = await _send(provider, job, ctx), await _send(provider, replace, ctx)

    assert notice_result.code == replace_result.code == "EINVOICE_OPERATION_UNSUPPORTED"
    assert provider.calls == []


async def test_the_rest_of_a_batch_is_not_sent_once_the_account_is_blocked(client, shop, session_factory, sepay_fake):
    await _queue(client, shop, session_factory, sales=3)
    sepay_fake.will(ProviderAccountBlocked("INVALID_CREDENTIALS", "Khóa không hợp lệ"))

    result = await _drain(session_factory, sepay_fake, shop, utcnow() + timedelta(seconds=1))

    rows = await outbox_polling_columns(shop["store_id"])
    assert result.sent == 3 and result.blocked == 3 and len(sepay_fake.ops("issue")) == 1   # one call, not three
    assert [(r["state"], r["attempt"], r["locked_until"]) for r in rows] == [("PENDING", 0, None)] * 3
    audit = await db_execute("SELECT count(*) FROM audit_logs WHERE store_id = :s AND action_type = 'EINVOICE_SUSPEND'",
                             s=shop["store_id"])
    assert audit[0][0] == 1
