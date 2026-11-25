"""Fake parts of the P1 skeleton: fake data tools, fake document store, fake model. Everything fake lives here.

Graph, service and API are already real; only the parts here need replacing:
- P2: `FAKE_TOOL_RUNNERS` → real query functions (M11/M2/M7/M1/M5), same names and schemas as `tools.TOOL_SPECS`.
- R2: `FakeRetriever` → pgvector + full-text + RRF retriever (`AI_RETRIEVER=pgvector`).
- P3: `FakeLLM` → real model (`AI_LLM_PROVIDER=anthropic`). `FakeLLM` stays so tests run offline.

Fake figures are fixed and identical for every store. Fake documents carry numbers `VB-GIA-...` and
placeholder text, not real rules: the real document store is collected and verified in step R1.
"""
from __future__ import annotations

import re
from datetime import date
from typing import Any, Optional

from pydantic import BaseModel

from app.modules.ai.llm import LLMUsage
from app.modules.ai.retrieval import Chunk
from app.modules.ai.tools import (
    PERIOD_LABELS, PeriodParams, ToolContext, ToolResult, TopProductsParams, period_label,
)

# ==========================================
# FAKE DATA TOOLS
# ==========================================
# Period → (revenue in VND, invoice count). Last year and specific months are missing → "Không tìm thấy dữ liệu trong hệ thống"
FAKE_REVENUE: dict[str, tuple[int, int]] = {
    "today": (3_450_000, 12), "yesterday": (2_980_000, 10), "this_week": (15_700_000, 58),
    "last_week": (17_250_000, 63), "this_month": (68_200_000, 241), "last_month": (61_500_000, 220),
    "this_year": (612_400_000, 2_195),
}
FAKE_TOP_PRODUCTS = [
    ("Nước suối Lavie 500ml", 320, 1_920_000), ("Mì Hảo Hảo tôm chua cay", 280, 1_260_000),
    ("Sữa tươi Vinamilk 180ml", 210, 1_680_000), ("Bánh mì sandwich", 150, 2_250_000),
    ("Cà phê lon Highlands", 120, 1_800_000), ("Nước ngọt Coca-Cola 330ml", 115, 1_150_000),
]


async def _today_overview(ctx: ToolContext, params: BaseModel) -> ToolResult:
    revenue, invoices = FAKE_REVENUE["today"]
    return {"period_label": "hôm nay", "revenue": revenue, "invoice_count": invoices, "gross_profit": 862_500}


async def _revenue_by_period(ctx: ToolContext, params: PeriodParams) -> ToolResult:
    figures = FAKE_REVENUE.get(params.period) if params.period in PERIOD_LABELS else None
    if figures is None:
        return None
    return {"period_label": period_label(params), "revenue": figures[0], "invoice_count": figures[1]}


async def _top_products(ctx: ToolContext, params: TopProductsParams) -> ToolResult:
    if params.period not in FAKE_REVENUE:
        return None
    items = [{"product_name": n, "quantity": q, "revenue": r} for n, q, r in FAKE_TOP_PRODUCTS[: params.limit]]
    return {"period_label": period_label(params), "items": items}


async def _compare_revenue_periods(ctx: ToolContext, params: BaseModel) -> ToolResult:
    previous = {"today": "yesterday", "this_week": "last_week", "this_month": "last_month"}.get(params.period)
    if previous is None or params.compare_to != "previous_period":
        return None
    (cur, cur_n), (prev, prev_n) = FAKE_REVENUE[params.period], FAKE_REVENUE[previous]
    return {
        "compare_to": params.compare_to, "comparable": False,
        "current": {"period_label": PERIOD_LABELS[params.period], "revenue": cur, "invoice_count": cur_n},
        "previous": {"period_label": PERIOD_LABELS[previous], "revenue": prev, "invoice_count": prev_n},
        "revenue_change": cur - prev, "revenue_change_percent": round((cur - prev) * 100 / prev, 1),
    }


