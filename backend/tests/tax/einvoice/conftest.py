"""Fixtures of the e-invoice tests (real PostgreSQL; the provider is fake or the in-process mock)."""
import pytest_asyncio
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker, create_async_engine
from sqlalchemy.pool import NullPool

from app.core.config import settings
from app.dependencies.db import get_db  # noqa: F401  (keeps import order with tests/conftest)
from app.modules.tax.einvoice.factory import get_provider
from app.server import app
from tests.tax.einvoice.einvoice_helpers import FakeProvider, make_mock, shop_with_tax_code


@pytest_asyncio.fixture
async def session_factory():
    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    yield async_sessionmaker(bind=engine, class_=AsyncSession, expire_on_commit=False)
    await engine.dispose()


@pytest_asyncio.fixture
async def fake():
    return FakeProvider()


@pytest_asyncio.fixture
async def shop(client):
    return await shop_with_tax_code(client)


@pytest_asyncio.fixture
async def mock(tmp_path):
    mock = await make_mock(tmp_path)
    yield mock
    await mock.http.aclose()
    await mock.runtime.db.dispose()


@pytest_asyncio.fixture
async def use_provider(client):
    """Install a provider for the API dependency `get_provider` (the `client` fixture clears overrides at teardown)."""
    def install(provider):
        app.dependency_overrides[get_provider] = lambda: provider
    return install
