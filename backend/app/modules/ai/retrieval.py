"""Retrieval of household-business tax documents for the `retrieve` route (M13_AGENTIC_AI_PLAN section 3.3).

`PgVectorRetriever` (R2): vector search (pgvector, cosine) and keyword search (Postgres full-text) run on the
chunks in force on the given day, each side keeps its top 20, Reciprocal Rank Fusion merges them. Order is by
RRF; each chunk's `score` is its cosine similarity to the question, which the graph compares to AI_RAG_MIN_SCORE.
Questions are embedded by the `postax-embedding` service (text-embeddings-inference, same model and revision as
the stored chunks). `fakes.FakeRetriever` stays for offline tests.
"""
from __future__ import annotations

import re
from collections import defaultdict
from collections.abc import Awaitable, Callable
from dataclasses import dataclass
from datetime import date
from typing import Any, Optional, Protocol

import httpx
from sqlalchemy import and_, func, or_, select
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker, create_async_engine

from app.core.config import settings
from app.db.models.ai_document import AiChunk, AiDocument
from app.modules.ai.llm import LLMUnavailable

CANDIDATES = 20  # per side before fusion (plan 3.3)
RRF_K = 60       # standard RRF constant; dampens the gap between rank 1 and rank 2

Embedder = Callable[[list[str]], Awaitable[list[list[float]]]]


@dataclass(frozen=True)
class Chunk:
    """One document chunk (an Article or Clause) with its source for citing; higher `score` = more relevant."""
    chunk_id: str
    doc_number: str           # document number, e.g. 40/2021/TT-BTC
    doc_title: str
    article: str              # "Điều 5"
    clause: Optional[str]     # "Khoản 2", or None for a whole Article
    effective_from: date
    text: str
    score: float
    amended_by: Optional[str] = None  # amending provision already applied to `text` (amendments.py)

    @property
    def source(self) -> str:
        parts = [self.clause, self.article, self.doc_number]
        return ", ".join(p for p in parts if p)

    def citation(self) -> dict[str, Any]:
        return {"doc_number": self.doc_number, "doc_title": self.doc_title,
                "article": self.article, "clause": self.clause, "amended_by": self.amended_by}


class Retriever(Protocol):
    async def search(self, query: str, *, top_k: int, today: date) -> list[Chunk]:
        """At most `top_k` chunks in force on `today`, most relevant first; `score` is comparable across calls."""
        ...


def passage_text(doc_number: str, doc_title: str, text: str) -> str:
    """What gets embedded for a chunk: the source travels with the vector. Ingest and research use the same form."""
    return f"{doc_number} - {doc_title}\n{text}"


async def embed_texts(texts: list[str]) -> list[list[float]]:
    """Unit vectors from the embedding service; any failure is reported like a model failure (503, quota kept)."""
    try:
        async with httpx.AsyncClient(timeout=settings.AI_EMBEDDING_TIMEOUT_SECONDS) as client:
            res = await client.post(f"{settings.AI_EMBEDDING_URL}/embed",
                                    json={"inputs": texts, "normalize": True, "truncate": True})
            res.raise_for_status()
            return res.json()
    except (httpx.HTTPError, ValueError) as exc:
        raise LLMUnavailable(f"embedding service unavailable: {exc}") from exc


def keyword_query(text: str) -> Optional[str]:
    """OR of the question's words for to_tsquery('simple'): ranking, not AND, decides relevance."""
    words = dict.fromkeys(w for w in re.findall(r"\w+", text.lower()) if len(w) > 1)
    return " | ".join(words) or None


def rrf(*rankings: list[Any], k: int = RRF_K) -> list[Any]:
    """Reciprocal Rank Fusion: ids ordered by sum of 1 / (k + rank) over the rankings they appear in."""
    fused: dict[Any, float] = defaultdict(float)
    for ranking in rankings:
        for rank, item in enumerate(ranking, start=1):
            fused[item] += 1 / (k + rank)
    return sorted(fused, key=lambda item: fused[item], reverse=True)


class PgVectorRetriever:
    def __init__(self, sessions: Optional[async_sessionmaker[AsyncSession]] = None, embed: Embedder = embed_texts):
        # Own engine without SQL echo: dev logging would print every 1024-number query vector
        self._sessions = sessions or async_sessionmaker(create_async_engine(settings.DATABASE_URL),
                                                        expire_on_commit=False)
        self._embed = embed

    async def search(self, query: str, *, top_k: int, today: date) -> list[Chunk]:
        [vector] = await self._embed([settings.AI_EMBEDDING_QUERY_PREFIX + query])
        distance = AiChunk.embedding.cosine_distance(vector)
        in_force = and_(AiDocument.effective_from <= today,
                        or_(AiDocument.effective_to.is_(None), AiDocument.effective_to > today))
        base = select(AiChunk.id).join(AiDocument, AiChunk.document_id == AiDocument.id).where(in_force)

        async with self._sessions() as db:
            by_vector = list((await db.execute(base.order_by(distance).limit(CANDIDATES))).scalars())
            by_keyword: list = []
            if tsq := keyword_query(query):
                ts = func.to_tsquery("simple", tsq)
                by_keyword = list((await db.execute(
                    base.where(AiChunk.search_tsv.op("@@")(ts))
                    .order_by(func.ts_rank(AiChunk.search_tsv, ts).desc()).limit(CANDIDATES))).scalars())
            best = rrf(by_vector, by_keyword)[:top_k]
            if not best:
                return []
            rows = (await db.execute(
                select(AiChunk.id, AiDocument.doc_number, AiDocument.title, AiChunk.article, AiChunk.clause,
                       AiDocument.effective_from, AiChunk.text, 1 - distance, AiChunk.amended_by)
                .join(AiDocument, AiChunk.document_id == AiDocument.id)
                .where(AiChunk.id.in_(best)))).all()

        by_id = {row[0]: row for row in rows}
        return [Chunk(str(cid), number, title, article, clause, eff, text, round(float(cosine), 4), amended_by)
                for cid in best
                for _, number, title, article, clause, eff, text, cosine, amended_by in [by_id[cid]]]
