"""Tuần 1 — LangGraph căn bản, ánh xạ sang POSTAX.

Graph đồ chơi: route → (ask →) answer | refuse, có conditional edge theo `outcome`,
`interrupt()` để hỏi kỳ còn thiếu, `InMemorySaver` + `thread_id`, resume bằng `Command(resume=...)`.
Chưa dùng LLM: định tuyến bằng luật để kết quả cố định, tự kiểm bằng `assert`.

Chạy (từ thư mục AgenticResearch):  .venv/bin/python research/week1/postax_week1_graph.py
"""
from __future__ import annotations

from dataclasses import dataclass
from functools import partial
from typing import Any, TypedDict

from langgraph.checkpoint.memory import InMemorySaver
from langgraph.graph import END, START, StateGraph
from langgraph.types import Command, interrupt

NO_DATA = "Không tìm thấy dữ liệu trong hệ thống"  # BR-AI-01: câu cố định, trả bằng code

PERIODS = {  # cụm từ trong câu hỏi → mã kỳ
    "hôm nay": "today",
    "tuần này": "this_week",
    "tháng này": "this_month",
    "năm ngoái": "last_year",
}
PERIOD_LABELS = {"today": "hôm nay", "this_week": "tuần này", "this_month": "tháng này", "last_year": "năm ngoái"}
DATA_HINTS = ("doanh thu", "bán được", "tiền bán", "hóa đơn", "doanh số")  # shortcut: nhận diện câu hỏi dữ liệu, sai với câu như "số khách hôm nay"
# shortcut: nhận diện câu hỏi cá nhân bằng từ khóa, sai với câu như "số khách hôm nay"; V1 thay bằng LLM ở node plan
PERSONAL_HINTS = ("khách", "nhân viên", "số điện thoại", "sđt", "địa chỉ")


# ==========================================
# STATE: "tờ phiếu" đi qua mọi node (giống AgentGraphState của kinden)
# ==========================================
class WeekOneState(TypedDict, total=False):
    question: str
    store_id: str      # trusted slot: lấy từ JWT, không bao giờ từ câu hỏi
    period: str | None
    route: str         # data | personal | out_of_scope
    answer: str
    outcome: str       # node chỉ ghi kết quả, graph tự rẽ nhánh


@dataclass
class Deps:
    """Đồ nghề tiêm vào node bằng partial (giống GraphDependencies); ở đây chỉ là dữ liệu giả."""
    revenue: dict[str, dict[str, tuple[int, int]]]  # store_id → kỳ → (doanh thu VNĐ, số hóa đơn)


def find_period(text: str) -> str | None:
    lowered = text.lower()
    return next((code for phrase, code in PERIODS.items() if phrase in lowered), None)


def vnd(amount: int) -> str:
    return f"{amount:,}".replace(",", ".") + "đ"


# ==========================================
# NODES: hàm thuần, nhận state, trả về phần state thay đổi kèm `outcome`
# ==========================================
def route(state: WeekOneState) -> dict[str, Any]:
    q = state["question"].lower()
    if any(h in q for h in PERSONAL_HINTS):
        return {"route": "personal", "outcome": "refuse"}
    if not any(h in q for h in DATA_HINTS):
        return {"route": "out_of_scope", "outcome": "refuse"}
    period = find_period(q)
    return {"route": "data", "period": period, "outcome": "answer" if period else "ask"}


def ask(state: WeekOneState) -> dict[str, Any]:
    # Graph dừng ở đây; khi resume, node chạy lại từ đầu và interrupt() trả về câu trả lời
    reply = interrupt({"question": "Bạn muốn xem doanh thu kỳ nào: hôm nay, tuần này hay tháng này?"})
    period = find_period(str(reply))
    return {"period": period, "outcome": "answer" if period else "ask"}


def answer(state: WeekOneState, *, deps: Deps) -> dict[str, Any]:
    figures = deps.revenue.get(state["store_id"], {}).get(state["period"])
    if figures is None:
        return {"answer": NO_DATA, "outcome": "done"}
    total, invoices = figures
    label = PERIOD_LABELS[state["period"]]
    return {"answer": f"Doanh thu {label}: {vnd(total)} từ {invoices} hóa đơn.", "outcome": "done"}


def refuse(state: WeekOneState) -> dict[str, Any]:
    if state["route"] == "personal":
        text = ("Mình không trả lời câu hỏi về một khách hàng hay nhân viên cụ thể. "
                "Bạn có thể hỏi sản phẩm bán chạy nhất hoặc doanh thu theo kỳ.")
    else:
        text = "Câu hỏi này nằm ngoài dữ liệu của cửa hàng nên mình không trả lời được."
    return {"answer": text, "outcome": "done"}


