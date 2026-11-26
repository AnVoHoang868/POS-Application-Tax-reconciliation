"""QA độc lập lát S6/S7 của M11 (hóa đơn điện tử, hộp đen). Kỳ vọng tính từ spec mục 8, 8A, 16 và ADR mục 7.3, 7.5, 8, 9
trước khi đọc mã: backoff min(30 s x 2^(n-1), 30 phút) +-20%, `locked_until < now`, `next_attempt_at <= now`,
`completed_at >= registered_at`, đối chiếu 4 loại lệch, hạn đăng ký (đầu năm + 30 ngày; cuối quý + 30 ngày), quá hạn khi
hôm nay > hạn. Thời gian truyền vào các hàm `*_once`; mock chạy trong tiến trình (ASGI) như `make_mock`.

Nhóm: S scanner | W worker | A API (retry, đăng ký, missing) | R đối chiếu | X cách ly giữa hai cửa hàng.
"""
import asyncio
import random
import uuid
from datetime import datetime, timedelta, timezone

import pytest

import app.modules.tax.api.einvoice_controller as einvoice_controller
from app.core.config import settings
from app.modules.tax.einvoice.provider import ProviderRejected, ProviderTransient
from app.modules.tax.einvoice.scanner import scan_once
from app.modules.tax.einvoice.worker import drain_outbox_once, sync_pending_once
from app.modules.tax.engine.periods import VN_TZ, quarter_of
from app.services.ledger import vn_date
from tests.helpers import db_execute, ready_staff
from tests.pos.pos_helpers import make_combo
from tests.returns.return_helpers import do_return, item, make_product, pay, rline, sell
from tests.tax.declaration_helpers import PERCENT
from tests.tax.einvoice.einvoice_helpers import (
    einvoices_of, outbox_of, register_directly, sell_one, shop_with_tax_code, utcnow,
)

BASE = "/api/v1/tax/einvoices"
PRICE = 100_000                                   # price of the default product of `sell_one`


def _store(shop) -> uuid.UUID:
    return uuid.UUID(shop["store_id"])


async def _scan(session_factory, shop, now=None, batch=50):
    return await scan_once(session_factory, now=now or utcnow(), batch_size=batch, store_id=_store(shop))


async def _drain(session_factory, provider, shop, now=None, batch=50, seed=1):
    return await drain_outbox_once(session_factory, provider, now=now or utcnow() + timedelta(seconds=1),
                                   batch_size=batch, store_id=_store(shop), rng=random.Random(seed))


async def _move_sale(invoice: dict, when: datetime) -> None:
    await db_execute("UPDATE invoices SET completed_at = :t WHERE id = :i", t=when, i=invoice["id"])


def _vn(y, m, d, h=0, mi=0, s=0) -> datetime:
    return datetime(y, m, d, h, mi, s, tzinfo=VN_TZ)


# ======================================================================================================== S scanner

async def test_s6_s_only_accepted_stores_get_records(client, shop, session_factory):
    other = await shop_with_tax_code(client)
    await db_execute("INSERT INTO einvoice_provider_configs (store_id, provider_code, config_json, registration_status) "
                     "VALUES (:s, 'MOCK', '{}'::jsonb, 'REJECTED')", s=other["store_id"])
    await sell_one(client, shop)                                  # no config row at all
    await sell_one(client, other)                                 # REJECTED registration

    global_pass = await scan_once(session_factory, now=utcnow(), batch_size=50)          # every store, no filter
    await _scan(session_factory, shop)
    await _scan(session_factory, other)

    assert await einvoices_of(shop["store_id"]) == [] and await einvoices_of(other["store_id"]) == []
    assert await outbox_of(shop["store_id"]) == [] and await outbox_of(other["store_id"]) == []
    assert global_pass.originals >= 0


async def test_s6_s_registered_at_boundary_is_inclusive(client, shop, session_factory):
    registered_at = utcnow() - timedelta(days=1)
    await register_directly(shop["store_id"], registered_at)
    before, at, after = [await sell_one(client, shop) for _ in range(3)]
    await _move_sale(before, registered_at - timedelta(seconds=1))
    await _move_sale(at, registered_at)
    await _move_sale(after, registered_at + timedelta(seconds=1))

    result = await _scan(session_factory, shop)

    made = {str(e["invoice_id"]) for e in await einvoices_of(shop["store_id"], "ORIGINAL")}
    assert result.originals == 2 and made == {at["id"], after["id"]} and before["id"] not in made


