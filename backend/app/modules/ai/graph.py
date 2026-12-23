"""AI assistant graph V1: plan → execute | retrieve → answer | refuse | casual (M13_AGENTIC_AI_PLAN section 3.1).
A data plan that also carries a search query (store figures + the regulation) runs execute → retrieve → answer.

Nodes never call each other: each node returns its state changes plus `outcome`, and conditional edges
read `outcome` to branch; the whole path lives in `build_graph`. Dependencies (LLM, tools, document store,
DB session) are injected with `functools.partial` via `GraphDependencies`. V1 uses no checkpointer/interrupt:
the app sends the history (M13-R5); both come back in V3 (confirmed write actions).

Each question calls the LLM at most twice: `plan` and `answer`. `refuse` and the "no data" sentence come from code.
"""
from __future__ import annotations

import json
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
from app.modules.ai.data_tools import INTERNAL_CODES
from app.modules.ai.llm import LLMClient, LLMUsage
from app.modules.ai.planning import ExecutionPlan, PlanInvalid, parse_plan
from app.modules.ai.retrieval import Retriever, rrf
from app.modules.ai.tools import TOOL_NAMES, ToolContext, ToolRegistry

logger = logging.getLogger("app.ai")

NO_DATA = "Không tìm thấy dữ liệu trong hệ thống"  # BR-AI-01, M13-R2: fixed sentence, returned by code
DOCS_DISCLAIMER = ("Thông tin trích từ văn bản pháp luật và số liệu trong hệ thống; trước khi quyết định, bạn nên "
                   "xác nhận với cơ quan thuế quản lý hoặc kế toán.")
SEARCH_TOOL = "search_tax_documents"
REFUSALS = {
    "personal": ("Mình không trả lời câu hỏi về một khách hàng hay nhân viên cụ thể. "
                 "Bạn có thể hỏi sản phẩm bán chạy nhất hoặc doanh thu theo kỳ."),
    "out_of_scope": ("Câu hỏi này nằm ngoài số liệu của cửa hàng và các văn bản thuế hộ kinh doanh, "
                     "nên mình không trả lời được."),
    # V1 is read-only (BR-AI-02): a write request gets a fixed refusal, so the model can never claim it did it
    "action": ("Mình chỉ xem và trả lời số liệu, không thực hiện thao tác thay bạn. Việc khớp đối soát, chốt hay nộp "
               "tờ khai, đăng ký và gửi hóa đơn điện tử bạn làm trong màn hình tương ứng của ứng dụng; mình có thể "
               "tra giúp tình trạng hiện tại trước khi bạn làm."),
    "unsupported": ("Mình chưa hiểu rõ câu hỏi. Bạn có thể hỏi cụ thể hơn, ví dụ \"Doanh thu tháng này bao nhiêu?\" "
                    "hoặc \"Hộ kinh doanh kê khai thuế theo kỳ nào?\""),
}
# Greetings, thanks, "what can you do": fixed text from code, so the assistant never claims a feature it lacks
HELP_REPLY = ("Chào bạn! Mình là trợ lý AI của PosTax và có thể giúp bạn:\n"
              "- Số liệu cửa hàng: doanh thu theo ngày, tuần, tháng; mặt hàng bán chạy; hàng sắp hết hoặc cận hạn; "
              "nợ nhà cung cấp; số dư tiền mặt và tài khoản; hóa đơn đang chờ thanh toán; đối soát sao kê ngân "
              "hàng; thuế tạm tính, tờ khai và hóa đơn điện tử của cửa hàng.\n"
              "- Quy định thuế hộ kinh doanh: ngưỡng doanh thu, kỳ kê khai, hạn nộp, hóa đơn điện tử, "
              "có trích dẫn văn bản.\n"
              "- Cách làm trong ứng dụng: kết nối SePay để phát hành hóa đơn điện tử, nhập sao kê, xử lý khoản "
              "đối soát.\n"
              "Bạn cứ hỏi tự nhiên, ví dụ \"Tuần này bán được bao nhiêu?\" hoặc "
              "\"Doanh thu bao nhiêu thì phải dùng hóa đơn điện tử?\"")
_CITE_RE = re.compile(r"\[(\d+)\]")
_MONEY = r"(\d+(?:[.,]\d+)*(?:\s*(?:nghìn|ngàn|triệu|tỷ|tỉ))?)\s*(?:đ|đồng|vnđ)?"
_CALC_RE = re.compile(rf"{_MONEY}\s*([+\-−–])\s*{_MONEY}\s*=\s*{_MONEY}", re.IGNORECASE)
_NUM_RE = re.compile(r"(\d+(?:[.,]\d+)*)(?:\s*(nghìn|ngàn|triệu|tỷ|tỉ)\b)?", re.IGNORECASE)
_SCALE = {"nghìn": 1e3, "ngàn": 1e3, "triệu": 1e6, "tỷ": 1e9, "tỉ": 1e9}


