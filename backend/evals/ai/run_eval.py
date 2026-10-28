"""Eval định tuyến của trợ lý AI (P1): chấm nhánh, công cụ và tham số mà bước `plan` chọn.

Bộ câu hỏi: `data.jsonl` (60 câu số liệu), `docs.jsonl` (30 câu văn bản), `refuse.jsonl` (câu phải từ chối).
Mặc định chỉ gọi `plan` (1 lần gọi LLM/câu) và không chạy công cụ. `--full` chạy cả graph trên dữ liệu giả
và in câu trả lời để đọc tay (2 lần gọi LLM/câu).

`expected_citations` của câu văn bản để trống tới khi R1 chốt kho văn bản thật; lúc đó thêm điểm trích dẫn.

Chạy trong container backend (thư mục /app):
    python -m evals.ai.run_eval                    # mô hình theo AI_LLM_PROVIDER, mặc định là mô hình giả
    AI_LLM_PROVIDER=anthropic ANTHROPIC_API_KEY=... python -m evals.ai.run_eval   # TỐN TIỀN: ~105 lần gọi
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
EVAL_TODAY = date(2026, 10, 28)  # cố định để "tháng 3" luôn ra 2026-03
SETS = ("data", "docs", "refuse")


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
    if row["route"] == "data":
        tools = sorted({c.tool for c in plan.calls}) if plan and route == "data" else []
        result["tools_ok"] = tools == sorted(row["tools"])
        result["args_ok"] = bool(plan) and route == "data" and check_args(row.get("args", {}), plan)
        result["got_tools"] = tools
    return result


async def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--full", action="store_true", help="chạy cả graph và in câu trả lời")
    parser.add_argument("--only", choices=SETS, help="chỉ chạy một bộ câu hỏi")
    args = parser.parse_args()
    runtime = get_ai_runtime()
    print(f"Mô hình: {settings.AI_LLM_PROVIDER} ({runtime.llm.model}), kho văn bản: {settings.AI_RETRIEVER}\n")

    for name in [args.only] if args.only else SETS:
        rows = load(name)
        results = [await grade(row, runtime) for row in rows]
        score = Counter()
        for res in results:
            score["route"] += res["route_ok"]
            score["tools"] += res.get("tools_ok", False)
            score["args"] += res.get("args_ok", False)
        line = f"[{name}] {len(rows)} câu | đúng nhánh {score['route']}/{len(rows)}"
        if name == "data":
            line += f" | đúng bộ công cụ {score['tools']}/{len(rows)} | đúng tham số {score['args']}/{len(rows)}"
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