async def test_s6_s_rerun_and_parallel_scans_never_duplicate(client, shop, session_factory):
    await register_directly(shop["store_id"])
    invoices = [await sell_one(client, shop) for _ in range(3)]

    results = await asyncio.gather(*[_scan(session_factory, shop) for _ in range(3)])
    again = await _scan(session_factory, shop)

    rows = await einvoices_of(shop["store_id"])
    assert sorted(str(e["invoice_id"]) for e in rows) == sorted(i["id"] for i in invoices)
    assert sum(r.originals for r in results) == 3 and again.originals == 0
    live = [o for o in await outbox_of(shop["store_id"]) if o["state"] == "PENDING"]
    assert len(live) == 3 and len({o["einvoice_id"] for o in live}) == 3
    assert {e["status"] for e in rows} == {"PENDING"} and {int(e["amount_total"]) for e in rows} == {PRICE}


async def test_s6_s_scan_does_not_resend_after_issued_and_ignores_other_store(client, shop, session_factory, fake):
    other = await shop_with_tax_code(client)
    await register_directly(shop["store_id"])
    await register_directly(other["store_id"])
    await sell_one(client, shop)
    await sell_one(client, other)

    await _scan(session_factory, shop)                             # only `shop` is scanned

    assert len(await einvoices_of(shop["store_id"])) == 1 and await einvoices_of(other["store_id"]) == []
    await _drain(session_factory, fake, shop)
    await _scan(session_factory, shop)
    assert len(await einvoices_of(shop["store_id"])) == 1 and len(fake.ops("issue")) == 1


async def test_s6_s_adjustment_per_return_negative_amount_and_never_duplicated(client, shop, session_factory):
    await register_directly(shop["store_id"])
    invoice = await sell_one(client, shop, quantity="3")
    await _scan(session_factory, shop)
    (original,) = await einvoices_of(shop["store_id"], "ORIGINAL")
    returns = [await do_return(client, shop["staff"], invoice, [rline(invoice["lines"][0]["id"], "1")], shop["cash"])
               for _ in range(2)]

    first = await _scan(session_factory, shop)
    second = await _scan(session_factory, shop)

    adjustments = await einvoices_of(shop["store_id"], "ADJUSTMENT")
    assert (first.adjustments, second.adjustments) == (2, 0) and len(adjustments) == 2
    assert {a["return_order_id"] for a in adjustments} == {uuid.UUID(r["id"]) for r in returns}
    assert all(a["original_id"] == original["id"] and a["invoice_id"] == original["invoice_id"] for a in adjustments)
    assert sorted(int(a["amount_total"]) for a in adjustments) == [-PRICE, -PRICE]
    ops = sorted(o["operation"] for o in await outbox_of(shop["store_id"]))
    assert ops == ["ADJUST", "ADJUST", "ISSUE"]


async def test_s6_s_return_of_a_sale_that_has_no_original_creates_no_adjustment(client, shop, session_factory):
    registered_at = utcnow() - timedelta(hours=1)
    await register_directly(shop["store_id"], registered_at)
    invoice = await sell_one(client, shop, quantity="2")
    await _move_sale(invoice, registered_at - timedelta(days=1))                      # sold before the registration
    await _scan(session_factory, shop)
    await do_return(client, shop["staff"], invoice, [rline(invoice["lines"][0]["id"], "1")], shop["cash"])

    result = await _scan(session_factory, shop)

    assert (result.originals, result.adjustments) == (0, 0) and await einvoices_of(shop["store_id"]) == []


async def test_s6_s_batch_size_caps_each_pass_and_everything_is_eventually_created(client, shop, session_factory):
    await register_directly(shop["store_id"])
    invoices = [await sell_one(client, shop) for _ in range(5)]

    counts = [(await _scan(session_factory, shop, batch=2)).originals for _ in range(4)]

    assert counts == [2, 2, 1, 0] and len(await einvoices_of(shop["store_id"])) == 5
    assert {str(e["invoice_id"]) for e in await einvoices_of(shop["store_id"])} == {i["id"] for i in invoices}


async def test_s6_s_payload_has_seller_total_and_lines_that_add_up(client, shop, session_factory):
    await register_directly(shop["store_id"])
    invoice = await sell_one(client, shop, quantity="3")
    await _scan(session_factory, shop)

    (outbox,) = await outbox_of(shop["store_id"])
    payload = outbox["payload"]

    assert payload["schema"] == "einvoice.v2" and payload["kind"] == "ORIGINAL"
    assert payload["seller"]["tax_code"] == shop["tax_code"] and payload["seller"]["address"] == "1 Lê Lợi, Hà Nội"
    assert payload["total_amount"] == int(invoice["payment_amount"]) == sum(ln["amount"] for ln in payload["lines"])
    assert payload["pos_invoice_id"] == invoice["id"] and payload["lines"][0]["unit_price"] == PRICE
    assert outbox["operation"] == "ISSUE" and outbox["state"] == "PENDING" and outbox["attempt"] == 0


