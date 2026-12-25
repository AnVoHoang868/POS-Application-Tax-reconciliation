"""Read side of the e-invoice slice: list, detail, registration view and `missing` (ADR 7.3). Read-only."""
from __future__ import annotations

import uuid
from datetime import date, datetime, time, timedelta
from typing import Any, Optional

from sqlalchemy import and_, exists, select, tuple_
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.orm import aliased

from app.core.config import settings
from app.core.errors import AppError, not_found
from app.core.pagination import decode_time_id_cursor, encode_time_id_cursor
from app.db.enum import EinvoiceKind, EinvoiceRegistrationStatus, EinvoiceStatus
from app.db.models.einvoice import EinvoiceOutbox, EinvoiceProviderConfig, InvoiceEinvoice
from app.modules.tax.collector import einvoice_source as source
from app.modules.tax.einvoice import secrets
from app.modules.tax.einvoice.factory import sepay_uses_sandbox
from app.modules.tax.einvoice.taxcode_check import MISMATCH_MESSAGE, MISMATCH_REASON
from app.modules.tax.einvoice.setup import setup_status
from app.modules.tax.einvoice.codes import (
    ALERT_ATTEMPTS, ALERT_PENDING, OUTCOME_UNKNOWN, VISIBLE_STATES, EinvoiceWarning, MissingReason,
)
from app.modules.tax.engine.compute import compute
from app.modules.tax.engine.periods import VN_TZ
from app.modules.tax.service.codes import EinvoiceObligation
from app.modules.tax.service.inputs import load_context
from app.modules.tax.service.obligations import Obligation, obligation_of
from app.services.ledger import vn_date
from app.services.tax_code import is_registered

MISSING_LIMIT = 500


"""kiểm tra hóa đơn có cần cảnh báo chưa phát hành"""
def is_alert(status: str, attempt: Optional[int], created_at: datetime, now: datetime,
             error_code: Optional[str] = None) -> bool:
    """EINVOICE_MISSING alert: still not issued after 10 attempts or 24 h (ADR 9.3), rejected, or with an unknown
    outcome (ADR-M11-0002 3.5: the person must act, so it alerts at once)."""
    if status == EinvoiceStatus.FAILED or (status == EinvoiceStatus.PENDING and error_code == OUTCOME_UNKNOWN):
        return True
    return status == EinvoiceStatus.PENDING and ((attempt or 0) >= ALERT_ATTEMPTS or now - created_at > ALERT_PENDING)


"""đổi khoảng ngày giờ Việt Nam sang UTC"""
def vn_day_range_utc(start: date, end: date) -> tuple[datetime, datetime]:
    """[start 00:00, end+1 00:00) in Vietnam time, as UTC."""
    first = datetime.combine(start, time.min, VN_TZ)
    last = datetime.combine(end + timedelta(days=1), time.min, VN_TZ)
    return first, last


"""xác định cửa hàng năm nay có nghĩa vụ xuất hóa đơn không"""
async def current_obligation(db: AsyncSession, store_id: uuid.UUID, today: date) -> Optional[Obligation]:
    """Obligation of the store for the current year, or None when it cannot be computed (year out of range)."""
    try:
        ctx = await load_context(db, store_id, today.year, today)
        return obligation_of(ctx, compute(ctx.profile, ctx.rules, ctx.inputs), today)
    except AppError:
        return None


"""dữ liệu màn hình đăng ký hóa đơn điện tử"""
async def registration_view(db: AsyncSession, store_id: uuid.UUID, today: date) -> dict[str, Any]:
    cfg = await db.get(EinvoiceProviderConfig, store_id)
    if (cfg is not None and cfg.registration_status == EinvoiceRegistrationStatus.ACCEPTED
            and not is_registered(cfg)):
        cfg = None  # legacy ACCEPTED row without a registered tax code: shown (and treated) as not registered
    seller = await source.load_seller(db, store_id)
    obligation = await current_obligation(db, store_id, today)
    masked = await secrets.masked_client_id(db, store_id)
    sepay = cfg is not None and cfg.provider_code == "SEPAY"
    accepted = cfg is not None and cfg.registration_status == EinvoiceRegistrationStatus.ACCEPTED
    default_provider = "SEPAY" if settings.EINVOICE_PROVIDER.upper() == "SEPAY" else "MOCK"
    return {
        "provider_code": cfg.provider_code if cfg else default_provider,
        "registration_status": cfg.registration_status if cfg else EinvoiceRegistrationStatus.NONE.value,
        "registered_at": cfg.registered_at if cfg else None,
        "registration_ref": cfg.registration_ref if cfg else None,
        "message": MISMATCH_MESSAGE if cfg and cfg.suspended_reason == MISMATCH_REASON else (
            (cfg.config_json or {}).get("last_message") if cfg and cfg.registration_status == EinvoiceRegistrationStatus.REJECTED else None),
        "tax_code_present": bool(seller.tax_code.strip()),
        "einvoice_status": obligation.status if obligation else None,
        "einvoice_deadline": obligation.deadline if obligation else None,
        "overdue": obligation.overdue if obligation else False,
        # ADR-M11-0002 6.1: setup of the provider account (no secret is ever returned, only the masked client id)
        "setup_status": setup_status(cfg, masked is not None),
        "suspended_reason": cfg.suspended_reason if cfg else None,
        "suspended_at": cfg.suspended_at if cfg else None,
        "credentials_saved": masked is not None,
        "client_id_masked": masked,
        "provider_account_id": cfg.provider_account_id if cfg else None,
        "template_code": cfg.template_code if cfg else None,
        "invoice_series": cfg.invoice_series if cfg else None,
        "seller_store_xid": cfg.seller_store_xid if cfg else None,
        # registered_at is 00:00 Vietnam time of the approval day (SePay), so its Vietnam date is that day
        "tax_authority_approved_date": vn_date(cfg.registered_at) if sepay and accepted and cfg.registered_at else None,
        "issuing_since": cfg.issuing_since if cfg else None,
        "setup_url": settings.EINVOICE_SETUP_URL,
        "accounts": [],
    }