async def _revenue_breakdown(ctx: ToolContext, params: BaseModel) -> ToolResult:
    if params.period not in FAKE_REVENUE:
        return None
    rows = [{"label": "tháng 8/2026", "revenue": 58_900_000, "invoice_count": 212, "is_partial": False},
            {"label": "tháng 9/2026", "revenue": 61_500_000, "invoice_count": 220, "is_partial": False},
            {"label": "tháng 10/2026", "revenue": 68_200_000, "invoice_count": 241, "is_partial": True}]
    return {"period_label": period_label(params), "group_by": params.group_by, "rows": rows,
            "best": {"label": "tháng 9/2026", "revenue": 61_500_000},
            "worst": {"label": "tháng 8/2026", "revenue": 58_900_000}, "average_revenue": 60_200_000}


async def _inventory_overview(ctx: ToolContext, params: BaseModel) -> ToolResult:
    items = [{"product_name": n, "stock": q, "stock_value": r} for n, q, r in FAKE_TOP_PRODUCTS[: params.limit]]
    return {"sort_by": params.sort_by, "total_stock_value": 24_500_000, "sku_count": 80, "out_of_stock_count": 3,
            "items": items, "expired_stock": {"batch_count": 1, "quantity": 15, "stock_value": 120_000}}


async def _product_status(ctx: ToolContext, params: BaseModel) -> ToolResult:
    words = params.product_query.lower().split()
    matches = [{"product_name": n, "selling_price": r // q, "stock": 40, "sellable_stock": 40, "min_stock": 10,
                "sold_quantity": q, "sold_revenue": r}
               for n, q, r in FAKE_TOP_PRODUCTS if all(w in n.lower() for w in words)]
    if not matches:
        return None
    return {"period_label": period_label(params), "match_count": len(matches), "matches": matches}


async def _low_stock_and_near_expiry(ctx: ToolContext, params: BaseModel) -> ToolResult:
    return {
        "low_stock": [
            {"product_name": "Sữa tươi Vinamilk 180ml", "stock": 6, "min_stock": 24},
            {"product_name": "Trứng gà (vỉ 10)", "stock": 2, "min_stock": 10},
        ],
        "near_expiry": [{"product_name": "Bánh mì sandwich", "quantity": 15, "expiry_date": "2026-10-30"}],
    }


async def _supplier_debt(ctx: ToolContext, params: BaseModel) -> ToolResult:
    return {
        "total_remain": 18_400_000, "overdue_remain": 4_200_000, "overdue_count": 1, "supplier_count": 3,
        "due_within_days": getattr(params, "due_within_days", 7), "due_soon_remain": 6_400_000,
        "debts": [{"receipt_code": "PN000012", "supplier_name": "Công ty CP Thực phẩm An Phát", "remain": 4_200_000,
                   "due_date": "2026-10-20", "days_overdue": 8}],
        "top_suppliers": [
            {"supplier_name": "Công ty TNHH Phân phối Minh Long", "remain": 9_800_000},
            {"supplier_name": "Đại lý nước giải khát Sông Hàn", "remain": 6_400_000},
            {"supplier_name": "Công ty CP Thực phẩm An Phát", "remain": 2_200_000},
        ],
    }


async def _account_balances(ctx: ToolContext, params: BaseModel) -> ToolResult:
    return {
        "total_balance": 27_350_000,
        "accounts": [
            {"account_name": "Tiền mặt tại quầy", "account_type": "CASH", "balance": 5_150_000},
            {"account_name": "Ngân hàng MB", "account_type": "BANK", "balance": 22_200_000},
        ],
    }


async def _pending_invoices(ctx: ToolContext, params: BaseModel) -> ToolResult:
    return {"count": 3, "total_amount": 1_250_000, "oldest_minutes": 42}


async def _current_tax_preview(ctx: ToolContext, params: BaseModel) -> ToolResult:
    return {
        "period_label": "quý 4/2026 (tạm tính)", "is_draft": True, "taxable_revenue": 68_200_000,
        "estimated_tax": 1_023_000,
        "lines": [{"category": "Phân phối, cung cấp hàng hóa (dữ liệu giả)", "rate_percent": 1.5,
                   "taxable_revenue": 68_200_000, "tax": 1_023_000}],
    }


