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
from app.db.enum import EinvoiceKind, EinvoiceRegistrationStatus
from app.db.models.einvoice import EinvoiceProviderConfig, InvoiceEinvoice
from app.modules.tax.collector.revenue import collect_revenue_buckets_between
from app.modules.tax.collector import einvoice_issued_source as issued_source
from app.modules.tax.collector import einvoice_source as source
from app.modules.tax.einvoice.codes import EinvoiceError, MismatchReason
from app.modules.tax.einvoice.gateway import build_context
from app.modules.tax.einvoice.queries import registration_bound_of
from app.modules.tax.einvoice.provider import (
    EinvoiceProvider, ProviderAccountBlocked, ProviderContext, ProviderTransient, ProviderUnavailable,
)
from app.modules.tax.engine.periods import check_quarter, quarter_range_utc
from app.services.ledger import vn_date

ITEM_LIMIT = 500
DOCUMENT_LIMIT = 5000
RATE_CALLS = 6                       # provider calls per store per window (per process; a cheap guard, not a quota)
RATE_WINDOW = timedelta(seconds=60)
_recent_calls: dict[uuid.UUID, deque[datetime]] = {}
SWEEP_THRESHOLD = 256                 # tracked stores above which expired entries are removed


"""lỗi: không kết nối được nhà cung cấp"""
def _unavailable(message: str) -> AppError:
    return AppError(EinvoiceError.EINVOICE_PROVIDER_UNAVAILABLE, message, 503)


"""dọn bộ đếm giới hạn đã hết hạn"""
def _sweep_rate_state(now: datetime) -> None:
    """Drop stores whose window has fully expired, so the dict does not grow with every store that ever called."""
    for key in [k for k, calls in _recent_calls.items() if not calls or now - calls[-1] >= RATE_WINDOW]:
        del _recent_calls[key]


"""giới hạn số lần đối soát của mỗi cửa hàng"""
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


"""lấy mã số thuế đã đăng ký"""
async def _registered_code(db: AsyncSession, store_id: uuid.UUID) -> Optional[str]:
    cfg = await db.get(EinvoiceProviderConfig, store_id)
    if cfg is None or cfg.registration_status != EinvoiceRegistrationStatus.ACCEPTED:
        return None
    return cfg.registered_tax_code or None


"""lấy danh sách hóa đơn từ nhà cung cấp"""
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


"""lấy số tiền đã lưu của các hóa đơn theo mã"""
async def _local_amounts(db: AsyncSession, store_id: uuid.UUID, refs: list[str]) -> dict[str, int]:
    if not refs:
        return {}
    rows = await db.execute(select(InvoiceEinvoice.provider_ref, InvoiceEinvoice.amount_total).where(
        InvoiceEinvoice.store_id == store_id, InvoiceEinvoice.provider_ref.in_(refs)))
    return {ref: int(amount) for ref, amount in rows.all()}


"""đổi hóa đơn nhà cung cấp thành các dòng đối soát"""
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


"""lấy hóa đơn lưu trong hệ thống theo khoảng thời gian"""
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


"""đặt dấu số tiền: điều chỉnh tính là số âm"""
def _signed(kind: str, amount: int) -> int:
    """Adjustments count as negative whatever sign the provider reports (Q-S13/Q-S15 are not answered yet)."""
    return -abs(amount) if kind == EinvoiceKind.ADJUSTMENT.value else abs(amount)


"""tổng và chi tiết hóa đơn do PosTax phát hành qua SePay"""
def _sepay_local(docs: list[issued_source.IssuedDocument]) -> tuple[int, list[dict[str, Any]]]:
    """(total, items) of the documents PosTax issued through SePay (D-0002-17: compared with the number stored when SePay
    confirmed each document, not with a list read from SePay). The total is the provider's number when it gave one."""
    total, mismatches, late = 0, [], []
    for doc in docs:
        provider_amount = None if doc.provider_total_amount is None else _signed(doc.kind, doc.provider_total_amount)
        total += provider_amount if provider_amount is not None else _signed(doc.kind, doc.amount_total)
        base = {"einvoice_id": doc.einvoice_id, "invoice_id": doc.invoice_id, "invoice_code": doc.pos_code,
                "provider_ref": doc.provider_ref,
                "pos_amount": doc.amount_total, "provider_amount": provider_amount}
        if provider_amount is not None and abs(provider_amount) != abs(doc.amount_total):
            mismatches.append({"reason": MismatchReason.AMOUNT_MISMATCH, **base})
        if doc.issued_at is not None and vn_date(doc.issued_at) > vn_date(doc.pos_at):
            late.append({"reason": MismatchReason.LATE_ISSUED, **base})
    return total, [*mismatches, *late]


