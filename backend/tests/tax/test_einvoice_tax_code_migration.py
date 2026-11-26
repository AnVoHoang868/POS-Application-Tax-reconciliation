"""Migration p0f2b4d6e8a0 (registered tax code): upgrade and downgrade on a temporary database with sample data.

The database is built with `create_all` (current schema), moved back to the previous revision (no column, no index),
filled with registrations (including two ACCEPTED stores that share one tax code), stamped o9e1a3c5d7f9 and migrated with
the real Alembic. Checks the backfill, the unique index, schema equality with `create_all`, downgrade and re-upgrade.
"""
import uuid
from datetime import datetime, timezone
from types import SimpleNamespace

import pytest
from alembic import command
from sqlalchemy import inspect, text
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession, create_async_engine
from sqlalchemy.pool import NullPool

from app.core.errors import AppError
from app.db.models.store import Store
from app.modules.tax.einvoice.provider import RegistrationOk
from app.modules.tax.einvoice.service import register_store
from app.db.session import Base
from tests.tax.test_tax_rules_migration import _alembic_config, _read, _run, temp_database  # noqa: F401

PREVIOUS_REVISION = "o9e1a3c5d7f9"
REVISION = "p0f2b4d6e8a0"
INDEX = "uq_einvoice_provider_configs_tax_code"
T1, T2 = datetime(2026, 11, 1, tzinfo=timezone.utc), datetime(2026, 11, 2, tzinfo=timezone.utc)


def _table_signature(sync_conn) -> dict:
    insp = inspect(sync_conn)
    table = "einvoice_provider_configs"
    return {"columns": {c["name"]: (str(c["type"]), c["nullable"]) for c in insp.get_columns(table)},
            "indexes": {i["name"]: (i["column_names"], i["unique"], i.get("dialect_options", {}).get("postgresql_where"))
                        for i in insp.get_indexes(table)}}


async def _build_previous_database(url) -> tuple[dict, dict]:
    engine = create_async_engine(url, poolclass=NullPool)
    try:
        async with engine.begin() as conn:
            await conn.execute(text("CREATE EXTENSION IF NOT EXISTS vector"))
            await conn.run_sync(Base.metadata.create_all)
            expected = await conn.run_sync(_table_signature)
            await conn.execute(text(f"DROP INDEX {INDEX}"))
            await conn.execute(text("ALTER TABLE einvoice_provider_configs DROP COLUMN registered_tax_code"))
        ids = {}
        async with AsyncSession(engine) as db:
            for key, code in (("first", " 0312345678 "), ("second", "0312345678"), ("other", "0399999999"),
                              ("tabnl", "\t0377777777\n"), ("long", "0312345678-001" + "9" * 10),
                              ("badformat", "ABC-123"), ("short", "03123456789"),
                              ("blank", "  "), ("rejected", "0388888888")):
                store = Store(name=f"Cửa hàng {key}", tax_code=code)
                db.add(store)
                await db.flush()
                ids[key] = str(store.id)
            await db.commit()
        async with engine.begin() as conn:
            rows = (("first", "ACCEPTED", T1), ("second", "ACCEPTED", T2), ("other", "ACCEPTED", T1),
                    ("tabnl", "ACCEPTED", T1), ("long", "ACCEPTED", T1), ("badformat", "ACCEPTED", T1),
                    ("short", "ACCEPTED", T1),
                    ("blank", "ACCEPTED", T1), ("rejected", "REJECTED", None))
            for key, status, at in rows:
                await conn.execute(text(
                    "INSERT INTO einvoice_provider_configs (store_id, provider_code, config_json, registration_status, "
                    "registered_at) VALUES (:s, 'MOCK', '{}'::jsonb, :st, :at)"), {"s": ids[key], "st": status, "at": at})
        return expected, ids
    finally:
        await engine.dispose()


def _registered_codes(sync_conn) -> dict:
    return {str(s): code for s, code in sync_conn.execute(text(
        "SELECT store_id, registered_tax_code FROM einvoice_provider_configs"))}


def _statuses(sync_conn) -> dict:
    return {str(s): (status, at, ref) for s, status, at, ref in sync_conn.execute(text(
        "SELECT store_id, registration_status, registered_at, registration_ref FROM einvoice_provider_configs"))}


class _AcceptingProvider:
    def __init__(self):
        self.calls = []

    async def register(self, code, payload):
        self.calls.append(code)
        return RegistrationOk(registration_ref="REG-1", registered_at=T2)


