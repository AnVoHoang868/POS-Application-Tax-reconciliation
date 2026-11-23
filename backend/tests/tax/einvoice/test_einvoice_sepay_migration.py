"""Migration r2b4d6f8a0c2 (ADR-M11-0002 S10a): upgrade and downgrade on a temporary database with sample data.

The database is built with `create_all` (current models), stamped at the new revision and downgraded with the real
Alembic to the previous schema; sample rows (mock data) are inserted there, then the migration runs up again. Checks:
the schema after upgrade equals `create_all` (columns, checks, partial indexes with their predicates), existing rows
keep their data (`provider_code = 'MOCK'`, `issuing_since = registered_at`), every new constraint rejects bad rows,
and downgrade refuses to run (changing nothing) while data that needs the new schema exists, then works without it."""
import re
import uuid
from datetime import datetime, timezone

import pytest
from alembic import command
from sqlalchemy import inspect, text
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession, create_async_engine
from sqlalchemy.pool import NullPool

from app.db.models.store import Store
from app.db.session import Base
from tests.tax.test_tax_rules_migration import _alembic_config, _read, _run, temp_database  # noqa: F401

PREVIOUS_REVISION = "q1a3c5e7f9b1"
REVISION = "r2b4d6f8a0c2"
TABLES = ("einvoice_provider_configs", "invoice_einvoices", "einvoice_outbox")
NEW_COLUMNS = {
    "einvoice_provider_configs": {"issuing_since", "provider_account_id", "template_code", "invoice_series",
                                  "seller_store_xid", "suspended_reason", "suspended_at"},
    "invoice_einvoices": {"provider_code", "tracking_code", "provider_total_amount"},
    "einvoice_outbox": {"tracking_code", "submitted_at"},
}
NEW_INDEXES = {"uq_einvoice_provider_configs_account", "ix_einvoice_outbox_unknown"}
NEW_CHECKS = {"ck_einvoice_provider_configs_sepay_ready", "ck_einvoice_provider_configs_suspended",
              "ck_einvoice_provider_configs_suspended_reason", "ck_invoice_einvoices_provider",
              "ck_einvoice_outbox_polling"}
# columns added by later revisions (t4d6f8a0c2e4, S10e): this revision cannot know them
LATER_COLUMNS = {"tracking_path", "unknown_since"}
T1, T2 = datetime(2026, 11, 1, 3, tzinfo=timezone.utc), datetime(2026, 11, 2, 3, tzinfo=timezone.utc)


def _without_later_reason(sqltext: str) -> str:
    """Revision u5e7a9b1d3f5 (MST check) adds one value to the suspended_reason CHECK; this revision cannot know it."""
    return re.sub(r",\s*\(?'TAX_CODE_MISMATCH'::character varying\)?(::text)?", "", sqltext)


def _signature(sync_conn) -> dict:
    insp = inspect(sync_conn)
    out = {}
    for table in TABLES:
        out[table] = {
            "columns": {c["name"]: (str(c["type"]), c["nullable"], str(c["default"])) for c in insp.get_columns(table)
                        if c["name"] not in LATER_COLUMNS},
            "checks": {c["name"]: _without_later_reason(c["sqltext"]) for c in insp.get_check_constraints(table)},
            "uniques": {u["name"]: u["column_names"] for u in insp.get_unique_constraints(table)},
            "indexes": {i["name"]: (i["column_names"], i["unique"], i.get("dialect_options", {}).get("postgresql_where"))
                        for i in insp.get_indexes(table)},
        }
    return out


async def _build(url) -> dict:
    """create_all (the schema the migration must reproduce); returns its signature."""
    engine = create_async_engine(url, poolclass=NullPool)
    try:
        async with engine.begin() as conn:
            await conn.execute(text("CREATE EXTENSION IF NOT EXISTS vector"))
            await conn.run_sync(Base.metadata.create_all)
            return await conn.run_sync(_signature)
    finally:
        await engine.dispose()


