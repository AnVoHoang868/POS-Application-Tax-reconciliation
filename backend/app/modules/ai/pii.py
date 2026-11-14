"""Anonymize before sending to the external model (BR-AI-04, M13-R3).

- `mask_text`: masks phone numbers, emails, long digit runs (account numbers, CCCD) in question and history.
- `filter_evidence`: evidence sent to the LLM keeps only ALLOWLISTED keys; unknown keys are dropped.

[P2] Still missing: detecting personal names in questions (e.g. "khách Nguyễn Văn A"), and tests on real
data with seeded names and fake phone numbers (acceptance criterion 3). New fields in tool results must be
added to `ALLOWED_KEYS`, otherwise they never reach the LLM.
"""
from __future__ import annotations

import logging
import re
from typing import Any

logger = logging.getLogger("app.ai")

EMAIL_RE = re.compile(r"[\w.+-]+@[\w-]+(?:\.[\w-]+)+")
PHONE_RE = re.compile(r"(?<![\d.,])(?:\+84|84|0)(?:[\s.-]?\d){8,10}(?![\d.,])(?!\s*(?:đ|đồng|vnđ|vnd)\b)",
                      re.IGNORECASE)
# Account/CCCD numbers: 9–19 consecutive digits, except amounts written with a unit (1000000000đ)
LONG_NUMBER_RE = re.compile(r"(?<![\d.,])\d{9,19}(?![\d.,])(?!\s*(?:đ|đồng|vnđ|vnd)\b)", re.IGNORECASE)

ALLOWED_KEYS = frozenset({
    # evidence envelope
    "tool", "args", "result", "n", "source",
    # tool params
    "period", "month", "limit", "date_from", "date_to",
    # tool results (aggregates, product/supplier/account names; no personal names, phones, account numbers)
    "period_label", "revenue", "invoice_count", "gross_profit", "items", "product_name", "quantity",
    "low_stock", "stock", "min_stock", "near_expiry", "expiry_date",
    "total_remain", "overdue_remain", "supplier_count", "top_suppliers", "supplier_name", "remain",
    "accounts", "account_name", "account_type", "balance", "total_balance",
    "count", "total_amount", "oldest_minutes",
    "taxable_revenue", "estimated_tax", "lines", "category", "rate_percent", "tax", "is_draft",
    # document excerpts (public documents)
    "doc_number", "doc_title", "article", "clause", "effective_from", "text", "amended_by",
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
