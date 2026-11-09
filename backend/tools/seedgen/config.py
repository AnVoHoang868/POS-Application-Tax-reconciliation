"""Run configuration and safety checks (spec section 9).

This module must not import anything from `app`: the target DATABASE_URL has to be in the
environment before `app.core.config.settings` is created.
"""
from __future__ import annotations

import os
from dataclasses import dataclass, field
from datetime import datetime
from pathlib import Path
from urllib.parse import urlsplit

DEFAULT_DB = "postax_seed"
FORBIDDEN_DBS = {"postax_db"}
OUT_DIR = Path(__file__).resolve().parent / "out"


class SeedSafetyError(RuntimeError):
    pass


@dataclass
class RunConfig:
    stores: list[str]
    profile: str  # "small" | "full"
    seed: int
    t_end: datetime  # UTC, aware
    database_url: str
    reset: bool = False
    out_dir: Path = field(default=OUT_DIR)

    @property
    def db_name(self) -> str:
        return urlsplit(self.database_url).path.lstrip("/")


def build_database_url(db_name: str) -> str:
    """Reuse host and credentials of the current DATABASE_URL, swap only the database name."""
    base = os.environ.get("DATABASE_URL",
                          "postgresql+asyncpg://postax_user:postax_password@localhost:5433/postax_db")
    parts = urlsplit(base)
    return parts._replace(path=f"/{db_name}").geturl()


def check_target(cfg: RunConfig) -> None:
    name = cfg.db_name
    if name in FORBIDDEN_DBS:
        raise SeedSafetyError(f"Refusing to seed the development database '{name}'.")
    if not name.startswith(DEFAULT_DB) and not name.startswith("postax_test"):
        raise SeedSafetyError(f"Target database must be named '{DEFAULT_DB}*' or 'postax_test*', got '{name}'.")
