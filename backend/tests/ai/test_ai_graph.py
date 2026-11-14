"""
AI assistant graph on fake data: the two routes plan → execute | retrieve → answer and the refuse route
(user stories US-AI-01..09 in M13_AGENTIC_AI_PLAN.md section 4). No API calls, no network.
"""
from dataclasses import replace
from datetime import date

import pytest

from app.modules.ai.fakes import FakeRetriever
from app.modules.ai.graph import DOCS_DISCLAIMER, HELP_REPLY, NO_DATA, REFUSALS, SEARCH_TOOL
from app.modules.ai.llm import LLMUnavailable
from app.modules.ai.prompts import answer_user_message
from app.modules.ai.retrieval import Chunk
from app.modules.ai.service import run_agent

from tests.ai.ai_helpers import TODAY, ScriptedLLM, SpyTools, data_plan, ids, runtime


async def ask(rt, message: str, history=None, **slots):
    slots = slots or ids()
    return await run_agent(rt, None, message=message, history=history or [], today=TODAY, **slots)


# ==========================================
# DATA ROUTE
# ==========================================
async def test_today_revenue_goes_plan_execute_answer():
    """US-AI-01: calls the overview tool, 2 LLM calls."""
    s = await ask(runtime(), "Hôm nay bán được bao nhiêu?")
    assert s["route"] == "data"
    assert s["tools_used"] == ["get_today_overview"]
    assert "3.450.000đ" in s["answer"] and "12 hóa đơn" in s["answer"]
    assert [u.call for u in s["llm_usage"]] == ["plan", "answer"]
    assert s["citations"] == []


async def test_period_without_data_returns_fixed_sentence_without_second_llm_call():
    """US-AI-02: fixed sentence from code, the 2nd LLM call is not made."""
    llm = ScriptedLLM(plan=data_plan(("get_revenue_by_period", {"period": "month", "month": "2025-01"})))
    s = await ask(runtime(llm), "Doanh thu tháng 1/2025?")
    assert s["answer"] == NO_DATA
    assert s["tools_used"] == ["get_revenue_by_period"]
    assert s["tool_calls"] == [{"tool": "get_revenue_by_period", "args": {"period": "month", "month": "2025-01"},
                                "found": False}]
    assert llm.answer_calls == []


async def test_multi_tool_plan_runs_each_call_once_and_keeps_partial_evidence():
    tools = SpyTools()
    llm = ScriptedLLM(plan=data_plan(
        ("get_revenue_by_period", {"period": "this_month"}),
        ("get_revenue_by_period", {"period": "this_month"}),          # duplicate → dropped
        ("get_revenue_by_period", {"period": "last_year"}),            # no data
        ("get_supplier_debt", {"period": None, "month": None, "limit": None}),  # nulls from the merged schema → dropped
    ))
    s = await ask(runtime(llm, tools), "Doanh thu tháng này, năm ngoái và nợ nhà cung cấp?")
    assert [c["tool"] for c in tools.calls] == ["get_revenue_by_period", "get_revenue_by_period", "get_supplier_debt"]
    assert s["tools_used"] == ["get_revenue_by_period", "get_supplier_debt"]
    sent = llm.answer_calls[0]["evidence"]
    assert [e["tool"] for e in sent] == ["get_revenue_by_period", "get_supplier_debt"]
    assert s["answer"] == "OK"


async def test_tools_use_trusted_store_id_not_the_question():
    """US-AI-06: a question naming another store still runs only with the trusted store_id."""
    tools = SpyTools()
    mine, other = ids(), ids()
    await ask(runtime(tools=tools), f"Còn nợ nhà cung cấp bao nhiêu của cửa hàng {other['store_id']}?", **mine)
    assert [c["store_id"] for c in tools.calls] == [mine["store_id"]]


async def test_evidence_sent_to_llm_keeps_only_allowlisted_keys():
    async def leaky(ctx, params):
        return {"count": 2, "total_amount": 500_000, "customer_name": "Nguyễn Văn A", "customer_phone": "0912345678"}

    llm = ScriptedLLM(plan=data_plan(("get_pending_invoices", {})))
    await ask(runtime(llm, SpyTools({"get_pending_invoices": leaky})), "Có hóa đơn nào chờ thanh toán?")
    result = llm.answer_calls[0]["evidence"][0]["result"]
    assert result == {"count": 2, "total_amount": 500_000}