FAKE_TOOL_RUNNERS = {
    "get_today_overview": _today_overview,
    "get_revenue_by_period": _revenue_by_period,
    "compare_revenue_periods": _compare_revenue_periods,
    "get_revenue_breakdown": _revenue_breakdown,
    "get_top_products": _top_products,
    "get_low_stock_and_near_expiry": _low_stock_and_near_expiry,
    "get_inventory_overview": _inventory_overview,
    "get_product_status": _product_status,
    "get_supplier_debt": _supplier_debt,
    "get_account_balances": _account_balances,
    "get_pending_invoices": _pending_invoices,
    "get_current_tax_preview": _current_tax_preview,
}


# ==========================================
# FAKE DOCUMENT STORE
# ==========================================
_FAKE_DOC = ("VB-GIA-01/2026", "Văn bản giả lập về thuế hộ kinh doanh (dữ liệu giả, thay ở R1)", date(2026, 1, 1), None)
_EXPIRED_DOC = ("VB-GIA-02/2020", "Văn bản giả lập đã hết hiệu lực (dữ liệu giả)", date(2020, 1, 1), date(2025, 12, 31))

# (document, Article, Clause, text). Placeholder text: enough keywords to test routing and citations, not real rules.
FAKE_CHUNKS: list[tuple[tuple, str, Optional[str], str]] = [
    (_FAKE_DOC, "Điều 1", None,
     "[Dữ liệu giả] Phạm vi điều chỉnh: quản lý thuế đối với hộ kinh doanh, cá nhân kinh doanh."),
    (_FAKE_DOC, "Điều 3", "Khoản 1",
     "[Dữ liệu giả] Kỳ kê khai thuế của hộ kinh doanh: kê khai theo tháng hoặc kê khai theo quý."),
    (_FAKE_DOC, "Điều 3", "Khoản 2",
     "[Dữ liệu giả] Hạn nộp hồ sơ khai thuế và hạn nộp thuế của hộ kinh doanh theo kỳ kê khai."),
    (_FAKE_DOC, "Điều 4", None,
     "[Dữ liệu giả] Hồ sơ khai thuế của hộ kinh doanh gồm tờ khai và phụ lục bảng kê."),
    (_FAKE_DOC, "Điều 5", None,
     "[Dữ liệu giả] Ngưỡng doanh thu năm không phải nộp thuế giá trị gia tăng và thuế thu nhập cá nhân."),
    (_FAKE_DOC, "Điều 6", None,
     "[Dữ liệu giả] Hộ kinh doanh sử dụng hóa đơn điện tử khởi tạo từ máy tính tiền khi bán hàng."),
    (_FAKE_DOC, "Điều 7", None,
     "[Dữ liệu giả] Tỷ lệ thuế giá trị gia tăng và thuế thu nhập cá nhân tính trên doanh thu theo nhóm ngành."),
    (_EXPIRED_DOC, "Điều 2", None,
     "[Dữ liệu giả, hết hiệu lực] Kỳ kê khai thuế của hộ kinh doanh theo quy định cũ: kê khai theo năm."),
]

_WORD_RE = re.compile(r"\w+", re.UNICODE)
_STOPWORDS = frozenset("là có không thì của và cho theo với được bao nhiêu nào gì hay hoặc tôi mình ạ".split())


def _terms(text: str) -> set[tuple[str, ...]]:
    """Adjacent word pairs: Vietnamese words span several syllables, so single syllables would match "thu nhập" with "nhập khẩu"."""
    words = [w for w in _WORD_RE.findall(text.lower()) if w not in _STOPWORDS and not w.isdigit()]
    if len(words) == 1:
        return {(words[0],)}
    return set(zip(words, words[1:]))


class FakeRetriever:
    """Score = share of the question's word pairs found in the chunk; expired documents are filtered before ranking (US-AI-09)."""

    async def search(self, query: str, *, top_k: int, today: date) -> list[Chunk]:
        q = _terms(query)
        if not q:
            return []
        scored = []
        for i, (doc, article, clause, text) in enumerate(FAKE_CHUNKS):
            number, title, effective_from, effective_to = doc
            if effective_from > today or (effective_to is not None and effective_to < today):
                continue
            score = len(q & _terms(text)) / len(q)
            if score > 0:
                scored.append(Chunk(f"fake-{i}", number, title, article, clause, effective_from, text, round(score, 4)))
        scored.sort(key=lambda c: c.score, reverse=True)
        return scored[:top_k]


