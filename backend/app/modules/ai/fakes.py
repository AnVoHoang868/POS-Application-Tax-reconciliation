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

from app.modules.ai.app_guide import APP_GUIDES
from app.modules.ai.llm import LLMUsage
from app.modules.ai.retrieval import Chunk
from app.modules.ai.tools import (
    PERIOD_LABELS, BreakdownParams, PeriodParams, ToolContext, ToolResult, TopProductsParams, period_label,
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


async def _sales_report(ctx: ToolContext, params: PeriodParams) -> ToolResult:
    totals = await _revenue_by_period(ctx, params)
    if totals is None:
        return None
    split = await _revenue_breakdown(ctx, BreakdownParams(**params.model_dump(), group_by="month"))
    top = await _top_products(ctx, TopProductsParams(**params.model_dump(), limit=5, sort_by="revenue"))
    return {**totals, "breakdown": {k: split[k] for k in ("group_by", "rows", "best", "worst", "average_revenue")},
            "top_products": top["items"], "payments_received": {"cash": 21_400_000, "transfer": 46_800_000, "fees": 0}}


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
        "tax_year": 2026, "as_of": "28/10/2026", "through_quarter": 4, "revenue_cumulative": 612_400_000,
        "exempt_threshold": 1_000_000_000, "pct_method_max": 3_000_000_000, "revenue_group": "UP_TO_EXEMPT",
        "pit_method": "REVENUE_PERCENT", "profile_exists": True, "scope_status": "IN_SCOPE", "scope_reason": None,
        "current_quarter": {"quarter": 4, "computed": True, "is_running": True, "tax_incomplete": False,
                            "revenue_period": 68_200_000,
                            "vat_period": 682_000, "pit_period": 341_000, "total_period": 1_023_000,
                            "revenue_cum": 612_400_000, "vat_cum": 6_124_000, "pit_cum": 3_062_000,
                            "total_cum": 9_186_000},
        "einvoice_status": "NOT_REQUIRED", "einvoice_deadline": None, "blocked": False,
        "warnings": ["NEAR_EXEMPT_THRESHOLD (quý 4)"], "unsupported_products": [],
        "year_end_type": "ANNUAL_NOTICE", "annual_notice_deadline": "31/01/2027", "business_start_date": "01/04/2026",
        "started_this_year": True, "months_active": 7,
        "declared_quarters": [{"period": "quý 2/2026", "status": "SUBMITTED", "total_payable": 2_100_000},
                              {"period": "quý 1/2026", "status": "SUBMITTED", "total_payable": 1_800_000}],
        "declared_total_payable": 3_900_000,
    }


async def _tax_declarations(ctx: ToolContext, params: BaseModel) -> ToolResult:
    q3 = {"period": "quý 3/2026", "status": "DRAFT", "due_date": "31/10/2026", "days_to_due": 3,
          "is_overdue": False, "submitted_at": None, "total_payable": 2_450_000}
    return {"tax_year": 2026, "as_of": "28/10/2026", "count": 3, "draft_count": 1, "submitted_count": 2,
            "overdue_count": 0, "next_due": q3, "declarations": [
                q3,
                {"period": "quý 2/2026", "status": "SUBMITTED", "due_date": "31/07/2026", "days_to_due": -89,
                 "is_overdue": False, "submitted_at": "25/07/2026", "total_payable": 2_100_000},
                {"period": "quý 1/2026", "status": "SUBMITTED", "due_date": "30/04/2026", "days_to_due": -181,
                 "is_overdue": False, "submitted_at": "28/04/2026", "total_payable": 1_800_000}]}


async def _einvoice_status(ctx: ToolContext, params: BaseModel) -> ToolResult:
    return {"as_of": "28/10/2026", "registration_status": "ACCEPTED", "setup_status": "CONNECTED",
            "einvoice_status": "REGISTERED", "einvoice_deadline": None, "overdue": False,
            "issuing_since": "01/07/2026", "missing_count": 2, "missing_amount": 530_000, "failed_count": 1,
            "missing": [{"invoice_code": "HD-20261027-0012", "completed_at": "27/10/2026", "payment_amount": 350_000,
                         "reason": "FAILED", "error_message": "Nhà cung cấp từ chối: thiếu mã số thuế người mua"},
                        {"invoice_code": "HD-20261028-0003", "completed_at": "28/10/2026", "payment_amount": 180_000,
                         "reason": "PENDING", "error_message": None}]}


async def _reconciliation_overview(ctx: ToolContext, params: BaseModel) -> ToolResult:
    return {"pending_count": 3, "pending_amount": 1_229_000, "unverified_payment_count": 1,
            "results": [{"result": "MATCHED", "processing_status": "RESOLVED", "count": 41, "total_amount": 38_700_000},
                        {"result": "UNDERPAID", "processing_status": "UNHANDLED", "count": 1, "total_amount": 259_000},
                        {"result": "OVERPAID", "processing_status": "UNHANDLED", "count": 1, "total_amount": 400_000},
                        {"result": "UNMATCHED", "processing_status": "UNHANDLED", "count": 1, "total_amount": 570_000}],
            "accounts": [{"account_name": "Tài khoản MB", "book_balance": 52_340_000, "statement_balance": 52_910_000,
                          "difference": 570_000, "last_imported_at": "27/10/2026"}]}


