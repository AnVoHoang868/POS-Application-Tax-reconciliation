"""Migration t4d6f8a0c2e4 (ADR-M11-0002 S10e): `einvoice_outbox.tracking_path` and `unknown_since` on a temporary database.

Built like the S10a/S10b migration tests: `create_all` is the expected schema, the revision is stamped, the real Alembic
downgrades one step (both columns disappear, every other column and row stays) and upgrades again (the schema equals
`create_all`). Sample rows written before the revision keep NULL in `tracking_path`; rows that are already UNKNOWN get
`unknown_since = updated_at` so their 72 h lookup window starts at their last change, not at "never"."""
import pytest
from alembic import command
from alembic.script import ScriptDirectory
from sqlalchemy import inspect, text
from sqlalchemy.ext.asyncio import create_async_engine
from sqlalchemy.pool import NullPool

from app.db.session import Base
from tests.tax.einvoice.test_einvoice_sepay_migration import _execute, _seed_mock_rows
from tests.tax.test_tax_rules_migration import _alembic_config, _read, _run, temp_database  # noqa: F401

REVISION, PREVIOUS = "t4d6f8a0c2e4", "s3c5e7a9b1d3"
TABLE = "einvoice_outbox"
NEW = {"tracking_path", "unknown_since"}


def _signature(sync_conn) -> dict:
    insp = inspect(sync_conn)
    return {
        "columns": {c["name"]: (str(c["type"]), c["nullable"], str(c["default"])) for c in insp.get_columns(TABLE)},
        "checks": {c["name"]: c["sqltext"] for c in insp.get_check_constraints(TABLE)},
        "indexes": {i["name"]: (i["column_names"], i["unique"], i.get("dialect_options", {}).get("postgresql_where"))
                    for i in insp.get_indexes(TABLE)},
    }


async def _create_all(url) -> dict:
    engine = create_async_engine(url, poolclass=NullPool)
    try:
        async with engine.begin() as conn:
            await conn.execute(text("CREATE EXTENSION IF NOT EXISTS vector"))
            await conn.run_sync(Base.metadata.create_all)
            return await conn.run_sync(_signature)
    finally:
        await engine.dispose()


async def test_chain_is_linear_and_the_new_revision_is_the_head():
    script = ScriptDirectory.from_config(_alembic_config())

    assert script.get_revision(REVISION).down_revision == PREVIOUS
    assert script.get_heads() == ["x8b0d2f4a6c8"]  # M9 expense_categories.tax_category_code (M10 -> M11 bridge) is the head now


async def test_upgrade_matches_create_all_and_downgrade_is_reversible(temp_database):  # noqa: F811
    url, cfg = temp_database, _alembic_config()
    expected = await _create_all(url)
    await _run(command.stamp, cfg, REVISION)
    assert NEW <= set(expected["columns"]) and all(expected["columns"][c][1] for c in NEW)    # both nullable

    await _run(command.downgrade, cfg, PREVIOUS)
    after_downgrade = await _read(url, _signature)
    assert NEW.isdisjoint(after_downgrade["columns"])
    assert set(after_downgrade["columns"]) == set(expected["columns"]) - NEW                  # nothing else changed
    assert after_downgrade["checks"] == expected["checks"] and after_downgrade["indexes"] == expected["indexes"]

    await _run(command.upgrade, cfg, REVISION)

    assert await _read(url, _signature) == expected


async def test_rows_survive_both_directions_and_unknown_rows_get_their_window_start(temp_database):  # noqa: F811
    url, cfg = temp_database, _alembic_config()
    await _create_all(url)
    await _run(command.stamp, cfg, REVISION)
    await _run(command.downgrade, cfg, PREVIOUS)                       # the schema as it was before S10e
    ids = await _seed_mock_rows(url)
    await _execute(url, "INSERT INTO einvoice_outbox (id, store_id, einvoice_id, operation, payload, state, attempt, "
                        "next_attempt_at, updated_at) VALUES (gen_random_uuid(), :s, :e, 'ISSUE', '{}'::jsonb, "
                        "'UNKNOWN', 1, now(), '2026-11-18 03:00:00+00')",
                   {"s": ids["accepted"], "e": ids["einvoice_ISSUED"]})
    before = await _read(url, lambda c: c.execute(text("SELECT id::text, state, attempt FROM einvoice_outbox "
                                                      "ORDER BY id")).all())

    await _run(command.upgrade, cfg, REVISION)

    rows = await _read(url, lambda c: c.execute(text(
        "SELECT id::text, state, attempt, tracking_path, unknown_since FROM einvoice_outbox ORDER BY id")).all())
    assert [r[:3] for r in rows] == before                              # no row lost or changed
    assert {r[3] for r in rows} == {None}                               # no path is invented
    unknown = [r for r in rows if r[1] == "UNKNOWN"]
    assert len(unknown) == 1 and unknown[0][4].isoformat().startswith("2026-11-18T03:00:00")
    assert all(r[4] is None for r in rows if r[1] != "UNKNOWN")

    await _run(command.downgrade, cfg, PREVIOUS)                        # back again: the rows are still there
    again = await _read(url, lambda c: c.execute(text("SELECT id::text, state, attempt FROM einvoice_outbox "
                                                     "ORDER BY id")).all())
    assert again == before
    assert NEW.isdisjoint((await _read(url, _signature))["columns"])
