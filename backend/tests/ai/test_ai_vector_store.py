"""pgvector store for M13 RAG: vectors round-trip through SQLAlchemy + asyncpg, cosine ranking, generated tsvector."""
import uuid
from datetime import date

import pytest
from sqlalchemy import func, select
from sqlalchemy.ext.asyncio import AsyncSession, create_async_engine
from sqlalchemy.pool import NullPool

from app.core.config import settings
from app.db.models import AiChunk, AiDocument
from app.db.models.ai_document import EMBEDDING_DIM


def unit(*weights: float) -> list[float]:
    v = list(weights) + [0.0] * (EMBEDDING_DIM - len(weights))
    norm = sum(x * x for x in v) ** 0.5
    return [x / norm for x in v]


@pytest.mark.asyncio
async def test_chunks_rank_by_cosine_and_get_keyword_vector():
    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    async with AsyncSession(engine, expire_on_commit=False) as db:
        doc = AiDocument(doc_number=f"TEST-{uuid.uuid4().hex[:8]}/NĐ-CP", title="Văn bản thử",
                         effective_from=date(2026, 1, 1))
        db.add(doc)
        await db.flush()
        db.add_all([
            AiChunk(document_id=doc.id, ordinal=1, article="Điều 1", text="Thuế giá trị gia tăng hộ kinh doanh",
                    embedding=unit(1, 0)),
            AiChunk(document_id=doc.id, ordinal=2, article="Điều 2", text="Tạm ngừng kinh doanh không nộp tờ khai",
                    embedding=unit(0, 1)),
            AiChunk(document_id=doc.id, ordinal=3, article="Điều 3", clause="Khoản 1", text="Hạn nộp hồ sơ theo quý",
                    embedding=unit(1, 1)),
        ])
        await db.commit()

        try:
            mine = AiChunk.document_id == doc.id
            ranked = (await db.execute(
                select(AiChunk.article, AiChunk.embedding.cosine_distance(unit(0.9, 0.1)))
                .where(mine).order_by(AiChunk.embedding.cosine_distance(unit(0.9, 0.1)))
            )).all()
            assert [a for a, _ in ranked] == ["Điều 1", "Điều 3", "Điều 2"]
            assert ranked[0][1] < 0.01

            stored = (await db.execute(select(AiChunk.embedding).where(mine, AiChunk.ordinal == 2))).scalar_one()
            assert len(stored) == EMBEDDING_DIM and abs(stored[1] - 1.0) < 1e-6

            hits = (await db.execute(
                select(AiChunk.article).where(mine, AiChunk.search_tsv.op("@@")(func.plainto_tsquery("simple", "tạm ngừng")))
            )).scalars().all()
            assert hits == ["Điều 2"]
        finally:
            await db.delete(doc)
            await db.commit()
            left = (await db.execute(select(func.count()).select_from(AiChunk).where(AiChunk.document_id == doc.id))).scalar()
            assert left == 0   # chunks go with their document (ON DELETE CASCADE)
    await engine.dispose()
