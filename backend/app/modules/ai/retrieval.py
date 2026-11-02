"""Retrieval of household-business tax documents for the `retrieve` route (M13_AGENTIC_AI_PLAN section 3.3).

P1: `fakes.FakeRetriever` (a few fake in-memory chunks). R2 writes the real one behind the same `Retriever`
interface: vector (pgvector) and keyword (full-text) search in parallel, RRF fusion, expired documents filtered in SQL.
"""
from __future__ import annotations

from dataclasses import dataclass
from datetime import date
from typing import Any, Optional, Protocol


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

    @property
    def source(self) -> str:
        parts = [self.clause, self.article, self.doc_number]
        return ", ".join(p for p in parts if p)

    def citation(self) -> dict[str, Any]:
        return {"doc_number": self.doc_number, "doc_title": self.doc_title,
                "article": self.article, "clause": self.clause}


class Retriever(Protocol):
    async def search(self, query: str, *, top_k: int, today: date) -> list[Chunk]:
        """At most `top_k` chunks in force on `today`, sorted by `score` descending."""
        ...
