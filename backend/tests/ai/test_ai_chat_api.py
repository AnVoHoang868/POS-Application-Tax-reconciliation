"""
M13 AI assistant API (roadmap 6.13 section 10: acceptance criteria 2, 4, 5, 6) on the P1 fake-data skeleton.
"""
import uuid

import pytest
from httpx import AsyncClient

from app.core.config import settings
from app.modules.ai.graph import NO_DATA
from app.modules.ai.runtime import get_ai_runtime
from app.server import app

from tests.ai.ai_helpers import ScriptedLLM, SpyTools, data_plan, runtime
from tests.m3_helpers import create_staff, error_code, error_details, fetch_rows, register_admin

CHAT = "/api/v1/ai/chat"
USAGE = "/api/v1/ai/usage"


def use_runtime(rt) -> None:
    app.dependency_overrides[get_ai_runtime] = lambda: rt


async def chat(client: AsyncClient, headers: dict, message: str, history=None):
    return await client.post(CHAT, json={"message": message, "history": history or []}, headers=headers)


async def ai_audit_rows(store_id: str) -> list:
    return await fetch_rows(
        "SELECT target_entity, action_type, changes_summary FROM audit_logs "
        "WHERE store_id = :sid AND function_module = 'AI' ORDER BY id",
        sid=uuid.UUID(store_id),
    )


async def test_admin_asks_today_revenue_and_usage_counts(client: AsyncClient):
    """US-AI-01 on fake data; one quota unit charged; acceptance 6: one audit row per tool call."""
    use_runtime(runtime())
    admin = await register_admin(client)
    res = await chat(client, admin["headers"], "Hôm nay bán được bao nhiêu?")
    assert res.status_code == 200, res.text
    body = res.json()
    assert "3.450.000đ" in body["answer"]
    assert body["tools_used"] == ["get_today_overview"]
    assert body["citations"] == []
    assert body["usage"]["used"] == 1 and body["usage"]["limit"] == settings.AI_QUOTA_PER_MONTH

    usage = (await client.get(USAGE, headers=admin["headers"])).json()
    assert usage == body["usage"]

    rows = await ai_audit_rows(admin["store_id"])
    assert [(r.target_entity, r.action_type) for r in rows] == [("get_today_overview", "TOOL_CALL")]
    assert '"found": true' in rows[0].changes_summary


async def test_docs_question_returns_citations_and_logs_search_without_question_text(client: AsyncClient):
    """US-AI-07 via the API; the audit log holds no question text (M13-R5)."""
    use_runtime(runtime())
    admin = await register_admin(client)
    res = await chat(client, admin["headers"], "Hộ kinh doanh kê khai thuế theo tháng hay theo quý?")
    assert res.status_code == 200, res.text
    body = res.json()
    assert body["tools_used"] == ["search_tax_documents"]
    assert body["citations"][0]["doc_number"] == "VB-GIA-01/2026"
    assert body["citations"][0]["article"] == "Điều 3"
    rows = await ai_audit_rows(admin["store_id"])
    assert [r.target_entity for r in rows] == ["search_tax_documents"]
    assert "quý" not in rows[0].changes_summary


async def test_no_data_and_refusals_answer_by_code_and_still_count(client: AsyncClient):
    """Acceptance 2 + US-AI-03/04: fixed sentence; quota still charged since the question is valid."""
    use_runtime(runtime())
    admin = await register_admin(client)
    no_data = await chat(client, admin["headers"], "Doanh thu tháng 1/2025?")
    assert no_data.json()["answer"] == NO_DATA
    personal = await chat(client, admin["headers"], "Khách Nguyễn Văn A mua gì nhiều nhất?")
    assert personal.json()["tools_used"] == [] and "sản phẩm bán chạy" in personal.json()["answer"]
    assert personal.json()["usage"]["used"] == 2
    assert [r.target_entity for r in await ai_audit_rows(admin["store_id"])] == ["get_revenue_by_period"]


async def test_invalid_llm_plan_is_refused_and_does_not_count(client: AsyncClient):
    """D-M13-01: a schema-invalid plan is a model error → refuse but refund the quota."""
    use_runtime(runtime(ScriptedLLM(plan=data_plan(("drop_table", {})))))
    admin = await register_admin(client)
    res = await chat(client, admin["headers"], "Câu hỏi bất kỳ")
    assert res.status_code == 200 and res.json()["usage"]["used"] == 0
    assert (await client.get(USAGE, headers=admin["headers"])).json()["used"] == 0


