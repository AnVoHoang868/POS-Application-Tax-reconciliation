"""Graph trợ lý AI V1: plan → execute | retrieve → answer | refuse (M13_AGENTIC_AI_PLAN mục 3.1).

Node không gọi nhau: mỗi node trả phần state thay đổi kèm `outcome`, cạnh có điều kiện đọc `outcome`
để rẽ nhánh; toàn bộ đường đi nằm trong `build_graph`. Đồ nghề (LLM, công cụ, kho văn bản, phiên DB)
tiêm bằng `functools.partial` qua `GraphDependencies`. V1 không dùng checkpointer/interrupt: app tự gửi
lịch sử (M13-R5); hai thứ này quay lại ở V3 (thao tác ghi có xác nhận).

Mỗi câu hỏi gọi LLM tối đa 2 lần: `plan` và `answer`. `refuse` và câu "không có dữ liệu" do code trả.
"""
from __future__ import annotations

import logging
import operator
import re
import uuid
from dataclasses import dataclass
from datetime import date
from functools import partial
from typing import Annotated, Any, Optional, TypedDict

from langgraph.graph import END, START, StateGraph
from sqlalchemy.ext.asyncio import AsyncSession

from app.modules.ai import pii
from app.modules.ai.llm import LLMClient, LLMUsage
from app.modules.ai.planning import ExecutionPlan, PlanInvalid, parse_plan
from app.modules.ai.retrieval import Retriever
from app.modules.ai.tools import ToolContext, ToolRegistry

logger = logging.getLogger("app.ai")

NO_DATA = "Không tìm thấy dữ liệu trong hệ thống"  # BR-AI-01, M13-R2: câu cố định, do code trả
DOCS_DISCLAIMER = "Thông tin trích từ văn bản, không thay cho tư vấn thuế."
SEARCH_TOOL = "search_tax_documents"
REFUSALS = {
    "personal": ("Mình không trả lời câu hỏi về một khách hàng hay nhân viên cụ thể. "
                 "Bạn có thể hỏi sản phẩm bán chạy nhất hoặc doanh thu theo kỳ."),
    "out_of_scope": ("Câu hỏi này nằm ngoài số liệu của cửa hàng và các văn bản thuế hộ kinh doanh, "
                     "nên mình không trả lời được."),
    "unsupported": ("Mình chưa hiểu rõ câu hỏi. Bạn có thể hỏi cụ thể hơn, ví dụ \"Doanh thu tháng này bao nhiêu?\" "
                    "hoặc \"Hộ kinh doanh kê khai thuế theo kỳ nào?\""),
}
_CITE_RE = re.compile(r"\[(\d+)\]")


# ==========================================
# STATE: "tờ phiếu" đi qua mọi node
# ==========================================
class AgentState(TypedDict, total=False):
    # Vào: câu hỏi đã che PII, lịch sử N lượt, trusted slot từ JWT (không bao giờ từ câu hỏi hay LLM)
    question: str
    history: list[dict[str, str]]
    store_id: uuid.UUID
    user_id: uuid.UUID
    today: date
    # plan
    route: str                    # data | docs | personal | out_of_scope | unsupported
    plan: ExecutionPlan
    # execute / retrieve
    evidence: list[dict[str, Any]]
    tools_used: list[str]
    tool_calls: list[dict[str, Any]]   # BR-AI-03: service ghi vào OperationHistory
    # answer / refuse
    answer: str
    citations: list[dict[str, Any]]
    llm_usage: Annotated[list[LLMUsage], operator.add]  # reducer: các node cộng dồn
    outcome: str


@dataclass(frozen=True)
class GraphDependencies:
    llm: LLMClient
    tools: ToolRegistry
    retriever: Retriever
    db: Optional[AsyncSession] = None
    max_plan_steps: int = 4
    rag_top_k: int = 5
    rag_min_score: float = 0.3


# ==========================================
# NODES
# ==========================================
async def plan(state: AgentState, *, deps: GraphDependencies) -> dict[str, Any]:
    """LLM lần 1: chọn nhánh + lập kế hoạch. Kế hoạch sai lược đồ/whitelist thì không chạy, chuyển sang refuse."""
    raw, usage = await deps.llm.plan(question=state["question"], history=state.get("history", []),
                                     today=state["today"])
    try:
        execution_plan = parse_plan(raw, deps.tools, deps.max_plan_steps)
    except PlanInvalid as exc:
        logger.info("ai.plan rejected: %s", exc)
        return {"route": "unsupported", "outcome": "refuse", "llm_usage": [usage]}
    outcome = {"data": "execute", "docs": "retrieve"}.get(execution_plan.route, "refuse")
    return {"route": execution_plan.route, "plan": execution_plan, "outcome": outcome, "llm_usage": [usage]}


