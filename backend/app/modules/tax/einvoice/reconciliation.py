"""POS revenue vs provider totals for one quarter (spec 8 rule 5, ADR 7.3). Read-only; calls the provider list API.

`pos_revenue` is the net revenue of the quarter (sales by completion date minus returns by return date, as in the tax
engine). `einvoice_total` is the sum of the provider's documents sold in the quarter that carry an authority code:
originals and replacements as positive, adjustments as negative, replaced originals excluded.
The listed items explain the difference: sales/returns without an ISSUED document, provider documents unknown to the POS,
and amount mismatches on the same reference.

Order of work: read the registered tax code, END the transaction, call the provider (no transaction is held across
HTTP), then open the read snapshot for the local queries. The provider is asked with the REGISTERED tax code only
(`einvoice_provider_configs.registered_tax_code`); a store that is not registered has no provider documents.
Limits: the provider list is cut at `DOCUMENT_LIMIT` and the items at `ITEM_LIMIT`. A cut provider list makes the
totals unknowable, so `einvoice_total` and `difference` are then None; a cut item list keeps exact totals.
"""
from __future__ import annotations

import uuid
from collections import deque
from datetime import datetime, timedelta
from decimal import Decimal
from typing import Any, Optional

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.db_snapshot import begin_snapshot
from app.core.errors import AppError
from app.db.enum import EinvoiceRegistrationStatus
from app.db.models.einvoice import EinvoiceProviderConfig, InvoiceEinvoice
from app.modules.tax.collector import collect_revenue_buckets
from app.modules.tax.collector import einvoice_source as source
from app.modules.tax.einvoice.codes import EinvoiceError, MismatchReason
from app.modules.tax.einvoice.provider import EinvoiceProvider, ProviderUnavailable
from app.modules.tax.engine.periods import check_quarter, quarter_range_utc

ITEM_LIMIT = 500
DOCUMENT_LIMIT = 5000
RATE_CALLS = 6                       # provider calls per store per window (per process; a cheap guard, not a quota)
RATE_WINDOW = timedelta(seconds=60)
_recent_calls: dict[uuid.UUID, deque[datetime]] = {}
SWEEP_THRESHOLD = 256                 # tracked stores above which expired entries are removed


def _unavailable(message: str) -> AppError:
    return AppError(EinvoiceError.EINVOICE_PROVIDER_UNAVAILABLE, message, 503)


def _sweep_rate_state(now: datetime) -> None:
    """Drop stores whose window has fully expired, so the dict does not grow with every store that ever called."""
    for key in [k for k, calls in _recent_calls.items() if not calls or now - calls[-1] >= RATE_WINDOW]:
        del _recent_calls[key]


def check_rate(store_id: uuid.UUID, now: datetime) -> None:
    """429 RATE_LIMITED when the store already triggered `RATE_CALLS` provider listings in the last window."""
    if len(_recent_calls) > SWEEP_THRESHOLD:
        _sweep_rate_state(now)
    calls = _recent_calls.setdefault(store_id, deque())
    while calls and now - calls[0] >= RATE_WINDOW:
        calls.popleft()
    if len(calls) >= RATE_CALLS:
        raise AppError("RATE_LIMITED", "Đối chiếu hóa đơn điện tử quá thường xuyên, thử lại sau ít phút", 429)
    calls.append(now)


async def _registered_code(db: AsyncSession, store_id: uuid.UUID) -> Optional[str]:
    cfg = await db.get(EinvoiceProviderConfig, store_id)
    if cfg is None or cfg.registration_status != EinvoiceRegistrationStatus.ACCEPTED:
        return None
    return cfg.registered_tax_code or None


