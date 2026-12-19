"""
GeminiLLM against a stub SDK client: request shape, plan parsing, and the error contract
(every provider failure → LLMUnavailable → 503 without charging quota). No network.
"""
from datetime import date

import pytest
from google.genai import errors, types

from app.modules.ai.llm import GeminiLLM, LLMUnavailable
from app.modules.ai.tools import TOOL_SPECS

PLAN_JSON = ('{"route": "data", "steps": [{"tool": "get_revenue_by_period", '
             '"args": {"period": "last_week", "month": null, "quarter": null, "date_from": null, "date_to": null, '
             '"limit": null, "sort_by": null, "order": null, "compare_to": null, "group_by": null, '
             '"product_query": null, "due_within_days": null, "tax_year": null, "kind": null, '
             '"invoice_code": null, "topic": null}}], "search_queries": null}')


def response(text: str = "", finish: str = "STOP", block_reason: str | None = None) -> types.GenerateContentResponse:
    data = {"usage_metadata": {"prompt_token_count": 100, "candidates_token_count": 20, "thoughts_token_count": 5}}
    if block_reason:
        data["prompt_feedback"] = {"block_reason": block_reason}
    else:
        data["candidates"] = [{"content": {"role": "model", "parts": [{"text": text}]}, "finish_reason": finish}]
    return types.GenerateContentResponse.model_validate(data)


class StubModels:
    def __init__(self, result):
        self.result = result
        self.calls = []

    async def generate_content(self, *, model, contents, config):
        self.calls.append({"model": model, "contents": contents, "config": config})
        if isinstance(self.result, Exception):
            raise self.result
        return self.result


def gemini(result) -> tuple[GeminiLLM, StubModels]:
    llm = GeminiLLM(model="gemini-test", api_key="test-key", timeout=15, specs=TOOL_SPECS)
    stub = StubModels(result)
    llm._client = type("Client", (), {"aio": type("Aio", (), {"models": stub})()})()
    return llm, stub


async def test_plan_parses_json_and_reports_usage():
    llm, stub = gemini(response(PLAN_JSON))
    history = [{"role": "user", "content": "Doanh thu hôm nay?"}, {"role": "assistant", "content": "357.000đ"}]
    plan, usage = await llm.plan(question="còn tuần trước?", history=history, today=date(2026, 11, 9))
    assert plan["route"] == "data" and plan["steps"][0]["args"]["period"] == "last_week"
    assert (usage.input_tokens, usage.output_tokens) == (100, 25)  # thinking tokens count as output
    call = stub.calls[0]
    assert call["model"] == "gemini-test" and call["config"].response_mime_type == "application/json"
    assert [c.role for c in call["contents"]] == ["user", "model", "user"]  # assistant → "model"


async def test_blocked_question_routes_to_out_of_scope():
    llm, _ = gemini(response(block_reason="SAFETY"))
    plan, _ = await llm.plan(question="...", history=[], today=date(2026, 11, 9))
    assert plan == {"route": "out_of_scope"}


@pytest.mark.parametrize("result", [
    errors.ClientError(429, {"error": {"message": "quota exceeded"}}),   # free-tier rate limit
    errors.ServerError(503, {"error": {"message": "overloaded"}}),
    response('{"route": "data", "steps": ['),                            # truncated JSON
    response(PLAN_JSON, finish="MAX_TOKENS"),
])
async def test_plan_failures_become_llm_unavailable(result):
    llm, _ = gemini(result)
    with pytest.raises(LLMUnavailable):
        await llm.plan(question="Doanh thu?", history=[], today=date(2026, 11, 9))


async def test_answer_returns_text_and_rejects_empty_or_blocked():
    llm, _ = gemini(response("Hôm nay bán được 357.000đ."))
    text, usage = await llm.answer(question="?", history=[], evidence=[{"tool": "x"}])
    assert text == "Hôm nay bán được 357.000đ." and usage.call == "answer"

    for bad in (response(""), response("Một phần", finish="SAFETY")):
        llm, _ = gemini(bad)
        with pytest.raises(LLMUnavailable):
            await llm.answer(question="?", history=[], evidence=[{"tool": "x"}])


async def test_answer_step_can_run_a_different_model_than_the_router():
    llm, stub = gemini(response("Trả lời."))
    llm.answer_model = "gemini-answer"
    _, usage = await llm.answer(question="?", history=[], evidence=[{"tool": "x"}])
    assert stub.calls[0]["model"] == "gemini-answer" and usage.model == "gemini-answer"
    assert GeminiLLM(model="m", api_key="k", timeout=1, specs=TOOL_SPECS).answer_model == "m"  # default: same model
