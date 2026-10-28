"""Truy hồi văn bản thuế hộ kinh doanh cho nhánh `retrieve` (M13_AGENTIC_AI_PLAN mục 3.3).

P1: `fakes.FakeRetriever` (vài đoạn giả trong bộ nhớ). R2 viết bản thật cùng giao diện `Retriever`:
tìm vector (pgvector) và từ khóa (full-text) song song, gộp RRF, lọc văn bản hết hiệu lực ngay trong SQL.
"""
from __future__ import annotations

from dataclasses import dataclass
from datetime import date
from typing import Any, Optional, Protocol


@dataclass(frozen=True)
class Chunk:
    """Một đoạn văn bản (một Điều hoặc Khoản) kèm nguồn để trích dẫn; `score` càng cao càng liên quan."""
    chunk_id: str
    doc_number: str           # số hiệu, ví dụ 40/2021/TT-BTC
    doc_title: str
    article: str              # "Điều 5"
    clause: Optional[str]     # "Khoản 2" hoặc None nếu cả Điều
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
        """Tối đa `top_k` đoạn còn hiệu lực tại `today`, xếp theo `score` giảm dần."""
        ...