async def test_s6_s_combo_and_decimal_quantity_sales_are_accepted_by_the_real_mock(client, shop, session_factory, mock,
                                                                                    use_provider):
    use_provider(mock.provider)
    assert (await client.post(f"{BASE}/registration", headers=shop["admin"])).status_code == 200
    part_a = await make_product(client, shop["admin"], price=30_000, stock="50")
    part_b = await make_product(client, shop["admin"], price=20_000, stock="50")
    combo = await make_combo(client, shop["admin"], 45_000, [(part_a, "1"), (part_b, "1")])
    half = await make_product(client, shop["admin"], price=33_333, stock="50", unit="kg")
    sold_combo = await sell(client, shop["staff"], [item(combo, "2")], [pay("CASH", shop["cash"], 90_000)])
    sold_half = await sell(client, shop["staff"], [item(half, "0.5")], [pay("CASH", shop["cash"], 16_667)])

    await _scan(session_factory, shop)
    await _drain(session_factory, mock.provider, shop)

    rows = {str(e["invoice_id"]): e for e in await einvoices_of(shop["store_id"])}
    docs = {d["pos_invoice_id"]: d for d in await mock.invoices()}
    for invoice in (sold_combo, sold_half):
        assert rows[invoice["id"]]["status"] == "ISSUED", rows[invoice["id"]]["error_message"]
        assert docs[invoice["id"]]["total_amount"] == int(invoice["payment_amount"])      # no COMBO_PARENT double count


# ======================================================================================================== W worker

async def _queued(client, shop, session_factory, quantity="1"):
    await register_directly(shop["store_id"])
    invoice = await sell_one(client, shop, quantity=quantity)
    await _scan(session_factory, shop)
    return invoice


async def test_s6_w_backoff_follows_the_spec_table_within_jitter_and_never_dies(client, shop, session_factory, fake):
    await _queued(client, shop, session_factory)
    fake.will(*[ProviderTransient("HTTP 503") for _ in range(30)])
    now = utcnow() + timedelta(seconds=1)

    for attempt in range(1, 31):
        await _drain(session_factory, fake, shop, now, seed=attempt)
        (outbox,) = await outbox_of(shop["store_id"])
        assert outbox["state"] == "PENDING" and outbox["attempt"] == attempt and outbox["locked_until"] is None
        base = min(30 * 2 ** (attempt - 1), 1800)
        delay = (outbox["next_attempt_at"] - now).total_seconds()
        assert 0.8 * base - 0.01 <= delay <= 1.2 * base + 0.01, (attempt, delay)
        now = outbox["next_attempt_at"]

    (einvoice,) = await einvoices_of(shop["store_id"])
    assert einvoice["status"] == "PENDING" and einvoice["first_failed_at"] is not None and len(fake.ops("issue")) == 30
    await _drain(session_factory, fake, shop, now)                                       # the provider recovers
    assert (await einvoices_of(shop["store_id"]))[0]["status"] == "ISSUED" and len(fake.stored) == 1


async def test_s6_w_rejected_marks_failed_dead_and_is_never_sent_again(client, shop, session_factory, fake):
    await _queued(client, shop, session_factory)
    fake.will(ProviderRejected("INVALID_CONTENT", "Thiếu địa chỉ"))
    now = utcnow() + timedelta(seconds=1)

    first = await _drain(session_factory, fake, shop, now)
    later = [await _drain(session_factory, fake, shop, now + timedelta(days=d)) for d in (1, 30)]

    (einvoice,), (outbox,) = await einvoices_of(shop["store_id"]), await outbox_of(shop["store_id"])
    assert first.dead == 1 and [r.sent for r in later] == [0, 0] and len(fake.calls) == 1
    assert (einvoice["status"], einvoice["error_code"], einvoice["error_message"]) == (
        "FAILED", "INVALID_CONTENT", "Thiếu địa chỉ")
    assert einvoice["provider_ref"] is None and outbox["state"] == "DEAD" and outbox["attempt"] == 1


async def test_s6_w_unexpected_provider_exception_is_treated_as_transient(client, shop, session_factory, fake):
    await _queued(client, shop, session_factory)
    fake.will(RuntimeError("boom"))
    now = utcnow() + timedelta(seconds=1)

    result = await _drain(session_factory, fake, shop, now)

    (einvoice,), (outbox,) = await einvoices_of(shop["store_id"]), await outbox_of(shop["store_id"])
    assert result.retry == 1 and einvoice["status"] == "PENDING" and outbox["state"] == "PENDING"
    assert outbox["next_attempt_at"] > now and outbox["attempt"] == 1
    await _drain(session_factory, fake, shop, now + timedelta(hours=1))
    assert (await einvoices_of(shop["store_id"]))[0]["status"] == "ISSUED"