async def _reconciliation_issues(ctx: ToolContext, params: BaseModel) -> ToolResult:
    if params.kind == "unverified":
        return {"kind": "unverified", "count": 1, "total_amount": 120_000,
                "items": [{"invoice_code": "HD-20261025-0007", "account_name": "Tài khoản MB", "payment_amount": 120_000,
                           "hours_waiting": 70, "confirmed_at": "25/10/2026"}]}
    rows = [{"invoice_code": "HD-20261026-0002", "result": "UNDERPAID", "processing_status": "UNHANDLED",
             "expected_amount": 279_000, "actual_amount": 259_000, "difference_amount": -20_000,
             "discrepancy_reason": None, "transaction_date": "26/10/2026"},
            {"invoice_code": "HD-20261026-0005", "result": "OVERPAID", "processing_status": "UNHANDLED",
             "expected_amount": 379_000, "actual_amount": 400_000, "difference_amount": 21_000,
             "discrepancy_reason": None, "transaction_date": "26/10/2026"},
            {"invoice_code": None, "result": "UNMATCHED", "processing_status": "UNHANDLED", "expected_amount": 0,
             "actual_amount": 570_000, "difference_amount": 570_000, "discrepancy_reason": None,
             "transaction_date": "27/10/2026"}]
    if params.invoice_code:
        rows = [r for r in rows if r["invoice_code"] and params.invoice_code.lower() in r["invoice_code"].lower()]
    elif params.kind != "pending":
        rows = [r for r in rows if r["result"] == params.kind.upper()]
    if not rows:
        return None
    return {"kind": params.kind, "invoice_code": params.invoice_code, "count": len(rows),
            "total_amount": sum(r["actual_amount"] for r in rows), "items": rows[:params.limit]}


async def _app_guide(ctx: ToolContext, params: BaseModel) -> ToolResult:
    return {**APP_GUIDES[params.topic], "current_status": {"pending_count": 3, "pending_amount": 1_229_000}}


