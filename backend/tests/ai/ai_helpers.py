
"""Test helpers for the AI assistant: a scripted model and tools that record their calls."""
from __future__ import annotations

import uuid
from datetime import date
from typing import Any, Optional

from app.modules.ai.fakes import FAKE_TOOL_RUNNERS, FakeLLM, FakeRetriever
from app.modules.ai.llm import LLMUnavailable, LLMUsage
from app.modules.ai.runtime import AiRuntime
from app.modules.ai.tools import ToolRegistry

TODAY = date(2026, 10, 28)


class ScriptedLLM:
    """Returns a preset plan/answer and records everything sent to the model (for PII checks)."""
    model = "scripted"

    def __init__(self, plan: Optional[dict] = None, answer: str = "OK", fail_on: Optional[str] = None):
        self._plan = plan
        self._answer = answer
        self._fail_on = fail_on
        self.plan_calls: list[dict[str, Any]] = []
        self.answer_calls: list[dict[str, Any]] = []

    async def plan(self, *, question, history, today):
        self.plan_calls.append({"question": question, "history": history, "today": today})
        if self._fail_on == "plan":
            raise LLMUnavailable("scripted plan failure")
        return self._plan, LLMUsage("plan", self.model, 10, 5)

    async def answer(self, *, question, history, route, evidence):
        self.answer_calls.append({"question": question, "history": history, "route": route, "evidence": evidence})
        if self._fail_on == "answer":
            raise LLMUnavailable("scripted answer failure")
        return self._answer, LLMUsage("answer", self.model, 20, 8)


class SpyTools:
    """Wraps the fake tools, recording the trusted context (store_id) and params of each call."""

    def __init__(self, overrides: Optional[dict] = None):
        self.calls: list[dict[str, Any]] = []
        runners = dict(FAKE_TOOL_RUNNERS)
        for name, runner in (overrides or {}).items():
            runners[name] = runner
        wrapped = {name: self._wrap(name, runner) for name, runner in runners.items()}
        self.registry = ToolRegistry(wrapped)

    def _wrap(self, name, runner):
        async def run(ctx, params):
            self.calls.append({"tool": name, "store_id": ctx.store_id, "params": params.model_dump()})
            return await runner(ctx, params)
        return run


def runtime(llm=None, tools: Optional[SpyTools] = None) -> AiRuntime:
    return AiRuntime(llm=llm or FakeLLM(), tools=(tools.registry if tools else ToolRegistry(FAKE_TOOL_RUNNERS)),
                     retriever=FakeRetriever())


def data_plan(*steps: tuple[str, dict]) -> dict:
    return {"route": "data", "steps": [{"tool": t, "args": a} for t, a in steps], "search_query": None}


def ids() -> dict:
    return {"store_id": uuid.uuid4(), "user_id": uuid.uuid4()}