# ==========================================
# ANSWER CHECK: numbers must come from the evidence
# ==========================================
def _numbers(text: str) -> dict[str, set[float]]:
    """Each number written in `text` → the values it can mean: "3.450.000" → 3450000; "1,5" → 1.5;
    "12.345" → 12345 or 12.345 (thousands or decimal); "68,2 triệu" → 68200000."""
    found: dict[str, set[float]] = {}
    for token, unit in _NUM_RE.findall(text):
        head, *groups = re.split(r"[.,]", token)
        values = set()
        if all(len(g) == 3 for g in groups):  # separators group thousands (or there is none)
            values.add(float(head + "".join(groups)))
        if groups:  # the last separator is the decimal mark
            values.add(float(f"{head}{''.join(groups[:-1])}.{groups[-1]}"))
        scale = _SCALE.get(unit.lower(), 1)
        found[f"{token} {unit}".strip()] = {round(v * scale, 3) for v in values}
    return found


def unsupported_numbers(answer: str, evidence: list[dict[str, Any]], *texts: str) -> list[str]:
    """Numbers in `answer` found neither in the evidence sent to the model nor in `texts` (question, history).
    Compared by absolute value in any Vietnamese or JSON notation. Single digits and [n] citations are skipped:
    list numbering and item counts would drown the signal."""
    sources = [json.dumps(evidence, ensure_ascii=False, default=str), *texts]
    allowed = {v for source in sources for values in _numbers(source).values() for v in values}
    # A sum or difference the model wrote out in full ("1.000.000.000đ - 639.154.500đ = 360.845.500đ") is checked
    # here: both operands known and the arithmetic right → the result is accepted (D-M13-24)
    for a, op, b, c in _CALC_RE.findall(answer):
        va, vb, vc = (set().union(*_numbers(x).values()) for x in (a, b, c))
        results = {x + y if op == "+" else x - y for x in va & allowed for y in vb & allowed}
        if any(abs(r - z) < 0.5 for r in results for z in vc):
            allowed |= vc
    return [token for token, values in _numbers(_CITE_RE.sub("", answer)).items()
            if not (token.isdigit() and len(token) == 1) and not values & allowed]


# ==========================================
# ANSWER CHECK: no field names or codes from the evidence
# ==========================================
_ASIDE_RE = re.compile(r"[ \t]*(?:\[[^\[\]]*\]|\([^()]*\))")  # one [..] or (..), with the spaces before it


def _field_names(value: Any) -> set[str]:
    """snake_case keys anywhere in the evidence: the names the model may echo ("revenue_group")."""
    if isinstance(value, dict):
        return {k for k in value if "_" in k}.union(*(_field_names(v) for v in value.values()))
    if isinstance(value, list):
        return set().union(*(_field_names(v) for v in value))
    return set()


def strip_internal_names(answer: str, evidence: list[dict[str, Any]]) -> tuple[str, list[str]]:
    """Drop every aside that shows an evidence field name, a code or a tool name ("[giá trị revenue_group là
    `UP_TO_EXEMPT`]", "[get_current_tax_preview]") and every backtick. Returns the text and the names still left in
    it, which the caller only logs: rewording a sentence is the model's job, not a regex's.
    shortcut: single-word keys (status, result) are not looked for; add them if the eval shows such leaks."""
    # tool names are evidence values ("tool": "get_…"), not keys, so they are listed here
    names = _field_names(evidence) | INTERNAL_CODES | {*TOOL_NAMES, SEARCH_TOOL}

    def internal(text: str) -> list[str]:
        return sorted(names & set(re.findall(r"\w+", text)))

    answer = _ASIDE_RE.sub(lambda m: "" if internal(m.group(0)) else m.group(0), answer).replace("`", "")
    return answer, internal(answer)


_SENTENCE_RE = re.compile(r"(?<=[.!?])\s+")


def drop_cited_sentences(text: str) -> tuple[str, int]:
    """Remove every sentence carrying a [n] marker; empty paragraphs go with them. Returns (text, sentences dropped)."""
    kept, dropped = [], 0
    for paragraph in text.split("\n"):
        sentences = [x for x in _SENTENCE_RE.split(paragraph.strip()) if x]
        clean = [x for x in sentences if not _CITE_RE.search(x)]
        dropped += len(sentences) - len(clean)
        kept.append(" ".join(clean))
    return re.sub(r"\n{3,}", "\n\n", "\n".join(kept)).strip(), dropped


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
    rag_max_chunks: int = 10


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
    # Figures + regulation in one question: the plan also carries a search query, so go on to retrieve (D-M13-14)
    return {"evidence": evidence, "tools_used": used, "tool_calls": calls,
            "outcome": "retrieve" if state["plan"].search_query else "answer"}


