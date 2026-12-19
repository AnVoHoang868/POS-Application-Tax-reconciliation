"""LLM client of the AI assistant. Graph nodes only call `plan()` and `answer()` of `LLMClient`;
switching provider (M13-R6) means changing `AI_LLM_PROVIDER`, the graph stays the same.

- `fakes.FakeLLM`: default, rule-based routing, no API key needed (dev, tests, end-to-end trial runs).
- `AnthropicLLM`: Claude via the Anthropic SDK. Every SDK error (network, timeout, 429, 5xx, missing key)
  becomes `LLMUnavailable` → service returns 503 `AI_UNAVAILABLE` and does not charge quota.
- `GeminiLLM`: Gemini via the google-genai SDK (free tier while testing), same error contract.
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

    async def answer(self, *, question: str, history: list[dict[str, str]],
                     evidence: list[dict[str, Any]]) -> tuple[str, LLMUsage]:
        """`evidence`: tool results and/or numbered document excerpts; `prompts.answer_user_message` lays them out."""
        ...


# Output schema of the plan step (structured outputs). All fields required but nullable;
# `args` merges every tool's params; `planning.parse_plan` drops nulls, then validates per tool.
class PlanArgs(BaseModel):
    period: Optional[Period]
    month: Optional[str]
    quarter: Optional[str]
    date_from: Optional[str]
    date_to: Optional[str]
    limit: Optional[int]
    sort_by: Optional[str]
    order: Optional[str]
    compare_to: Optional[str]
    group_by: Optional[str]
    product_query: Optional[str]
    due_within_days: Optional[int]
    tax_year: Optional[int]
    kind: Optional[str]
    invoice_code: Optional[str]
    topic: Optional[str]


class PlanStep(BaseModel):
    tool: str
    args: PlanArgs


class PlanOutput(BaseModel):
    route: Literal["data", "docs", "casual", "action", "personal", "out_of_scope"]
    steps: list[PlanStep]
    search_queries: Optional[list[str]]  # one legal topic per query, at most 3 (planning.MAX_SEARCH_QUERIES)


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

    async def answer(self, *, question, history, evidence):
        try:
            response = await self._client.messages.create(
                model=self.model,
                max_tokens=self.MAX_TOKENS,
                system=self._answer_system,
                messages=to_messages(history, prompts.answer_user_message(question, evidence)),
                output_config={"effort": "low"},
            )
        except self._errors as exc:
            raise LLMUnavailable(f"answer: {type(exc).__name__}") from exc
        usage = self._usage("answer", response)
        text = "".join(b.text for b in response.content if b.type == "text").strip()
        if response.stop_reason in ("refusal", "max_tokens") or not text:
            raise LLMUnavailable(f"answer: stop_reason={response.stop_reason}")
        return text, usage


class GeminiLLM:
    MAX_TOKENS = 4096
    # Finish reasons where Gemini declined the content (the counterpart of Claude's "refusal")
    BLOCKED = frozenset({"SAFETY", "PROHIBITED_CONTENT", "BLOCKLIST", "SPII", "RECITATION"})

    def __init__(self, *, model: str, api_key: Optional[str], timeout: float, specs: tuple[ToolSpec, ...],
                 answer_model: Optional[str] = None):
        import httpx
        from google import genai  # only needed when this provider is enabled
        from google.genai import errors, types

        self._types = types
        self._errors = (errors.APIError, httpx.HTTPError)
        # One retry like AnthropicLLM; the SDK timeout is in milliseconds
        self._client = genai.Client(api_key=api_key, http_options=types.HttpOptions(
            timeout=int(timeout * 1000), retry_options=types.HttpRetryOptions(attempts=2)))
        self.model = model
        # The answer step reasons over law excerpts and figures, so it may run a stronger model than the router
        self.answer_model = answer_model or model
        self._plan_system = prompts.plan_system_prompt(specs)

    def _contents(self, history: list[dict[str, str]], user_text: str) -> list[Any]:
        # Gemini names the assistant role "model"
        return [self._types.Content(role="model" if m["role"] == "assistant" else "user",
                                    parts=[self._types.Part(text=m["content"])])
                for m in to_messages(history, user_text)]

    def _usage(self, call: str, model: str, response: Any) -> LLMUsage:
        u = response.usage_metadata
        if u is None:
            return LLMUsage(call, model)
        return LLMUsage(call, model, u.prompt_token_count or 0,
                        (u.candidates_token_count or 0) + (u.thoughts_token_count or 0),
                        u.cached_content_token_count or 0)

    async def _generate(self, call: str, contents: list[Any], **config: Any) -> tuple[Any, str, LLMUsage]:
        model = self.answer_model if call == "answer" else self.model
        try:
            response = await self._client.aio.models.generate_content(
                model=model, contents=contents,
                config=self._types.GenerateContentConfig(max_output_tokens=self.MAX_TOKENS, temperature=0, **config),
            )
        except self._errors as exc:
            raise LLMUnavailable(f"{call}: {type(exc).__name__}") from exc
        candidate = response.candidates[0] if response.candidates else None
        finish = candidate.finish_reason.name if candidate and candidate.finish_reason else "NO_CANDIDATE"
        if response.prompt_feedback and response.prompt_feedback.block_reason:
            finish = "SAFETY"  # the prompt itself was blocked, no candidate comes back
        return response, finish, self._usage(call, model, response)

    async def plan(self, *, question, history, today):
        response, finish, usage = await self._generate(
            "plan", self._contents(history, prompts.plan_user_message(question, today)),
            system_instruction=self._plan_system, response_mime_type="application/json", response_schema=PlanOutput,
        )
        if finish in self.BLOCKED:
            return {"route": "out_of_scope"}, usage
        if finish != "STOP":
            raise LLMUnavailable(f"plan: finish_reason={finish}")
        try:
            return PlanOutput.model_validate_json(response.text or "").model_dump(), usage
        except ValueError as exc:  # truncated JSON or schema mismatch
            raise LLMUnavailable("plan: đầu ra không đúng lược đồ") from exc

    async def answer(self, *, question, history, evidence):
        response, finish, usage = await self._generate(
            "answer", self._contents(history, prompts.answer_user_message(question, evidence)),
            system_instruction=prompts.ANSWER_SYSTEM,
        )
        text = (response.text or "").strip() if finish == "STOP" else ""
        if not text:
            raise LLMUnavailable(f"answer: finish_reason={finish}")
        return text, usage