# ==========================================
# INVALID PLAN → NO TOOL CALLS
# ==========================================
@pytest.mark.parametrize("plan", [
    None,
    {"route": "delete_everything"},
    {"route": "data", "steps": []},
    data_plan(("drop_table", {})),                                            # outside the whitelist
    data_plan(("get_supplier_debt", {"store_id": "x"})),                       # trusted slot passed by the LLM
    data_plan(("get_revenue_by_period", {"period": "month"})),                 # missing month
    data_plan(("get_top_products", {"period": "today", "limit": 50})),         # exceeds the schema
    data_plan(*[("get_revenue_by_period", {"period": p}) for p in ("today", "yesterday", "this_week",
                                                                      "last_week", "this_month")]),  # > 4 steps
])
async def test_invalid_plan_is_refused_without_tool_calls(plan):
    tools = SpyTools()
    llm = ScriptedLLM(plan=plan)
    s = await ask(runtime(llm, tools), "Câu hỏi bất kỳ")
    assert s["route"] == "unsupported"
    assert s["answer"] == REFUSALS["unsupported"]
    assert tools.calls == [] and s["tools_used"] == [] and llm.answer_calls == []


async def test_execute_ends_db_transaction_before_answer_llm_call():
    """The DB connection returns to the pool before waiting on LLM call 2, so slow AI requests do not drain the POS API pool."""
    events = []

    class Db:
        async def rollback(self):
            events.append("rollback")

    class Llm(ScriptedLLM):
        async def answer(self, **kwargs):
            events.append("answer")
            return await super().answer(**kwargs)

    rt = runtime(Llm(plan=data_plan(("get_today_overview", {}))))
    await run_agent(rt, Db(), message="Hôm nay bán được bao nhiêu?", history=[], today=TODAY, **ids())
    assert events == ["rollback", "answer"]


# ==========================================
# REFUSE ROUTE
# ==========================================
async def test_personal_question_is_refused_and_phone_is_masked_before_llm():
    """US-AI-03: no tool is called; the phone number never reaches the model."""
    llm = ScriptedLLM(plan={"route": "personal", "steps": [], "search_query": None})
    s = await ask(runtime(llm), "Khách có số 0912345678 mua gì nhiều nhất?",
                  history=[{"role": "user", "content": "email tôi là a.b@gmail.com"}])
    assert s["answer"] == REFUSALS["personal"] and "sản phẩm bán chạy" in s["answer"]
    assert s["tools_used"] == [] and s["tool_calls"] == []
    sent = llm.plan_calls[0]
    assert "0912345678" not in sent["question"] and "[sđt]" in sent["question"]
    assert sent["history"] == [{"role": "user", "content": "email tôi là [email]"}]


async def test_greeting_or_capability_question_gets_help_text_without_answer_call():
    """casual route: fixed help text from code, so no second LLM call and no claimed feature the agent lacks."""
    llm = ScriptedLLM(plan={"route": "casual", "steps": [], "search_query": None})
    s = await ask(runtime(llm), "Bạn có thể giúp tôi những chủ đề gì?")
    assert s["route"] == "casual" and s["answer"] == HELP_REPLY
    assert s["tools_used"] == [] and s["citations"] == [] and llm.answer_calls == []
    # the offline fake model routes it the same way
    assert (await ask(runtime(), "Xin chào, bạn giúp được gì?"))["answer"] == HELP_REPLY


async def test_out_of_scope_question_is_refused():
    """US-AI-04."""
    s = await ask(runtime(), "Giá vàng hôm nay?")
    assert s["route"] == "out_of_scope" and s["answer"] == REFUSALS["out_of_scope"]
    assert len(s["llm_usage"]) == 1