async def test_s6_w_due_time_and_lock_boundaries(client, shop, session_factory, fake):
    await _queued(client, shop, session_factory)
    (outbox,) = await outbox_of(shop["store_id"])
    due = utcnow() + timedelta(hours=2)
    await db_execute("UPDATE einvoice_outbox SET next_attempt_at = :t WHERE id = :i", t=due, i=outbox["id"])

    early = await _drain(session_factory, fake, shop, due - timedelta(seconds=1))
    on_time = await _drain(session_factory, fake, shop, due)                              # next_attempt_at <= now

    assert (early.sent, on_time.sent) == (0, 1)
    assert (await einvoices_of(shop["store_id"]))[0]["status"] == "ISSUED"


async def test_s6_w_stuck_sending_row_is_reclaimed_only_after_locked_until_with_the_same_key(client, shop, session_factory, fake):
    await _queued(client, shop, session_factory)
    (outbox,) = await outbox_of(shop["store_id"])
    lock = utcnow() + timedelta(hours=1)
    await db_execute("UPDATE einvoice_outbox SET state = 'SENDING', locked_until = :l, attempt = 1 WHERE id = :i",
                     l=lock, i=outbox["id"])                                              # a crashed worker left this

    inside = [await _drain(session_factory, fake, shop, lock - timedelta(seconds=1)),
              await _drain(session_factory, fake, shop, lock)]                            # `locked_until < now` is strict
    after = await _drain(session_factory, fake, shop, lock + timedelta(seconds=1))

    (done,) = await outbox_of(shop["store_id"])
    assert [r.sent for r in inside] == [0, 0] and after.sent == 1 and fake.calls == fake.ops("issue")
    assert fake.ops("issue")[0].key == outbox["id"] and done["state"] == "DONE" and done["attempt"] == 2


async def test_s6_w_drain_takes_at_most_batch_size_rows(client, shop, session_factory, fake):
    await register_directly(shop["store_id"])
    for _ in range(5):
        await sell_one(client, shop)
    await _scan(session_factory, shop)

    sent = [(await _drain(session_factory, fake, shop, batch=2)).sent for _ in range(4)]

    assert sent == [2, 2, 1, 0] and len(fake.stored) == 5 and len({c.key for c in fake.calls}) == 5


async def test_s6_w_timeout_after_the_provider_processed_does_not_duplicate_on_the_real_mock(client, shop, session_factory,
                                                                                              mock, use_provider):
    use_provider(mock.provider)
    assert (await client.post(f"{BASE}/registration", headers=shop["admin"])).status_code == 200
    invoice = await sell_one(client, shop)
    await _scan(session_factory, shop)
    mock.transport.lose_next = 1                                                          # delivered, answer lost
    now = utcnow() + timedelta(seconds=1)

    first = await _drain(session_factory, mock.provider, shop, now)
    assert first.retry == 1 and len(await mock.invoices()) == 1                           # processed on the provider side
    assert (await einvoices_of(shop["store_id"]))[0]["status"] == "PENDING"
    second = await _drain(session_factory, mock.provider, shop, now + timedelta(hours=1))

    (einvoice,), docs = await einvoices_of(shop["store_id"]), await mock.invoices()
    assert second.done == 1 and einvoice["status"] == "ISSUED" and len(docs) == 1
    assert docs[0]["pos_invoice_id"] == invoice["id"] and einvoice["provider_ref"] == docs[0]["provider_ref"]
    assert einvoice["number"] == 1 and einvoice["tax_authority_code"].startswith("MOCK-")


async def test_s6_w_received_answer_waits_and_sync_polls_only_after_60_seconds(client, shop, session_factory, fake):
    await _queued(client, shop, session_factory)
    fake.receive_only = True
    await _drain(session_factory, fake, shop)

    (einvoice,), (outbox,) = await einvoices_of(shop["store_id"]), await outbox_of(shop["store_id"])
    assert einvoice["status"] == "PENDING" and einvoice["provider_ref"] and outbox["state"] == "DONE"
    updated = utcnow()
    await db_execute("UPDATE invoice_einvoices SET updated_at = :u WHERE id = :i", u=updated, i=str(einvoice["id"]))
    store = _store(shop)

    polled = [await sync_pending_once(session_factory, fake, now=updated + timedelta(seconds=s), store_id=store)
              for s in (59, 60)]
    assert polled == [0, 0]
    assert await sync_pending_once(session_factory, fake, now=updated + timedelta(seconds=61), store_id=store) == 1
    assert (await einvoices_of(shop["store_id"]))[0]["status"] == "ISSUED"