FAKE_TOOL_RUNNERS = {
    "get_today_overview": _today_overview,
    "get_revenue_by_period": _revenue_by_period,
    "compare_revenue_periods": _compare_revenue_periods,
    "get_revenue_breakdown": _revenue_breakdown,
    "get_sales_report": _sales_report,
    "get_top_products": _top_products,
    "get_low_stock_and_near_expiry": _low_stock_and_near_expiry,
    "get_inventory_overview": _inventory_overview,
    "get_product_status": _product_status,
    "get_supplier_debt": _supplier_debt,
    "get_account_balances": _account_balances,
    "get_pending_invoices": _pending_invoices,
    "get_current_tax_preview": _current_tax_preview,
    "get_tax_declarations": _tax_declarations,
    "get_einvoice_status": _einvoice_status,
    "get_reconciliation_overview": _reconciliation_overview,
    "get_reconciliation_issues": _reconciliation_issues,
    "get_app_guide": _app_guide,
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
# Requests to change data: the offline model refuses them like the real one is told to (route `action`)
ACTION_HINTS = ("khớp giúp", "giúp tôi khớp", "chốt tờ khai", "nộp tờ khai giúp", "đăng ký hóa đơn điện tử giúp",
                "gửi lại hóa đơn", "xóa giúp", "sửa giúp", "tạo giúp", "hủy giúp", "ghi nhận giúp")
CASUAL_HINTS = ("xin chào", "chào bạn", "hello", "cảm ơn", "cám ơn", "tạm biệt", "bạn là ai",
                "giúp được gì", "làm được gì", "hỏi được gì", "giúp gì", "chủ đề")
PERIOD_HINTS = (
    ("hôm qua", "yesterday"), ("hôm nay", "today"), ("tuần trước", "last_week"), ("tuần này", "this_week"),
    ("tháng trước", "last_month"), ("tháng này", "this_month"), ("năm ngoái", "last_year"), ("năm nay", "this_year"),
)
MONTH_RE = re.compile(r"tháng\s*(\d{1,2})\s*[/-]\s*(\d{4})")
TOOL_HINTS = (  # (phrases, tool); order matters
    (("thống kê doanh thu", "báo cáo doanh thu", "doanh thu chi tiết", "báo cáo bán hàng", "tổng kết"),
     "get_sales_report"),
    # M10 / M11 phrases first: they contain generic words ("số dư", "so với", "khách") used by other hints
    (("tờ khai", "hạn nộp tờ khai"), "get_tax_declarations"),
    (("hóa đơn điện tử",), "get_einvoice_status"),
    (("chuyển thiếu", "thiếu tiền", "chuyển thừa", "thừa tiền", "không khớp", "khớp sao kê chưa", "chưa thấy tiền",
      "chờ xác minh"), "get_reconciliation_issues"),
    (("đối soát", "sao kê"), "get_reconciliation_overview"),
    (("thuế tạm tính", "nộp bao nhiêu thuế", "thuế phải nộp kỳ này", "thuế kỳ này", "thuế tháng này", "thuế quý này",
      "nhóm doanh thu", "mốc 1 tỷ", "ngưỡng", "cảnh báo gì về thuế", "doanh thu tính thuế"),
     "get_current_tax_preview"),
    (("ế nhất", "bán chậm"), "get_top_products"),
    (("bán chạy", "bán nhiều nhất", "mặt hàng nào bán"), "get_top_products"),
    (("tồn nhiều", "giá trị tồn", "giá trị hàng tồn"), "get_inventory_overview"),
    (("so với", "hơn hay kém", "tăng hay giảm"), "compare_revenue_periods"),
    (("tháng nào", "ngày nào"), "get_revenue_breakdown"),
    (("sắp hết", "tồn kho", "cần nhập", "hết hạn", "cận hạn", "cận date"), "get_low_stock_and_near_expiry"),
    (("nợ nhà cung cấp", "nợ ncc", "công nợ", "còn nợ"), "get_supplier_debt"),
    (("số dư", "quỹ tiền", "tiền mặt", "trong tài khoản"), "get_account_balances"),
    (("chờ thanh toán", "chưa thanh toán", "chưa trả tiền"), "get_pending_invoices"),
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
    if tool == "get_sales_report":
        received = r["payments_received"]
        return (f"Báo cáo {r['period_label']}: doanh thu {_vnd(r['revenue'])} từ {r['invoice_count']} hóa đơn, "
                f"cao nhất {r['breakdown']['best']['label']}; tiền mặt {_vnd(received['cash'])}, "
                f"chuyển khoản {_vnd(received['transfer'])}.")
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
        q = r["current_quarter"]
        return (f"Thuế tạm tính quý {q['quarter']}/{r['tax_year']}: {_vnd(q['total_period'])}; doanh thu lũy kế "
                f"{_vnd(r['revenue_cumulative'])}, nhóm {r['revenue_group']}.")
    if tool == "get_tax_declarations":
        nxt = r["next_due"]
        return (f"Có {r['count']} tờ khai, {r['submitted_count']} đã nộp, {r['overdue_count']} quá hạn"
                + (f"; gần nhất {nxt['period']} hạn {nxt['due_date']} (còn {nxt['days_to_due']} ngày)." if nxt else "."))
    if tool == "get_einvoice_status":
        return (f"Hóa đơn điện tử: đăng ký {r['registration_status']}, {r['missing_count']} hóa đơn chưa xuất "
                f"({_vnd(r['missing_amount'])}), {r['failed_count']} gửi lỗi.")
    if tool == "get_reconciliation_overview":
        return f"Đối soát: {r['pending_count']} khoản chờ xử lý, tổng {_vnd(r['pending_amount'])}."
    if tool == "get_reconciliation_issues":
        items = "; ".join(f"{i.get('invoice_code') or 'không rõ hóa đơn'} {_vnd(i.get('actual_amount') or i.get('payment_amount'))}"
                          for i in r["items"])
        return f"{r['count']} khoản ({r['kind']}): {items}."
    return ""


FAKE_LABEL = "[Mô hình giả lập, không phải AI thật] "  # so a fake answer is never mistaken for a real one


class FakeLLM:
    model = "fake"

    async def plan(self, *, question, history, today):
        usage = LLMUsage("plan", self.model)
        q = question.lower()
        if any(h in q for h in ACTION_HINTS):
            return {"route": "action", "steps": [], "search_query": None}, usage
        # "khách chuyển thiếu" is about a bank line, not a person; only the person hints outside those phrases count
        if any(h in q for h in PERSONAL_HINTS) and not any(p in q for p in TOOL_HINTS[3][0]):
            return {"route": "personal", "steps": [], "search_query": None}, usage
        period, month = _find_period(q)
        for phrases, tool in TOOL_HINTS:
            if not any(p in q for p in phrases):
                continue
            if tool == "get_revenue_by_period" and period in ("", "today"):
                tool = "get_today_overview"
            args: dict[str, Any] = {}
            if tool in ("get_current_tax_preview", "get_tax_declarations") and (year := re.search(r"\b20\d\d\b", q)):
                args = {"tax_year": int(year.group(0))}
            if tool == "get_reconciliation_issues":
                kind = next((k for k, words in (("underpaid", ("thiếu",)), ("overpaid", ("thừa",)),
                                                ("unmatched", ("không khớp",)),
                                                ("unverified", ("chưa thấy tiền", "chờ xác minh")))
                             if any(w in q for w in words)), "pending")
                code = re.search(r"\bhd[-\w]*\d[\w-]*", q)
                args = {"kind": kind, "invoice_code": code.group(0).upper() if code else None}
            if tool in ("get_revenue_by_period", "get_top_products", "compare_revenue_periods", "get_sales_report"):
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
        return FAKE_LABEL + " ".join(parts), LLMUsage("answer", self.model)
