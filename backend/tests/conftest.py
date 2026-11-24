import pytest_asyncio
from httpx import AsyncClient, ASGITransport
from sqlalchemy import text
from sqlalchemy.ext.asyncio import create_async_engine, async_sessionmaker, AsyncSession
from sqlalchemy.pool import NullPool

from app.core.config import settings
from app.db.session import Base
from app.db.seeders.tax_categories import seed_tax_categories
from app.dependencies.db import get_db
from app.server import app


@pytest_asyncio.fixture(scope="session", autouse=True)
async def initialize_db():
    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    async with engine.begin() as conn:
        await conn.execute(text("CREATE EXTENSION IF NOT EXISTS vector"))  # ai_chunks.embedding
        await conn.execute(text("CREATE EXTENSION IF NOT EXISTS unaccent"))  # name lookups (core/search.py)
        await conn.run_sync(Base.metadata.create_all)

    session_factory = async_sessionmaker(
        bind=engine, class_=AsyncSession, expire_on_commit=False
    )
    async with session_factory() as session:
        await seed_tax_categories(session)

    await engine.dispose()


@pytest_asyncio.fixture
async def client():
    test_engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    test_session_factory = async_sessionmaker(
        bind=test_engine, class_=AsyncSession, expire_on_commit=False
    )

    async def override_get_db():
        async with test_session_factory() as session:
            try:
                yield session
            except Exception:
                await session.rollback()
                raise
            finally:
                await session.close()

    app.dependency_overrides[get_db] = override_get_db

    transport = ASGITransport(app=app)
    async with EnvelopeClient(transport=transport, base_url="http://test") as ac:
        yield ac

    app.dependency_overrides.clear()
    await test_engine.dispose()


# ---------------------------------------------------------------------------
# Envelope-aware client: tests read `res.json()` as the unwrapped payload
# (`data` on success; {"detail", "code", "details"} on error). The raw envelope
# stays available as `res.envelope`.
# ---------------------------------------------------------------------------
import pytest_asyncio as _pa
from httpx import AsyncClient as _AsyncClient


def _unwrap(response):
    try:
        body = response.__dict__["_raw_json"]()
    except Exception:
        return None
    if isinstance(body, dict) and "success" in body and "request_id" in body:
        response.envelope = body
        if body["success"]:
            return body["data"]
        err = body.get("error") or {}
        return {"detail": body.get("message"), "code": err.get("code"),
                "details": err.get("details")}
    return body


class EnvelopeClient(_AsyncClient):
    async def request(self, *args, **kwargs):
        response = await super().request(*args, **kwargs)
        response.__dict__["_raw_json"] = response.json
        response.envelope = None
        unwrapped = _unwrap(response)  # also populates response.envelope
        response.json = lambda **kw: unwrapped
        return response