"""suy ra lý do một đơn còn thiếu hóa đơn"""
def _missing_reason(e: Optional[InvoiceEinvoice]) -> MissingReason:
    if e is None:
        return MissingReason.NO_EINVOICE
    if e.status == EinvoiceStatus.PENDING and e.error_code == OUTCOME_UNKNOWN:
        return MissingReason.OUTCOME_UNKNOWN
    return MissingReason(e.status)


"""câu truy vấn chung lấy hóa đơn điện tử của cửa hàng"""
def _select_rows(store_id: uuid.UUID):
    outbox = aliased(EinvoiceOutbox)
    adjustment = aliased(InvoiceEinvoice)
    needs = exists().where(and_(adjustment.original_id == InvoiceEinvoice.id, adjustment.kind == EinvoiceKind.ADJUSTMENT.value,
                                adjustment.status.notin_((EinvoiceStatus.ISSUED.value, EinvoiceStatus.CANCELLED.value)))).label("needs_adjustment")
    stmt = (select(InvoiceEinvoice, outbox.attempt, outbox.next_attempt_at, outbox.state, outbox.last_error, needs)
            .outerjoin(outbox, and_(outbox.einvoice_id == InvoiceEinvoice.id, outbox.state.in_(VISIBLE_STATES)))
            .where(InvoiceEinvoice.store_id == store_id))
    return stmt


"""đổi một dòng dữ liệu thành dạng trả về cho app"""
def _view(row, code: Optional[str], now: datetime) -> dict[str, Any]:
    e, attempt, next_at, outbox_state, last_error, needs = row
    return {
        "id": e.id, "invoice_id": e.invoice_id, "invoice_code": code, "kind": e.kind,
        "return_order_id": e.return_order_id, "original_id": e.original_id, "status": e.status,
        "amount_total": int(e.amount_total), "vat_reduction_noted": e.vat_reduction_noted, "series": e.series,
        "number": e.number, "tax_authority_code": e.tax_authority_code, "provider_ref": e.provider_ref,
        "issued_at": e.issued_at, "error_code": e.error_code, "error_message": e.error_message,
        "first_failed_at": e.first_failed_at, "created_at": e.created_at, "attempt": attempt or 0,
        "next_attempt_at": next_at, "outbox_state": outbox_state, "last_error": last_error,
        "needs_adjustment": bool(needs),
        "warning": EinvoiceWarning.EINVOICE_MISSING if is_alert(e.status, attempt, e.created_at, now, e.error_code) else None,
        "provider_code": e.provider_code, "is_simulated": e.provider_code == "MOCK" or (e.provider_code == "SEPAY" and sepay_uses_sandbox()),
        "files_available": (e.status == EinvoiceStatus.ISSUED.value and e.provider_code == "SEPAY"
                            and bool(e.tracking_code or e.provider_ref)),
    }


"""danh sách hóa đơn điện tử, lọc theo trạng thái và loại"""
async def list_einvoices(
    db: AsyncSession, store_id: uuid.UUID, *, status: Optional[str], kind: Optional[str], limit: int,
    cursor: Optional[str], now: datetime,
) -> dict[str, Any]:
    stmt = _select_rows(store_id)
    if status:
        stmt = stmt.where(InvoiceEinvoice.status == status)
    if kind:
        stmt = stmt.where(InvoiceEinvoice.kind == kind)
    after = decode_time_id_cursor(cursor)
    if after is not None:
        stmt = stmt.where(tuple_(InvoiceEinvoice.created_at, InvoiceEinvoice.id) < tuple_(*after))
    rows = (await db.execute(stmt.order_by(InvoiceEinvoice.created_at.desc(), InvoiceEinvoice.id.desc())
                             .limit(limit + 1))).all()
    next_cursor = None
    if len(rows) > limit:
        rows = rows[:limit]
        last = rows[-1][0]
        next_cursor = encode_time_id_cursor(last.created_at, last.id)
    codes = await source.invoice_codes(db, store_id, [r[0].invoice_id for r in rows])
    return {"items": [_view(r, codes.get(r[0].invoice_id), now) for r in rows], "next_cursor": next_cursor}


