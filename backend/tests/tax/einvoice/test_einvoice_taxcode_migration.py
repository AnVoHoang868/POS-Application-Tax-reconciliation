"""Migration u5e7a9b1d3f5 (ADR-M11-0002 5.5): the `suspended_reason` CHECK accepts 'TAX_CODE_MISMATCH', on a temporary database.

Like the S10e migration test: `create_all` is the expected schema, the revision is stamped, the real Alembic downgrades one
step (the value is refused again, everything else stays) and upgrades again (the schema equals `create_all`). The downgrade
refuses, changing nothing, while a store is suspended with the new reason."""
import pytest
from alembic import command
from alembic.script import ScriptDirectory
from sqlalchemy import inspect, text
from sqlalchemy.exc import DBAPIError
from sqlalchemy.ext.asyncio import create_async_engine
from sqlalchemy.pool import NullPool

from app.db.session import Base
from tests.tax.einvoice.test_einvoice_sepay_migration import _execute, _seed_mock_rows
from tests.tax.test_tax_rules_migration import _alembic_config, _read, _run, temp_database  # noqa: F401

REVISION, PREVIOUS = "u5e7a9b1d3f5", "t4d6f8a0c2e4"
TABLE, CHECK = "einvoice_provider_configs", "ck_einvoice_provider_configs_suspended_reason"


def _signature(sync_conn) -> dict:
    insp = inspect(sync_conn)
    return {
        "columns": {c["name"]: (str(c["type"]), c["nullable"], str(c["default"])) for c in insp.get_columns(TABLE)},
        "checks": {c["name"]: c["sqltext"] for c in insp.get_check_constraints(TABLE)},
        "indexes": {i["name"]: (i["column_names"], i["unique"]) for i in insp.get_indexes(TABLE)},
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


async def test_chain_is_linear_and_the_revision_follows_the_tracking_path_one():
    script = ScriptDirectory.from_config(_alembic_config())

    assert script.get_revision(REVISION).down_revision == PREVIOUS
    assert script.get_heads() == ["x8b0d2f4a6c8"]  # M9 expense_categories.tax_category_code (M10 -> M11 bridge) is the head now


async def test_upgrade_matches_create_all_and_downgrade_is_reversible(temp_database):  # noqa: F811
    url, cfg = temp_database, _alembic_config()
    expected = await _create_all(url)
    assert "TAX_CODE_MISMATCH" in expected["checks"][CHECK]
    await _run(command.stamp, cfg, REVISION)

    await _run(command.downgrade, cfg, PREVIOUS)
    old = await _read(url, _signature)
    assert "TAX_CODE_MISMATCH" not in old["checks"][CHECK] and "SERIES_EXPIRED" in old["checks"][CHECK]
    assert old["columns"] == expected["columns"] and old["indexes"] == expected["indexes"]
    assert {k: v for k, v in old["checks"].items() if k != CHECK} == {k: v for k, v in expected["checks"].items() if k != CHECK}

    await _run(command.upgrade, cfg, REVISION)

    assert await _read(url, _signature) == expected


async def test_downgrade_refuses_while_a_store_is_suspended_with_the_new_reason(temp_database):  # noqa: F811
    url, cfg = temp_database, _alembic_config()
    await _create_all(url)
    await _run(command.stamp, cfg, REVISION)
    await _run(command.downgrade, cfg, PREVIOUS)
    ids = await _seed_mock_rows(url)
    await _run(command.upgrade, cfg, REVISION)
    await _execute(url, "UPDATE einvoice_provider_configs SET suspended_reason = 'TAX_CODE_MISMATCH', suspended_at = now() "
                        "WHERE store_id = :s", {"s": ids["accepted"]})

    with pytest.raises((RuntimeError, DBAPIError)) as caught:
        await _run(command.downgrade, cfg, PREVIOUS)

    assert "TAX_CODE_MISMATCH" in str(caught.value)
    assert (await _read(url, lambda c: c.execute(text("SELECT version_num FROM alembic_version")).scalar())) == REVISION
    assert await _read(url, lambda c: c.execute(text(
        "SELECT suspended_reason FROM einvoice_provider_configs WHERE suspended_reason IS NOT NULL")).all()) == [
        ("TAX_CODE_MISMATCH",)]
    await _execute(url, "UPDATE einvoice_provider_configs SET suspended_reason = NULL, suspended_at = NULL", {})
    await _run(command.downgrade, cfg, PREVIOUS)                       # nothing new left: works
