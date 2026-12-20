"""CLI of the seed generator (spec section 10).

    python -m tools.seedgen generate --stores A --profile small --seed 20260917 --db postax_seed --reset
    python -m tools.seedgen verify   --db postax_seed

Run inside the backend container (time-machine is installed there from requirements-seed.txt).
"""
from __future__ import annotations

import argparse
import asyncio
import json
import os
import subprocess
import sys
from datetime import date, datetime, timedelta, timezone
from pathlib import Path

from tools.seedgen.config import DEFAULT_DB, OUT_DIR, RunConfig, SeedSafetyError, build_database_url, check_target

VECTOR_TABLES = {"ai_documents", "ai_chunks"}


def parse_args(argv: list[str]) -> argparse.Namespace:
    ap = argparse.ArgumentParser(prog="python -m tools.seedgen")
    sub = ap.add_subparsers(dest="cmd", required=True)
    gen = sub.add_parser("generate", help="create a fresh dataset")
    gen.add_argument("--stores", default="A", help="comma separated store keys (only A for now)")
    gen.add_argument("--profile", choices=("small", "full"), default="small")
    gen.add_argument("--seed", type=int, default=20260917)
    gen.add_argument("--db", default=DEFAULT_DB)
    gen.add_argument("--until", help="T_end, ISO-8601 with time zone (default: now, rounded down to the minute)")
    gen.add_argument("--reset", action="store_true", help="drop and recreate the public schema of the target DB")
    ver = sub.add_parser("verify", help="re-check invariants and the manifest against the database")
    ver.add_argument("--db", default=DEFAULT_DB)
    return ap.parse_args(argv)


def git_commit() -> str:
    try:
        return subprocess.run(["git", "rev-parse", "--short", "HEAD"], capture_output=True, text=True,
                              check=True).stdout.strip()
    except Exception:
        return "unknown"


# ---------------------------------------------------------------------------- schema (exception E1)
async def prepare_schema(reset: bool) -> None:
    from sqlalchemy import text
    from sqlalchemy.ext.asyncio import create_async_engine
    from sqlalchemy.pool import NullPool

    from app.core.config import settings
    from app.db.models import Base

    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    try:
        async with engine.begin() as conn:
            if reset:
                await conn.execute(text("DROP SCHEMA public CASCADE"))
                await conn.execute(text("CREATE SCHEMA public"))
            existing = (await conn.execute(text(
                "SELECT count(*) FROM information_schema.tables WHERE table_schema = 'public'"))).scalar()
            if existing:
                raise SeedSafetyError("Target database is not empty; pass --reset to recreate it.")
            has_vector = (await conn.execute(text(
                "SELECT count(*) FROM pg_available_extensions WHERE name = 'vector'"))).scalar()
            tables = list(Base.metadata.sorted_tables)
            await conn.execute(text("CREATE EXTENSION IF NOT EXISTS unaccent"))  # name lookups (core/search.py)
            if has_vector:
                await conn.execute(text("CREATE EXTENSION IF NOT EXISTS vector"))
            else:
                print("pgvector is not available on this server: skipping tables", sorted(VECTOR_TABLES))
                tables = [t for t in tables if t.name not in VECTOR_TABLES]
            await conn.run_sync(lambda c: Base.metadata.create_all(c, tables=tables))
    finally:
        await engine.dispose()


def stamp_head() -> None:
    from alembic import command
    from alembic.config import Config
    command.stamp(Config("alembic.ini"), "head")