async def test_s6_w_rejected_adjustment_leaves_original_issued_and_flags_needs_adjustment_until_retried(
        client, shop, session_factory, fake, use_provider):
    use_provider(fake)
    invoice = await _queued(client, shop, session_factory, quantity="3")
    await _drain(session_factory, fake, shop)
    await do_return(client, shop["staff"], invoice, [rline(invoice["lines"][0]["id"], "1")], shop["cash"])
    await _scan(session_factory, shop)
    fake.will(ProviderRejected("ADJUSTMENT_EXCEEDS_ORIGINAL", "Vượt giá trị còn lại"))

    await _drain(session_factory, fake, shop)

    original, adjustment = await einvoices_of(shop["store_id"])
    assert original["status"] == "ISSUED" and adjustment["status"] == "FAILED"
    listing = {i["kind"]: i for i in (await client.get(BASE, headers=shop["admin"])).json()["items"]}
    assert listing["ORIGINAL"]["needs_adjustment"] is True and listing["ADJUSTMENT"]["status"] == "FAILED"
    retried = await client.post(f"{BASE}/{adjustment['id']}/retry", headers=shop["admin"])
    assert retried.status_code == 200 and retried.json()["action"] == "REQUEUED"
    await _drain(session_factory, fake, shop, utcnow() + timedelta(minutes=5))
    listing = {i["kind"]: i for i in (await client.get(BASE, headers=shop["admin"])).json()["items"]}
    assert listing["ORIGINAL"]["needs_adjustment"] is False and listing["ADJUSTMENT"]["status"] == "ISSUED"


async def test_s6_w_worker_still_sends_when_the_subscription_expired(client, shop, session_factory, fake, monkeypatch):
    await _queued(client, shop, session_factory)
    monkeypatch.setattr(settings, "ENFORCE_SUBSCRIPTION_READ_ONLY", True)
    await db_execute("UPDATE store_subscriptions SET status = 'EXPIRED' WHERE store_id = :s", s=shop["store_id"])

    result = await _drain(session_factory, fake, shop)

    assert result.done == 1 and (await einvoices_of(shop["store_id"]))[0]["status"] == "ISSUED"


# ======================================================================================================== A API

async def _failed(client, shop, session_factory, fake):
    await _queued(client, shop, session_factory)
    fake.will(ProviderRejected("INVALID_CONTENT", "Thiếu địa chỉ"))
    await _drain(session_factory, fake, shop)
    (row,) = await einvoices_of(shop["store_id"])
    assert row["status"] == "FAILED"
    return row


async def test_s6_a_retry_path_takes_the_einvoice_id_as_the_spec_says(client, shop, session_factory, fake, use_provider):
    """Decision of the review round: the path keeps `/tax/einvoices/{einvoice_id}/retry` (ADR 7.3, 9.4 and spec 16 now say
    so). Calling it with the e-invoice id works; the sale `invoice_id` is not an e-invoice and is a 404."""
    use_provider(fake)
    failed = await _failed(client, shop, session_factory, fake)

    res = await client.post(f"{BASE}/{failed['id']}/retry", headers=shop["admin"])

    assert res.status_code == 200, res.text
    assert (await client.post(f"{BASE}/{failed['invoice_id']}/retry", headers=shop["admin"])).status_code == 404


async def test_s6_a_retry_twice_keeps_one_live_outbox_and_parallel_retries_do_not_crash(client, shop, session_factory,
                                                                                         fake, use_provider):
    use_provider(fake)
    failed = await _failed(client, shop, session_factory, fake)

    first = await client.post(f"{BASE}/{failed['id']}/retry", headers=shop["admin"])
    second = await client.post(f"{BASE}/{failed['id']}/retry", headers=shop["admin"])
    parallel = await asyncio.gather(*[client.post(f"{BASE}/{failed['id']}/retry", headers=shop["admin"]) for _ in range(3)])

    assert (first.json()["action"], second.json()["action"]) == ("REQUEUED", "DUE_NOW")
    assert all(r.status_code == 200 for r in parallel), [r.text for r in parallel]
    live = [o for o in await outbox_of(shop["store_id"]) if o["state"] in ("PENDING", "SENDING")]
    dead = [o for o in await outbox_of(shop["store_id"]) if o["state"] == "DEAD"]
    assert len(live) == 1 and len(dead) == 1


async def test_s6_a_registration_with_blank_tax_code_is_422_and_provider_untouched(client, fake, use_provider):
    use_provider(fake)
    shop = await shop_with_tax_code(client)
    for blank in ("", "   "):
        await db_execute("UPDATE stores SET tax_code = :t WHERE id = :s", t=blank, s=shop["store_id"])
        res = await client.post(f"{BASE}/registration", headers=shop["admin"])
        assert res.status_code == 422 and res.json()["code"] == "TAX_CODE_REQUIRED", (blank, res.text)
    assert fake.calls == []