async def _seed_mock_rows(url) -> dict[str, str]:
    """Stores plus configs, e-invoices and outbox rows as the mock era wrote them (no new column is known)."""
    engine = create_async_engine(url, poolclass=NullPool)
    try:
        ids = {}
        async with AsyncSession(engine) as db:
            for key in ("accepted", "none", "rejected", "second"):
                store = Store(name=f"Cửa hàng {key}", tax_code=f"03{uuid.uuid4().int % 10**8:08d}")
                db.add(store)
                await db.flush()
                ids[key] = str(store.id)
            await db.commit()
        async with engine.begin() as conn:
            await conn.execute(text("SET session_replication_role = replica"))    # sample rows without POS parents
            for key, status, at in (("accepted", "ACCEPTED", T1), ("none", "NONE", None),
                                    ("rejected", "REJECTED", None), ("second", "NONE", None)):
                await conn.execute(text(
                    "INSERT INTO einvoice_provider_configs (store_id, provider_code, config_json, registration_status, "
                    "registered_at, registered_tax_code) VALUES (:s, 'MOCK', '{}'::jsonb, :st, :at, "
                    ":code)"), {"s": ids[key], "st": status, "at": at,
                     "code": "0312345678" if status == "ACCEPTED" else None})
            for n, status in enumerate(("ISSUED", "PENDING", "FAILED")):
                einvoice_id = uuid.uuid4()
                ids[f"einvoice_{status}"] = str(einvoice_id)
                await conn.execute(text(
                    "INSERT INTO invoice_einvoices (id, store_id, invoice_id, kind, status, amount_total, provider_ref, "
                    "issued_at, tax_authority_code) VALUES (:i, :s, :inv, 'ORIGINAL', :st, 100000, :ref, :at, :code)"),
                    {"i": einvoice_id, "s": ids["accepted"], "inv": uuid.uuid4(), "st": status,
                     "ref": f"MOCK-{n}" if status == "ISSUED" else None, "at": T2 if status == "ISSUED" else None,
                     "code": "MOCK-CODE" if status == "ISSUED" else None})
            owners = {"DONE": "einvoice_ISSUED", "DEAD": "einvoice_ISSUED", "PENDING": "einvoice_PENDING",
                      "SENDING": "einvoice_FAILED"}
            for state, owner in owners.items():
                await conn.execute(text(
                    "INSERT INTO einvoice_outbox (id, store_id, einvoice_id, operation, payload, state, attempt, "
                    "next_attempt_at) VALUES (:i, :s, :e, 'ISSUE', '{\"schema\": \"einvoice.v1\"}'::jsonb, :st, 1, :at)"),
                    {"i": uuid.uuid4(), "s": ids["accepted"], "e": ids[owner], "st": state, "at": T2})
        return ids
    finally:
        await engine.dispose()


def _rows(sync_conn) -> dict:
    """Columns that exist both before and after the migration."""
    return {
        "configs": sync_conn.execute(text(
            "SELECT store_id::text, provider_code, registration_status, registered_at FROM einvoice_provider_configs "
            "ORDER BY store_id")).all(),
        "einvoices": sync_conn.execute(text(
            "SELECT id::text, status, provider_ref, tax_authority_code FROM invoice_einvoices ORDER BY id")).all(),
        "outbox": sync_conn.execute(text("SELECT state, attempt FROM einvoice_outbox ORDER BY state")).all(),
    }


def _new_columns(sync_conn) -> dict:
    return {
        "configs": {r[0]: r[1:] for r in sync_conn.execute(text(
            "SELECT store_id::text, issuing_since, suspended_reason FROM einvoice_provider_configs")).all()},
        "documents": sync_conn.execute(text("SELECT provider_code FROM invoice_einvoices")).scalars().all(),
    }


async def _rejects(url, sql: str, params: dict | None, constraint: str) -> None:
    """The statement must be refused by the named constraint (foreign keys are off: sample rows have no POS parents)."""
    engine = create_async_engine(url, poolclass=NullPool)
    try:
        async with engine.connect() as conn:
            await conn.execute(text("SET session_replication_role = replica"))
            with pytest.raises(IntegrityError) as error:
                await conn.execute(text(sql), params or {})
            assert constraint in str(error.value.orig), str(error.value.orig)
    finally:
        await engine.dispose()


async def _execute(url, sql: str, params: dict | None = None) -> None:
    engine = create_async_engine(url, poolclass=NullPool)
    try:
        async with engine.begin() as conn:
            await conn.execute(text("SET session_replication_role = replica"))
            await conn.execute(text(sql), params or {})
    finally:
        await engine.dispose()


