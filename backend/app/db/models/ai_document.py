"""Tax document store for the AI assistant's `retrieve` route (M13 RAG, M13_AGENTIC_AI_PLAN section 3.3).

Shared by all stores (public legal texts), so there is no `store_id`. A document is in force on a day `d`
when `effective_from <= d` and (`effective_to` is null or `d < effective_to`); retrieval filters on this in SQL.
"""
from __future__ import annotations

import uuid
from datetime import date, datetime, timezone
from typing import Optional

from pgvector.sqlalchemy import Vector
from sqlalchemy import Computed, Date, DateTime, ForeignKey, Integer, String, Text, UniqueConstraint, func
from sqlalchemy.dialects.postgresql import TSVECTOR, UUID
from sqlalchemy.orm import Mapped, mapped_column

from app.core.config import settings
from app.core.ids import new_uuid7
from app.db.session import Base

EMBEDDING_DIM = settings.AI_EMBEDDING_DIM  # vector size of the configured model; the DB column must have the same size


class AiDocument(Base):
    """One legal document, e.g. Nghị định 68/2026/NĐ-CP."""

    __tablename__ = "ai_documents"

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=new_uuid7)
    doc_number: Mapped[str] = mapped_column(String(50), unique=True, nullable=False)   # 68/2026/NĐ-CP
    title: Mapped[str] = mapped_column(Text, nullable=False)
    effective_from: Mapped[date] = mapped_column(Date, nullable=False)
    effective_to: Mapped[Optional[date]] = mapped_column(Date, nullable=True)   # null = still in force
    source_url: Mapped[Optional[str]] = mapped_column(Text, nullable=True)
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(), default=lambda: datetime.now(timezone.utc), nullable=False
    )


class AiChunk(Base):
    """One searchable piece of a document: a whole Article, or one Clause of a long Article."""

    __tablename__ = "ai_chunks"
    __table_args__ = (UniqueConstraint("document_id", "ordinal", name="uq_ai_chunks_document_ordinal"),)

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=new_uuid7)
    document_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("ai_documents.id", ondelete="CASCADE"), index=True, nullable=False
    )
    ordinal: Mapped[int] = mapped_column(Integer, nullable=False)        # position in the document; re-ingest upserts on it
    article: Mapped[str] = mapped_column(String(30), nullable=False)     # "Điều 5" or "Phụ lục"
    clause: Mapped[Optional[str]] = mapped_column(String(30), nullable=True)   # "Khoản 2", null = whole Article
    text: Mapped[str] = mapped_column(Text, nullable=False)
    # Amending provision(s) already applied to `text`, e.g. "Khoản 1, Điều 1, 141/2026/NĐ-CP" (modules/ai/amendments.py)
    amended_by: Mapped[Optional[str]] = mapped_column(String(200), nullable=True)
    embedding: Mapped[list[float]] = mapped_column(Vector(EMBEDDING_DIM), nullable=False)
    # Keyword side of hybrid search. Kept accent-sensitive on purpose (D-M13-13): stripping diacritics would make
    # "thuế" match "thuê". Questions typed without accents are covered upstream: the plan node rewrites them
    # into an accented `search_query` (evals/ai/unaccented.jsonl checks this).
    search_tsv: Mapped[str] = mapped_column(TSVECTOR, Computed("to_tsvector('simple', text)", persisted=True))
    # shortcut: no HNSW/GIN index; an exact scan over a few thousand chunks is fast and loses no recall.
