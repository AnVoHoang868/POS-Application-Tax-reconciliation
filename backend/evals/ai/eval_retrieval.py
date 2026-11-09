"""R2 retrieval eval: does PgVectorRetriever bring back the right Article for each document question?

No LLM call: only the retriever (embedding service + pgvector), on the raw question. Scores, per question in
docs.jsonl with `expected_citations`: hit@k (any expected (document, Article) in the top k) and the cosine of the
best chunk. Questions with `expect_found: false` print their best cosine, to calibrate AI_RAG_MIN_SCORE: the
threshold should sit above them and below the answerable ones.

Run from backend/ with the embedding service up and the corpus ingested:
    python -m evals.ai.eval_retrieval [k]
"""
from __future__ import annotations

import asyncio
import json
import sys
from datetime import date
from pathlib import Path

from app.modules.ai.retrieval import PgVectorRetriever

HERE = Path(__file__).parent
EVAL_TODAY = date(2026, 11, 1)


async def main(k: int) -> None:
    rows = [json.loads(line) for line in (HERE / "docs.jsonl").open(encoding="utf-8") if line.strip()]
    retriever = PgVectorRetriever()
    hits, labelled, found_best, missing_best = 0, 0, [], []
    for row in rows:
        chunks = await retriever.search(row["question"], top_k=k, today=EVAL_TODAY)
        best = max((c.score for c in chunks), default=0.0)
        got = [(c.doc_number, c.article) for c in chunks]
        if row.get("expected_citations"):
            labelled += 1
            want = {(c["doc_number"], c["article"]) for c in row["expected_citations"]}
            hit = bool(want & set(got))
            hits += hit
            found_best.append(best)
            if not hit:
                print(f"✗ {row['id']} {row['question']}\n    want {sorted(want)}\n    got  {got}")
        elif row.get("expect_found") is False:
            missing_best.append(best)
            print(f"· {row['id']} (should not be found) best cosine {best:.3f}: {row['question']}")
    print(f"\nhit@{k}: {hits}/{labelled}")
    print(f"best cosine, answerable: min {min(found_best):.3f}  median {sorted(found_best)[len(found_best) // 2]:.3f}")
    if missing_best:
        print(f"best cosine, not answerable: max {max(missing_best):.3f}")


if __name__ == "__main__":
    asyncio.run(main(int(sys.argv[1]) if len(sys.argv) > 1 else 5))
