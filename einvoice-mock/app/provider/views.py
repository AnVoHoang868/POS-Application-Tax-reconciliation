"""JSON views of invoices. Every record carries the "MÔ PHỎNG" label (no legal value)."""
from __future__ import annotations

from ..models import Invoice

LABEL = "MÔ PHỎNG"
LEGAL_NOTICE = "Hóa đơn mô phỏng, không có giá trị pháp lý"


def issue_view(inv: Invoice) -> dict:
    """Response of write calls (spec ADR 9.6)."""
    return {"provider_ref": inv.provider_ref, "status": inv.status, "series": inv.series, "number": inv.number,
            "tax_authority_code": inv.tax_authority_code, "issued_at": inv.issued_at, "label": LABEL}


def full_view(inv: Invoice) -> dict:
    return {**issue_view(inv), "kind": inv.kind, "store_tax_code": inv.store_tax_code,
            "original_ref": inv.original_ref, "sold_at": inv.sold_at, "received_at": inv.received_at,
            "total_amount": inv.total_amount, "late_reason": inv.late_reason, "notices": inv.notices,
            "pos_invoice_id": inv.payload.get("pos_invoice_id"),
            "pos_invoice_code": inv.payload.get("pos_invoice_code"),
            "reference_note": inv.payload.get("reference_note"), "legal_notice": LEGAL_NOTICE}
