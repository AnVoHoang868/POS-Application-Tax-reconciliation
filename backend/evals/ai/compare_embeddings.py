"""Compare embedding models for the tax-document search (M13 R2) without touching `ai_chunks`.

Same corpus, labelled questions (docs.jsonl) and hybrid ranking as `PgVectorRetriever`, but the chunk vectors are
computed in memory from the embedding service given by --url, so a model with another vector size (e5-base: 768)
can be tried without re-ingesting. Prefixes come from the flags, not from AI_EMBEDDING_*_PREFIX. No LLM call. Reports:
- how many chunks are longer than the model's input limit (the service cuts them with --auto-truncate);
- hit@k of vector-only and hybrid (vector + keyword, RRF) search;
- the best cosine of answerable vs. not-answerable questions, to set AI_RAG_MIN_SCORE (each model has its own range);
- embedding time for the corpus and per question.

The corpus lives in postax_db. Run from backend/ on the host, one embedding service at a time (RAM):
    export DATABASE_URL=postgresql+asyncpg://postax_user:postax_password@localhost:5433/postax_db
    docker compose up -d embedding          # current model, port 8081
    python -m evals.ai.compare_embeddings --url http://localhost:8081
    docker compose stop embedding
    docker run -d --name postax-embedding-e5 --user 1000:1000 -p 8082:80 -v $HOME/.cache/huggingface/hub:/data \\
        ghcr.io/huggingface/text-embeddings-inference:cpu-1.8 --model-id intfloat/multilingual-e5-base \\
        --revision d128750597153bb5987e10b1c3493a34e5a4502a --max-batch-tokens 2048 --auto-truncate
    python -m evals.ai.compare_embeddings --url http://localhost:8082 --query-prefix "query: " --passage-prefix "passage: "
    docker rm -f postax-embedding-e5
"""
from __future__ import annotations

import argparse
import asyncio
import json
import time
from statistics import median

import httpx
from sqlalchemy import and_, func, or_, select
from sqlalchemy.ext.asyncio import create_async_engine

from app.core.config import settings
from app.db.models.ai_document import AiChunk, AiDocument
from app.modules.ai.retrieval import CANDIDATES, embed_texts, keyword_query, passage_text, rrf
from evals.ai.eval_retrieval import EVAL_TODAY, HERE

BATCH = 8   # same as ingest
KS = (5, 8)  # 8 = AI_RAG_TOP_K in production


async def embed_all(texts: list[str]) -> list[list[float]]:
    vectors: list[list[float]] = []
    for i in range(0, len(texts), BATCH):
        vectors += await embed_texts(texts[i:i + BATCH])
    return vectors


async def count_too_long(url: str, texts: list[str]) -> tuple[int, int]:
    """(chunks over the model's max input tokens, that limit), from the service's own tokenizer."""
    async with httpx.AsyncClient(timeout=60) as client:
        limit = (await client.get(f"{url}/info")).json()["max_input_length"]
        over = 0
        for i in range(0, len(texts), BATCH):
            res = await client.post(f"{url}/tokenize", json={"inputs": texts[i:i + BATCH]})
            res.raise_for_status()
            over += sum(len(tokens) > limit for tokens in res.json())
    return over, limit


def dot(a: list[float], b: list[float]) -> float:
    return sum(x * y for x, y in zip(a, b))  # the service returns unit vectors, so this is the cosine


