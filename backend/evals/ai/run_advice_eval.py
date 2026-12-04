"""Answer-level eval for accountant-style questions (`advice.jsonl`): the whole graph runs with the real LLM and
document store, data tools return nothing (the questions carry their own figures), and each answer is graded on
required facts, forbidden phrases and cited sources. Repeat runs show how stable the model is.

Run inside the backend container (directory /app), with the embedding service up for a real store:
    python -m evals.ai.run_advice_eval --delay 9            # COSTS QUOTA: 2 LLM calls per question per run
    python -m evals.ai.run_advice_eval --ids A01,A03 --runs 3
    AI_GEMINI_ANSWER_MODEL=gemini-3.5-flash python -m evals.ai.run_advice_eval --ids A01   # stronger answer model
"""
from __future__ import annotations

import argparse
import asyncio
import re
import uuid
from datetime import date

from app.core.config import settings
from app.modules.ai.runtime import AiRuntime, get_ai_runtime
from app.modules.ai.service import run_agent
from app.modules.ai.tools import TOOL_NAMES, ToolRegistry
from evals.ai.run_eval import load

EVAL_TODAY = date(2026, 11, 28)


async def _nothing(ctx, params):
    return None


def grade(row: dict, state: dict) -> dict[str, bool]:
    answer = state.get("answer") or ""
    sources = {f"{c['doc_number']} {c['article']}" for c in state.get("citations", [])}
    sources |= {c["doc_number"] for c in state.get("citations", [])}
    checks = {f"có '{p}'": bool(re.search(p, answer, re.IGNORECASE)) for p in row["must_include"]}
    checks |= {f"không '{p}'": not re.search(p, answer, re.IGNORECASE) for p in row["must_not_include"]}
    checks |= {f"trích {s}": s in sources for s in row["expected_sources"]}
    return checks


async def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--ids", help="chỉ chạy các câu này, ví dụ A01,A03")
    parser.add_argument("--runs", type=int, default=1, help="số lần lặp mỗi câu (đo độ ổn định)")
    parser.add_argument("--delay", type=float, default=0, help="giây nghỉ trước mỗi lần chạy (gói Gemini miễn phí: 9)")
    args = parser.parse_args()
    only = set((args.ids or "").split(",")) - {""}
    base = get_ai_runtime()
    runtime = AiRuntime(llm=base.llm, tools=ToolRegistry({n: _nothing for n in TOOL_NAMES}), retriever=base.retriever)
    print(f"Mô hình: {settings.AI_LLM_PROVIDER} ({base.llm.model}; trả lời: {getattr(base.llm, 'answer_model', base.llm.model)}), "
          f"kho văn bản: {settings.AI_RETRIEVER}\n")
    rows = [r for r in load("advice") if not only or r["id"] in only]
    passed = total = 0
    for row in rows:
        ok_runs = 0
        for run in range(args.runs):
            await asyncio.sleep(args.delay)
            state = await run_agent(runtime, None, store_id=uuid.uuid4(), user_id=uuid.uuid4(),
                                    message=row["question"], history=[], today=EVAL_TODAY)
            checks = grade(row, state)
            ok_runs += all(checks.values())
            failed = ", ".join(k for k, ok in checks.items() if not ok) or "OK"
            print(f"[{row['id']} lần {run + 1}] {failed}  |  nhánh {state.get('route')}, "
                  f"{len(state.get('citations', []))} trích dẫn")
            print(f"   {state.get('answer')!r}")
        passed += ok_runs
        total += args.runs
        if row.get("note"):
            print(f"   đáp án: {row['note']}")
    print(f"\nĐạt {passed}/{total} lượt.")


if __name__ == "__main__":
    asyncio.run(main())
