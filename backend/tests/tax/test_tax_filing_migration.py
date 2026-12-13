"""Migration o9e1a3c5d7f9 (S4): upgrade/downgrade trên DB tạm có bảng `tax_declarations` CŨ chứa dữ liệu.

Dựng DB bằng create_all (lược đồ hiện tại), lùi về trước S4 (bỏ 7 bảng mới, tạo bảng cũ với ràng buộc, chỉ mục và dữ
liệu), đóng dấu n8d0f2b4c6e8, rồi chạy alembic thật. Khẳng định: lược đồ sau upgrade giống create_all (cột, khóa, check,
unique, FK, chỉ mục từng phần); bảng cũ đổi tên `legacy_*` kèm mọi constraint và index, dữ liệu còn nguyên; downgrade
trả đúng tên cũ; nâng lại được.
"""

import uuid

import pytest
from alembic import command
from sqlalchemy import inspect, text
from sqlalchemy.ext.asyncio import AsyncSession, create_async_engine
from sqlalchemy.pool import NullPool

from app.db.models.store import Store
from app.db.models.user import User
from app.db.session import Base
from tests.tax.migration_helpers import LEGACY_ROWS, S4_TABLES, insert_legacy_rows, strip_sepay, to_pre_s4_state
from tests.tax.test_tax_rules_migration import _alembic_config, _read, _run, temp_database  # noqa: F401

PREVIOUS_REVISION = "n8d0f2b4c6e8"
S4_REVISION = "o9e1a3c5d7f9"
LEGACY_CONSTRAINTS = {
    "tax_declarations_pkey", "tax_declarations_store_id_fkey", "tax_declarations_created_by_fkey",
    "ck_legacy_tax_declarations_revenue", "uq_tax_declarations_store_period",
}
LEGACY_INDEXES = {
    "ix_tax_declarations_period", "ix_tax_declarations_status", "ix_tax_declarations_store_id",
    "ix_tax_declarations_created_by",
}


def _signature(sync_conn) -> dict:
    insp = inspect(sync_conn)
    out = {}
    for table in S4_TABLES:
        out[table] = {
            "columns": {c["name"]: (str(c["type"]), c["nullable"], str(c["default"])) for c in insp.get_columns(table)},
            "pk": insp.get_pk_constraint(table)["constrained_columns"],
            "checks": {c["name"]: c["sqltext"] for c in insp.get_check_constraints(table)},
            "uniques": {u["name"]: u["column_names"] for u in insp.get_unique_constraints(table)},
            "fks": sorted((tuple(f["constrained_columns"]), f["referred_table"], f["options"].get("ondelete"))
                          for f in insp.get_foreign_keys(table)),
            "indexes": {i["name"]: (i["column_names"], i["unique"], i.get("dialect_options", {}).get("postgresql_where"))
                        for i in insp.get_indexes(table)},
        }
    return strip_sepay(out)   # ADR-M11-0002 (r2b4d6f8a0c2) is newer than S4: its schema is not compared here


async def _build_pre_s4_database(url) -> dict:
    engine = create_async_engine(url, poolclass=NullPool)
    try:
        async with engine.begin() as conn:
            await conn.execute(text("CREATE EXTENSION IF NOT EXISTS vector"))
            await conn.run_sync(Base.metadata.create_all)
            expected = await conn.run_sync(_signature)
            configs = expected["einvoice_provider_configs"]       # added after S4 by migration p0f2b4d6e8a0
            configs["columns"].pop("registered_tax_code")
            configs["indexes"].pop("uq_einvoice_provider_configs_tax_code")
        async with AsyncSession(engine) as db:
            store = Store(name="Cửa hàng mẫu")
            db.add(store)
            await db.flush()
            user = User(store_id=store.id, full_name="Chủ", username="chu", email="chu@example.test",
                        hashed_password="x")
            db.add(user)
            await db.flush()
            ids = (store.id, user.id)
            await db.commit()
        async with engine.begin() as conn:
            await to_pre_s4_state(conn)
            await insert_legacy_rows(conn, *ids)
        return expected
    finally:
        await engine.dispose()


def _legacy_rows(sync_conn, table: str) -> list:
    return sync_conn.execute(text(
        f"SELECT period, total_gross_revenue, total_vat_due, status FROM {table} ORDER BY period")).all()