# ---------------------------------------------------------------------------- generate
async def generate(cfg: RunConfig) -> dict:
    from sqlalchemy import text
    from sqlalchemy.ext.asyncio import create_async_engine
    from sqlalchemy.pool import NullPool

    from app.db.seeders.tax_categories import seed_tax_categories
    from app.db.seeders.tax_rules import seed_tax_rule_sets
    from app.db.session import AsyncSessionLocal, engine as app_engine
    from app.server import create_app
    from tools.seedgen.client import ApiClient
    from tools.seedgen.clock import VN_TZ, SimClock
    from tools.seedgen.invariants import check_invariants, compare_with_oracle
    from tools.seedgen.manifest import build_store_manifest, content_hash, dump, raise_if, verify_store
    from tools.seedgen.runner import StoreSim
    from tools.seedgen.scenario import PROFILES

    async with AsyncSessionLocal() as session:  # exception E2
        await seed_tax_categories(session)
        await seed_tax_rule_sets(session)  # M11 rules: alembic is only stamped, its data migration never runs

    app = create_app()
    client = ApiClient(app)
    check_engine = create_async_engine(app_engine.url.render_as_string(hide_password=False), poolclass=NullPool)
    end_day = cfg.t_end.astimezone(VN_TZ).date()
    start_day = date(2025, 9, 1) if cfg.profile == "full" else end_day - timedelta(days=30)
    stores: dict[str, dict] = {}
    store_ids: dict[str, str] = {}
    try:
        for key in cfg.stores:
            sim = StoreSim(PROFILES[key], client, SimClock(), cfg.seed, start_day, cfg.t_end,
                           AsyncSessionLocal, check_engine)
            await sim.run()
            async with check_engine.connect() as conn:
                await compare_with_oracle(conn, sim.store_id, sim.oracle, f"{key} final")
                await check_invariants(conn, sim.store_id, cfg.t_end)
            async with check_engine.begin() as conn:  # exception E4
                await conn.execute(text(
                    "UPDATE store_subscriptions SET status = 'ACTIVE', current_period_end = :end "
                    "WHERE store_id = :s"), {"s": sim.store_id, "end": cfg.t_end + timedelta(days=365)})
            stores[key] = build_store_manifest(sim)
            store_ids[key] = sim.store_id
            async with check_engine.connect() as conn:
                raise_if(await verify_store(conn, sim.store_id, stores[key]))
    finally:
        await client.close()
        await check_engine.dispose()
        await app_engine.dispose()

    manifest = {
        "meta": {
            "seed": cfg.seed, "profile": cfg.profile, "t_end": cfg.t_end.isoformat(), "db": cfg.db_name,
            "git_commit": git_commit(), "generated_at": datetime.now(timezone.utc).isoformat(),
            "store_ids": store_ids, "content_sha256": content_hash(stores),
            "exceptions_used": ["E1 schema from models + alembic stamp", "E2 seed_tax_categories + seed_tax_rule_sets",
                                "E3 expire_due_invoices", "E4 store_subscriptions set ACTIVE until t_end+365d"],
            "revenue_definition": "invoices COMPLETED, by completed_at (VN date); refunds by return_time",
        },
        "stores": stores,
    }
    cfg.out_dir.mkdir(parents=True, exist_ok=True)
    path = cfg.out_dir / f"manifest-{cfg.db_name}.json"
    dump(path, manifest)
    print(f"manifest written: {path}  sha256={manifest['meta']['content_sha256'][:16]}")
    return manifest


async def verify(db_name: str) -> None:
    from sqlalchemy.ext.asyncio import create_async_engine
    from sqlalchemy.pool import NullPool

    from app.core.config import settings
    from tools.seedgen.invariants import check_invariants
    from tools.seedgen.manifest import raise_if, verify_store

    manifest = json.loads((OUT_DIR / f"manifest-{db_name}.json").read_text(encoding="utf-8"))
    t_end = datetime.fromisoformat(manifest["meta"]["t_end"])
    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    try:
        async with engine.connect() as conn:
            for key, store_id in manifest["meta"]["store_ids"].items():
                await check_invariants(conn, store_id, t_end)
                raise_if(await verify_store(conn, store_id, manifest["stores"][key]))
                print(f"store {key}: invariants and manifest OK")
    finally:
        await engine.dispose()


def main(argv: list[str]) -> int:
    args = parse_args(argv)
    url = build_database_url(args.db)
    if args.cmd == "generate":
        t_end = (datetime.fromisoformat(args.until) if args.until
                 else datetime.now(timezone.utc).replace(second=0, microsecond=0))
        cfg = RunConfig(stores=[s.strip().upper() for s in args.stores.split(",")], profile=args.profile,
                        seed=args.seed, t_end=t_end.astimezone(timezone.utc), database_url=url, reset=args.reset)
    else:
        cfg = RunConfig(stores=[], profile="", seed=0, t_end=datetime.now(timezone.utc), database_url=url)
    check_target(cfg)
    # The target DB must be in the environment before app.core.config is imported (spec 2.2, 9)
    os.environ["DATABASE_URL"] = url
    os.environ["POS_EXPIRY_SWEEP_ENABLED"] = "false"
    os.environ["ENVIRONMENT"] = "seed"  # no SQL echo (app/db/session.py echoes only in "development")
    if args.cmd == "verify":
        asyncio.run(verify(cfg.db_name))
        return 0
    if len(cfg.stores) != 1:
        raise SeedSafetyError("Only one store per run for now (each store has its own simulated clock).")
    asyncio.run(prepare_schema(cfg.reset))
    stamp_head()
    asyncio.run(generate(cfg))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
