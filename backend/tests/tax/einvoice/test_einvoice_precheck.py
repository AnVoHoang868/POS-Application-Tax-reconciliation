"""S10h (ADR-M11-0002 section 9, checklist 8.3 item 5): the read-only pre-production check, on a temporary database."""
from __future__ import annotations

import base64
import uuid
from types import SimpleNamespace

import pytest
from alembic import command
from sqlalchemy import event, text
from sqlalchemy.ext.asyncio import create_async_engine
from sqlalchemy.pool import NullPool

from app.core.config import DEV_JWT_SECRET_KEY, DEV_SEPAY_API_KEY, DEV_SEPAY_WEBHOOK_TOKEN, settings
from app.db.session import Base
from app.modules.tax.einvoice import secrets
from app.modules.tax.einvoice.secrets import DEV_KEY_B64
from app.scripts import einvoice_precheck as precheck
from app.scripts.einvoice_precheck import FAIL, OK, WARN, Check, config_checks, exit_code, run_checks
from tests.tax.einvoice.test_einvoice_secrets import ring
from tests.tax.test_tax_rules_migration import _alembic_config, _run, temp_database  # noqa: F401

KEY = base64.b64encode(bytes([7]) * 32).decode()


def good(**overrides) -> SimpleNamespace:
    values = dict(
        ENVIRONMENT="production", EINVOICE_PROVIDER="SEPAY", EINVOICE_SEPAY_BASE_URL="https://einvoice-api.sepay.vn",
        EINVOICE_SECRET_KEY=KEY, EINVOICE_SECRET_KEY_ID="k1", EINVOICE_SECRET_KEYS_OLD="", EINVOICE_SEPAY_MAX_RPS=5,
        EINVOICE_SETUP_URL="https://my.sepay.vn", EINVOICE_WORKER_ENABLED=True, JWT_SECRET_KEY="J" * 48,
        SEPAY_API_KEY="prod-api-key-123", SEPAY_WEBHOOK_TOKEN="prod-webhook-token-456",
        DATABASE_URL="postgresql+asyncpg://prod_user:Zx9-long-random@db:5432/postax")
    values.update(overrides)
    return SimpleNamespace(**values)


def by_status(checks: list[Check], status: str) -> list[str]:
    return [c.name for c in checks if c.status == status]


# --- configuration -----------------------------------------------------------------------------------------------------

def test_good_production_configuration_has_no_failure():
    checks = config_checks(good())
    assert by_status(checks, FAIL) == [] and exit_code(checks) == 0


@pytest.mark.parametrize("overrides,needle", [
    ({"EINVOICE_PROVIDER": "MOCK"}, "MOCK"),
    ({"EINVOICE_PROVIDER": "FOO"}, "EINVOICE_PROVIDER"),
    ({"ENVIRONMENT": "development"}, "ENVIRONMENT"),
    ({"EINVOICE_SEPAY_BASE_URL": "https://einvoice-api-sandbox.sepay.vn"}, "BASE_URL"),
    ({"EINVOICE_SEPAY_BASE_URL": None}, "BASE_URL"),
    ({"EINVOICE_SEPAY_BASE_URL": "http://einvoice-api.sepay.vn"}, "BASE_URL"),
    ({"EINVOICE_SECRET_KEY": None}, "SECRET_KEY"),
    ({"EINVOICE_SECRET_KEY": DEV_KEY_B64}, "SECRET_KEY"),
    ({"EINVOICE_SECRET_KEY": "not-base64"}, "SECRET_KEY"),
    ({"EINVOICE_SECRET_KEYS_OLD": "k0"}, "SECRET_KEY"),
    ({"JWT_SECRET_KEY": DEV_JWT_SECRET_KEY}, "JWT"),
    ({"SEPAY_API_KEY": DEV_SEPAY_API_KEY}, "JWT"),
    ({"SEPAY_WEBHOOK_TOKEN": None}, "JWT"),
    ({"DATABASE_URL": "postgresql+asyncpg://postax_user:postax_password@localhost:5433/postax_db"}, "DATABASE_URL"),
])
def test_each_unsafe_configuration_fails(overrides, needle):
    checks = config_checks(good(**overrides))

    assert any(needle in name for name in by_status(checks, FAIL)), checks
    assert exit_code(checks) == 1