# ==========================================
# FAKE MODEL
# ==========================================
# Like the week-1 lab: keyword rules give fixed results. Known to be wrong for many questions; replaced by a real model in P3.
PERSONAL_HINTS = ("khách ", "nhân viên", "số điện thoại", "sđt", "[sđt]", "địa chỉ", "[email]")
CASUAL_HINTS = ("xin chào", "chào bạn", "hello", "cảm ơn", "cám ơn", "tạm biệt", "bạn là ai",
                "giúp được gì", "làm được gì", "hỏi được gì", "giúp gì", "chủ đề")
PERIOD_HINTS = (
    ("hôm qua", "yesterday"), ("hôm nay", "today"), ("tuần trước", "last_week"), ("tuần này", "this_week"),
    ("tháng trước", "last_month"), ("tháng này", "this_month"), ("năm ngoái", "last_year"), ("năm nay", "this_year"),
)
MONTH_RE = re.compile(r"tháng\s*(\d{1,2})\s*[/-]\s*(\d{4})")
TOOL_HINTS = (  # (phrases, tool); order matters
    (("ế nhất", "bán chậm"), "get_top_products"),
    (("bán chạy", "bán nhiều nhất", "mặt hàng nào bán"), "get_top_products"),
    (("tồn nhiều", "giá trị tồn", "giá trị hàng tồn"), "get_inventory_overview"),
    (("so với", "hơn hay kém", "tăng hay giảm"), "compare_revenue_periods"),
    (("tháng nào", "ngày nào"), "get_revenue_breakdown"),
    (("sắp hết", "tồn kho", "cần nhập", "hết hạn", "cận hạn", "cận date"), "get_low_stock_and_near_expiry"),
    (("nợ nhà cung cấp", "nợ ncc", "công nợ", "còn nợ"), "get_supplier_debt"),
    (("số dư", "quỹ tiền", "tiền mặt", "trong tài khoản"), "get_account_balances"),
    (("chờ thanh toán", "chưa thanh toán", "chưa trả tiền"), "get_pending_invoices"),
    (("thuế tạm tính", "nộp bao nhiêu thuế", "thuế phải nộp kỳ này", "thuế kỳ này", "thuế tháng này", "thuế quý này"),
     "get_current_tax_preview"),
    (("doanh thu", "doanh số", "bán được", "tiền bán"), "get_revenue_by_period"),
)
DOC_HINTS = ("quy định", "kê khai", "khai thuế", "thông tư", "nghị định", "luật", "hồ sơ", "hạn nộp", "thuế suất",
             "tỷ lệ thuế", "ngưỡng", "hóa đơn điện tử", "nghĩa vụ", "thuế")


def _find_period(q: str) -> tuple[str, Optional[str]]:
    m = MONTH_RE.search(q)
    if m and 1 <= int(m.group(1)) <= 12:
        return "month", f"{m.group(2)}-{int(m.group(1)):02d}"
    return next((code for phrase, code in PERIOD_HINTS if phrase in q), ""), None


def _vnd(amount: int) -> str:
    return f"{amount:,}".replace(",", ".") + "đ"