@pytest.mark.asyncio
async def test_upgrade_matches_create_all_keeps_mock_data_and_downgrade_is_reversible(temp_database):  # noqa: F811
    url, cfg = temp_database, _alembic_config()
    expected = await _build(url)
    await _run(command.stamp, cfg, REVISION)
    await _run(command.downgrade, cfg, PREVIOUS_REVISION)                    # empty tables: nothing to refuse

    previous = await _read(url, _signature)
    for table, columns in NEW_COLUMNS.items():
        assert not columns & set(previous[table]["columns"]), table
    assert not NEW_INDEXES & {name for t in previous.values() for name in t["indexes"]}
    assert not NEW_CHECKS & {name for t in previous.values() for name in t["checks"]}
    assert "POLLING" not in previous["einvoice_outbox"]["checks"]["ck_einvoice_outbox_state"]
    assert "SEPAY" not in previous["einvoice_provider_configs"]["checks"]["ck_einvoice_provider_configs_provider"]
    assert "PENDING" not in previous["einvoice_provider_configs"]["checks"][
        "ck_einvoice_provider_configs_registration_status"]
    assert previous["einvoice_provider_configs"]["columns"]["registration_status"][0] == "VARCHAR(10)"
    for index in ("uq_einvoice_outbox_live", "ix_einvoice_outbox_due"):
        assert "POLLING" not in str(previous["einvoice_outbox"]["indexes"][index][2]), index

    ids = await _seed_mock_rows(url)
    before = await _read(url, _rows)
    await _run(command.upgrade, cfg, REVISION)

    assert await _read(url, _signature) == expected                         # same as create_all, predicates included
    assert await _read(url, _rows) == before                                  # nothing the old schema knew was changed
    extra = await _read(url, _new_columns)
    assert extra["documents"] == ["MOCK"] * 3                                 # every existing document is mock data
    assert extra["configs"][ids["accepted"]][0] == T1                         # issuing_since backfilled = registered_at
    assert all(extra["configs"][ids[k]][0] is None for k in ("none", "rejected", "second"))
    assert all(values[1] is None for values in extra["configs"].values())     # nobody is suspended

    await _run(command.downgrade, cfg, PREVIOUS_REVISION)                    # only mock data: allowed
    assert await _read(url, _rows) == before
    assert "provider_code" not in (await _read(url, _signature))["invoice_einvoices"]["columns"]

    await _run(command.upgrade, cfg, REVISION)                                # symmetric
    assert await _read(url, _signature) == expected
    assert await _read(url, _rows) == before


@pytest.mark.asyncio
async def test_new_constraints_reject_bad_rows(temp_database):  # noqa: F811
    url, cfg = temp_database, _alembic_config()
    await _build(url)
    await _run(command.stamp, cfg, REVISION)
    ids = await _seed_mock_rows(url)
    accepted, none, second = ids["accepted"], ids["none"], ids["second"]
    update = "UPDATE einvoice_provider_configs SET {} WHERE store_id = :s"

    # SEPAY ACCEPTED needs the account, the template and the series
    await _rejects(url, update.format("provider_code = 'SEPAY', provider_account_id = 'a1'"), {"s": accepted},
                   "ck_einvoice_provider_configs_sepay_ready")
    # suspended_reason and suspended_at come together; the reason is from the list
    await _rejects(url, update.format("suspended_reason = 'QUOTA_EXHAUSTED'"), {"s": accepted},
                   "ck_einvoice_provider_configs_suspended")
    await _rejects(url, update.format("suspended_reason = 'BOGUS', suspended_at = now()"), {"s": accepted},
                   "ck_einvoice_provider_configs_suspended_reason")
    await _rejects(url, update.format("registration_status = 'WRONG'"), {"s": none},
                   "ck_einvoice_provider_configs_registration_status")
    await _rejects(url, update.format("provider_code = 'OTHER'"), {"s": accepted}, "ck_einvoice_provider_configs_provider")
    await _execute(url, update.format("registration_status = 'PENDING', registered_at = NULL"), {"s": accepted})

    # one provider account belongs to one store
    sepay = "provider_code = 'SEPAY', provider_account_id = 'acc-1', template_code = '2', invoice_series = 'C26TSE'"
    await _execute(url, update.format(sepay), {"s": accepted})
    await _rejects(url, update.format(sepay), {"s": second}, "uq_einvoice_provider_configs_account")

    # documents: provider code list; ISSUED needs a tax-authority code only for the mock
    issued = ("INSERT INTO invoice_einvoices (id, store_id, invoice_id, kind, status, amount_total, provider_ref, "
              "issued_at, provider_code) VALUES (:i, :s, :inv, 'ORIGINAL', 'ISSUED', 1, :ref, now(), :pc)")
    params = {"s": accepted, "inv": uuid.uuid4()}
    await _rejects(url, issued, {**params, "i": uuid.uuid4(), "ref": "R-1", "pc": "MOCK"}, "ck_invoice_einvoices_issued")
    await _rejects(url, issued, {**params, "i": uuid.uuid4(), "ref": "R-2", "pc": "X"}, "ck_invoice_einvoices_provider")
    await _execute(url, issued, {**params, "i": uuid.uuid4(), "ref": "R-3", "pc": "SEPAY"})        # SePay: no code needed

    # outbox: POLLING needs tracking_code and submitted_at; UNKNOWN is history (not unique); POLLING is a live state
    outbox = ("INSERT INTO einvoice_outbox (id, store_id, einvoice_id, operation, payload, state, next_attempt_at, "
              "tracking_code, submitted_at) VALUES (:i, :s, :e, 'ISSUE', '{}'::jsonb, :st, now(), :t, :at)")
    base = {"s": accepted, "e": ids["einvoice_ISSUED"]}        # this document has no live outbox row
    await _rejects(url, outbox, {**base, "i": uuid.uuid4(), "st": "POLLING", "t": None, "at": None},
                   "ck_einvoice_outbox_polling")
    await _rejects(url, outbox, {**base, "i": uuid.uuid4(), "st": "WRONG", "t": None, "at": None},
                   "ck_einvoice_outbox_state")
    await _execute(url, outbox, {**base, "i": uuid.uuid4(), "st": "UNKNOWN", "t": None, "at": None})
    await _execute(url, outbox, {**base, "i": uuid.uuid4(), "st": "UNKNOWN", "t": None, "at": None})
    await _execute(url, outbox, {**base, "i": uuid.uuid4(), "st": "POLLING", "t": "TRK-1", "at": T1})
    await _rejects(url, outbox, {**base, "i": uuid.uuid4(), "st": "POLLING", "t": "TRK-2", "at": T1},
                   "uq_einvoice_outbox_live")
    await _rejects(url, outbox, {**base, "i": uuid.uuid4(), "st": "PENDING", "t": None, "at": None},
                   "uq_einvoice_outbox_live")                                  # one live operation per document