async def _provider_documents(
    provider: EinvoiceProvider, tax_code: str, start: datetime, end: datetime,
) -> tuple[list[dict[str, Any]], bool]:
    """(well-formed documents, truncated)."""
    try:
        raw = await provider.list_issued(tax_code, start, end, DOCUMENT_LIMIT)
    except ProviderUnavailable:
        raise _unavailable("Không kết nối được nhà cung cấp hóa đơn điện tử") from None
    documents = []
    for doc in raw:
        total = doc.get("total_amount") if isinstance(doc, dict) else None
        if (not isinstance(doc, dict) or not isinstance(doc.get("provider_ref"), str) or isinstance(total, bool)
                or not isinstance(total, int)):
            raise _unavailable("Nhà cung cấp trả danh sách hóa đơn sai định dạng")
        documents.append(doc)
    return documents, len(raw) >= DOCUMENT_LIMIT


async def _local_amounts(db: AsyncSession, store_id: uuid.UUID, refs: list[str]) -> dict[str, int]:
    if not refs:
        return {}
    rows = await db.execute(select(InvoiceEinvoice.provider_ref, InvoiceEinvoice.amount_total).where(
        InvoiceEinvoice.store_id == store_id, InvoiceEinvoice.provider_ref.in_(refs)))
    return {ref: int(amount) for ref, amount in rows.all()}


def _document_items(documents: list[dict[str, Any]], local: dict[str, int]) -> list[dict[str, Any]]:
    items = []
    for doc in documents:
        ref, amount = doc["provider_ref"], doc["total_amount"]
        known = local.get(ref)
        if known is not None and known == amount:
            continue
        items.append({"reason": MismatchReason.PROVIDER_ONLY if known is None else MismatchReason.AMOUNT_MISMATCH,
                      "invoice_id": None, "invoice_code": doc.get("pos_invoice_code"), "provider_ref": ref,
                      "pos_amount": known, "provider_amount": amount})
    return items


async def _local_items(db: AsyncSession, store_id: uuid.UUID, start: datetime, end: datetime) -> list[dict[str, Any]]:
    items = []
    for sale in await source.find_missing_sales(db, store_id, start, end, ITEM_LIMIT + 1):
        items.append({"reason": MismatchReason.NOT_ISSUED, "invoice_id": sale.invoice_id,
                      "invoice_code": sale.invoice_code, "provider_ref": None, "pos_amount": sale.payment_amount,
                      "provider_amount": None})
    for ret in await source.find_unadjusted_returns(db, store_id, start, end, ITEM_LIMIT + 1):
        items.append({"reason": MismatchReason.ADJUSTMENT_NOT_ISSUED, "invoice_id": ret.invoice_id,
                      "invoice_code": ret.return_code, "provider_ref": None, "pos_amount": -ret.amount,
                      "provider_amount": None})
    return items


async def reconcile(
    db: AsyncSession, store_id: uuid.UUID, provider: EinvoiceProvider | None, year: int, quarter: int, now: datetime,
) -> dict[str, Any]:
    check_quarter(quarter)
    start, end = quarter_range_utc(year, quarter)
    if provider is None:
        raise _unavailable("Chưa cấu hình nhà cung cấp hóa đơn điện tử")
    code = await _registered_code(db, store_id)
    await db.rollback()                         # nothing is held while we wait for the provider
    documents, provider_cut = [], False
    if code is not None:
        check_rate(store_id, now)
        documents, provider_cut = await _provider_documents(provider, code, start, end)
    await begin_snapshot(db)
    buckets = await collect_revenue_buckets(db, store_id, year, quarter)
    pos_revenue = int(sum((b.revenue for b in buckets if b.quarter == quarter), Decimal(0)))
    local = await _local_amounts(db, store_id, [d["provider_ref"] for d in documents])
    items = [*await _local_items(db, store_id, start, end), *_document_items(documents, local)]
    einvoice_total = None if provider_cut else sum(d["total_amount"] for d in documents)
    return {"tax_year": year, "quarter": quarter, "period_start": start, "period_end": end,
            "pos_revenue": pos_revenue, "einvoice_total": einvoice_total,
            "difference": None if einvoice_total is None else pos_revenue - einvoice_total,
            "truncated": provider_cut or len(items) > ITEM_LIMIT, "item_count": min(len(items), ITEM_LIMIT),
            "items": items[:ITEM_LIMIT]}