def _render(tool: str, r: dict[str, Any]) -> str:
    if tool in ("get_today_overview", "get_revenue_by_period"):
        return f"Doanh thu {r['period_label']}: {_vnd(r['revenue'])} từ {r['invoice_count']} hóa đơn."
    if tool == "compare_revenue_periods":
        return (f"Doanh thu {r['current']['period_label']}: {_vnd(r['current']['revenue'])}, "
                f"{r['previous']['period_label']}: {_vnd(r['previous']['revenue'])}, "
                f"chênh {_vnd(r['revenue_change'])} ({r['revenue_change_percent']}%).")
    if tool == "get_revenue_breakdown":
        return (f"Trong {r['period_label']}, cao nhất là {r['best']['label']} ({_vnd(r['best']['revenue'])}), "
                f"thấp nhất là {r['worst']['label']} ({_vnd(r['worst']['revenue'])}).")
    if tool == "get_top_products":
        items = ", ".join(f"{i['product_name']} ({i['quantity']})" for i in r["items"])
        return f"{'Bán chậm' if r.get('order') == 'bottom' else 'Bán chạy'} {r['period_label']}: {items}."
    if tool == "get_inventory_overview":
        items = ", ".join(f"{i['product_name']} ({i['stock']})" for i in r["items"])
        return f"Tổng giá trị tồn kho {_vnd(r['total_stock_value'])}. Tồn nhiều nhất: {items}."
    if tool == "get_product_status":
        items = ", ".join(f"{m['product_name']} còn {m['stock']}, đã bán {m['sold_quantity']}" for m in r["matches"])
        return f"{items} ({r['period_label']})."
    if tool == "get_low_stock_and_near_expiry":
        low = ", ".join(f"{i['product_name']} còn {i['stock']}" for i in r["low_stock"])
        near = ", ".join(f"{i['product_name']} hết hạn {i['expiry_date']}" for i in r["near_expiry"])
        return f"Hàng sắp hết: {low}. Sắp hết hạn: {near}."
    if tool == "get_supplier_debt":
        return (f"Đang nợ {r['supplier_count']} nhà cung cấp, tổng {_vnd(r['total_remain'])}, "
                f"quá hạn {_vnd(r['overdue_remain'])}.")
    if tool == "get_account_balances":
        accounts = ", ".join(f"{a['account_name']} {_vnd(a['balance'])}" for a in r["accounts"])
        return f"Tổng số dư {_vnd(r['total_balance'])}: {accounts}."
    if tool == "get_pending_invoices":
        return f"Có {r['count']} hóa đơn chờ thanh toán, tổng {_vnd(r['total_amount'])}."
    if tool == "get_current_tax_preview":
        return f"Thuế tạm tính {r['period_label']}: {_vnd(r['estimated_tax'])}."
    return ""


class FakeLLM:
    model = "fake"

    async def plan(self, *, question, history, today):
        usage = LLMUsage("plan", self.model)
        q = question.lower()
        if any(h in q for h in PERSONAL_HINTS):
            return {"route": "personal", "steps": [], "search_query": None}, usage
        period, month = _find_period(q)
        for phrases, tool in TOOL_HINTS:
            if not any(p in q for p in phrases):
                continue
            if tool == "get_revenue_by_period" and period in ("", "today"):
                tool = "get_today_overview"
            args: dict[str, Any] = {}
            if tool in ("get_revenue_by_period", "get_top_products", "compare_revenue_periods"):
                args = {"period": period or "this_month", "month": month}
            if tool == "get_top_products" and ("ế nhất" in q or "bán chậm" in q):
                args["order"] = "bottom"
            if tool == "compare_revenue_periods":
                args["compare_to"] = "previous_period"
            if tool == "get_revenue_breakdown":  # "tháng nào" → months of the year, "ngày nào" → days of the month
                by_month = "tháng nào" in q
                args = {"period": "this_year" if by_month else (period or "this_month"), "month": month,
                        "group_by": "month" if by_month else "day"}
            # "theo quy định nào": figures + regulation in one question
            return {"route": "data", "steps": [{"tool": tool, "args": args}],
                    "search_query": question if "quy định" in q else None}, usage
        if any(h in q for h in DOC_HINTS):
            return {"route": "docs", "steps": [], "search_query": question}, usage
        if any(h in q for h in CASUAL_HINTS):
            return {"route": "casual", "steps": [], "search_query": None}, usage
        return {"route": "out_of_scope", "steps": [], "search_query": None}, usage

    async def answer(self, *, question, history, evidence):
        parts = [_render(e["tool"], e["result"]) for e in evidence if "tool" in e]
        if top := next((e for e in evidence if "n" in e), None):  # cite the best excerpt
            parts.append(f"Theo {top['source']}: {top['text']} [{top['n']}]")
        return " ".join(parts), LLMUsage("answer", self.model)