"""tổng và chi tiết hóa đơn lập tay trên web SePay"""
def _manual_items(documents: list[dict[str, Any]], known: dict[str, int]) -> tuple[int, list[dict[str, Any]]]:
    """(total, items) of the hand-made provider documents of the period. One already known to the POS (stored by ref) is
    counted with the local documents, not twice."""
    fresh = [d for d in documents if d["provider_ref"] not in known]
    items = [{"reason": MismatchReason.PROVIDER_ONLY, "invoice_id": None, "invoice_code": None,
              "provider_ref": d["provider_ref"], "pos_amount": None, "provider_amount": d["total_amount"]} for d in fresh]
    return sum(d["total_amount"] for d in fresh), items


"""lấy hóa đơn lập tay từ SePay"""
async def _manual_documents(
    provider: EinvoiceProvider, ctx: ProviderContext, start: datetime, end: datetime,
) -> tuple[list[dict[str, Any]], bool]:
    """(hand-made documents of the period, truncated); 503 when the provider cannot list them."""
    lister = getattr(provider, "list_manual_documents", None)
    if lister is None:
        raise _unavailable("Nhà cung cấp hiện tại không đọc được danh sách hóa đơn của SePay")
    result = await lister(ctx, start, end)
    if isinstance(result, (ProviderTransient, ProviderAccountBlocked)):
        raise _unavailable(result.message)
    return result.documents, result.truncated


"""đối soát doanh thu POS với hóa đơn điện tử theo năm thuế"""
async def reconcile(
    db: AsyncSession, store_id: uuid.UUID, provider: EinvoiceProvider | None, year: int, quarter: int, now: datetime,
) -> dict[str, Any]:
    check_quarter(quarter)
    start, end = quarter_range_utc(year, quarter)
    if provider is None:
        raise _unavailable("Chưa cấu hình nhà cung cấp hóa đơn điện tử")
    cfg = await db.get(EinvoiceProviderConfig, store_id)
    code = await _registered_code(db, store_id)
    sepay = cfg is not None and cfg.provider_code == "SEPAY"
    ctx = build_context(store_id, cfg, now) if sepay else None
    bound = registration_bound_of(cfg)          # read before the rollback expires `cfg`
    await db.rollback()                         # nothing is held while we wait for the provider
    documents, provider_cut = [], False
    if code is not None:
        check_rate(store_id, now)
        if sepay:
            documents, provider_cut = await _manual_documents(provider, ctx, start, end)
        else:
            documents, provider_cut = await _provider_documents(provider, code, start, end)
    await begin_snapshot(db)
    # Only the part of the quarter after the registration is compared: earlier sales never needed an e-invoice.
    from_at = start if bound is None else min(max(start, bound), end)
    buckets = await collect_revenue_buckets_between(db, store_id, from_at, end)
    pos_revenue = int(sum((b.revenue for b in buckets if b.quarter == quarter), Decimal(0)))
    local = await _local_amounts(db, store_id, [d["provider_ref"] for d in documents])
    items = await _local_items(db, store_id, from_at, end)
    if sepay:
        issued, local_cut = await issued_source.find_issued_documents(db, store_id, "SEPAY", start, end, DOCUMENT_LIMIT)
        issued_total, issued_items = _sepay_local(issued)
        manual_total, manual_items = _manual_items(documents, local)
        items += [*issued_items, *manual_items]
        provider_cut = provider_cut or local_cut
        einvoice_total = None if provider_cut or code is None else issued_total + manual_total
    else:
        items += _document_items(documents, local)
        einvoice_total = None if provider_cut or code is None else sum(d["total_amount"] for d in documents)
    # A store that is not registered has no e-invoice total to compare with: "difference = all revenue" would mislead
    # a household under the obligation threshold, so the total and the difference stay null (items are still listed).
    return {"tax_year": year, "quarter": quarter, "period_start": start, "period_end": end,
            "registered_since": from_at if from_at > start else None,
            "pos_revenue": pos_revenue, "einvoice_total": einvoice_total,
            "difference": None if einvoice_total is None else pos_revenue - einvoice_total,
            "truncated": provider_cut or len(items) > ITEM_LIMIT, "item_count": min(len(items), ITEM_LIMIT),
            "items": items[:ITEM_LIMIT]}
