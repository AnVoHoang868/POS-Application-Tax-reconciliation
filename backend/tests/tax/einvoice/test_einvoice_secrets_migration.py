"""Migration s3c5e7a9b1d3 (ADR-M11-0002 S10b): `einvoice_provider_secrets` upgrade and downgrade on a temporary database.

Built like the S10a migration test: `create_all` gives the expected schema, the revision is stamped, the real Alembic
downgrades one step (the table disappears) and upgrades again (the schema must equal `create_all`, constraints
included). The downgrade must refuse, changing nothing, while a stored credential exists. Older revisions are untouched:
the previous revision is `r2b4d6f8a0c2`."""
import uuid

import pytest
from alembic import command
from alembic.script import ScriptDirectory
from sqlalchemy import inspect, text
from sqlalchemy.ext.asyncio import AsyncSession, create_async_engine
from sqlalchemy.pool import NullPool

from app.db.models.store import Store
from app.db.session import Base
from tests.tax.test_tax_rules_migration import _alembic_config, _read, _run, temp_database  # noqa: F401

REVISION, PREVIOUS = "s3c5e7a9b1d3", "r2b4d6f8a0c2"
TABLE = "einvoice_provider_secrets"


def _signature(sync_conn) -> dict:
    insp = inspect(sync_conn)
    return {
        "columns": {c["name"]: (str(c["type"]), c["nullable"], str(c["default"])) for c in insp.get_columns(TABLE)},
        "pk": insp.get_pk_constraint(TABLE)["constrained_columns"],
        "checks": {c["name"]: c["sqltext"] for c in insp.get_check_constraints(TABLE)},
        "fks": sorted((tuple(f["constrained_columns"]), f["referred_table"]) for f in insp.get_foreign_keys(TABLE)),
    }


def _tables(sync_conn) -> set:
    return set(inspect(sync_conn).get_table_names())


async def _create_all(url) -> dict:
    engine = create_async_engine(url, poolclass=NullPool)
    try:
        async with engine.begin() as conn:
            await conn.execute(text("CREATE EXTENSION IF NOT EXISTS vector"))
            await conn.run_sync(Base.metadata.create_all)
            return await conn.run_sync(_signature)
    finally:
        await engine.dispose()


async def _insert_credential(url) -> uuid.UUID:
    engine = create_async_engine(url, poolclass=NullPool)
    try:
        async with AsyncSession(engine) as db:
            store = Store(name="Cửa hàng", tax_code=f"03{uuid.uuid4().int % 10**8:08d}")
            db.add(store)
            await db.flush()
            store_id = store.id
            await db.execute(text("INSERT INTO einvoice_provider_configs (store_id, provider_code) VALUES (:s, 'SEPAY')"),
                             {"s": store.id})
            await db.execute(text("INSERT INTO einvoice_provider_secrets (store_id, provider_code, client_id, "
                                  "client_secret_enc, key_id) VALUES (:s, 'SEPAY', 'id', :b, 'k1')"),
                             {"s": store.id, "b": b"x" * 40})
            await db.commit()
            return store_id
    finally:
        await engine.dispose()


async def test_chain_is_linear_and_the_new_revision_is_the_head():
    script = ScriptDirectory.from_config(_alembic_config())

    assert script.get_revision(REVISION).down_revision == PREVIOUS
    assert script.get_heads() == ["u5e7a9b1d3f5"]          # later slices append to the chain (S10e: t4d6f8a0c2e4, MST check: u5e7a9b1d3f5)


async def test_upgrade_matches_create_all_and_downgrade_is_reversible(temp_database):  # noqa: F811
    url, cfg = temp_database, _alembic_config()
    expected = await _create_all(url)
    await _run(command.stamp, cfg, REVISION)

    await _run(command.downgrade, cfg, PREVIOUS)                             # empty table: allowed
    assert TABLE not in await _read(url, _tables)
    assert "einvoice_provider_configs" in await _read(url, _tables)          # the previous revision is intact

    await _run(command.upgrade, cfg, REVISION)

    assert await _read(url, _signature) == expected
    assert {"ck_einvoice_provider_secrets_provider", "ck_einvoice_provider_secrets_enc_length"} <= set(expected["checks"])


async def test_downgrade_refuses_while_credentials_exist_and_changes_nothing(temp_database):  # noqa: F811
    url, cfg = temp_database, _alembic_config()
    expected = await _create_all(url)
    await _run(command.stamp, cfg, REVISION)
    store = await _insert_credential(url)

    with pytest.raises(Exception) as refused:
        await _run(command.downgrade, cfg, PREVIOUS)

    message = str(refused.value) + str(getattr(refused.value, "__cause__", ""))
    assert REVISION in message and TABLE in message and "nhập lại khóa" in message
    assert await _read(url, _signature) == expected
    count = await _read(url, lambda c: c.execute(text(f"SELECT count(*) FROM {TABLE} WHERE store_id = :s"),
                                                 {"s": store}).scalar())
    version = await _read(url, lambda c: c.execute(text("SELECT version_num FROM alembic_version")).scalar())
    assert count == 1 and version == REVISION

    engine = create_async_engine(url, poolclass=NullPool)
    async with engine.begin() as conn:
        await conn.execute(text(f"DELETE FROM {TABLE}"))                     # the operator decides explicitly
    await engine.dispose()
    await _run(command.downgrade, cfg, PREVIOUS)
    assert TABLE not in await _read(url, _tables)