async def execute(state: AgentState, *, deps: GraphDependencies) -> dict[str, Any]:
    """Chạy các lời gọi đã kiểm; `store_id` của công cụ lấy từ state tin cậy."""
    ctx = ToolContext(store_id=state["store_id"], user_id=state["user_id"], today=state["today"], db=deps.db)
    evidence, calls, used = [], [], []
    for call in state["plan"].calls:
        result = await deps.tools.run(call.tool, call.params, ctx)
        calls.append({"tool": call.tool, "args": call.args(), "found": bool(result)})
        if call.tool not in used:
            used.append(call.tool)
        if result:
            evidence.append({"tool": call.tool, "args": call.args(), "result": result})
    return {"evidence": evidence, "tools_used": used, "tool_calls": calls, "outcome": "answer"}


async def retrieve(state: AgentState, *, deps: GraphDependencies) -> dict[str, Any]:
    """Tìm đoạn văn bản; điểm cao nhất dưới ngưỡng thì coi như không tìm thấy (US-AI-08)."""
    query = state["plan"].search_query or state["question"]
    chunks = await deps.retriever.search(query, top_k=deps.rag_top_k, today=state["today"])
    if not chunks or chunks[0].score < deps.rag_min_score:
        chunks = []
    evidence = [
        {"n": n, "source": c.source, **c.citation(), "effective_from": c.effective_from.isoformat(), "text": c.text}
        for n, c in enumerate(chunks, start=1)
    ]
    # Không ghi câu tìm kiếm vào nhật ký: máy chủ không lưu nội dung chat (M13-R5)
    call = {"tool": SEARCH_TOOL, "args": {"top_k": deps.rag_top_k}, "found": bool(chunks),
            "sources": [c.source for c in chunks]}
    return {"evidence": evidence, "tools_used": [SEARCH_TOOL], "tool_calls": [call], "outcome": "answer"}


async def answer(state: AgentState, *, deps: GraphDependencies) -> dict[str, Any]:
    """Bằng chứng rỗng → câu cố định, không gọi LLM. Nhánh văn bản: mọi trích dẫn [n] phải thuộc các đoạn đã đưa vào."""
    evidence = state.get("evidence") or []
    if not evidence:
        return {"answer": NO_DATA, "citations": [], "outcome": "done"}
    route = state["route"]
    text, usage = await deps.llm.answer(question=state["question"], history=state.get("history", []),
                                        route=route, evidence=pii.filter_evidence(evidence))
    if route != "docs":
        return {"answer": text, "citations": [], "llm_usage": [usage], "outcome": "done"}

    cited = {int(n) for n in _CITE_RE.findall(text)}
    if not cited or not cited <= set(range(1, len(evidence) + 1)):
        logger.info("ai.answer rejected: citations %s outside 1..%d", sorted(cited), len(evidence))
        return {"answer": NO_DATA, "citations": [], "llm_usage": [usage], "outcome": "done"}
    citations = [{"n": n, **{k: evidence[n - 1][k] for k in ("doc_number", "doc_title", "article", "clause")}}
                 for n in sorted(cited)]
    return {"answer": f"{text}\n\n{DOCS_DISCLAIMER}", "citations": citations, "llm_usage": [usage],
            "outcome": "done"}


def refuse(state: AgentState) -> dict[str, Any]:
    return {"answer": REFUSALS.get(state.get("route", ""), REFUSALS["unsupported"]),
            "citations": [], "tools_used": [], "tool_calls": [], "outcome": "done"}


# ==========================================
# GRAPH: toàn bộ đường đi nằm ở đây
# ==========================================
def build_graph(deps: GraphDependencies):
    g = StateGraph(AgentState)
    g.add_node("plan", partial(plan, deps=deps))
    g.add_node("execute", partial(execute, deps=deps))
    g.add_node("retrieve", partial(retrieve, deps=deps))
    g.add_node("answer", partial(answer, deps=deps))
    g.add_node("refuse", refuse)

    g.add_edge(START, "plan")
    # Mặc định an toàn: thiếu outcome thì từ chối, không đoán
    g.add_conditional_edges("plan", lambda s: s.get("outcome", "refuse"),
                            {"execute": "execute", "retrieve": "retrieve", "refuse": "refuse"})
    g.add_conditional_edges("execute", lambda s: s.get("outcome", "answer"), {"answer": "answer"})
    g.add_conditional_edges("retrieve", lambda s: s.get("outcome", "answer"), {"answer": "answer"})
    g.add_edge("answer", END)
    g.add_edge("refuse", END)
    return g.compile()
