"""Migration z2b4d6f8a0c1: e-invoice kind INFO_ADJUSTMENT (`invoice_einvoices.kind` 12 -> 20 characters, CHECK accepts the value).

Like the S10e migration test: `create_all` is the expected schema, the revision is stamped, the real Alembic downgrades one step
(the column is narrow again and the value is refused) and upgrades again (the schema equals `create_all`)."""
from alembic import command
from alembic.script import ScriptDirectory
from sqlalchemy import inspect, text
from sqlalchemy.ext.asyncio import create_async_engine
from sqlalchemy.pool import NullPool

from app.db.session import Base
from tests.tax.test_tax_rules_migration import _alembic_config, _read, _run, temp_database  # noqa: F401

REVISION, PREVIOUS = "z2b4d6f8a0c1", "y1a3c5e7b9d2"
TABLE, CHECK = "invoice_einvoices", "ck_invoice_einvoices_kind"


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


async def test_chain_is_linear_and_the_revision_is_the_head():
    script = ScriptDirectory.from_config(_alembic_config())

    assert script.get_revision(REVISION).down_revision == PREVIOUS
    assert script.get_heads() == [REVISION]


async def test_upgrade_matches_create_all_and_downgrade_is_reversible(temp_database):  # noqa: F811
    url, cfg = temp_database, _alembic_config()
    expected = await _create_all(url)
    assert "INFO_ADJUSTMENT" in expected["checks"][CHECK] and "VARCHAR(20)" in expected["columns"]["kind"][0]
    await _run(command.stamp, cfg, REVISION)

    await _run(command.downgrade, cfg, PREVIOUS)
    old = await _read(url, _signature)
    assert "INFO_ADJUSTMENT" not in old["checks"][CHECK] and "VARCHAR(12)" in old["columns"]["kind"][0]
    assert {k: v for k, v in old["columns"].items() if k != "kind"} == {k: v for k, v in expected["columns"].items() if k != "kind"}
    assert old["indexes"] == expected["indexes"]

    await _run(command.upgrade, cfg, REVISION)

    assert await _read(url, _signature) == expected
