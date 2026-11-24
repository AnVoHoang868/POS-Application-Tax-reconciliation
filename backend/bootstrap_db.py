"""Bring the database to the current schema (run this instead of calling alembic directly).

* Empty database  -> create the full schema from the models, then `alembic stamp head`.
  (The historical migration chain cannot rebuild a database from nothing: the first revision was
  generated from a later model state. New installs therefore start from the models.)
* Existing database -> `alembic upgrade head`.

Usage:  python bootstrap_db.py
"""
from __future__ import annotations

import asyncio

from alembic import command
from alembic.config import Config
from sqlalchemy import text
from sqlalchemy.ext.asyncio import create_async_engine
from sqlalchemy.pool import NullPool

from app.core.config import settings
from app.db.models import Base


async def _is_empty() -> bool:
    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    try:
        async with engine.connect() as conn:
            row = await conn.execute(text(
                "SELECT count(*) FROM information_schema.tables "
                "WHERE table_schema = 'public' AND table_name IN ('users', 'alembic_version')"
            ))
            return row.scalar() == 0
    finally:
        await engine.dispose()


async def _create_all() -> None:
    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    try:
        async with engine.begin() as conn:
            await conn.execute(text("CREATE EXTENSION IF NOT EXISTS vector"))  # ai_chunks.embedding
            await conn.execute(text("CREATE EXTENSION IF NOT EXISTS unaccent"))  # name lookups (core/search.py)
            await conn.run_sync(Base.metadata.create_all)
    finally:
        await engine.dispose()


def main() -> None:
    cfg = Config("alembic.ini")
    if asyncio.run(_is_empty()):
        print("Empty database: creating schema from models and stamping head")
        asyncio.run(_create_all())
        command.stamp(cfg, "head")
    else:
        print("Existing database: alembic upgrade head")
        command.upgrade(cfg, "head")


if __name__ == "__main__":
    main()