async def _profile(client, shop, prior):
    res = await client.put("/api/v1/tax/profiles/2026", headers=shop["admin"], json={**PERCENT, "prior_year_revenue": prior})
    assert res.status_code == 200, res.text


def _today(monkeypatch, y, m, d, hour=12):
    moment = _vn(y, m, d, hour).astimezone(timezone.utc)
    monkeypatch.setattr(einvoice_controller, "utcnow", lambda: moment)


@pytest.mark.parametrize("today, overdue", [((2026, 1, 30), False), ((2026, 1, 31), False), ((2026, 2, 1), True)])
async def test_s6_a_prior_year_over_1b_deadline_is_jan_31_and_overdue_only_after_it(client, shop, monkeypatch, today, overdue):
    await _profile(client, shop, 2_000_000_000)
    _today(monkeypatch, *today)

    body = (await client.get(f"{BASE}/registration", headers=shop["admin"])).json()

    assert body["einvoice_status"] == "REQUIRED_PENDING_REGISTRATION" and body["einvoice_deadline"] == "2026-01-31"
    assert body["overdue"] is overdue and body["registration_status"] == "NONE"


@pytest.mark.parametrize("today, overdue", [((2026, 3, 15), False), ((2026, 4, 30), False), ((2026, 5, 1), True)])
async def test_s6_a_crossing_1b_in_q1_gives_deadline_end_of_quarter_plus_30_days(client, shop, monkeypatch, today, overdue):
    await _profile(client, shop, 0)
    product = await make_product(client, shop["admin"], price=1_500_000_000, stock="5")
    invoice = await sell(client, shop["staff"], [item(product, "1")], [pay("CASH", shop["cash"], 1_500_000_000)])
    await _move_sale(invoice, _vn(2026, 2, 15, 12))
    _today(monkeypatch, *today)

    body = (await client.get(f"{BASE}/registration", headers=shop["admin"])).json()

    assert body["einvoice_status"] == "REQUIRED_PENDING_REGISTRATION" and body["einvoice_deadline"] == "2026-04-30"
    assert body["overdue"] is overdue


async def test_s6_a_registered_store_under_obligation_is_registered_and_not_overdue(client, shop, fake, use_provider, monkeypatch):
    use_provider(fake)
    await _profile(client, shop, 2_000_000_000)
    _today(monkeypatch, 2026, 6, 1)
    assert (await client.get(f"{BASE}/registration", headers=shop["admin"])).json()["overdue"] is True

    res = await client.post(f"{BASE}/registration", headers=shop["admin"])

    assert res.json()["registration_status"] == "ACCEPTED" and res.json()["einvoice_status"] == "REGISTERED"
    assert res.json()["overdue"] is False


@pytest.mark.parametrize("day_offset, hour, minute, second, listed", [
    (-1, 23, 59, 59, False), (0, 0, 0, 0, True), (0, 23, 59, 59, True), (1, 0, 0, 0, False)])
async def test_s6_a_missing_date_range_is_by_vietnam_calendar_day(client, shop, day_offset, hour, minute, second, listed):
    await _profile(client, shop, 2_000_000_000)                                           # obligation since 1 Jan 2026
    invoice = await sell_one(client, shop)
    day = datetime(2026, 5, 10, tzinfo=VN_TZ) + timedelta(days=day_offset)
    await _move_sale(invoice, day.replace(hour=hour, minute=minute, second=second))

    res = await client.get(f"{BASE}/missing", headers=shop["admin"], params={"from": "2026-05-10", "to": "2026-05-10"})

    assert res.status_code == 200
    assert (invoice["id"] in [i["invoice_id"] for i in res.json()["items"]]) is listed
    assert res.json()["count"] == len(res.json()["items"])


# ======================================================================================================== R reconciliation

def _this_quarter():
    today = vn_date(utcnow())
    return {"tax_year": today.year, "quarter": quarter_of(today)}


async def _issued_with_mock(client, session_factory, mock, shop):
    res = await client.post(f"{BASE}/registration", headers=shop["admin"])
    assert res.status_code == 200 and res.json()["registration_status"] == "ACCEPTED", res.text