async def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--url", required=True, help="embedding service, e.g. http://localhost:8082")
    parser.add_argument("--query-prefix", default="", help='e5 models need "query: "')
    parser.add_argument("--passage-prefix", default="", help='e5 models need "passage: "')
    args = parser.parse_args()
    settings.AI_EMBEDDING_URL = args.url  # read by embed_texts

    questions = [json.loads(line) for line in (HERE / "docs.jsonl").open(encoding="utf-8") if line.strip()]
    engine = create_async_engine(settings.DATABASE_URL)
    in_force = and_(AiDocument.effective_from <= EVAL_TODAY,
                    or_(AiDocument.effective_to.is_(None), AiDocument.effective_to > EVAL_TODAY))
    async with engine.connect() as db:
        chunks = (await db.execute(
            select(AiChunk.id, AiDocument.doc_number, AiDocument.title, AiChunk.article, AiChunk.text)
            .join(AiDocument, AiChunk.document_id == AiDocument.id).where(in_force).order_by(AiChunk.id))).all()
        keyword_ranks = []
        for row in questions:  # model-independent half of the hybrid search, same SQL as the retriever
            ids: list = []
            if tsq := keyword_query(row["question"]):
                ts = func.to_tsquery("simple", tsq)
                ids = list((await db.execute(
                    select(AiChunk.id).join(AiDocument, AiChunk.document_id == AiDocument.id)
                    .where(in_force, AiChunk.search_tsv.op("@@")(ts))
                    .order_by(func.ts_rank(AiChunk.search_tsv, ts).desc()).limit(CANDIDATES))).scalars())
            keyword_ranks.append(ids)
    await engine.dispose()
    if not chunks:
        raise SystemExit("ai_chunks is empty: point DATABASE_URL at postax_db, where the corpus is ingested")

    passages = [args.passage_prefix + passage_text(number, title, text) for _, number, title, _, text in chunks]
    over, limit = await count_too_long(args.url, passages)
    started = time.perf_counter()
    vectors = await embed_all(passages)
    corpus_seconds = time.perf_counter() - started
    started = time.perf_counter()
    query_vectors = await embed_all([args.query_prefix + row["question"] for row in questions])
    query_ms = (time.perf_counter() - started) * 1000 / len(questions)

    source = {cid: (number, article) for cid, number, _, article, _ in chunks}
    hits = {(mode, k): 0 for mode in ("vector", "hybrid") for k in KS}
    labelled, answerable_best, missing_best, misses = 0, [], [], []
    for row, qv, by_keyword in zip(questions, query_vectors, keyword_ranks):
        cosine = {cid: dot(qv, v) for (cid, *_), v in zip(chunks, vectors)}
        by_vector = sorted(cosine, key=cosine.get, reverse=True)[:CANDIDATES]
        ranked = {"vector": by_vector, "hybrid": rrf(by_vector, by_keyword)}
        best = max(cosine[cid] for cid in ranked["hybrid"][:max(KS)])  # what the graph compares to AI_RAG_MIN_SCORE
        if row.get("expected_citations"):
            labelled += 1
            answerable_best.append(best)
            want = {(c["doc_number"], c["article"]) for c in row["expected_citations"]}
            for mode, ids in ranked.items():
                for k in KS:
                    hits[mode, k] += bool(want & {source[cid] for cid in ids[:k]})
            if not want & {source[cid] for cid in ranked["hybrid"][:max(KS)]}:
                misses.append(row["id"])
        elif row.get("expect_found") is False:
            missing_best.append(best)

    print(f"Model at {args.url} (prefixes: query {args.query_prefix!r}, passage {args.passage_prefix!r})")
    print(f"  corpus: {len(chunks)} chunks in force on {EVAL_TODAY}, {over} longer than {limit} tokens (truncated)")
    print(f"  embedding time: corpus {corpus_seconds:.0f} s, question {query_ms:.0f} ms on average")
    for mode in ("vector", "hybrid"):
        print(f"  {mode:6}: " + "  ".join(f"hit@{k} {hits[mode, k]}/{labelled}" for k in KS))
    print(f"  hybrid misses at hit@{max(KS)}: {', '.join(misses) or 'none'}")
    print(f"  best cosine, answerable: min {min(answerable_best):.3f}  median {median(answerable_best):.3f}")
    if missing_best:
        print(f"  best cosine, not answerable: max {max(missing_best):.3f}  (all: "
              + ", ".join(f"{b:.3f}" for b in sorted(missing_best)) + ")")


if __name__ == "__main__":
    asyncio.run(main())
