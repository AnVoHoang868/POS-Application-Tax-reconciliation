"""Answer eval on the seeded store A: runs the whole graph on the real DB and checks the numbers and names in the
answer against `seed_a.jsonl`. Expected values come from `tools/seedgen/out/manifest-postax_seed.json` (seed 20260917),
cross-checked by SQL with the tools' own definitions; "today" is pinned to the last seeded day so "hôm nay", "tuần này"
and "quá hạn" have fixed answers. `get_pending_invoices` still uses the real clock.

Run inside the backend container with DATABASE_URL pointing at postax_seed (POSTAX_DB=postax_seed in the root .env):
    python -m evals.ai.run_seed_eval                         # fake model: only checks the script and the DB
    AI_LLM_PROVIDER=anthropic ANTHROPIC_API_KEY=... python -m evals.ai.run_seed_eval   # COSTS MONEY: ~2 calls/question
    python -m evals.ai.run_seed_eval --ids S45,S50,S53        # only these questions
    python -m evals.ai.run_seed_eval --delay 9                # stay under a 15 requests/minute quota
"""
from __future__ import annotations

import argparse
import asyncio
import json
import re
import uuid
from datetime import datetime
from pathlib import Path
from zoneinfo import ZoneInfo

from sqlalchemy import select

from app.core.config import settings
from app.db.models.user import User
from app.db.session import AsyncSessionLocal, engine
from app.modules.ai import pii
from app.modules.ai.graph import unsupported_numbers
from app.modules.ai.runtime import get_ai_runtime
from app.modules.ai.service import run_agent
from evals.ai.run_eval import load

MANIFEST = Path(__file__).parents[2] / "tools/seedgen/out/manifest-postax_seed.json"


def grade(row: dict, state: dict) -> dict[str, bool]:
    answer = state.get("answer") or ""
    plain = re.sub(r"(?<=\d)[.,](?=\d{3}(?!\d))", "", answer)  # "66.401.000đ" and "66,401,000" → "66401000"
    routes = row["route"] if isinstance(row["route"], list) else [row["route"]]
    return {
        "route": state.get("route") in routes,
        "tools": "tools" not in row or sorted(state.get("tools_used") or []) == sorted(row["tools"]),
        "numbers": all(str(n) in plain for n in row.get("expected_numbers", [])),
        "text": all(t.lower() in answer.lower() for t in row.get("expected_text", [])),
        "no_numbers": not row.get("no_numbers") or not re.search(r"\d{4,}", plain),
    }


async def main() -> None:
    meta = json.loads(MANIFEST.read_text(encoding="utf-8"))["meta"]
    store_id = uuid.UUID(meta["store_ids"]["A"])
    today = datetime.fromisoformat(meta["t_end"]).astimezone(ZoneInfo("Asia/Ho_Chi_Minh")).date()
    runtime = get_ai_runtime()
    engine.echo = False  # ENVIRONMENT=development echoes every query; the echo logger ignores logging levels
    print(f"Mô hình: {settings.AI_LLM_PROVIDER} ({runtime.llm.model}), cửa hàng A, hôm nay = {today}\n")
    parser = argparse.ArgumentParser()
    parser.add_argument("--ids", help="chỉ chạy các câu này, ví dụ S45,S50,S53")
    parser.add_argument("--delay", type=float, default=0,
                        help="giây nghỉ trước mỗi câu; gói Gemini miễn phí cho 15 lượt gọi/phút (2 lượt mỗi câu) → 9")
    args = parser.parse_args()
    only = set((args.ids or "").split(",")) - {""}
    rows, passed, flagged = [r for r in load("seed_a") if not only or r["id"] in only], 0, 0
    async with AsyncSessionLocal() as db:
        user_id = (await db.execute(select(User.id).where(User.store_id == store_id, User.role == "ADMIN"))).scalar_one()
        for row in rows:
            await asyncio.sleep(args.delay)
            state = await run_agent(runtime, db, store_id=store_id, user_id=user_id, message=row["question"],
                                    history=[], today=today)
            checks = grade(row, state)
            passed += all(checks.values())
            failed = ", ".join(k for k, ok in checks.items() if not ok) or "OK"
            print(f"[{row['id']}] {failed}  |  {row['question']}")
            print(f"   nhánh {state.get('route')}, công cụ {state.get('tools_used') or []}")
            print(f"   trả lời: {state.get('answer')!r}")
            # Not part of pass/fail: measures how often the runtime number check (graph.answer) would fire
            if invented := unsupported_numbers(state.get("answer") or "",
                                               pii.filter_evidence(state.get("evidence") or []), row["question"]):
                flagged += 1
                print(f"   số không có trong bằng chứng: {invented}")
            if row.get("note"):
                print(f"   đáp án: {row['note']}")
    print(f"\nĐạt {passed}/{len(rows)} câu (mọi kiểm tra tự động đều qua; các câu khác đọc tay theo dòng 'đáp án').")
    print(f"Kiểm tra con số: {flagged}/{len(rows)} câu có số không nằm trong bằng chứng.")


if __name__ == "__main__":
    asyncio.run(main())
