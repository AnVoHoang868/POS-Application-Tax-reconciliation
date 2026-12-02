"""Load tax document chunks into `ai_documents` / `ai_chunks` (M13 R1, step 4 of plan 3.3).

Input: the JSONL written by AgenticResearch/research/week4/parse_chunk.py (one chunk per line, with doc_number,
doc_title, article, clause, ordinal, effective_from, effective_to, text). Each chunk is embedded by the embedding
service, then upserted on (document, ordinal): rerunning updates rows instead of duplicating them, and chunks past
the document's new last ordinal are deleted. Committed per document, so a crash keeps the finished ones.
Amendments in `amendments.AMENDMENTS` are applied first, so an amended document must be ingested with its amender.

Run from backend/ with the embedding service up:
    python -m app.modules.ai.ingest /path/to/chunks.jsonl
"""
from __future__ import annotations

import asyncio
import json
import sys
from datetime import date

from sqlalchemy import delete
from sqlalchemy.dialects.postgresql import insert as pg_insert
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker, create_async_engine

from app.core.config import settings
from app.core.ids import new_uuid7
from app.db.models.ai_document import AiChunk, AiDocument
from app.modules.ai.amendments import apply_amendments
from app.modules.ai.retrieval import Embedder, embed_texts, passage_text

BATCH = 8  # chunks per embedding request; the service splits long batches itself


async def ingest(db: AsyncSession, rows: list[dict], embed: Embedder = embed_texts) -> tuple[int, int]:
    """Upsert every document and chunk in `rows`; returns (documents, chunks)."""
    rows = apply_amendments(rows)  # before embedding, so vectors and keywords match the amended wording
    documents: dict[str, list[dict]] = {}
    for row in rows:
        documents.setdefault(row["doc_number"], []).append(row)

    for number, items in documents.items():
        head = items[0]
        fields = {"title": head["doc_title"], "effective_from": date.fromisoformat(head["effective_from"]),
                  "effective_to": date.fromisoformat(head["effective_to"]) if head.get("effective_to") else None}
        doc_stmt = pg_insert(AiDocument).values(id=new_uuid7(), doc_number=number, **fields)
        doc_id = (await db.execute(doc_stmt.on_conflict_do_update(index_elements=["doc_number"], set_=fields)
                                   .returning(AiDocument.id))).scalar_one()

        texts = [settings.AI_EMBEDDING_PASSAGE_PREFIX + passage_text(number, head["doc_title"], r["text"]) for r in items]
        vectors: list[list[float]] = []
        for i in range(0, len(texts), BATCH):
            vectors += await embed(texts[i:i + BATCH])

        for row, vector in zip(items, vectors, strict=True):
            chunk = {"article": row["article"], "clause": row["clause"], "text": row["text"], "embedding": vector,
                     "amended_by": row.get("amended_by")}
            await db.execute(pg_insert(AiChunk).values(id=new_uuid7(), document_id=doc_id, ordinal=row["ordinal"], **chunk)
                             .on_conflict_do_update(constraint="uq_ai_chunks_document_ordinal", set_=chunk))
        await db.execute(delete(AiChunk).where(AiChunk.document_id == doc_id,
                                               AiChunk.ordinal > max(r["ordinal"] for r in items)))
        await db.commit()
        print(f"  {number}: {len(items)} chunks")
    return len(documents), len(rows)


async def main(path: str) -> None:
    with open(path, encoding="utf-8") as f:
        rows = [json.loads(line) for line in f if line.strip()]
    engine = create_async_engine(settings.DATABASE_URL)  # no SQL echo: the vectors would flood the console
    async with async_sessionmaker(engine, expire_on_commit=False)() as db:
        documents, chunks = await ingest(db, rows)
    await engine.dispose()
    print(f"ingested {chunks} chunks from {documents} documents")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    asyncio.run(main(sys.argv[1]))