"""chi tiết một hóa đơn điện tử"""
async def get_einvoice(db: AsyncSession, store_id: uuid.UUID, einvoice_id: uuid.UUID, now: datetime) -> dict[str, Any]:
    row = (await db.execute(_select_rows(store_id).where(InvoiceEinvoice.id == einvoice_id))).one_or_none()
    if row is None:
        raise not_found("Không tìm thấy hóa đơn điện tử.")
    codes = await source.invoice_codes(db, store_id, [row[0].invoice_id])
    history = (await db.scalars(select(EinvoiceOutbox).where(
        EinvoiceOutbox.einvoice_id == einvoice_id, EinvoiceOutbox.store_id == store_id)
        .order_by(EinvoiceOutbox.created_at, EinvoiceOutbox.id))).all()
    buyer = (history[-1].payload or {}).get("buyer") if history else None
    return {**_view(row, codes.get(row[0].invoice_id), now), "buyer": buyer or None, "outbox": [
        {"id": h.id, "operation": h.operation, "state": h.state, "attempt": h.attempt,
         "next_attempt_at": h.next_attempt_at, "last_error": h.last_error, "created_at": h.created_at}
        for h in history]}


"""lấy mốc bắt đầu nghĩa vụ từ cấu hình"""
def registration_bound_of(cfg: Optional[EinvoiceProviderConfig]) -> Optional[datetime]:
    """Instant the e-invoice obligation started for the store (the tax approval, `registered_at`); None when not registered.
    A sale before it never needed an e-invoice. Sales after it but before `issuing_since` still need one and stay listed."""
    if not is_registered(cfg):
        return None
    return cfg.registered_at


"""đọc mốc bắt đầu nghĩa vụ của cửa hàng"""
async def registration_bound(db: AsyncSession, store_id: uuid.UUID) -> Optional[datetime]:
    return registration_bound_of(await db.get(EinvoiceProviderConfig, store_id))


"""danh sách đơn bán chưa có hóa đơn đã phát hành"""
async def list_missing(
    db: AsyncSession, store_id: uuid.UUID, start: date, end: date, today: date, now: datetime,
) -> dict[str, Any]:
    """COMPLETED sales without an ISSUED original e-invoice, only when the store has the obligation (or opted in)."""
    obligation = await current_obligation(db, store_id, today)
    status = obligation.status if obligation else None
    if status == EinvoiceObligation.NOT_REQUIRED:
        return {"einvoice_status": status, "count": 0, "truncated": False, "items": []}
    first, last = vn_day_range_utc(start, end)
    # Sales before the registration are not "missing": no e-invoice was ever due for them, so they are only counted.
    bound = await registration_bound(db, store_id)
    before = 0
    if bound is not None and bound > first:
        cut = min(bound, last)
        before = await source.count_missing_sales(db, store_id, first, cut)
        first = cut
    sales = await source.find_missing_sales(db, store_id, first, last, MISSING_LIMIT + 1)
    truncated = len(sales) > MISSING_LIMIT
    sales = sales[:MISSING_LIMIT]
    local = {}
    if sales:
        rows = await db.execute(
            select(InvoiceEinvoice, EinvoiceOutbox.attempt)
            .outerjoin(EinvoiceOutbox, and_(EinvoiceOutbox.einvoice_id == InvoiceEinvoice.id,
                                            EinvoiceOutbox.state.in_(VISIBLE_STATES)))
            .where(InvoiceEinvoice.store_id == store_id, InvoiceEinvoice.kind == EinvoiceKind.ORIGINAL.value,
                   InvoiceEinvoice.invoice_id.in_([s.invoice_id for s in sales])))
        local = {e.invoice_id: (e, attempt) for e, attempt in rows.all()}
    items = []
    for sale in sales:
        e, attempt = local.get(sale.invoice_id, (None, None))
        items.append({
            "invoice_id": sale.invoice_id, "invoice_code": sale.invoice_code, "completed_at": sale.completed_at,
            "payment_amount": sale.payment_amount, "einvoice_id": e.id if e else None,
            "reason": _missing_reason(e),
            "error_message": e.error_message if e else None, "attempt": attempt or 0,
            "warning": EinvoiceWarning.EINVOICE_MISSING,
        })
    return {"einvoice_status": status, "count": len(items), "truncated": truncated, "items": items,
            "before_registration_count": before, "registered_since": bound if before else None}
