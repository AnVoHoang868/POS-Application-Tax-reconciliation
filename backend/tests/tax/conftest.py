"""Fixture dùng chung cho test M11 cần CSDL (test engine thuần không dùng)."""
import pytest_asyncio
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker, create_async_engine
from sqlalchemy.pool import NullPool

from app.core.config import settings


@pytest_asyncio.fixture
async def db_session():
    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    async with async_sessionmaker(bind=engine, class_=AsyncSession, expire_on_commit=False)() as session:
        yield session
        await session.rollback()
    await engine.dispose()
