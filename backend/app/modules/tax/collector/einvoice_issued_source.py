"""ISSUED provider documents of a store in a period, joined to the POS date they belong to (reconciliation, ADR-M11-0002 D-0002-17).

SELECT only, every query filters by `store_id`. Kept apart from `einvoice_source.py` (sales/returns to issue) so the
reconciliation can read what PosTax itself stored when SePay confirmed each document, without a call to the provider.
Like `einvoice_source`, this module is imported directly and is not added to `collector/__init__.py`.
"""
from __future__ import annotations

import uuid
from dataclasses import dataclass
from datetime import datetime
from typing import Optional

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.db.enum import EinvoiceKind, EinvoiceStatus
from app.db.models.einvoice import InvoiceEinvoice
from app.db.models.invoice import Invoice
from app.db.models.return_order import ReturnOrder


@dataclass(frozen=True, slots=True)
class IssuedDocument:
    einvoice_id: uuid.UUID
    invoice_id: uuid.UUID
    kind: str
    pos_code: str                          # invoice code (originals, replacements) or return code (adjustments)
    pos_at: datetime                       # completion time of the sale, or return time of the return
    amount_total: int                      # what PosTax sent (negative for an adjustment)
    provider_total_amount: Optional[int]   # what the provider confirmed (None: it did not say)
    provider_ref: Optional[str]
    issued_at: Optional[datetime]


async def find_issued_documents(
    db: AsyncSession, store_id: uuid.UUID, provider_code: str, start: datetime, end: datetime, limit: int,
) -> tuple[list[IssuedDocument], bool]:
    """(documents, cut): ISSUED documents of `provider_code` whose sale (originals, replacements) or return (adjustments)
    falls in [start, end). At most `limit` of each group; `cut` is True when a group reached `limit`."""
    columns = (InvoiceEinvoice.id, InvoiceEinvoice.invoice_id, InvoiceEinvoice.kind, InvoiceEinvoice.amount_total,
               InvoiceEinvoice.provider_total_amount, InvoiceEinvoice.provider_ref, InvoiceEinvoice.issued_at)
    common = (InvoiceEinvoice.store_id == store_id, InvoiceEinvoice.provider_code == provider_code,
              InvoiceEinvoice.status == EinvoiceStatus.ISSUED.value)
    sales = (select(*columns, Invoice.invoice_code, Invoice.completed_at)
             .join(Invoice, Invoice.id == InvoiceEinvoice.invoice_id)
             .where(*common, Invoice.store_id == store_id,
                    InvoiceEinvoice.kind.in_((EinvoiceKind.ORIGINAL.value, EinvoiceKind.REPLACEMENT.value)),
                    Invoice.completed_at >= start, Invoice.completed_at < end)
             .order_by(Invoice.completed_at, InvoiceEinvoice.id).limit(limit))
    returns = (select(*columns, ReturnOrder.return_code, ReturnOrder.return_time)
               .join(ReturnOrder, ReturnOrder.id == InvoiceEinvoice.return_order_id)
               .where(*common, ReturnOrder.store_id == store_id, InvoiceEinvoice.kind == EinvoiceKind.ADJUSTMENT.value,
                      ReturnOrder.return_time >= start, ReturnOrder.return_time < end)
               .order_by(ReturnOrder.return_time, InvoiceEinvoice.id).limit(limit))
    documents, cut = [], False
    for stmt in (sales, returns):
        rows = (await db.execute(stmt)).all()
        cut = cut or len(rows) >= limit
        for (eid, invoice_id, kind, amount, provider_amount, ref, issued_at, code, pos_at) in rows:
            documents.append(IssuedDocument(eid, invoice_id, kind, code, pos_at, int(amount),
                                            None if provider_amount is None else int(provider_amount), ref, issued_at))
    return documents, cut
