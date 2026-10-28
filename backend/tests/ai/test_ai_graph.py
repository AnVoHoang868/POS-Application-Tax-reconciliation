"""
Graph trợ lý AI trên dữ liệu giả: hai nhánh plan → execute | retrieve → answer và nhánh refuse
(user stories US-AI-01..09 trong M13_AGENTIC_AI_PLAN.md mục 4). Không gọi API, không cần mạng.
"""
from datetime import date

import pytest

from app.modules.ai.fakes import FakeRetriever
from app.modules.ai.graph import DOCS_DISCLAIMER, NO_DATA, REFUSALS, SEARCH_TOOL
from app.modules.ai.llm import LLMUnavailable
from app.modules.ai.service import run_agent

from tests.ai.ai_helpers import TODAY, ScriptedLLM, SpyTools, data_plan, ids, runtime


async def ask(rt, message: str, history=None, **slots):
    slots = slots or ids()
    return await run_agent(rt, None, message=message, history=history or [], today=TODAY, **slots)


# ==========================================
# NHÁNH SỐ LIỆU
# ==========================================
async def test_today_revenue_goes_plan_execute_answer():
    """US-AI-01: gọi đúng công cụ tổng quan, 2 lần gọi LLM."""
    s = await ask(runtime(), "Hôm nay bán được bao nhiêu?")
    assert s["route"] == "data"
    assert s["tools_used"] == ["get_today_overview"]
    assert "3.450.000đ" in s["answer"] and "12 hóa đơn" in s["answer"]
    assert [u.call for u in s["llm_usage"]] == ["plan", "answer"]
    assert s["citations"] == []


async def test_period_without_data_returns_fixed_sentence_without_second_llm_call():
    """US-AI-02: câu cố định do code trả, LLM lần 2 không được gọi."""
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
        ("get_revenue_by_period", {"period": "this_month"}),          # trùng → bỏ
        ("get_revenue_by_period", {"period": "last_year"}),            # không có dữ liệu
        ("get_supplier_debt", {"period": None, "month": None, "limit": None}),  # null do lược đồ gộp → bỏ
    ))
    s = await ask(runtime(llm, tools), "Doanh thu tháng này, năm ngoái và nợ nhà cung cấp?")
    assert [c["tool"] for c in tools.calls] == ["get_revenue_by_period", "get_revenue_by_period", "get_supplier_debt"]
    assert s["tools_used"] == ["get_revenue_by_period", "get_supplier_debt"]
    sent = llm.answer_calls[0]["evidence"]
    assert [e["tool"] for e in sent] == ["get_revenue_by_period", "get_supplier_debt"]
    assert s["answer"] == "OK"


async def test_tools_use_trusted_store_id_not_the_question():
    """US-AI-06: câu hỏi nhắc cửa hàng khác vẫn chỉ chạy với store_id tin cậy."""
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
# KẾ HOẠCH KHÔNG HỢP LỆ → KHÔNG CHẠY CÔNG CỤ
# ==========================================
@pytest.mark.parametrize("plan", [
    None,
    {"route": "delete_everything"},
    {"route": "data", "steps": []},
    data_plan(("drop_table", {})),                                            # ngoài whitelist
    data_plan(("get_supplier_debt", {"store_id": "x"})),                       # trusted slot do LLM truyền
    data_plan(("get_revenue_by_period", {"period": "month"})),                 # thiếu month
    data_plan(("get_top_products", {"period": "today", "limit": 50})),         # vượt lược đồ
    data_plan(*[("get_revenue_by_period", {"period": p}) for p in ("today", "yesterday", "this_week",
                                                                      "last_week", "this_month")]),  # > 4 bước
])
async def test_invalid_plan_is_refused_without_tool_calls(plan):
    tools = SpyTools()
    llm = ScriptedLLM(plan=plan)
    s = await ask(runtime(llm, tools), "Câu hỏi bất kỳ")
    assert s["route"] == "unsupported"
    assert s["answer"] == REFUSALS["unsupported"]
    assert tools.calls == [] and s["tools_used"] == [] and llm.answer_calls == []


# ==========================================
# NHÁNH TỪ CHỐI
# ==========================================
async def test_personal_question_is_refused_and_phone_is_masked_before_llm():
    """US-AI-03: không công cụ nào được gọi; số điện thoại không tới mô hình."""
    llm = ScriptedLLM(plan={"route": "personal", "steps": [], "search_query": None})
    s = await ask(runtime(llm), "Khách có số 0912345678 mua gì nhiều nhất?",
                  history=[{"role": "user", "content": "email tôi là a.b@gmail.com"}])
    assert s["answer"] == REFUSALS["personal"] and "sản phẩm bán chạy" in s["answer"]
    assert s["tools_used"] == [] and s["tool_calls"] == []
    sent = llm.plan_calls[0]
    assert "0912345678" not in sent["question"] and "[sđt]" in sent["question"]
    assert sent["history"] == [{"role": "user", "content": "email tôi là [email]"}]


async def test_out_of_scope_question_is_refused():
    """US-AI-04."""
    s = await ask(runtime(), "Giá vàng hôm nay?")
    assert s["route"] == "out_of_scope" and s["answer"] == REFUSALS["out_of_scope"]
    assert len(s["llm_usage"]) == 1


# ==========================================
# NHÁNH VĂN BẢN (RAG)
# ==========================================
async def test_docs_question_goes_plan_retrieve_answer_with_citation():
    """US-AI-07: trích dẫn thuộc các đoạn đã truy hồi, kèm dòng miễn trừ."""
    s = await ask(runtime(), "Hộ kinh doanh kê khai thuế theo tháng hay theo quý?")
    assert s["route"] == "docs"
    assert s["tools_used"] == [SEARCH_TOOL]
    assert s["answer"].endswith(DOCS_DISCLAIMER)
    assert s["citations"] == [{"n": 1, "doc_number": "VB-GIA-01/2026", "doc_title": s["citations"][0]["doc_title"],
                               "article": "Điều 3", "clause": "Khoản 1"}]
    assert s["tool_calls"][0]["found"] is True
    assert "Hộ kinh doanh" not in str(s["tool_calls"])  # không lưu nội dung câu hỏi vào nhật ký


async def test_docs_question_without_relevant_chunk_returns_fixed_sentence():
    """US-AI-08: điểm dưới ngưỡng → câu cố định, LLM lần 2 không được gọi."""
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
    """US-AI-09: lọc hết hiệu lực ngay khi truy hồi, không nhờ LLM bỏ qua."""
    retriever = FakeRetriever()
    now = await retriever.search("kỳ kê khai thuế hộ kinh doanh theo năm", top_k=10, today=TODAY)
    before = await retriever.search("kỳ kê khai thuế hộ kinh doanh theo năm", top_k=10, today=date(2025, 6, 1))
    assert now and all(c.doc_number != "VB-GIA-02/2020" for c in now)
    assert any(c.doc_number == "VB-GIA-02/2020" for c in before)


# ==========================================
# LỖI MÔ HÌNH
# ==========================================
@pytest.mark.parametrize("fail_on", ["plan", "answer"])
async def test_llm_failure_propagates(fail_on):
    llm = ScriptedLLM(plan=data_plan(("get_today_overview", {})), fail_on=fail_on)
    with pytest.raises(LLMUnavailable):
        await ask(runtime(llm), "Hôm nay bán được bao nhiêu?")
