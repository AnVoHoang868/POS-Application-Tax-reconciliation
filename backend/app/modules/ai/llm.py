"""Client LLM của trợ lý AI. Node trong graph chỉ gọi `plan()` và `answer()` của `LLMClient`;
đổi nhà cung cấp (M13-R6) là đổi `AI_LLM_PROVIDER`, graph không đổi.

- `fakes.FakeLLM`: mặc định, định tuyến bằng luật, không cần khóa API (dev, test, chạy thử toàn luồng).
- `AnthropicLLM`: Claude qua Anthropic SDK. Mọi lỗi của SDK (mạng, quá thời gian, 429, 5xx, thiếu khóa)
  thành `LLMUnavailable` → service trả 503 `AI_UNAVAILABLE` và không trừ lượt.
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
    """Nhà cung cấp mô hình lỗi hoặc trả kết quả không dùng được."""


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
        """Kế hoạch thô dạng dict {route, steps[{tool, args}], search_query}; node `plan` tự kiểm tra."""
        ...

    async def answer(self, *, question: str, history: list[dict[str, str]], route: str,
                     evidence: list[dict[str, Any]]) -> tuple[str, LLMUsage]:
        ...


# Lược đồ đầu ra của bước plan (structured outputs). Mọi trường bắt buộc nhưng cho phép null,
# `args` gộp tham số của mọi công cụ; `planning.parse_plan` bỏ null rồi kiểm theo từng công cụ.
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
    """Lịch sử + câu hỏi mới thành chuỗi luân phiên user/assistant, bắt đầu bằng user."""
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
    MAX_TOKENS = 4096  # gồm cả thinking; effort thấp nên thực tế dùng ít

    def __init__(self, *, model: str, api_key: Optional[str], timeout: float, specs: tuple[ToolSpec, ...]):
        import anthropic  # chỉ cần khi bật nhà cung cấp này

        self._errors = anthropic.AnthropicError
        self._client = anthropic.AsyncAnthropic(api_key=api_key, timeout=timeout, max_retries=1)
        self.model = model
        # Prompt hệ thống cố định → đánh dấu cache; quá ngắn so với ngưỡng tối thiểu thì API tự bỏ qua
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
        except ValueError as exc:  # JSON bị cắt hoặc sai lược đồ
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