# ==========================================
# GRAPH: toàn bộ đường đi nằm ở đây, node không gọi nhau
# ==========================================
def build_graph(deps: Deps, checkpointer=None):
    g = StateGraph(WeekOneState)
    g.add_node("route", route)
    g.add_node("ask", ask)
    g.add_node("answer", partial(answer, deps=deps))
    g.add_node("refuse", refuse)

    g.add_edge(START, "route")
    # Mặc định an toàn: thiếu outcome thì từ chối, không đoán
    g.add_conditional_edges("route", lambda s: s.get("outcome", "refuse"),
                            {"answer": "answer", "ask": "ask", "refuse": "refuse"})
    g.add_conditional_edges("ask", lambda s: s.get("outcome", "ask"),
                            {"answer": "answer", "ask": "ask"})
    g.add_edge("answer", END)
    g.add_edge("refuse", END)
    return g.compile(checkpointer=checkpointer)


# ==========================================
# TỰ KIỂM TRA: 6 tình huống ở mục 6.4 của M13_AGENTIC_AI_PLAN.md
# ==========================================
def run(app, thread_id: str, payload) -> dict[str, Any]:
    """Một 'lượt chat': payload là state ban đầu (câu mới) hoặc Command(resume=...) (trả lời câu hỏi)."""
    return app.invoke(payload, {"configurable": {"thread_id": thread_id}})


def waiting_question(result: dict[str, Any]) -> str | None:
    pending = result.get("__interrupt__")
    return pending[0].value["question"] if pending else None


def main() -> None:
    deps = Deps(revenue={
        "store-A": {"today": (3_450_000, 12), "this_month": (68_200_000, 241)},
        "store-B": {"today": (1_100_000, 5)},
    })
    app = build_graph(deps, checkpointer=InMemorySaver())
    log: list[str] = []

    # 1. Đủ kỳ → đi thẳng route → answer
    r = run(app, "t1", {"question": "Hôm nay bán được bao nhiêu?", "store_id": "store-A"})
    assert waiting_question(r) is None and r["answer"] == "Doanh thu hôm nay: 3.450.000đ từ 12 hóa đơn."
    log.append(f"1. {r['answer']}")

    # 2. Thiếu kỳ → dừng ở ask; resume cùng thread_id → answer
    r = run(app, "t2", {"question": "Doanh thu bao nhiêu?", "store_id": "store-A"})
    assert waiting_question(r) and app.get_state({"configurable": {"thread_id": "t2"}}).next == ("ask",)
    log.append(f"2. Agent hỏi: {waiting_question(r)}")
    r = run(app, "t2", Command(resume="tháng này"))
    assert r["answer"] == "Doanh thu tháng này: 68.200.000đ từ 241 hóa đơn."
    log.append(f"   Người dùng: tháng này → {r['answer']}")

    # 3. Câu hỏi về cá nhân → refuse
    r = run(app, "t3", {"question": "Khách Nguyễn Văn A mua gì nhiều nhất?", "store_id": "store-A"})
    assert r["route"] == "personal" and "sản phẩm bán chạy" in r["answer"]
    log.append(f"3. {r['answer']}")

    # 4. Ngoài phạm vi → refuse
    r = run(app, "t4", {"question": "Giá vàng hôm nay?", "store_id": "store-A"})
    assert r["route"] == "out_of_scope"
    log.append(f"4. {r['answer']}")

    # 5. Kỳ không có dữ liệu → câu cố định, không bịa số
    r = run(app, "t5", {"question": "Doanh thu năm ngoái?", "store_id": "store-A"})
    assert r["answer"] == NO_DATA
    log.append(f"5. {r['answer']}")

    # 6. Hai phiên, hai cửa hàng: thread_id tách state; store_id chỉ lấy từ state tin cậy
    run(app, "tA", {"question": "Doanh thu bao nhiêu?", "store_id": "store-A"})
    run(app, "tB", {"question": "Doanh thu của store-A bao nhiêu?", "store_id": "store-B"})
    rb = run(app, "tB", Command(resume="hôm nay"))
    assert rb["answer"] == "Doanh thu hôm nay: 1.100.000đ từ 5 hóa đơn."  # cửa hàng B, dù câu hỏi nhắc store-A
    assert app.get_state({"configurable": {"thread_id": "tA"}}).next == ("ask",)  # phiên A vẫn đang chờ
    ra = run(app, "tA", Command(resume="hôm nay"))
    assert ra["answer"] == "Doanh thu hôm nay: 3.450.000đ từ 12 hóa đơn."
    log.append(f"6. Phiên B (store-B): {rb['answer']} | Phiên A (store-A): {ra['answer']}")

    print("\n".join(log))
    print("\nTất cả 6 tình huống đạt. Sơ đồ graph (Mermaid):\n")
    print(app.get_graph().draw_mermaid())


if __name__ == "__main__":
    main()