def test_other_environment_is_only_a_warning_when_allowed():
    checks = config_checks(good(ENVIRONMENT="staging"), require_production=False)
    assert "ENVIRONMENT=production" in by_status(checks, WARN) and exit_code(checks) == 0


def test_provider_none_needs_no_sepay_settings():
    checks = config_checks(good(EINVOICE_PROVIDER="NONE", EINVOICE_SECRET_KEY=None, EINVOICE_SEPAY_BASE_URL=None))
    assert by_status(checks, FAIL) == []


def test_output_never_prints_a_secret_value():
    cfg = good(EINVOICE_SECRET_KEY=KEY, EINVOICE_SECRET_KEYS_OLD="k0:" + base64.b64encode(bytes([8]) * 32).decode())
    text_out = precheck.render(config_checks(cfg))
    for value in (KEY, cfg.JWT_SECRET_KEY, cfg.SEPAY_API_KEY, cfg.SEPAY_WEBHOOK_TOKEN, "Zx9-long-random"):
        assert value not in text_out


# --- database --------------------------------------------------------------------------------------------------------

async def build_database(url, *, stamp: str | None = "head") -> None:
    engine = create_async_engine(url, poolclass=NullPool)
    try:
        async with engine.begin() as conn:
            await conn.execute(text("CREATE EXTENSION IF NOT EXISTS vector"))
            await conn.run_sync(Base.metadata.create_all)
    finally:
        await engine.dispose()
    if stamp:
        await _run(command.stamp, _alembic_config(), stamp)


async def sql(url, statement: str, **params):
    engine = create_async_engine(url, poolclass=NullPool)
    try:
        async with engine.begin() as conn:
            result = await conn.execute(text(statement), params)
            return result.fetchall() if result.returns_rows else None
    finally:
        await engine.dispose()


async def add_store(url, provider: str = "SEPAY") -> uuid.UUID:
    store_id = uuid.uuid4()
    await sql(url, "INSERT INTO stores (id, name, status, tax_filing_period, timezone, webhook_key, settings, created_at) "
                   "VALUES (:i, 'Hộ test', 'ACTIVE', 'QUARTER', 'Asia/Ho_Chi_Minh', :w, '{}'::jsonb, now())",
              i=store_id, w=uuid.uuid4().hex)
    await sql(url, "INSERT INTO einvoice_provider_configs (store_id, provider_code) VALUES (:i, :p)", i=store_id, p=provider)
    return store_id


async def add_secret(url, store_id, keyring) -> None:
    sealed = secrets.encrypt("super-secret-value", store_id, keyring)
    await sql(url, "INSERT INTO einvoice_provider_secrets (store_id, provider_code, client_id, client_secret_enc, key_id) "
                   "VALUES (:i, 'SEPAY', 'client-0001', :b, :k)", i=store_id, b=sealed.blob, k=sealed.key_id)


async def run(url, cfg=None, **kwargs) -> list[Check]:
    engine = create_async_engine(url, poolclass=NullPool)
    try:
        return await run_checks(engine, cfg or good(), **kwargs)
    finally:
        await engine.dispose()


def only(checks: list[Check], fragment: str) -> Check:
    (found,) = [c for c in checks if fragment in c.name]
    return found


def current_keyring_cfg(seed: int = 7, key_id: str = "k1", old: str = "") -> SimpleNamespace:
    key = base64.b64encode(bytes([seed]) * 32).decode()
    return good(EINVOICE_SECRET_KEY=key, EINVOICE_SECRET_KEY_ID=key_id, EINVOICE_SECRET_KEYS_OLD=old)


async def test_clean_database_at_head_passes(temp_database):  # noqa: F811
    await build_database(temp_database)

    checks = await run(temp_database)

    assert by_status(checks, FAIL) == [] and exit_code(checks) == 0
    assert only(checks, "Migration").status == OK
    assert all(c.status == OK for c in checks if "MOCK" in c.name and c.name.startswith("Không có dòng"))


async def test_database_not_at_head_fails(temp_database):  # noqa: F811
    await build_database(temp_database)
    await sql(temp_database, "UPDATE alembic_version SET version_num = 's3c5e7a9b1d3'")

    checks = await run(temp_database)

    assert only(checks, "Migration").status == FAIL and exit_code(checks) == 1


