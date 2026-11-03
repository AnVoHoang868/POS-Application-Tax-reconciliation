"""M10 round B1: the public surface of M5 for M10 (`pos/bank_match.py`) on real PostgreSQL."""
from __future__ import annotations

import uuid
from datetime import datetime, timedelta, timezone

import pytest

from app.modules.pos import bank_match
from app.modules.pos.bank_match import ConfirmStatus
from app.modules.reconciliation.matching import rank_suggestions
from tests.helpers import db_execute
from tests.m3_helpers import db_session
from tests.pos.pos_helpers import item, make_product, new_shop, pay, sell




@pytest.fixture
async def shop(client):
    s = await new_shop(client, with_staff=False)
    s["product"] = await make_product(client, s["admin"], price=1_000, stock="100000")
    return s


async def pending(client, shop, amount):
    inv = await sell(client, shop["admin"], [item(shop["product"], str(amount // 1000))],
                     [pay("VIETQR", shop["bank"], amount)])
    return inv, inv["payments"][0]


async def test_find_by_transfer_codes_and_get_snapshots_are_store_scoped(client, shop):
    _, p = await pending(client, shop, 5_000)
    other = await new_shop(client, with_staff=False)
    store, other_store = uuid.UUID(shop["store_id"]), uuid.UUID(other["store_id"])
    async with db_session() as db:
        found = await bank_match.find_by_transfer_codes(db, store, [p["transfer_code"], "PTNOTEXIST9"])
        assert set(found) == {p["transfer_code"]}
        snap = found[p["transfer_code"]]
        assert (snap.amount, snap.status, snap.invoice_status, snap.account_id) == (
            5_000, "PENDING", "PENDING_PAYMENT", uuid.UUID(shop["bank"]["id"]))
        assert snap.confirmation_source is None and snap.pending_expires_at is not None
        assert await bank_match.find_by_transfer_codes(db, other_store, [p["transfer_code"]]) == {}
        assert (await bank_match.get_snapshots(db, store, [uuid.UUID(p["id"])]))[uuid.UUID(p["id"])] == snap
        assert await bank_match.get_snapshots(db, other_store, [uuid.UUID(p["id"])]) == {}


async def test_confirm_requires_the_invoice_lock(client, shop):
    NOW = datetime.now(timezone.utc)
    _, p = await pending(client, shop, 5_000)
    async with db_session() as db:
        with pytest.raises(RuntimeError):
            await bank_match.confirm_by_bank_match(db, store_id=uuid.UUID(shop["store_id"]),
                                                   payment_id=uuid.UUID(p["id"]), actor_id=uuid.uuid4(), now=NOW)


async def test_confirm_outcomes_and_no_commit(client, shop):
    NOW = datetime.now(timezone.utc)
    inv, p = await pending(client, shop, 5_000)
    store, pid = uuid.UUID(shop["store_id"]), uuid.UUID(p["id"])
    admin = uuid.UUID(str(shop["admin_id"]))
    async with db_session() as db:
        locked = await bank_match.lock_invoices_of(db, store, [pid])
        assert locked[pid].status == "PENDING"
        first = await bank_match.confirm_by_bank_match(db, store_id=store, payment_id=pid, actor_id=admin, now=NOW)
        assert first.status is ConfirmStatus.CONFIRMED
        again = await bank_match.confirm_by_bank_match(db, store_id=store, payment_id=pid, actor_id=admin, now=NOW)
        assert (again.status, again.confirmation_source) == (ConfirmStatus.ALREADY_CONFIRMED, "BANK_MATCH")
        await db.rollback()                                   # M5 never committed: nothing persisted
    assert (await db_execute("SELECT status FROM invoice_payments WHERE id = :i", i=pid))[0][0] == "PENDING"
    async with db_session() as db:                            # the lock registry is forgotten after the rollback
        with pytest.raises(RuntimeError):
            await bank_match.confirm_by_bank_match(db, store_id=store, payment_id=pid, actor_id=admin, now=NOW)


async def test_overdue_invoice_is_expired_and_not_cancelled(client, shop):
    NOW = datetime.now(timezone.utc)
    inv, p = await pending(client, shop, 5_000)
    store, pid = uuid.UUID(shop["store_id"]), uuid.UUID(p["id"])
    async with db_session() as db:
        await bank_match.lock_invoices_of(db, store, [pid])
        late = await bank_match.confirm_by_bank_match(
            db, store_id=store, payment_id=pid, actor_id=uuid.uuid4(), now=NOW + timedelta(days=1))
        assert late.status is ConfirmStatus.EXPIRED
        await db.rollback()
    assert (await db_execute("SELECT status FROM invoices WHERE id = CAST(:i AS uuid)", i=inv["id"]))[0][0] \
        == "PENDING_PAYMENT"


async def test_find_pending_suggestions_agrees_with_the_pure_ranking(client, shop):
    NOW = datetime.now(timezone.utc)
    account = uuid.UUID(shop["bank"]["id"])
    store = uuid.UUID(shop["store_id"])
    amounts = [279_000, 279_000, 280_000, 277_000, 100_000, 281_000]
    created = [await pending(client, shop, a) for a in amounts]
    async with db_session() as db:
        before = NOW + timedelta(minutes=5)
        got = await bank_match.find_pending_suggestions(db, store, account, 279_000, before)
        everything = list((await bank_match.get_snapshots(
            db, store, [uuid.UUID(p["id"]) for _, p in created])).values())
    expected = rank_suggestions(279_000, before, everything, account_id=account)
    assert [s.payment_id for s in got] == [e.payment.payment_id for e in expected]
    assert len(got) == 5 and 100_000 not in {s.amount for s in got}        # 100,000 is far outside 1%
    assert [s.amount for s in got[:2]] == [279_000, 279_000]
