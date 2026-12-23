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
    "period", "month", "quarter", "limit", "date_from", "date_to", "sort_by", "order", "compare_to", "group_by",
    "product_query", "due_within_days",
    # tool results (aggregates, product/supplier/account names; no personal names, phones, account numbers)
    "period_label", "revenue", "invoice_count", "gross_profit", "items", "product_name", "quantity",
    "low_stock", "stock", "min_stock", "near_expiry", "expiry_date",
    "total_remain", "overdue_remain", "supplier_count", "top_suppliers", "supplier_name", "remain",
    "accounts", "account_name", "account_type", "balance", "total_balance",
    "count", "total_amount", "oldest_minutes",
    "average_invoice_value", "active_days", "daily_average_revenue", "is_partial", "refund_amount",
    "return_count", "cancelled_count", "current", "previous", "revenue_change", "revenue_change_percent",
    "daily_average_change_percent", "comparable", "rows", "label", "best", "worst", "average_revenue",
    "total_stock_value", "sku_count", "out_of_stock_count", "stock_value", "expired_stock", "batch_count",
    "match_count", "matches", "selling_price", "overdue_count", "due_soon_remain", "debts", "receipt_code",
    "days_overdue", "is_expired", "days_to_expiry", "expired_quantity", "sellable_stock", "sold_quantity", "sold_revenue",
    "taxable_revenue", "estimated_tax", "lines", "category", "rate_percent", "tax", "is_draft",
    "breakdown", "top_products", "payments_received", "cash", "transfer", "fees",
    # tax status, declarations, e-invoices (M11) and bank reconciliation (M10); never the statement description
    "tax_year", "as_of", "through_quarter", "revenue_cumulative", "exempt_threshold", "pct_method_max",
    "revenue_group", "pit_method", "profile_exists", "scope_status", "scope_reason", "current_quarter", "quarter",
    "computed", "is_running", "tax_incomplete", "revenue_period", "vat_period", "pit_period", "total_period", "revenue_cum", "vat_cum",
    "pit_cum", "total_cum", "einvoice_status", "einvoice_deadline", "blocked", "warnings", "unsupported_products",
    "declarations", "period_type", "period_no", "status", "due_date", "days_to_due", "is_overdue", "submitted_at",
    "total_payable", "next_due", "overdue_count", "draft_count", "submitted_count",
    "year_end_type", "annual_notice_deadline", "current_quarter_due_date", "business_start_date", "started_this_year",
    "months_active",
    "declared_quarters", "declared_total_payable",
    "registration_status", "overdue", "setup_status", "issuing_since", "missing_count", "missing_amount",
    "failed_count", "missing", "completed_at", "reason", "error_message",
    "pending_count", "pending_amount", "unverified_payment_count", "results", "result", "processing_status",
    "book_balance", "statement_balance", "difference", "last_imported_at", "kind", "invoice_code", "expected_amount",
    "actual_amount", "difference_amount", "discrepancy_reason", "transaction_date", "hours_waiting", "confirmed_at",
    "payment_amount", "auto_sync", "enabled", "last_received",
    # app guide: fixed steps written in code, plus counts and status labels of the store
    "topic", "title", "steps", "notes", "current_status", "connection_status", "bank_account_count",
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
