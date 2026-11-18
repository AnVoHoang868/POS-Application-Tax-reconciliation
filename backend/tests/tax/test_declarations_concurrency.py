"""S5: concurrent finalize, concurrent DRAFT creation, and the lock order between finalize and the M9 period guard
(ADR 8: finalize takes `tax_profiles` FOR UPDATE; M9 holds it FOR SHARE, so a quarter cannot close in the middle of a
period check)."""
import asyncio
import uuid
from datetime import datetime, timedelta, timezone

from sqlalchemy import text
from sqlalchemy.ext.asyncio import create_async_engine
from sqlalchemy.pool import NullPool

from app.core.config import settings
from app.modules.tax.engine.periods import VN_TZ, quarter_of
from tests.helpers import db_execute
from tests.tax.declaration_api_helpers import (
    DECL, PERCENT, clock, create, finalize, preview, put_profile, quarter, seed_case_b,
)
from tests.tax.source_helpers import EXPENSES, make_category, shop_with_cash

__all__ = ["clock"]


async def wait_for_lock_waiters(count: int, timeout: float = 15.0) -> None:
    """Block until `count` sessions of this database wait for a lock (no sleeping: the lock queue is observed)."""
    deadline = asyncio.get_running_loop().time() + timeout
    while True:
        waiting = (await db_execute("SELECT count(*) FROM pg_stat_activity WHERE datname = current_database() "
                                    "AND wait_event_type = 'Lock'"))[0][0]
        if waiting >= count:
            return
        assert asyncio.get_running_loop().time() < deadline, f"only {waiting} of {count} sessions are waiting for a lock"
        await asyncio.sleep(0.05)


async def _finalize_behind_a_profile_lock(client, shop, declaration_id: str, hashes: list[str]) -> list:
    """Hold `tax_profiles` FOR UPDATE, queue one finalize per hash (in the given order, each seen waiting before the
    next starts), then release. The lock queue is FIFO, so the order of the outcomes is the order of `hashes`."""
    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    tasks = []
    try:
        async with engine.connect() as holder:
            await holder.execute(text("SELECT id FROM tax_profiles WHERE store_id = :s AND tax_year = 2026 FOR UPDATE"),
                                 {"s": shop["store_id"]})
            for position, claimed in enumerate(hashes, start=1):
                tasks.append(asyncio.create_task(finalize(client, shop["admin"], declaration_id, claimed)))
                await wait_for_lock_waiters(position)
            await holder.rollback()
        return list(await asyncio.wait_for(asyncio.gather(*tasks), 60))
    finally:
        await engine.dispose()


async def _ready(client):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    await seed_case_b(client, shop)
    return shop


async def test_two_concurrent_finalize_finalize_once(client):
    shop = await _ready(client)
    seen = (await preview(client, shop["admin"], quarter(3))).json()
    made = (await create(client, shop["admin"], quarter(3))).json()

    results = await asyncio.gather(*[finalize(client, shop["admin"], made["id"], seen["inputs_hash"])
                                     for _ in range(2)])

    assert [r.status_code for r in results] == [200, 200], [r.text for r in results]
    assert results[0].json()["finalized_at"] == results[1].json()["finalized_at"]
    audits = await db_execute("SELECT count(*) FROM audit_logs WHERE store_id = :s AND action_type = "
                              "'DECLARATION_FINALIZE'", s=shop["store_id"])
    assert audits[0][0] == 1
    assert (await client.get(f"{DECL}/{made['id']}", headers=shop["admin"])).json()["status"] == "FINALIZED"


async def test_finalize_with_a_wrong_hash_queued_first_is_stale_and_the_right_one_then_wins(client):
    shop = await _ready(client)
    seen = (await preview(client, shop["admin"], quarter(3))).json()
    made = (await create(client, shop["admin"], quarter(3))).json()

    wrong, right = await _finalize_behind_a_profile_lock(client, shop, made["id"], ["e" * 64, seen["inputs_hash"]])

    assert (wrong.status_code, wrong.json()["code"]) == (409, "TAX_DRAFT_STALE")
    assert right.status_code == 200 and right.json()["status"] == "FINALIZED"


async def test_finalize_with_the_right_hash_queued_first_wins_and_the_wrong_one_finds_it_closed(client):
    shop = await _ready(client)
    seen = (await preview(client, shop["admin"], quarter(3))).json()
    made = (await create(client, shop["admin"], quarter(3))).json()

    right, wrong = await _finalize_behind_a_profile_lock(client, shop, made["id"], [seen["inputs_hash"], "e" * 64])

    assert right.status_code == 200 and right.json()["status"] == "FINALIZED"
    assert (wrong.status_code, wrong.json()["code"]) == (409, "TAX_DECLARATION_FINALIZED")
    assert (await db_execute("SELECT count(*) FROM tax_declarations WHERE id = :i AND status = 'FINALIZED'",
                             i=made["id"]))[0][0] == 1


