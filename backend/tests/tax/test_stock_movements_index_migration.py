"""Migration q1a3c5e7f9b1 (ix_stock_movements_store_time): upgrade and downgrade on a temporary database with sample data.

Built like the other M11 migration tests: `create_all` (current schema), the new index dropped to recreate the previous
state, sample stock movements added, then the real Alembic runs up, down and up again. Checks the index exists and
matches `create_all` (columns and order), and no row is lost either way.
"""
from datetime import datetime, timezone
from decimal import Decimal

import pytest
from alembic import command
from sqlalchemy import inspect, text
from sqlalchemy.ext.asyncio import AsyncSession, create_async_engine
from sqlalchemy.pool import NullPool

from app.db.models.product import Product, StockMovement
from app.db.models.store import Store
from app.db.session import Base
from tests.tax.test_tax_rules_migration import _alembic_config, _read, _run, temp_database  # noqa: F401

PREVIOUS_REVISION = "p0f2b4d6e8a0"
REVISION = "q1a3c5e7f9b1"
INDEX = "ix_stock_movements_store_time"


def _index_signature(sync_conn) -> dict:
    return {i["name"]: (tuple(i["column_names"]), i["unique"])
            for i in inspect(sync_conn).get_indexes("stock_movements") if i["name"] == INDEX}


def _movement_count(sync_conn) -> int:
    return sync_conn.execute(text("SELECT count(*) FROM stock_movements")).scalar()


async def _build_previous_database(url) -> dict:
    engine = create_async_engine(url, poolclass=NullPool)
    try:
        async with engine.begin() as conn:
            await conn.execute(text("CREATE EXTENSION IF NOT EXISTS vector"))
            await conn.run_sync(Base.metadata.create_all)
            expected = await conn.run_sync(_index_signature)
            await conn.execute(text(f"DROP INDEX {INDEX}"))
        async with AsyncSession(engine) as db:
            await db.execute(text(
                "INSERT INTO tax_categories (id, name, vat_rate, pit_rate, rule_version, industry_code) "
                "VALUES ('DISTRIBUTION_GOODS', 'Phân phối', 0.01, 0.005, 'HKD_2026_V1', 'DISTRIBUTION')"))
            store = Store(name="Cửa hàng mẫu")
            db.add(store)
            await db.flush()
            product = Product(store_id=store.id, sku="SKU1", name="Hàng", tax_category_code="DISTRIBUTION_GOODS")
            db.add(product)
            await db.flush()
            for day, qty in ((1, "10"), (2, "-4"), (3, "5")):
                db.add(StockMovement(store_id=store.id, product_id=product.id, movement_type="IMPORT_IN",
                                     quantity=Decimal(qty), balance_after=Decimal(qty), unit_cost=100,
                                     occurred_at=datetime(2026, 5, day, tzinfo=timezone.utc)))
            await db.commit()
        return expected
    finally:
        await engine.dispose()


@pytest.mark.asyncio
async def test_upgrade_adds_the_index_and_downgrade_removes_it_without_losing_rows(temp_database):  # noqa: F811
    url, cfg = temp_database, _alembic_config()
    expected = await _build_previous_database(url)
    assert expected == {INDEX: (("store_id", "occurred_at"), False)}
    assert await _read(url, _index_signature) == {}
    await _run(command.stamp, cfg, PREVIOUS_REVISION)

    await _run(command.upgrade, cfg, REVISION)

    assert await _read(url, _index_signature) == expected                  # same as create_all
    assert await _read(url, _movement_count) == 3

    await _run(command.downgrade, cfg, PREVIOUS_REVISION)

    assert await _read(url, _index_signature) == {}
    assert await _read(url, _movement_count) == 3                          # no row was lost

    await _run(command.upgrade, cfg, REVISION)                             # symmetric: it upgrades again
    assert await _read(url, _index_signature) == expected