async def test_s6_r_four_kinds_of_mismatch_at_once(client, shop, session_factory, fake, use_provider):
    use_provider(fake)
    await register_directly(shop["store_id"])
    ok_amount = await sell_one(client, shop)                                              # will be ISSUED, provider differs
    pending = await sell_one(client, shop)                                                # never sent
    three = await sell_one(client, shop, quantity="3")                                    # ISSUED, then partially returned
    await _scan(session_factory, shop)
    rows = {str(e["invoice_id"]): e for e in await einvoices_of(shop["store_id"])}
                                                                                           # drain everything but `pending`
    await db_execute("UPDATE einvoice_outbox SET next_attempt_at = now() + interval '30 days' WHERE einvoice_id = :e",
                     e=str(rows[pending["id"]]["id"]))
    await _drain(session_factory, fake, shop)
    ret = await do_return(client, shop["staff"], three, [rline(three["lines"][0]["id"], "1")], shop["cash"])
    await db_execute("UPDATE return_orders SET total_refund_amount = total_refund_amount - 7 WHERE id = :r", r=ret["id"])
    await _scan(session_factory, shop)                                                    # ADJUSTMENT stays PENDING
    rows = {str(e["invoice_id"]): e for e in await einvoices_of(shop["store_id"], "ORIGINAL")}
    fake.listing = [
        {"provider_ref": rows[ok_amount["id"]]["provider_ref"], "total_amount": PRICE + 500, "pos_invoice_code": "A"},
        {"provider_ref": rows[three["id"]]["provider_ref"], "total_amount": 3 * PRICE, "pos_invoice_code": "B"},
        {"provider_ref": "FAKE-STRAY", "total_amount": 7_000, "pos_invoice_code": "NGOAI-POS"}]

    res = await client.get(f"{BASE}/reconciliation", headers=shop["admin"], params=_this_quarter())

    body = res.json()
    assert res.status_code == 200, res.text
    by_reason = {i["reason"]: i for i in body["items"]}
    assert sorted(by_reason) == ["ADJUSTMENT_NOT_ISSUED", "AMOUNT_MISMATCH", "NOT_ISSUED", "PROVIDER_ONLY"]
    assert body["item_count"] == 4
    assert by_reason["NOT_ISSUED"]["invoice_id"] == pending["id"] and by_reason["NOT_ISSUED"]["pos_amount"] == PRICE
    assert by_reason["ADJUSTMENT_NOT_ISSUED"]["pos_amount"] == -PRICE  # minus the sum of the return lines
    assert (by_reason["AMOUNT_MISMATCH"]["pos_amount"], by_reason["AMOUNT_MISMATCH"]["provider_amount"]) == (PRICE, PRICE + 500)
    assert by_reason["PROVIDER_ONLY"]["invoice_id"] is None and by_reason["PROVIDER_ONLY"]["provider_amount"] == 7_000
    assert body["pos_revenue"] == PRICE + PRICE + 3 * PRICE - PRICE                      # sales minus the return
    assert body["einvoice_total"] == PRICE + 500 + 3 * PRICE + 7_000
    assert body["difference"] == body["pos_revenue"] - body["einvoice_total"]


async def test_s6_r_end_of_day_received_documents_do_not_count_until_closed_and_synced(client, shop, session_factory, mock,
                                                                                         use_provider):
    use_provider(mock.provider)
    await _issued_with_mock(client, session_factory, mock, shop)
    first = await sell_one(client, shop)
    await _scan(session_factory, shop)
    await _drain(session_factory, mock.provider, shop)
    await mock.faults(issue_mode="END_OF_DAY")
    second = await sell_one(client, shop)
    await _scan(session_factory, shop)
    await _drain(session_factory, mock.provider, shop)
    params = _this_quarter()

    open_day = (await client.get(f"{BASE}/reconciliation", headers=shop["admin"], params=params)).json()

    assert open_day["pos_revenue"] == int(first["payment_amount"]) + int(second["payment_amount"])
    assert open_day["einvoice_total"] == int(first["payment_amount"])                    # RECEIVED is not ISSUED
    assert [(i["reason"], i["invoice_id"]) for i in open_day["items"]] == [("NOT_ISSUED", second["id"])]
    closed = await mock.http.post("/v1/batches/close-day", headers={"X-Api-Key": "test-mock-key"})
    assert closed.status_code == 200 and closed.json()["closed"] == 1
    await sync_pending_once(session_factory, mock.provider, now=utcnow() + timedelta(hours=1), store_id=_store(shop))

    settled = (await client.get(f"{BASE}/reconciliation", headers=shop["admin"], params=params)).json()
    assert settled["difference"] == 0 and settled["items"] == []
    assert [e["status"] for e in await einvoices_of(shop["store_id"])] == ["ISSUED", "ISSUED"]


