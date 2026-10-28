"""Ẩn danh trước khi gửi mô hình ngoài (BR-AI-04, M13-R3).

- `mask_text`: che số điện thoại, email, dãy số dài (số tài khoản, CCCD) trong câu hỏi và lịch sử.
- `filter_evidence`: bằng chứng gửi LLM chỉ giữ các khóa trong danh sách CHO PHÉP; khóa lạ bị bỏ.

[P2] Còn thiếu: nhận diện họ tên trong câu hỏi (ví dụ "khách Nguyễn Văn A"), và test với dữ liệu thật
có đặt tên, SĐT giả (tiêu chí nghiệm thu số 3). Khi thêm trường mới vào kết quả công cụ phải thêm vào
`ALLOWED_KEYS`, nếu không trường đó sẽ không tới được LLM.
"""
from __future__ import annotations

import logging
import re
from typing import Any

logger = logging.getLogger("app.ai")

EMAIL_RE = re.compile(r"[\w.+-]+@[\w-]+(?:\.[\w-]+)+")
PHONE_RE = re.compile(r"(?<![\d.,])(?:\+84|84|0)(?:[\s.-]?\d){8,10}(?![\d.,])")
# Số tài khoản/CCCD: 9–19 chữ số liền nhau, trừ số tiền viết liền kèm đơn vị (1000000000đ)
LONG_NUMBER_RE = re.compile(r"(?<![\d.,])\d{9,19}(?![\d.,])(?!\s*(?:đ|đồng|vnđ|vnd)\b)", re.IGNORECASE)

ALLOWED_KEYS = frozenset({
    # vỏ bằng chứng
    "tool", "args", "result", "n", "source",
    # tham số công cụ
    "period", "month", "limit", "date_from", "date_to",
    # kết quả công cụ (số liệu tổng hợp, tên sản phẩm/nhà cung cấp/tài khoản; không tên người, SĐT, số tài khoản)
    "period_label", "revenue", "invoice_count", "gross_profit", "items", "product_name", "quantity",
    "low_stock", "stock", "min_stock", "near_expiry", "expiry_date",
    "total_remain", "overdue_remain", "supplier_count", "top_suppliers", "supplier_name", "remain",
    "accounts", "account_name", "account_type", "balance", "total_balance",
    "count", "total_amount", "oldest_minutes",
    "taxable_revenue", "estimated_tax", "lines", "category", "rate_percent", "tax", "is_draft",
    # đoạn trích văn bản (tài liệu công khai)
    "doc_number", "doc_title", "article", "clause", "effective_from", "text",
})


def mask_text(text: str) -> str:
    text = EMAIL_RE.sub("[email]", text)
    text = PHONE_RE.sub("[sđt]", text)
    return LONG_NUMBER_RE.sub("[số]", text)


def _clean(value: Any, dropped: set[str]) -> Any:
    if isinstance(value, dict):
        out = {}
        for k, v in value.items():
            if k in ALLOWED_KEYS:
                out[k] = _clean(v, dropped)
            else:
                dropped.add(k)
        return out
    if isinstance(value, list):
        return [_clean(v, dropped) for v in value]
    if isinstance(value, str):
        return mask_text(value)
    return value


def filter_evidence(evidence: list[dict[str, Any]]) -> list[dict[str, Any]]:
    dropped: set[str] = set()
    cleaned = [_clean(e, dropped) for e in evidence]
    if dropped:
        logger.warning("ai.pii dropped evidence keys not in allowlist: %s", sorted(dropped))
    return cleaned
