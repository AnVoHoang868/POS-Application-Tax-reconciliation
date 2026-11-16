"""Migration m7c9e1a3b5d7 (bảng luật M11): upgrade và downgrade trên DB tạm có dữ liệu cũ, khớp lược đồ create_all.

Dự án chưa có hạ tầng test migration và chuỗi migration cũ không dựng được DB từ trống (bootstrap_db.py),
nên test tạo một DB tạm bằng create_all, đưa về trạng thái trước S2 (bỏ 4 bảng luật và cột industry_code, nạp
dữ liệu nhóm thuế cũ), đóng dấu b9d1f3a5c7e2 rồi chạy alembic thật tới/xuống đúng revision của S2.
"""
import asyncio
import uuid
from datetime import date
from pathlib import Path

import pytest
from alembic import command
from alembic.config import Config
from sqlalchemy import inspect, text
from sqlalchemy.engine import make_url
from sqlalchemy.ext.asyncio import AsyncSession, create_async_engine
from sqlalchemy.pool import NullPool

from app.core.config import settings
from app.db.session import Base
from app.modules.tax.api.presenters import to_rule_set_view
from app.modules.tax.rules.repository import find_active_rule_set
from tests.tax.migration_helpers import to_pre_s4_state
from tests.tax.rule_expectations import EXPECTED_REFS, RULE_SET_ID, refs_of_view

BACKEND = Path(__file__).resolve().parents[2]
PREVIOUS_HEAD = "b9d1f3a5c7e2"
S2_REVISION = "m7c9e1a3b5d7"
RULE_TABLES = ("tax_rule_sets", "tax_industry_rates", "tax_rule_parameters", "tax_reduction_programs")
OLD_CATEGORIES = [
    ("DISTRIBUTION_GOODS", "Phân phối", "0.0100", "0.0050"),
    ("SERVICES_CONSTRUCTION", "Dịch vụ", "0.0500", "0.0200"),
    ("MANUFACTURING_TRANSPORT", "Sản xuất", "0.0300", "0.0150"),
    ("OTHER_ACTIVITIES", "Khác", "0.0200", "0.0100"),
    ("LEGACY_UNKNOWN", "Nhóm lạ của dữ liệu cũ", "0.0200", "0.0100"),
]
EXPECTED_INDUSTRY = {
    "DISTRIBUTION_GOODS": "DISTRIBUTION", "SERVICES_CONSTRUCTION": "SERVICE_NO_MATERIAL",
    "MANUFACTURING_TRANSPORT": "MANUFACTURING", "OTHER_ACTIVITIES": "OTHER", "LEGACY_UNKNOWN": "OTHER",
}


def _signature(sync_conn) -> dict:
    insp = inspect(sync_conn)
    out = {}
    for table in RULE_TABLES:
        out[table] = {
            "columns": {c["name"]: (str(c["type"]), c["nullable"]) for c in insp.get_columns(table)},
            "pk": insp.get_pk_constraint(table)["constrained_columns"],
            "checks": {c["name"] for c in insp.get_check_constraints(table)},
            "uniques": {u["name"] for u in insp.get_unique_constraints(table)},
            "fks": [(f["referred_table"], f["options"].get("ondelete")) for f in insp.get_foreign_keys(table)],
        }
    return out


def _category_state(sync_conn) -> dict:
    rows = sync_conn.execute(text("SELECT id, rule_version FROM tax_categories")).all()
    return dict(rows)


def _alembic_config() -> Config:
    # Không nạp alembic.ini để fileConfig không đổi logging của test khác. URL DB lấy từ settings.DATABASE_URL
    # (fixture temp_database đã patch), vì migrations/env.py luôn ghi đè sqlalchemy.url bằng giá trị đó.
    cfg = Config()
    cfg.set_main_option("script_location", str(BACKEND / "migrations"))
    return cfg


async def _run(fn, *args):
    await asyncio.to_thread(fn, *args)  # env.py của alembic gọi asyncio.run, nên phải chạy ở luồng riêng


