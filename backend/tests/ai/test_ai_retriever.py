"""R2: ingest upserts chunks; PgVectorRetriever fuses vector and keyword search and drops expired documents.

A fake embedder maps marker words to known unit vectors, so no embedding service is needed. The shared dev
database may also hold the real corpus; the markers below match nothing in it.
"""
import uuid
from datetime import date

import pytest
from sqlalchemy import delete, func, select
from sqlalchemy.ext.asyncio import async_sessionmaker, create_async_engine
from sqlalchemy.pool import NullPool

from app.core.config import settings
from app.db.models.ai_document import EMBEDDING_DIM, AiChunk, AiDocument
from app.modules.ai.ingest import ingest
from app.modules.ai.retrieval import PgVectorRetriever, keyword_query, rrf


def unit(i: int) -> list[float]:
    v = [0.0] * EMBEDDING_DIM
    v[i] = 1.0
    return v


async def fake_embed(texts: list[str]) -> list[list[float]]:
    """ALPHA → axis 0, everything else → axis 1."""
    return [unit(0) if "ALPHA" in t else unit(1) for t in texts]


def row(number: str, ordinal: int, text: str, eff_from: str, eff_to: str | None = None) -> dict:
    return {"doc_number": number, "doc_title": f"Văn bản thử {number}", "article": f"Điều {ordinal}", "clause": None,
            "ordinal": ordinal, "effective_from": eff_from, "effective_to": eff_to, "text": text}


def test_rrf_and_keyword_query():
    assert rrf(["a", "b", "c"], ["c", "d"]) == ["c", "a", "b", "d"]  # c: 1/63 + 1/61 beats a: 1/61
    assert keyword_query("Thuế suất 0,5% là gì?") == "thuế | suất | là | gì"
    assert keyword_query("? !") is None


@pytest.mark.asyncio
async def test_ingest_upserts_and_retriever_fuses_and_filters_expired():
    tag = uuid.uuid4().hex[:8]
    current, expired = f"TEST-{tag}/NĐ-CP", f"TEST-{tag}-OLD/NĐ-CP"
    marker = f"zqx{tag}"  # unique keyword: only this test's chunk contains it
    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    sessions = async_sessionmaker(engine, expire_on_commit=False)
    try:
        async with sessions() as db:
            rows = [row(current, 1, "Điều 1. Ngưỡng ALPHA cho hộ kinh doanh", "2026-01-01")
                    | {"amended_by": "Khoản 1, Điều 1, TEST-AMENDER"},
                    row(current, 2, f"Điều 2. Hồ sơ {marker} khai thuế", "2026-01-01"),
                    row(current, 3, "Điều 3. Sẽ bị xóa khi nạp lại", "2026-01-01"),
                    row(expired, 1, "Điều 1. Ngưỡng ALPHA theo quy định cũ", "2020-01-01", "2025-01-01")]
            assert await ingest(db, rows, embed=fake_embed) == (2, 4)
            # rerun with the document shortened: no duplicates, the dropped chunk is deleted
            assert await ingest(db, rows[:2] + rows[3:], embed=fake_embed) == (2, 3)
            doc_id = (await db.execute(select(AiDocument.id).where(AiDocument.doc_number == current))).scalar_one()
            assert (await db.execute(select(func.count()).where(AiChunk.document_id == doc_id))).scalar_one() == 2

        async def embed_query(texts):
            return [unit(0)]  # the question points at ALPHA

        # only the marker as keyword: common words would compete with the real corpus in the shared database
        chunks = await PgVectorRetriever(sessions, embed_query).search(marker, top_k=5, today=date(2026, 11, 8))
        mine = [c for c in chunks if c.doc_number.startswith(f"TEST-{tag}")]
        # Fused order depends on what else the database holds (empty test DB vs. dev DB with the corpus), so look
        # the vector hit up instead of assuming it ranks first
        alpha = next(c for c in mine if c.article == "Điều 1")
        assert alpha.doc_number == current and alpha.score == 1.0
        assert alpha.amended_by == "Khoản 1, Điều 1, TEST-AMENDER"   # provenance survives ingest and search
        assert any(c.article == "Điều 2" for c in mine)            # keyword-only hit survives fusion
        assert all(c.doc_number != expired for c in chunks)         # expired law never comes back
        assert next(c for c in mine if c.article == "Điều 2").score == 0.0  # score is cosine, not RRF
    finally:
        async with sessions() as db:
            await db.execute(delete(AiDocument).where(AiDocument.doc_number.in_((current, expired))))
            await db.commit()
        await engine.dispose()


async def test_e5_style_prefixes_reach_the_embedding_service(monkeypatch):
    """e5 models are trained with "query: " before questions and "passage: " before documents; ingest and search
    must each add their own marker, or vector quality drops without any error."""
    monkeypatch.setattr(settings, "AI_EMBEDDING_PASSAGE_PREFIX", "passage: ")
    monkeypatch.setattr(settings, "AI_EMBEDDING_QUERY_PREFIX", "query: ")
    sent: list[str] = []

    async def recording(texts):
        sent.extend(texts)
        return await fake_embed(texts)

    number = f"TEST-{uuid.uuid4().hex[:8]}/NĐ-CP"
    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    sessions = async_sessionmaker(engine, expire_on_commit=False)
    try:
        async with sessions() as db:
            await ingest(db, [row(number, 1, "Điều 1. Ngưỡng ALPHA", "2026-01-01")], embed=recording)
        await PgVectorRetriever(sessions, recording).search("ngưỡng doanh thu", top_k=1, today=date(2026, 11, 8))
        assert sent == [f"passage: {number} - Văn bản thử {number}\nĐiều 1. Ngưỡng ALPHA", "query: ngưỡng doanh thu"]
    finally:
        async with sessions() as db:
            await db.execute(delete(AiDocument).where(AiDocument.doc_number == number))
            await db.commit()
        await engine.dispose()