def _catalog(sync_conn, table: str) -> tuple[set[str], set[str]]:
    constraints = {r[0] for r in sync_conn.execute(text(
        "SELECT conname FROM pg_constraint WHERE conrelid = CAST(:t AS regclass)"), {"t": table})}
    indexes = {r[0] for r in sync_conn.execute(text("SELECT indexname FROM pg_indexes WHERE tablename = :t"),
                                               {"t": table})}
    return constraints, indexes


def _tables(sync_conn) -> set[str]:
    return set(inspect(sync_conn).get_table_names())


@pytest.mark.asyncio
async def test_upgrade_renames_legacy_table_keeps_data_and_downgrade_restores(temp_database):  # noqa: F811
    url, cfg = temp_database, _alembic_config()
    expected_schema = await _build_pre_s4_database(url)
    expected_rows = [(p, r, v, "DRAFT") for p, r, v in LEGACY_ROWS]
    assert await _read(url, lambda c: _legacy_rows(c, "tax_declarations")) == expected_rows
    await _run(command.stamp, cfg, PREVIOUS_REVISION)

    await _run(command.upgrade, cfg, S4_REVISION)

    assert await _read(url, _signature) == expected_schema                        # khớp create_all
    assert await _read(url, lambda c: _legacy_rows(c, "legacy_tax_declarations")) == expected_rows   # dữ liệu nguyên
    constraints, indexes = await _read(url, lambda c: _catalog(c, "legacy_tax_declarations"))
    assert constraints == {f"legacy_{n}" for n in LEGACY_CONSTRAINTS}              # mọi constraint có tiền tố legacy_
    assert indexes == {f"legacy_{n}" for n in LEGACY_INDEXES} | {"legacy_uq_tax_declarations_store_period",
                                                                 "legacy_tax_declarations_pkey"}
    assert await _read(url, lambda c: c.execute(text("SELECT count(*) FROM tax_declarations")).scalar()) == 0

    await _run(command.downgrade, cfg, PREVIOUS_REVISION)

    tables = await _read(url, _tables)
    assert not (set(S4_TABLES) - {"tax_declarations"}) & tables and "legacy_tax_declarations" not in tables
    assert await _read(url, lambda c: _legacy_rows(c, "tax_declarations")) == expected_rows
    constraints, indexes = await _read(url, lambda c: _catalog(c, "tax_declarations"))
    assert constraints == LEGACY_CONSTRAINTS
    assert indexes == LEGACY_INDEXES | {"uq_tax_declarations_store_period", "tax_declarations_pkey"}

    await _run(command.upgrade, cfg, S4_REVISION)                                  # đối xứng: nâng lại được
    assert await _read(url, _signature) == expected_schema
    assert await _read(url, lambda c: _legacy_rows(c, "legacy_tax_declarations")) == expected_rows