@pytest.mark.asyncio
async def test_downgrade_refuses_while_new_data_exists_and_changes_nothing(temp_database):  # noqa: F811
    url, cfg = temp_database, _alembic_config()
    expected = await _build(url)
    await _run(command.stamp, cfg, REVISION)
    ids = await _seed_mock_rows(url)
    await _execute(url, "UPDATE einvoice_provider_configs SET provider_code = 'SEPAY', provider_account_id = 'acc-9', "
                        "template_code = '2', invoice_series = 'C26TSE' WHERE store_id = :s", {"s": ids["accepted"]})
    await _execute(url, "INSERT INTO einvoice_outbox (id, store_id, einvoice_id, operation, payload, state, "
                        "next_attempt_at, tracking_code, submitted_at) VALUES (:i, :s, :e, 'ISSUE', '{}'::jsonb, "
                        "'POLLING', now(), 'TRK-1', now())",
                   {"i": uuid.uuid4(), "s": ids["accepted"], "e": ids["einvoice_ISSUED"]})
    before = await _read(url, _rows)

    with pytest.raises(Exception) as refused:
        await _run(command.downgrade, cfg, PREVIOUS_REVISION)

    message = str(refused.value) + str(getattr(refused.value, "__cause__", ""))
    assert REVISION in message and "SEPAY" in message and "POLLING/UNKNOWN" in message
    assert await _read(url, _signature) == expected                           # schema untouched
    assert await _read(url, _rows) == before                                  # no row lost or changed
    version = await _read(url, lambda c: c.execute(text("SELECT version_num FROM alembic_version")).scalar())
    assert version == REVISION

    await _execute(url, "DELETE FROM einvoice_outbox WHERE state = 'POLLING'")
    await _execute(url, "UPDATE einvoice_provider_configs SET provider_code = 'MOCK', provider_account_id = NULL, "
                        "template_code = NULL, invoice_series = NULL WHERE store_id = :s", {"s": ids["accepted"]})
    await _run(command.downgrade, cfg, PREVIOUS_REVISION)                     # nothing new left: works
    assert "tracking_code" not in (await _read(url, _signature))["einvoice_outbox"]["columns"]


@pytest.mark.asyncio
async def test_downgrade_also_refuses_pending_registration_and_issued_without_authority_code(temp_database):  # noqa: F811
    url, cfg = temp_database, _alembic_config()
    await _build(url)
    await _run(command.stamp, cfg, REVISION)
    ids = await _seed_mock_rows(url)
    await _execute(url, "UPDATE einvoice_provider_configs SET registration_status = 'PENDING', registered_at = NULL "
                        "WHERE store_id = :s", {"s": ids["accepted"]})
    with pytest.raises(Exception) as pending:
        await _run(command.downgrade, cfg, PREVIOUS_REVISION)
    assert "PENDING" in str(pending.value)

    await _execute(url, "UPDATE einvoice_provider_configs SET registration_status = 'NONE' WHERE store_id = :s",
                   {"s": ids["accepted"]})
    await _execute(url, "UPDATE invoice_einvoices SET provider_code = 'SEPAY', tax_authority_code = NULL "
                        "WHERE status = 'ISSUED'")
    with pytest.raises(Exception) as sepay_doc:
        await _run(command.downgrade, cfg, PREVIOUS_REVISION)
    assert "SEPAY" in str(sepay_doc.value)
