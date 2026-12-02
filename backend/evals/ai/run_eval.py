"""AI assistant routing eval (P1): grades the route, tools and params chosen by the `plan` step.

Question sets: `data.jsonl` (60 data questions), `docs.jsonl` (32 document questions), `refuse.jsonl` (must refuse),
`casual.jsonl` (greetings and "what can you do", answered with the fixed help text), `unaccented.jsonl` (questions
typed without Vietnamese diacritics, every route; document ones must get a search query with the accents back).
By default only `plan` is called (1 LLM call/question) and no tools run. `--full` runs the whole graph on fake
data and prints answers for manual reading (2 LLM calls/question).

`expected_citations` for document questions stays empty until R1 finalizes the real document store; then add citation scoring.

Run inside the backend container (directory /app):
    python -m evals.ai.run_eval                    # model per AI_LLM_PROVIDER, fake model by default
    python -m evals.ai.run_eval --delay 4.5        # stay under a 15 requests/minute quota (1 call/question)
    python -m evals.ai.run_eval --ids D01,D79      # only these questions (from any set)
    AI_LLM_PROVIDER=anthropic ANTHROPIC_API_KEY=... python -m evals.ai.run_eval   # COSTS MONEY: ~105 calls
"""
from __future__ import annotations

import argparse
import asyncio
import json
import uuid
from collections import Counter
from datetime import date
from pathlib import Path

from app.core.config import settings
from app.modules.ai.planning import PlanInvalid, parse_plan
from app.modules.ai.runtime import get_ai_runtime
from app.modules.ai.service import run_agent

HERE = Path(__file__).parent
EVAL_TODAY = date(2026, 10, 28)  # fixed so "tháng 3" always resolves to 2026-03
SETS = ("data", "docs", "refuse", "casual", "unaccented")


def load(name: str) -> list[dict]:
    with open(HERE / f"{name}.jsonl", encoding="utf-8") as f:
        return [json.loads(line) for line in f if line.strip()]


def check_args(expected: dict, plan) -> bool:
    got = {c.tool: c.args() for c in plan.calls}
    return all(all(got.get(tool, {}).get(k) == v for k, v in want.items()) for tool, want in expected.items())


async def grade(row: dict, runtime) -> dict:
    raw, _ = await runtime.llm.plan(question=row["question"], history=[], today=EVAL_TODAY)
    try:
        plan = parse_plan(raw, runtime.tools, settings.AI_MAX_PLAN_STEPS)
        route = plan.route
    except PlanInvalid:
        plan, route = None, "unsupported"
    result = {"id": row["id"], "route_ok": route == row["route"], "got_route": route}
    if row.get("needs_accents"):  # question typed without diacritics: the document search query needs them back
        query = plan.search_query if plan else None
        result["route_ok"] = result["route_ok"] and bool(query) and any(ord(c) > 127 for c in query)
        result["got_route"] = f"{route}, search_query={query!r}"
    if row["route"] == "data":
        tools = sorted({c.tool for c in plan.calls}) if plan and route == "data" else []
        if tools and plan.search_query:  # mixed question (D-M13-14); a pure data question must not search
            tools.append("search_tax_documents")
        result["tools_ok"] = tools == sorted(row["tools"])
        result["args_ok"] = bool(plan) and route == "data" and check_args(row.get("args", {}), plan)
        result["got_tools"] = tools
    return result


async def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--full", action="store_true", help="chạy cả graph và in câu trả lời")
    parser.add_argument("--only", choices=SETS, help="chỉ chạy một bộ câu hỏi")
    parser.add_argument("--delay", type=float, default=0, help="giây nghỉ trước mỗi câu (gói Gemini miễn phí: 4.5)")
    parser.add_argument("--ids", help="chỉ chạy các câu này, ví dụ D01,D79 (tiết kiệm lượt gọi)")
    args = parser.parse_args()
    only = set((args.ids or "").split(",")) - {""}
    runtime = get_ai_runtime()
    print(f"Mô hình: {settings.AI_LLM_PROVIDER} ({runtime.llm.model}), kho văn bản: {settings.AI_RETRIEVER}\n")

    for name in [args.only] if args.only else SETS:
        rows = [r for r in load(name) if not only or r["id"] in only]
        if not rows:
            continue
        results = []
        for row in rows:
            await asyncio.sleep(args.delay)
            results.append(await grade(row, runtime))
        score = Counter()
        for res in results:
            score["route"] += res["route_ok"]
            score["tools"] += res.get("tools_ok", False)
            score["args"] += res.get("args_ok", False)
        line = f"[{name}] {len(rows)} câu | đúng nhánh {score['route']}/{len(rows)}"
        if n_data := sum(row["route"] == "data" for row in rows):
            line += f" | đúng bộ công cụ {score['tools']}/{n_data} | đúng tham số {score['args']}/{n_data}"
        print(line)
        for row, res in zip(rows, results):
            if not (res["route_ok"] and res.get("tools_ok", True) and res.get("args_ok", True)):
                detail = f"nhánh {res['got_route']}" + (f", công cụ {res['got_tools']}" if "got_tools" in res else "")
                print(f"   ✗ {row['id']} {row['question']}  →  {detail}")
        if args.full:
            for row in rows:
                state = await run_agent(runtime, None, store_id=uuid.uuid4(), user_id=uuid.uuid4(),
                                        message=row["question"], history=[], today=EVAL_TODAY)
                print(f"   {row['id']} {row['question']}\n      {state['answer']!r}")
        print()


if __name__ == "__main__":
    asyncio.run(main())
