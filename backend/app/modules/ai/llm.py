"""LLM client of the AI assistant. Graph nodes only call `plan()` and `answer()` of `LLMClient`;
switching provider (M13-R6) means changing `AI_LLM_PROVIDER`, the graph stays the same.

- `fakes.FakeLLM`: default, rule-based routing, no API key needed (dev, tests, end-to-end trial runs).
- `AnthropicLLM`: Claude via the Anthropic SDK. Every SDK error (network, timeout, 429, 5xx, missing key)
  becomes `LLMUnavailable` → service returns 503 `AI_UNAVAILABLE` and does not charge quota.
"""
from __future__ import annotations

import logging
from dataclasses import dataclass
from datetime import date
from typing import Any, Literal, Optional, Protocol

from pydantic import BaseModel

from app.modules.ai import prompts
from app.modules.ai.tools import Period, ToolSpec

logger = logging.getLogger("app.ai")


class LLMUnavailable(Exception):
    """The model provider failed or returned an unusable result."""


@dataclass(frozen=True)
class LLMUsage:
    call: str                  # plan | answer
    model: str
    input_tokens: int = 0
    output_tokens: int = 0
    cache_read_tokens: int = 0


class LLMClient(Protocol):
    model: str

    async def plan(self, *, question: str, history: list[dict[str, str]], today: date) -> tuple[Any, LLMUsage]:
        """Raw plan as a dict {route, steps[{tool, args}], search_query}; the `plan` node validates it."""
        ...

    async def answer(self, *, question: str, history: list[dict[str, str]], route: str,
                     evidence: list[dict[str, Any]]) -> tuple[str, LLMUsage]:
        ...


# Output schema of the plan step (structured outputs). All fields required but nullable;
# `args` merges every tool's params; `planning.parse_plan` drops nulls, then validates per tool.
class PlanArgs(BaseModel):
    period: Optional[Period]
    month: Optional[str]
    limit: Optional[int]


class PlanStep(BaseModel):
    tool: str
    args: PlanArgs


class PlanOutput(BaseModel):
    route: Literal["data", "docs", "personal", "out_of_scope"]
    steps: list[PlanStep]
    search_query: Optional[str]


def to_messages(history: list[dict[str, str]], user_text: str) -> list[dict[str, str]]:
    """History + new question as alternating user/assistant turns, starting with user."""
    out: list[dict[str, str]] = []
    for turn in [*history, {"role": "user", "content": user_text}]:
        if not out and turn["role"] != "user":
            continue
        if out and out[-1]["role"] == turn["role"]:
            out[-1] = {"role": turn["role"], "content": f"{out[-1]['content']}\n\n{turn['content']}"}
        else:
            out.append({"role": turn["role"], "content": turn["content"]})
    return out


class AnthropicLLM:
    MAX_TOKENS = 4096  # includes thinking; low effort keeps actual use small

    def __init__(self, *, model: str, api_key: Optional[str], timeout: float, specs: tuple[ToolSpec, ...]):
        import anthropic  # only needed when this provider is enabled

        self._errors = anthropic.AnthropicError
        self._client = anthropic.AsyncAnthropic(api_key=api_key, timeout=timeout, max_retries=1)
        self.model = model
        # Fixed system prompt → mark for caching; the API ignores it if below the minimum length
        self._plan_system = [{"type": "text", "text": prompts.plan_system_prompt(specs),
                              "cache_control": {"type": "ephemeral"}}]
        self._answer_system = [{"type": "text", "text": prompts.ANSWER_SYSTEM,
                                "cache_control": {"type": "ephemeral"}}]

    def _usage(self, call: str, response: Any) -> LLMUsage:
        u = response.usage
        return LLMUsage(call, self.model, u.input_tokens or 0, u.output_tokens or 0,
                        getattr(u, "cache_read_input_tokens", None) or 0)

    async def plan(self, *, question, history, today):
        try:
            response = await self._client.messages.parse(
                model=self.model,
                max_tokens=self.MAX_TOKENS,
                system=self._plan_system,
                messages=to_messages(history, prompts.plan_user_message(question, today)),
                output_format=PlanOutput,
                output_config={"effort": "low"},
            )
        except self._errors as exc:
            raise LLMUnavailable(f"plan: {type(exc).__name__}") from exc
        except ValueError as exc:  # truncated JSON or schema mismatch
            raise LLMUnavailable("plan: đầu ra không đúng lược đồ") from exc
        usage = self._usage("plan", response)
        if response.stop_reason == "refusal":
            return {"route": "out_of_scope"}, usage
        if response.parsed_output is None:
            raise LLMUnavailable(f"plan: không có kế hoạch (stop_reason={response.stop_reason})")
        return response.parsed_output.model_dump(), usage

    async def answer(self, *, question, history, route, evidence):
        try:
            response = await self._client.messages.create(
                model=self.model,
                max_tokens=self.MAX_TOKENS,
                system=self._answer_system,
                messages=to_messages(history, prompts.answer_user_message(question, route, evidence)),
                output_config={"effort": "low"},
            )
        except self._errors as exc:
            raise LLMUnavailable(f"answer: {type(exc).__name__}") from exc
        usage = self._usage("answer", response)
        text = "".join(b.text for b in response.content if b.type == "text").strip()
        if response.stop_reason in ("refusal", "max_tokens") or not text:
            raise LLMUnavailable(f"answer: stop_reason={response.stop_reason}")
        return text, usage