async def test_database_without_alembic_table_fails(temp_database):  # noqa: F811
    await build_database(temp_database, stamp=None)

    checks = await run(temp_database)

    assert only(checks, "Migration").status == FAIL


async def test_mock_rows_fail_the_check(temp_database):  # noqa: F811
    await build_database(temp_database)
    await add_store(temp_database, provider="MOCK")

    checks = await run(temp_database)

    assert only(checks, "cấu hình einvoice_provider_configs").status == FAIL
    assert only(checks, "chứng từ invoice_einvoices").status == OK
    assert exit_code(checks) == 1


async def test_credentials_under_an_old_key_warn_and_lost_keys_fail(temp_database):  # noqa: F811
    await build_database(temp_database)
    cfg = current_keyring_cfg(7, "k2", old="k1:" + base64.b64encode(bytes([1]) * 32).decode())
    stored = await add_store(temp_database)
    await add_secret(temp_database, stored, ring("k1", 1))                      # still under the old key
    assert only(await run(temp_database, cfg), "xoay hết").status == WARN
    assert exit_code(await run(temp_database, cfg)) == 0                         # a warning does not stop the release

    lost = await add_store(temp_database)
    await add_secret(temp_database, lost, ring("k0", 9))                         # k0 is in nobody's keyring
    checks = await run(temp_database, cfg)

    assert only(checks, "giải mã được").status == FAIL and exit_code(checks) == 1
    assert "1/2" in only(checks, "giải mã được").detail


async def test_unknown_outbox_is_a_warning_only(temp_database):  # noqa: F811
    await build_database(temp_database)
    # A UNKNOWN row needs a document chain (invoice, einvoice): the count query is exercised with zero rows here and the
    # warning branch through the Check type, so this stays a unit-level assertion of the severity rule.
    checks = await run(temp_database)
    assert only(checks, "UNKNOWN").status == OK
    assert exit_code([Check("x", WARN, "y")]) == 0 and exit_code([Check("x", FAIL, "y")]) == 1


async def test_the_check_only_reads(temp_database):  # noqa: F811
    await build_database(temp_database)
    stored = await add_store(temp_database)
    await add_secret(temp_database, stored, ring("k1", 7))
    snapshot = "SELECT (SELECT count(*) FROM einvoice_provider_secrets), (SELECT count(*) FROM einvoice_provider_configs), " \
               "(SELECT count(*) FROM audit_logs), (SELECT string_agg(key_id || md5(client_secret_enc), ',') FROM einvoice_provider_secrets)"
    before = await sql(temp_database, snapshot)

    statements: list[str] = []
    engine = create_async_engine(temp_database, poolclass=NullPool)
    event.listen(engine.sync_engine, "before_cursor_execute",
                 lambda conn, cursor, statement, params, context, executemany: statements.append(statement))
    try:
        await run_checks(engine, current_keyring_cfg())
    finally:
        await engine.dispose()

    assert await sql(temp_database, snapshot) == before
    assert statements[0].startswith("BEGIN") or "READ ONLY" in " ".join(statements[:2])
    assert any("SET TRANSACTION READ ONLY" in s for s in statements)
    writers = [s for s in statements if s.lstrip().split(None, 1)[0].upper() in {"INSERT", "UPDATE", "DELETE", "CREATE", "ALTER", "DROP", "TRUNCATE"}]
    assert writers == []


async def test_database_connection_refuses_writes_inside_the_check(temp_database, monkeypatch):  # noqa: F811
    """Proof that the transaction itself is READ ONLY: a write issued on the same connection is rejected by PostgreSQL."""
    await build_database(temp_database)
    engine = create_async_engine(temp_database, poolclass=NullPool)
    attempted: list[str] = []
    real_count = precheck._count

    async def count_then_try_to_write(conn, statement):
        if not attempted:
            attempted.append("tried")
            with pytest.raises(Exception, match="read-only"):
                await conn.execute(text("CREATE TABLE should_not_exist (x int)"))
            await conn.rollback()
            await conn.execute(text("SET TRANSACTION READ ONLY"))
        return await real_count(conn, statement)

    monkeypatch.setattr(precheck, "_count", count_then_try_to_write)
    try:
        await run_checks(engine, current_keyring_cfg())
    finally:
        await engine.dispose()

    assert attempted == ["tried"]
    assert await sql(temp_database, "SELECT to_regclass('should_not_exist')") == [(None,)]
