import os

from sqlalchemy.ext.asyncio import (
    AsyncSession,
    async_sessionmaker,
    create_async_engine,
)
from sqlalchemy.orm import declarative_base

from app.core.config import settings


def sql_echo_enabled() -> bool:
    """SQL logging only on an explicit opt-in (SQL_ECHO=1), never because of ENVIRONMENT (R2-03)."""
    return os.getenv("SQL_ECHO", "").strip().lower() in ("1", "true", "yes")


# hide_parameters=True: bind values (names, descriptions, amounts, account numbers) never reach a log or a traceback.
engine = create_async_engine(
    settings.DATABASE_URL,
    echo=sql_echo_enabled(),
    hide_parameters=True,
    future=True,
)

AsyncSessionLocal = async_sessionmaker(
    bind=engine,
    class_=AsyncSession,
    expire_on_commit=False,
    autoflush=False,
)

Base = declarative_base()
