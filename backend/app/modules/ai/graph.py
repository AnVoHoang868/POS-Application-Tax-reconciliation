"""AI assistant graph V1: plan → execute | retrieve → answer | refuse | casual (M13_AGENTIC_AI_PLAN section 3.1).

Nodes never call each other: each node returns its state changes plus `outcome`, and conditional edges
read `outcome` to branch; the whole path lives in `build_graph`. Dependencies (LLM, tools, document store,
DB session) are injected with `functools.partial` via `GraphDependencies`. V1 uses no checkpointer/interrupt:
the app sends the history (M13-R5); both come back in V3 (confirmed write actions).

Each question calls the LLM at most twice: `plan` and `answer`. `refuse` and the "no data" sentence come from code.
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

NO_DATA = "Không tìm thấy dữ liệu trong hệ thống"  # BR-AI-01, M13-R2: fixed sentence, returned by code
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
# Greetings, thanks, "what can you do": fixed text from code, so the assistant never claims a feature it lacks
HELP_REPLY = ("Chào bạn! Mình là trợ lý AI của PosTax và có thể giúp bạn:\n"
              "- Số liệu cửa hàng: doanh thu theo ngày, tuần, tháng; mặt hàng bán chạy; hàng sắp hết hoặc cận hạn; "
              "nợ nhà cung cấp; số dư tiền mặt và tài khoản; hóa đơn đang chờ thanh toán.\n"
              "- Quy định thuế hộ kinh doanh: ngưỡng doanh thu, kỳ kê khai, hạn nộp, hóa đơn điện tử, "
              "có trích dẫn văn bản.\n"
              "Bạn cứ hỏi tự nhiên, ví dụ \"Tuần này bán được bao nhiêu?\" hoặc "
              "\"Doanh thu bao nhiêu thì phải dùng hóa đơn điện tử?\"")
_CITE_RE = re.compile(r"\[(\d+)\]")


# ==========================================
# STATE: the "ticket" passed through every node
# ==========================================
class AgentState(TypedDict, total=False):
    # Input: PII-masked question, last N turns of history, trusted slots from the JWT (never from the question or LLM)
    question: str
    history: list[dict[str, str]]
    store_id: uuid.UUID
    user_id: uuid.UUID
    today: date
    # plan
    route: str                    # data | docs | casual | personal | out_of_scope | unsupported
    plan: ExecutionPlan
    # execute / retrieve
    evidence: list[dict[str, Any]]
    tools_used: list[str]
    tool_calls: list[dict[str, Any]]   # BR-AI-03: service writes these to OperationHistory
    # answer / refuse
    answer: str
    citations: list[dict[str, Any]]
    llm_usage: Annotated[list[LLMUsage], operator.add]  # reducer: nodes accumulate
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
    """LLM call 1: pick a route + plan. A plan violating the schema/whitelist is not run; go to refuse."""
    raw, usage = await deps.llm.plan(question=state["question"], history=state.get("history", []),
                                     today=state["today"])
    try:
        execution_plan = parse_plan(raw, deps.tools, deps.max_plan_steps)
    except PlanInvalid as exc:
        logger.info("ai.plan rejected: %s", exc)
        return {"route": "unsupported", "outcome": "refuse", "llm_usage": [usage]}
    outcome = {"data": "execute", "docs": "retrieve", "casual": "casual"}.get(execution_plan.route, "refuse")
    return {"route": execution_plan.route, "plan": execution_plan, "outcome": outcome, "llm_usage": [usage]}


async def execute(state: AgentState, *, deps: GraphDependencies) -> dict[str, Any]:
    """Run the validated calls; the tools' `store_id` comes from trusted state."""
    ctx = ToolContext(store_id=state["store_id"], user_id=state["user_id"], today=state["today"], db=deps.db)
    evidence, calls, used = [], [], []
    for call in state["plan"].calls:
        result = await deps.tools.run(call.tool, call.params, ctx)
        calls.append({"tool": call.tool, "args": call.args(), "found": bool(result)})
        if call.tool not in used:
            used.append(call.tool)
        if result:
            evidence.append({"tool": call.tool, "args": call.args(), "result": result})
    if deps.db is not None:
        await deps.db.rollback()  # tools are read-only: end the transaction so the DB connection is not held while waiting for the LLM in answer
    return {"evidence": evidence, "tools_used": used, "tool_calls": calls, "outcome": "answer"}


async def retrieve(state: AgentState, *, deps: GraphDependencies) -> dict[str, Any]:
    """Search document chunks; a top score below the threshold counts as not found (US-AI-08)."""
    query = state["plan"].search_query or state["question"]
    chunks = await deps.retriever.search(query, top_k=deps.rag_top_k, today=state["today"])
    if not chunks or max(c.score for c in chunks) < deps.rag_min_score:  # order is RRF, score is cosine
        chunks = []
    evidence = [
        {"n": n, "source": c.source, **c.citation(), "effective_from": c.effective_from.isoformat(), "text": c.text}
        for n, c in enumerate(chunks, start=1)
    ]
    # Do not log the search query: the server does not store chat content (M13-R5)
    call = {"tool": SEARCH_TOOL, "args": {"top_k": deps.rag_top_k}, "found": bool(chunks),
            "sources": [c.source for c in chunks]}
    return {"evidence": evidence, "tools_used": [SEARCH_TOOL], "tool_calls": [call], "outcome": "answer"}


async def answer(state: AgentState, *, deps: GraphDependencies) -> dict[str, Any]:
    """Empty evidence → fixed sentence, no LLM call. Docs route: every [n] citation must refer to a supplied chunk."""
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
    citations = [{"n": n, **{k: evidence[n - 1][k]
                             for k in ("doc_number", "doc_title", "article", "clause", "amended_by")}}
                 for n in sorted(cited)]
    return {"answer": f"{text}\n\n{DOCS_DISCLAIMER}", "citations": citations, "llm_usage": [usage],
            "outcome": "done"}


def casual(state: AgentState) -> dict[str, Any]:
    return {"answer": HELP_REPLY, "citations": [], "tools_used": [], "tool_calls": [], "outcome": "done"}


def refuse(state: AgentState) -> dict[str, Any]:
    return {"answer": REFUSALS.get(state.get("route", ""), REFUSALS["unsupported"]),
            "citations": [], "tools_used": [], "tool_calls": [], "outcome": "done"}


# ==========================================
# GRAPH: the whole path lives here
# ==========================================
def build_graph(deps: GraphDependencies):
    g = StateGraph(AgentState)
    g.add_node("plan", partial(plan, deps=deps))
    g.add_node("execute", partial(execute, deps=deps))
    g.add_node("retrieve", partial(retrieve, deps=deps))
    g.add_node("answer", partial(answer, deps=deps))
    g.add_node("refuse", refuse)
    g.add_node("casual", casual)

    g.add_edge(START, "plan")
    # Safe default: missing outcome means refuse, never guess
    g.add_conditional_edges("plan", lambda s: s.get("outcome", "refuse"),
                            {"execute": "execute", "retrieve": "retrieve", "refuse": "refuse", "casual": "casual"})
    g.add_conditional_edges("execute", lambda s: s.get("outcome", "answer"), {"answer": "answer"})
    g.add_conditional_edges("retrieve", lambda s: s.get("outcome", "answer"), {"answer": "answer"})
    g.add_edge("answer", END)
    g.add_edge("refuse", END)
    g.add_edge("casual", END)
    return g.compile()