@pytest.mark.asyncio
async def test_upgrade_backfills_the_registered_code_and_downgrade_removes_it(temp_database):  # noqa: F811
    url, cfg = temp_database, _alembic_config()
    expected, ids = await _build_previous_database(url)
    await _run(command.stamp, cfg, PREVIOUS_REVISION)

    await _run(command.upgrade, cfg, REVISION)

    assert await _read(url, _table_signature) == expected                  # same as create_all
    codes = await _read(url, _registered_codes)
    assert codes[ids["first"]] == "0312345678"                             # trimmed; the earliest registration keeps it
    assert codes[ids["second"]] is None                                    # the duplicate must register again
    assert codes[ids["other"]] == "0399999999"
    assert codes[ids["tabnl"]] == "0377777777"                             # tab and newline are trimmed like str.strip()
    for key in ("blank", "rejected", "long", "badformat", "short"):        # nothing valid to copy
        assert codes[ids[key]] is None, key

    statuses = await _read(url, _statuses)
    for key in ("second", "blank", "long", "badformat", "short"):          # ACCEPTED without a code: back to NONE
        assert statuses[ids[key]] == ("NONE", None, None), key
    for key in ("first", "other", "tabnl"):
        assert statuses[ids[key]][0] == "ACCEPTED" and statuses[ids[key]][1] is not None, key
    assert statuses[ids["rejected"]][0] == "REJECTED"

    engine = create_async_engine(url, poolclass=NullPool)
    try:
        async with engine.connect() as conn:                               # the index now guards the duplicate
            with pytest.raises(IntegrityError, match=INDEX):
                await conn.execute(text("UPDATE einvoice_provider_configs SET registered_tax_code = '0312345678', "
                                        "registration_status = 'ACCEPTED', registered_at = now() "
                                        "WHERE store_id = :s"), {"s": ids["second"]})
    finally:
        await engine.dispose()

    await _run(command.downgrade, cfg, PREVIOUS_REVISION)

    signature = await _read(url, _table_signature)
    assert "registered_tax_code" not in signature["columns"] and INDEX not in signature["indexes"]
    count = await _read(url, lambda c: c.execute(text("SELECT count(*) FROM einvoice_provider_configs")).scalar())
    assert count == 9                                                      # no row was lost

    await _run(command.upgrade, cfg, REVISION)                             # symmetric: it upgrades again
    assert await _read(url, _table_signature) == expected
    assert (await _read(url, _registered_codes))[ids["first"]] == "0312345678"


@pytest.mark.asyncio
async def test_a_store_reset_by_the_migration_can_register_again(temp_database):  # noqa: F811
    url, cfg = temp_database, _alembic_config()
    _, ids = await _build_previous_database(url)
    await _run(command.stamp, cfg, PREVIOUS_REVISION)
    await _run(command.upgrade, cfg, REVISION)

    provider, user = _AcceptingProvider(), SimpleNamespace(id=None, store_id=uuid.UUID(ids["second"]))
    engine = create_async_engine(url, poolclass=NullPool)
    try:
        async with AsyncSession(engine, expire_on_commit=False) as db:
            await register_store(db, user, provider, None, T2)
    finally:
        await engine.dispose()

@pytest.mark.asyncio
async def test_a_store_reset_by_the_migration_can_register_again(temp_database):  # noqa: F811
    url, cfg = temp_database, _alembic_config()
    _, ids = await _build_previous_database(url)
    await _run(command.stamp, cfg, PREVIOUS_REVISION)
    await _run(command.upgrade, cfg, REVISION)

    provider = _AcceptingProvider()
    engine = create_async_engine(url, poolclass=NullPool)
    try:
        async with AsyncSession(engine, expire_on_commit=False) as db:
            second = SimpleNamespace(id=None, store_id=uuid.UUID(ids["second"]))
            with pytest.raises(AppError) as taken:                         # reaches the checks: "first" holds the code
                await register_store(db, second, provider, None, T2)
            assert taken.value.code == "TAX_CODE_TAKEN" and provider.calls == []

            await db.execute(text("UPDATE stores SET tax_code = '0300000001' WHERE id = :s"), {"s": ids["second"]})
            await db.commit()
            await register_store(db, second, provider, None, T2)           # a corrected code registers

            # defensive path: a row that is ACCEPTED without a code is still treated as not registered
            await db.execute(text("UPDATE stores SET tax_code = '0300000002' WHERE id = :s"), {"s": ids["badformat"]})
            await db.execute(text("UPDATE einvoice_provider_configs SET registration_status = 'ACCEPTED', "
                                  "registered_at = now() WHERE store_id = :s"), {"s": ids["badformat"]})
            await db.commit()
            await register_store(db, SimpleNamespace(id=None, store_id=uuid.UUID(ids["badformat"])), provider, None, T2)
    finally:
        await engine.dispose()

    assert provider.calls == ["0300000001", "0300000002"]
    codes = await _read(url, _registered_codes)
    assert codes[ids["second"]] == "0300000001" and codes[ids["badformat"]] == "0300000002"
    assert (await _read(url, _statuses))[ids["second"]][0] == "ACCEPTED"