async def test_concurrent_create_draft_makes_exactly_one_draft(client):
    shop = await _ready(client)

    results = await asyncio.gather(*[create(client, shop["admin"], quarter(2)) for _ in range(4)])

    assert sorted(r.status_code for r in results) == [200, 200, 200, 201], [r.text for r in results]
    assert len({r.json()["id"] for r in results}) == 1
    assert (await db_execute("SELECT count(*) FROM tax_declarations WHERE store_id = :s", s=shop["store_id"])
            )[0][0] == 1


async def test_concurrent_amend_makes_one_amendment(client):
    shop = await _ready(client)
    seen = (await preview(client, shop["admin"], quarter(3))).json()
    made = (await create(client, shop["admin"], quarter(3))).json()
    await finalize(client, shop["admin"], made["id"], seen["inputs_hash"])

    results = await asyncio.gather(*[client.post(f"{DECL}/{made['id']}/amend", headers=shop["admin"])
                                     for _ in range(3)])

    assert sorted(r.status_code for r in results) == [201, 409, 409], [r.text for r in results]
    assert {r.json()["code"] for r in results if r.status_code == 409} == {"TAX_DRAFT_EXISTS"}
    created = next(r.json()["id"] for r in results if r.status_code == 201)
    assert {r.json()["details"]["declaration_id"] for r in results if r.status_code == 409} == {created}
    amendments = await db_execute("SELECT amendment_no FROM tax_declarations WHERE store_id = :s ORDER BY 1",
                                  s=shop["store_id"])
    assert amendments == [(0,), (1,)]


async def test_finalize_waits_for_an_m9_writer_holding_the_profile_lock(client):
    """Simulates an M9 transaction in the middle of its period check (FOR SHARE on `tax_profiles`): finalize must
    wait for it, so the quarter cannot close between that check and the expense write."""
    shop = await _ready(client)
    seen = (await preview(client, shop["admin"], quarter(3))).json()
    made = (await create(client, shop["admin"], quarter(3))).json()
    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    try:
        async with engine.connect() as holder:
            await holder.execute(text("SELECT id FROM tax_profiles WHERE store_id = :s AND tax_year = 2026 "
                                      "FOR SHARE"), {"s": shop["store_id"]})
            task = asyncio.create_task(finalize(client, shop["admin"], made["id"], seen["inputs_hash"]))
            await wait_for_lock_waiters(1)
            assert not task.done()                                         # blocked behind the M9 lock
            await holder.rollback()
            res = await asyncio.wait_for(task, 30)
    finally:
        await engine.dispose()
    assert res.status_code == 200 and res.json()["status"] == "FINALIZED"


async def test_expense_create_waits_while_finalize_holds_the_profile_lock(client):
    """The mirror image: while a finalize holds `tax_profiles` FOR UPDATE, an M9 expense dated into the quarter waits,
    and after the quarter is closed it is refused."""
    shop = await _ready(client)
    category = await make_category(client, shop)
    yesterday = datetime.now(timezone.utc) - timedelta(days=1)
    local = yesterday.astimezone(VN_TZ)
    if local.year != 2026:                                                 # the lock row is the profile of that year
        await put_profile(client, shop, PERCENT, year=local.year)
    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    try:
        async with engine.connect() as holder:
            await holder.execute(text("SELECT id FROM tax_profiles WHERE store_id = :s AND tax_year = :y "
                                      "FOR UPDATE"), {"s": shop["store_id"], "y": local.year})
            payload = {"id": str(uuid.uuid4()), "category_id": category["id"], "account_id": shop["cash"]["id"],
                       "amount": 100_000, "expense_time": yesterday.isoformat()}
            task = asyncio.create_task(client.post(EXPENSES, headers=shop["admin"], json=payload))
            await wait_for_lock_waiters(1)
            assert not task.done()                                         # blocked behind the finalize lock
            await holder.execute(text(
                "INSERT INTO tax_declarations (id, store_id, tax_year, period_type, period_no, form_code, status, "
                "due_date, finalized_at, rule_set_id, engine_version, inputs_hash, result_json, created_by) "
                "SELECT gen_random_uuid(), :s, :y, 'QUARTER', :q, '01/CNKD', 'FINALIZED', '2030-01-01', now(), "
                "(SELECT id FROM tax_rule_sets WHERE code = 'HKD_2026_V1'), 'm11-engine/2', repeat('a', 64), "
                "'{}'::jsonb, id FROM users WHERE store_id = :s LIMIT 1"),
                {"s": shop["store_id"], "y": local.year, "q": quarter_of(local.date())})
            await holder.commit()                                          # the quarter closes, lock released
            res = await asyncio.wait_for(task, 30)
    finally:
        await engine.dispose()
    assert res.status_code == 409 and res.json()["code"] == "TAX_PERIOD_FINALIZED", res.text
    assert (await db_execute("SELECT count(*) FROM expenses WHERE id = :i", i=payload["id"]))[0][0] == 0