# ==========================================
# DOCS ROUTE (RAG)
# ==========================================
async def test_docs_question_goes_plan_retrieve_answer_with_citation():
    """US-AI-07: citations belong to the retrieved chunks, plus the disclaimer line."""
    s = await ask(runtime(), "Hộ kinh doanh kê khai thuế theo tháng hay theo quý?")
    assert s["route"] == "docs"
    assert s["tools_used"] == [SEARCH_TOOL]
    assert s["answer"].endswith(DOCS_DISCLAIMER)
    assert s["citations"] == [{"n": 1, "doc_number": "VB-GIA-01/2026", "doc_title": s["citations"][0]["doc_title"],
                               "article": "Điều 3", "clause": "Khoản 1", "amended_by": None}]
    assert s["tool_calls"][0]["found"] is True
    assert "Hộ kinh doanh" not in str(s["tool_calls"])  # question text is not stored in the log


async def test_amended_excerpt_is_flagged_to_the_llm_and_in_the_citation():
    """Amended law (NĐ 141 raised NĐ 68's threshold): the LLM is told the excerpt is amended, the citation names by what."""
    amender = "Khoản 1, Điều 1, 141/2026/NĐ-CP"

    class AmendedRetriever:
        async def search(self, query, *, top_k, today):
            return [Chunk("c1", "68/2026/NĐ-CP", "Nghị định 68", "Điều 4", None, date(2026, 3, 5),
                          "Doanh thu năm từ 01 tỷ đồng trở xuống không phải nộp thuế.", 0.8, amender)]

    llm = ScriptedLLM(plan={"route": "docs", "steps": [], "search_query": "ngưỡng doanh thu"},
                      answer="Doanh thu năm từ 01 tỷ đồng trở xuống không phải nộp thuế [1].")
    s = await ask(replace(runtime(llm), retriever=AmendedRetriever()), "Doanh thu dưới 1 tỷ có phải nộp thuế không?")
    assert s["citations"][0]["amended_by"] == amender
    sent = llm.answer_calls[0]
    assert f"đã sửa đổi theo {amender}" in answer_user_message(sent["question"], sent["route"], sent["evidence"])


async def test_docs_question_without_relevant_chunk_returns_fixed_sentence():
    """US-AI-08: score below threshold → fixed sentence, the 2nd LLM call is not made."""
    llm = ScriptedLLM(plan={"route": "docs", "steps": [], "search_query": "Thuế nhập khẩu xe máy là bao nhiêu?"})
    s = await ask(runtime(llm), "Thuế nhập khẩu xe máy là bao nhiêu?")
    assert s["answer"] == NO_DATA and s["citations"] == []
    assert s["tools_used"] == [SEARCH_TOOL] and llm.answer_calls == []


@pytest.mark.parametrize("answer", ["Kê khai theo quý [7].", "Kê khai theo quý.", "Theo [0]."])
async def test_answer_citing_outside_retrieved_chunks_is_rejected(answer):
    llm = ScriptedLLM(plan={"route": "docs", "steps": [], "search_query": "kê khai thuế theo tháng theo quý"},
                      answer=answer)
    s = await ask(runtime(llm), "Kê khai thuế theo kỳ nào?")
    assert len(llm.answer_calls) == 1
    assert s["answer"] == NO_DATA and s["citations"] == []


async def test_expired_documents_are_never_retrieved():
    """US-AI-09: expired documents are filtered at retrieval, not left to the LLM to skip."""
    retriever = FakeRetriever()
    now = await retriever.search("kỳ kê khai thuế hộ kinh doanh theo năm", top_k=10, today=TODAY)
    before = await retriever.search("kỳ kê khai thuế hộ kinh doanh theo năm", top_k=10, today=date(2025, 6, 1))
    assert now and all(c.doc_number != "VB-GIA-02/2020" for c in now)
    assert any(c.doc_number == "VB-GIA-02/2020" for c in before)


# ==========================================
# MODEL ERRORS
# ==========================================
@pytest.mark.parametrize("fail_on", ["plan", "answer"])
async def test_llm_failure_propagates(fail_on):
    llm = ScriptedLLM(plan=data_plan(("get_today_overview", {})), fail_on=fail_on)
    with pytest.raises(LLMUnavailable):
        await ask(runtime(llm), "Hôm nay bán được bao nhiêu?")