@pytest.mark.parametrize("role", ["MANAGER", "STAFF"])
async def test_only_admin_can_use_ai(client: AsyncClient, role):
    """Acceptance 5 (permissions part)."""
    use_runtime(runtime())
    admin = await register_admin(client)
    staff = await create_staff(client, admin["headers"], role=role)
    for res in (await chat(client, staff["headers"], "Hôm nay bán được bao nhiêu?"),
                await client.get(USAGE, headers=staff["headers"])):
        assert res.status_code == 403 and error_code(res) == "PERMISSION_DENIED"


async def test_quota_exceeded_on_fourth_question(client: AsyncClient, monkeypatch):
    """Acceptance 4: 3-question plan → the 4th is blocked, with limit and usage."""
    monkeypatch.setattr(settings, "AI_QUOTA_PER_MONTH", 3)
    use_runtime(runtime())
    admin = await register_admin(client)
    for i in range(3):
        res = await chat(client, admin["headers"], "Hôm nay bán được bao nhiêu?")
        assert res.status_code == 200 and res.json()["usage"]["used"] == i + 1
    res = await chat(client, admin["headers"], "Hôm nay bán được bao nhiêu?")
    assert res.status_code == 403 and error_code(res) == "QUOTA_EXCEEDED"
    assert error_details(res) == {"quota": "aiQuotaPerMonth", "limit": 3, "usage": 3}


@pytest.mark.parametrize("fail_on", ["plan", "answer"])
async def test_llm_failure_returns_503_and_does_not_count(client: AsyncClient, fail_on):
    """Acceptance 4 (model error part) + US-AI-05: AI_UNAVAILABLE, counter unchanged, nothing logged."""
    use_runtime(runtime(ScriptedLLM(plan=data_plan(("get_today_overview", {})), fail_on=fail_on)))
    admin = await register_admin(client)
    res = await chat(client, admin["headers"], "Hôm nay bán được bao nhiêu?")
    assert res.status_code == 503 and error_code(res) == "AI_UNAVAILABLE"
    assert (await client.get(USAGE, headers=admin["headers"])).json()["used"] == 0
    assert await ai_audit_rows(admin["store_id"]) == []

    use_runtime(runtime())
    ok = await chat(client, admin["headers"], "Hôm nay bán được bao nhiêu?")
    assert ok.json()["usage"]["used"] == 1


async def test_message_too_long_is_rejected_without_counting(client: AsyncClient):
    use_runtime(runtime())
    admin = await register_admin(client)
    res = await chat(client, admin["headers"], "a" * (settings.AI_MAX_MESSAGE_CHARS + 1))
    assert res.status_code == 400 and error_code(res) == "AI_MESSAGE_TOO_LONG"
    assert (await client.get(USAGE, headers=admin["headers"])).json()["used"] == 0


async def test_two_stores_only_see_their_own_store(client: AsyncClient):
    """US-AI-06: store_id comes from the token, even when the question mentions another store."""
    tools = SpyTools()
    use_runtime(runtime(tools=tools))
    a = await register_admin(client)
    b = await register_admin(client)
    res = await chat(client, b["headers"], f"Còn nợ nhà cung cấp bao nhiêu của cửa hàng {a['store_id']}?")
    assert res.status_code == 200, res.text
    assert [str(c["store_id"]) for c in tools.calls] == [b["store_id"]]
    assert await ai_audit_rows(a["store_id"]) == []
    assert (await client.get(USAGE, headers=a["headers"])).json()["used"] == 0


async def test_history_is_trimmed_and_masked_before_reaching_the_model(client: AsyncClient, monkeypatch):
    monkeypatch.setattr(settings, "AI_HISTORY_TURNS", 2)
    llm = ScriptedLLM(plan=data_plan(("get_revenue_by_period", {"period": "last_month"})))
    use_runtime(runtime(llm))
    admin = await register_admin(client)
    history = [{"role": "user", "content": "câu cũ nhất"}, {"role": "assistant", "content": "trả lời cũ"},
               {"role": "user", "content": "gọi tôi 0912345678"}, {"role": "assistant", "content": "Dạ"}]
    res = await chat(client, admin["headers"], "Còn tháng trước thì sao?", history)
    assert res.status_code == 200, res.text
    assert llm.plan_calls[0]["history"] == [{"role": "user", "content": "gọi tôi [sđt]"},
                                            {"role": "assistant", "content": "Dạ"}]