@pytest.fixture
async def temp_database(monkeypatch):
    base = make_url(settings.DATABASE_URL)
    name = f"m11mig_{uuid.uuid4().hex[:12]}"
    admin = create_async_engine(base.set(database="postgres"), poolclass=NullPool, isolation_level="AUTOCOMMIT")
    async with admin.connect() as conn:
        await conn.execute(text(f'CREATE DATABASE "{name}"'))
    url = base.set(database=name)
    monkeypatch.setattr(settings, "DATABASE_URL", url.render_as_string(hide_password=False))
    try:
        yield url
    finally:
        async with admin.connect() as conn:
            await conn.execute(text(f'DROP DATABASE IF EXISTS "{name}" WITH (FORCE)'))
        await admin.dispose()


async def _build_pre_s2_database(url) -> dict:
    engine = create_async_engine(url, poolclass=NullPool)
    try:
        async with engine.begin() as conn:
            await conn.execute(text("CREATE EXTENSION IF NOT EXISTS vector"))
            await conn.run_sync(Base.metadata.create_all)
            expected = await conn.run_sync(_signature)
            await to_pre_s4_state(conn)  # tax_declarations mới (FK tới tax_rule_sets) phải biến mất trước khi xóa bảng luật
            for table in reversed(RULE_TABLES):
                await conn.execute(text(f"DROP TABLE {table}"))
            await conn.execute(text("ALTER TABLE tax_categories DROP COLUMN industry_code"))
            for category_id, name, vat, pit in OLD_CATEGORIES:
                await conn.execute(text(
                    "INSERT INTO tax_categories (id, name, vat_rate, pit_rate, rule_version) "
                    "VALUES (:i, :n, :v, :p, 'TT40/2021/TT-BTC')"), {"i": category_id, "n": name, "v": vat, "p": pit})
        return expected
    finally:
        await engine.dispose()


async def _read(url, fn):
    engine = create_async_engine(url, poolclass=NullPool)
    try:
        async with engine.connect() as conn:
            return await conn.run_sync(fn)
    finally:
        await engine.dispose()


async def _rule_view(url) -> dict:
    engine = create_async_engine(url, poolclass=NullPool)
    try:
        async with AsyncSession(engine) as session:
            return to_rule_set_view(await find_active_rule_set(session, date(2026, 12, 31)))
    finally:
        await engine.dispose()


async def _table_names(url) -> set[str]:
    return await _read(url, lambda c: set(inspect(c).get_table_names()))


async def test_upgrade_and_downgrade_on_sample_data(db_session, temp_database):
    url = temp_database
    cfg = _alembic_config()
    seeded = to_rule_set_view(await find_active_rule_set(db_session, date(2026, 12, 31)))
    expected_schema = await _build_pre_s2_database(url)
    await _run(command.stamp, cfg, PREVIOUS_HEAD)

    await _run(command.upgrade, cfg, S2_REVISION)

    assert set(RULE_TABLES) <= await _table_names(url)
    assert await _read(url, _signature) == expected_schema
    categories = await _read(url, lambda c: c.execute(text("SELECT id, industry_code, rule_version FROM tax_categories")).all())
    assert {row[0]: row[1] for row in categories} == EXPECTED_INDUSTRY
    assert {row[0]: row[2] for row in categories if row[0] != "LEGACY_UNKNOWN"} == {
        k: "HKD_2026_V1" for k in EXPECTED_INDUSTRY if k != "LEGACY_UNKNOWN"}
    ids = await _read(url, lambda c: [str(r[0]) for r in c.execute(text("SELECT id FROM tax_rule_sets")).all()])
    assert ids == [RULE_SET_ID]
    migrated = await _rule_view(url)
    assert migrated == seeded
    assert refs_of_view(migrated) == EXPECTED_REFS

    await _run(command.downgrade, cfg, PREVIOUS_HEAD)

    assert not set(RULE_TABLES) & await _table_names(url)
    columns = await _read(url, lambda c: {col["name"] for col in inspect(c).get_columns("tax_categories")})
    assert "industry_code" not in columns
    assert await _read(url, _category_state) == {k: "TT40/2021/TT-BTC" for k in EXPECTED_INDUSTRY}
    assert "tax_declarations" in await _table_names(url)

    await _run(command.upgrade, cfg, S2_REVISION)
    migrated = await _rule_view(url)
    assert migrated == seeded
    assert refs_of_view(migrated) == EXPECTED_REFS