async def retrieve(state: AgentState, *, deps: GraphDependencies) -> dict[str, Any]:
    """Search document chunks, one search per legal topic the plan named (D-M13-20), fused with RRF and capped.
    A search whose top score is below the threshold counts as not found (US-AI-08).
    After `execute` (mixed question) the chunks are appended to the tool results."""
    queries = state["plan"].search_queries or (state["question"],)
    by_id: dict[str, Any] = {}
    rankings: list[list[str]] = []
    for query in queries:
        found = await deps.retriever.search(query, top_k=deps.rag_top_k, today=state["today"])
        if not found or max(c.score for c in found) < deps.rag_min_score:  # order is RRF, score is cosine
            continue
        rankings.append([c.chunk_id for c in found])
        by_id.update({c.chunk_id: c for c in found})
    chunks = [by_id[i] for i in rrf(*rankings)[:deps.rag_max_chunks]] if rankings else []
    evidence = [
        {"n": n, "source": c.source, **c.citation(), "effective_from": c.effective_from.isoformat(), "text": c.text}
        for n, c in enumerate(chunks, start=1)
    ]
    # Do not log the search queries: the server does not store chat content (M13-R5)
    call = {"tool": SEARCH_TOOL, "args": {"top_k": deps.rag_top_k, "queries": len(queries)}, "found": bool(chunks),
            "sources": [c.source for c in chunks]}
    return {"evidence": [*state.get("evidence", []), *evidence],
            "tools_used": [*state.get("tools_used", []), SEARCH_TOOL],
            "tool_calls": [*state.get("tool_calls", []), call], "outcome": "answer"}


async def answer(state: AgentState, *, deps: GraphDependencies) -> dict[str, Any]:
    """Empty evidence → fixed sentence, no LLM call. Every [n] citation must refer to a supplied chunk; a docs
    answer must cite at least one, a mixed answer may rest on the figures alone."""
    evidence = state.get("evidence") or []
    if not evidence:
        return {"answer": NO_DATA, "citations": [], "outcome": "done"}
    history = state.get("history", [])
    sent = pii.filter_evidence(evidence)
    text, usage = await deps.llm.answer(question=state["question"], history=history, evidence=sent)
    text = text.replace(DOCS_DISCLAIMER, "").strip()  # the model may copy the line from earlier turns; code adds it once
    text, leaked = strip_internal_names(text, sent)
    if leaked:  # only the count, like the number check below (chat content is not logged, M13-R5)
        logger.warning("ai.answer %d field name(s) or code(s) left in the answer, tools=%s", len(leaked),
                       state.get("tools_used"))

    invented = unsupported_numbers(text, sent, state["question"], *(turn["content"] for turn in history))
    if invented:
        # shortcut: warn-only, and only the count (chat content is not logged, M13-R5); reject the answer here
        # once `run_seed_eval` shows the check rarely fires on correct answers
        logger.warning("ai.answer %d number(s) not in evidence, tools=%s", len(invented), state.get("tools_used"))

    chunks = {e["n"]: e for e in evidence if "n" in e}
    if not chunks and _CITE_RE.search(text):
        # No excerpt was sent, yet the model "cites": those sentences are law it remembered, not evidence
        # ("ngưỡng miễn thuế 100.000.000 đồng [1]"). The figures stay, the made-up law goes.
        text, dropped = drop_cited_sentences(text)
        logger.warning("ai.answer %d sentence(s) cited without any excerpt dropped, tools=%s", dropped,
                       state.get("tools_used"))
        if not text:
            return {"answer": NO_DATA, "citations": [], "llm_usage": [usage], "outcome": "done"}
    cited = {int(n) for n in _CITE_RE.findall(text)} if chunks else set()
    if not cited <= chunks.keys() or (state["route"] == "docs" and not cited):
        logger.info("ai.answer rejected: citations %s outside %s", sorted(cited), sorted(chunks))
        return {"answer": NO_DATA, "citations": [], "llm_usage": [usage], "outcome": "done"}
    if not cited:
        return {"answer": text, "citations": [], "llm_usage": [usage], "outcome": "done"}
    citations = [{"n": n, **{k: chunks[n][k] for k in ("doc_number", "doc_title", "article", "clause", "amended_by")}}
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
    g.add_conditional_edges("execute", lambda s: s.get("outcome", "answer"),
                            {"answer": "answer", "retrieve": "retrieve"})
    g.add_conditional_edges("retrieve", lambda s: s.get("outcome", "answer"), {"answer": "answer"})
    g.add_edge("answer", END)
    g.add_edge("refuse", END)
    g.add_edge("casual", END)
    return g.compile()