async def test_s6_r_quarter_boundary_uses_vietnam_time(client, shop, session_factory, mock, use_provider):
    use_provider(mock.provider)
    await _issued_with_mock(client, session_factory, mock, shop)
    await db_execute("UPDATE einvoice_provider_configs SET registered_at = :t, issuing_since = :t WHERE store_id = :s",
                     t=datetime(2026, 1, 1, tzinfo=timezone.utc), s=shop["store_id"])
    last_q1, first_q2 = await sell_one(client, shop), await sell_one(client, shop, quantity="2")
    await _move_sale(last_q1, _vn(2026, 3, 31, 23, 59, 59))
    await _move_sale(first_q2, _vn(2026, 4, 1, 0, 0, 0))
    await _scan(session_factory, shop)
    await _drain(session_factory, mock.provider, shop)

    q1 = (await client.get(f"{BASE}/reconciliation", headers=shop["admin"], params={"tax_year": 2026, "quarter": 1})).json()
    q2 = (await client.get(f"{BASE}/reconciliation", headers=shop["admin"], params={"tax_year": 2026, "quarter": 2})).json()

    assert (q1["pos_revenue"], q1["einvoice_total"], q1["items"]) == (PRICE, PRICE, [])
    assert (q2["pos_revenue"], q2["einvoice_total"], q2["items"]) == (2 * PRICE, 2 * PRICE, [])
    assert q1["period_end"] == q2["period_start"] or q1["period_end"][:10] == "2026-03-31"


@pytest.mark.parametrize("params, code", [
    ({"tax_year": 2026, "quarter": 0}, "VALIDATION_FAILED"), ({"tax_year": 2026, "quarter": 5}, "VALIDATION_FAILED"),
    ({"tax_year": 1999, "quarter": 1}, "TAX_PERIOD_INVALID"), ({"quarter": 1}, "VALIDATION_FAILED"),
    ({"tax_year": 2026}, "VALIDATION_FAILED")])
async def test_s6_r_bad_parameters_are_400(client, shop, fake, use_provider, params, code):
    use_provider(fake)

    res = await client.get(f"{BASE}/reconciliation", headers=shop["admin"], params=params)

    assert res.status_code == 400 and res.json()["code"] == code, res.text


async def test_s6_r_without_provider_is_503(client, shop):
    res = await client.get(f"{BASE}/reconciliation", headers=shop["admin"], params=_this_quarter())

    assert res.status_code == 503 and res.json()["code"] == "EINVOICE_PROVIDER_UNAVAILABLE"


# ======================================================================================================== X isolation

async def test_s6_x_two_stores_on_the_same_mock_never_see_each_other(client, session_factory, mock, use_provider):
    use_provider(mock.provider)
    a, b = await shop_with_tax_code(client), await shop_with_tax_code(client)
    for s in (a, b):
        await _issued_with_mock(client, session_factory, mock, s)
    sale_a, sale_b = await sell_one(client, a), await sell_one(client, b, quantity="2")
    for s in (a, b):
        await _scan(session_factory, s)
        await _drain(session_factory, mock.provider, s)

    ra = (await client.get(f"{BASE}/reconciliation", headers=a["admin"], params=_this_quarter())).json()
    rb = (await client.get(f"{BASE}/reconciliation", headers=b["admin"], params=_this_quarter())).json()
    list_a = (await client.get(BASE, headers=a["admin"])).json()["items"]

    assert (ra["pos_revenue"], ra["einvoice_total"], ra["items"]) == (int(sale_a["payment_amount"]),) * 2 + ([],)
    assert (rb["pos_revenue"], rb["einvoice_total"], rb["items"]) == (int(sale_b["payment_amount"]),) * 2 + ([],)
    assert [i["invoice_id"] for i in list_a] == [sale_a["id"]]
    other_ref = (await einvoices_of(b["store_id"]))[0]
    assert (await client.get(f"{BASE}/{other_ref['id']}", headers=a["admin"])).status_code == 404
    assert (await client.post(f"{BASE}/{other_ref['id']}/retry", headers=a["admin"])).status_code == 404
    assert (await client.get(f"{BASE}/registration", headers=a["admin"])).json()["registration_ref"] != \
        (await client.get(f"{BASE}/registration", headers=b["admin"])).json()["registration_ref"]


async def test_s6_x_permissions_registration_and_reconciliation_for_granted_staff(client, shop, fake, use_provider):
    use_provider(fake)
    viewer = await ready_staff(client, shop["admin"], role="STAFF", permissions={"grant": ["tax.view"]}, label="v")
    nobody = await ready_staff(client, shop["admin"], role="MANAGER", label="m")
    params = _this_quarter()

    assert (await client.get(f"{BASE}/reconciliation", headers=viewer["headers"], params=params)).status_code == 200
    assert (await client.get(f"{BASE}/reconciliation", headers=nobody["headers"], params=params)).status_code == 403
    assert (await client.post(f"{BASE}/registration", headers=viewer["headers"])).status_code == 403
    assert fake.calls == []