@pytest.mark.asyncio
async def test_new_constraints_reject_invalid_rows(temp_database):  # noqa: F811
    url, cfg = temp_database, _alembic_config()
    await _build_pre_s4_database(url)
    await _run(command.stamp, cfg, PREVIOUS_REVISION)
    await _run(command.upgrade, cfg, S4_REVISION)
    store_id, user_id = await _read(url, lambda c: c.execute(text(
        "SELECT s.id, u.id FROM stores s JOIN users u ON u.store_id = s.id")).one())
    rule_set_id = uuid.uuid4()   # DB dựng bằng create_all không có bộ luật (migration m7c9 chưa chạy trên DB này)
    seed = create_async_engine(url, poolclass=NullPool)
    async with seed.begin() as conn:
        await conn.execute(text("INSERT INTO tax_rule_sets (id, code, effective_from, status) "
                                "VALUES (:i, 'T', '2026-01-01', 'ACTIVE')"), {"i": rule_set_id})
    await seed.dispose()
    declaration = (
        "INSERT INTO tax_declarations (id, store_id, tax_year, period_type, period_no, form_code, status, due_date, "
        "rule_set_id, engine_version, inputs_hash, result_json, created_by) VALUES (gen_random_uuid(), :s, 2026, "
        "'QUARTER', {no}, '01/CNKD', '{status}', '2026-04-30', :r, 'v', :h, '{{}}', :u)")
    params = {"s": store_id, "r": rule_set_id, "h": "a" * 64, "u": user_id}
    bad = [
        ("INSERT INTO tax_profiles (id, store_id, tax_year) VALUES (gen_random_uuid(), :s, 2025)", {}),
        ("INSERT INTO tax_profiles (id, store_id, tax_year, pit_method) VALUES (gen_random_uuid(), :s, 2026, "
         "'PROFIT_BASED')", {}),                                              # PROFIT_BASED phải có method_locked_until_year
        (declaration.format(no=5, status="DRAFT"), {}),                       # quý chỉ 1..4
        (declaration.format(no=1, status="FINALIZED"), {}),                   # FINALIZED phải có finalized_at
        ("INSERT INTO tax_opening_inventory_items (id, store_id, as_of_date, item_name, quantity, unit_value, type) "
         "VALUES (gen_random_uuid(), :s, '2026-01-01', 'x', 0, 1, 'INVENTORY')", {}),
    ]
    engine = create_async_engine(url, poolclass=NullPool)
    try:
        for sql, extra in bad:
            async with engine.connect() as conn:
                with pytest.raises(Exception, match="violates check constraint"):
                    await conn.execute(text(sql), {**params, **extra})
        async with engine.begin() as conn:                                    # một bản DRAFT mỗi kỳ
            await conn.execute(text(declaration.format(no=1, status="DRAFT")), params)
        async with engine.connect() as conn:
            with pytest.raises(Exception, match="uq_tax_declarations"):
                await conn.execute(text(declaration.format(no=1, status="DRAFT")), params)
    finally:
        await engine.dispose()


@pytest.mark.asyncio
async def test_migration_chain_head_and_down_revision():
    from alembic.script import ScriptDirectory
    script = ScriptDirectory.from_config(_alembic_config())
    revision = script.get_revision(S4_REVISION)
    assert revision.down_revision == PREVIOUS_REVISION
    assert script.get_heads() == ["x8b0d2f4a6c8"]  # M9 expense_categories.tax_category_code (M10 -> M11 bridge) is the head now


async def _exec(url, *statements: str) -> None:
    engine = create_async_engine(url, poolclass=NullPool)
    try:
        async with engine.begin() as conn:
            for statement in statements:
                await conn.execute(text(statement))
    finally:
        await engine.dispose()


@pytest.mark.parametrize("setup, message", [
    pytest.param(("CREATE TABLE legacy_tax_declarations (id int)",), "legacy_tax_declarations đã tồn tại",
                 id="legacy-da-ton-tai"),
    pytest.param(("ALTER TABLE tax_declarations ADD CONSTRAINT " + "c" * 57 + " CHECK (period <> 'x')",),
                 "dài quá 56 ký tự", id="ten-qua-dai"),
    pytest.param(("ALTER TABLE tax_declarations RENAME COLUMN period TO period_old",),
                 "không phải bảng cũ", id="thieu-cot-period"),
    pytest.param(("ALTER TABLE tax_declarations ADD COLUMN period_type varchar(20)",),
                 "không phải bảng cũ", id="da-la-bang-moi"),
])
async def test_upgrade_refuses_unexpected_tax_declarations_state(temp_database, setup, message):  # noqa: F811
    url, cfg = temp_database, _alembic_config()
    await _build_pre_s4_database(url)
    await _exec(url, *setup)
    await _run(command.stamp, cfg, PREVIOUS_REVISION)

    with pytest.raises(Exception, match=message):
        await _run(command.upgrade, cfg, S4_REVISION)

    tables = await _read(url, _tables)
    assert "tax_declarations" in tables and "tax_profiles" not in tables            # không đổi gì (giao dịch lùi lại)


async def test_upgrade_without_legacy_table_just_creates_new_ones(temp_database):  # noqa: F811
    url, cfg = temp_database, _alembic_config()
    await _build_pre_s4_database(url)
    await _exec(url, "DROP TABLE tax_declarations")
    await _run(command.stamp, cfg, PREVIOUS_REVISION)

    await _run(command.upgrade, cfg, S4_REVISION)

    tables = await _read(url, _tables)
    assert set(S4_TABLES) <= tables and "legacy_tax_declarations" not in tables
    await _run(command.downgrade, cfg, PREVIOUS_REVISION)
    assert not set(S4_TABLES) & await _read(url, _tables)
