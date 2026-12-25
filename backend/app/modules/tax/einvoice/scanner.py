"""Scanner (ADR 9.2, D-07): creates `invoice_einvoices` plus an outbox row for sales and returns of registered stores.

Never called from the POS flow and never does HTTP. One short transaction per store; inserts use
`ON CONFLICT DO NOTHING` on the partial unique indexes, so concurrent scanners (several servers) cannot duplicate.
A store that is not registered (`ACCEPTED`) is skipped: its invoices only show up in `/tax/einvoices/missing`.
"""
from __future__ import annotations

import logging
import uuid
from dataclasses import dataclass
from datetime import datetime
from typing import Optional

from sqlalchemy import func, select, text
from sqlalchemy.dialects.postgresql import insert as pg_insert
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.core.ids import new_uuid7
from app.db.enum import EinvoiceKind, EinvoiceRegistrationStatus, EinvoiceStatus, OutboxOperation, OutboxState
from app.db.models.einvoice import EinvoiceOutbox, EinvoiceProviderConfig, InvoiceEinvoice
from app.modules.tax.collector import einvoice_source as source
from app.modules.tax.einvoice import documents

logger = logging.getLogger(__name__)


@dataclass(frozen=True, slots=True)
class ScanResult:
    originals: int = 0
    adjustments: int = 0
    unbuildable: int = 0     # documents whose data does not add up: recorded as FAILED, never queued


"""lấy các cửa hàng đã đăng ký và mốc bắt đầu xuất hóa đơn"""
async def _registered_stores(
    db: AsyncSession, only_store: Optional[uuid.UUID],
) -> list[tuple[uuid.UUID, datetime, str]]:
    """(store, lower bound of the documents to issue, provider code). The bound is max(registered_at, issuing_since)
    (ADR-M11-0002 5.4): sales between the tax approval and the day the store was connected are NOT issued late in bulk; they
    stay in `/missing` for the household to deal with. Rows without `issuing_since` (older rows) use `registered_at`."""
    stmt = select(EinvoiceProviderConfig.store_id,
                  func.greatest(EinvoiceProviderConfig.registered_at,
                                func.coalesce(EinvoiceProviderConfig.issuing_since, EinvoiceProviderConfig.registered_at)),
                  EinvoiceProviderConfig.provider_code).where(
        EinvoiceProviderConfig.registration_status == EinvoiceRegistrationStatus.ACCEPTED.value,
        EinvoiceProviderConfig.registered_tax_code.is_not(None))
    if only_store is not None:
        stmt = stmt.where(EinvoiceProviderConfig.store_id == only_store)
    return [(s, r, p) for s, r, p in (await db.execute(stmt.order_by(EinvoiceProviderConfig.store_id))).all()]


"""thêm một dòng PENDING vào hàng đợi"""
def _enqueue(db: AsyncSession, einvoice_id: uuid.UUID, store_id: uuid.UUID, operation: OutboxOperation, payload: dict,
             now: datetime) -> None:
    db.add(EinvoiceOutbox(id=new_uuid7(), store_id=store_id, einvoice_id=einvoice_id, operation=operation.value,
                          payload=payload, state=OutboxState.PENDING.value, attempt=0, next_attempt_at=now))


"""ghi hóa đơn mới, đã có rồi thì bỏ qua"""
async def _insert_einvoice(db: AsyncSession, values: dict, conflict_index: str, where: str) -> bool:
    """True when the row was inserted (False: another scan or server got there first)."""
    stmt = (pg_insert(InvoiceEinvoice).values(**values)
            .on_conflict_do_nothing(index_elements=[conflict_index], index_where=text(where))
            .returning(InvoiceEinvoice.id))
    return (await db.execute(stmt)).scalar_one_or_none() is not None


"""ghi hóa đơn FAILED khi không dựng được nội dung"""
async def _record_unbuildable(
    db: AsyncSession, store_id: uuid.UUID, provider_code: str, now: datetime, error: documents.PayloadInvariantError, *,
    kind: EinvoiceKind, invoice_id: uuid.UUID, amount: int, return_id: Optional[uuid.UUID] = None,
    original_id: Optional[uuid.UUID] = None,
) -> None:
    """A document whose lines, discounts and payment do not add up cannot be sent, and the data will not fix itself. It
    is stored as FAILED (`EINVOICE_PAYLOAD_INVALID`, listed under /missing) and NOT queued. Recording it also removes it
    from `find_*_to_*` (they list documents without an e-invoice row): left out, the same rows would head the batch on
    every pass and starve the valid documents behind them. A person fixes the data, then `POST /{id}/retry` rebuilds it."""
    values = {
        "id": new_uuid7(), "store_id": store_id, "invoice_id": invoice_id, "kind": kind.value,
        "status": EinvoiceStatus.FAILED.value, "amount_total": amount, "vat_reduction_noted": False,
        "provider_code": provider_code, "error_code": str(error.code)[:50], "error_message": str(error.message)[:500],
        "first_failed_at": now}
    if kind == EinvoiceKind.ADJUSTMENT:
        values.update(return_order_id=return_id, original_id=original_id)
        await _insert_einvoice(db, values, "return_order_id", f"kind = '{EinvoiceKind.ADJUSTMENT.value}'")
    else:
        await _insert_einvoice(db, values, "invoice_id", f"kind = '{EinvoiceKind.ORIGINAL.value}'")


"""lấy số tiền đơn bán cho dòng lỗi, không đọc được thì 0"""
async def _sale_amount_or_zero(db: AsyncSession, store_id: uuid.UUID, invoice_id: uuid.UUID) -> int:
    """Amount for the FAILED row; 0 when the very data that broke the build cannot be read either."""
    try:
        async with db.begin_nested():
            return (await source.load_sale(db, store_id, invoice_id)).payment_amount
    except Exception:  # noqa: BLE001
        return 0


"""lấy số tiền phiếu trả cho dòng lỗi, không đọc được thì 0"""
async def _return_amount_or_zero(db: AsyncSession, store_id: uuid.UUID, return_id: uuid.UUID) -> int:
    try:
        async with db.begin_nested():
            doc = await source.load_return(db, store_id, return_id)
            return sum(line.amount for line in doc.lines)
    except Exception:  # noqa: BLE001
        return 0


"""quét đơn bán chưa có hóa đơn, tạo hóa đơn và đưa vào hàng đợi"""
async def _scan_originals(db: AsyncSession, store_id: uuid.UUID, registered_at: datetime, now: datetime,
                          batch: int, provider_code: str) -> tuple[int, int]:
    """(queued, unbuildable)."""
    created = failed = 0
    for invoice_id in await source.find_sale_ids_to_issue(db, store_id, registered_at, batch):
        try:
            async with db.begin_nested():  # a failing read of one sale must not roll back the whole store's batch
                prepared = await documents.prepare_sale(db, store_id, invoice_id)
        except Exception as exc:  # noqa: BLE001 - any failure of one sale is recorded, never allowed to starve the rest
            error = exc if isinstance(exc, documents.PayloadInvariantError) else documents.PayloadInvariantError(
                f"Không dựng được chứng từ điện tử ({type(exc).__name__})")
            logger.error("Hóa đơn %s không dựng được chứng từ điện tử (%s), ghi nhận FAILED", invoice_id, type(exc).__name__)
            await _record_unbuildable(db, store_id, provider_code, now, error, kind=EinvoiceKind.ORIGINAL,
                                      invoice_id=invoice_id, amount=await _sale_amount_or_zero(db, store_id, invoice_id))
            failed += 1
            continue
        einvoice_id = new_uuid7()
        inserted = await _insert_einvoice(db, {
            "id": einvoice_id, "store_id": store_id, "invoice_id": invoice_id, "kind": EinvoiceKind.ORIGINAL.value,
            "status": EinvoiceStatus.PENDING.value, "amount_total": prepared.amount_total,
            "vat_reduction_noted": prepared.vat_reduction_noted, "provider_code": provider_code}, "invoice_id", f"kind = '{EinvoiceKind.ORIGINAL.value}'")
        if inserted:
            _enqueue(db, einvoice_id, store_id, OutboxOperation.ISSUE, prepared.payload, now)
            created += 1
    return created, failed


"""quét phiếu trả hàng, tạo hóa đơn điều chỉnh và đưa vào hàng đợi"""
async def _scan_adjustments(db: AsyncSession, store_id: uuid.UUID, registered_at: datetime, now: datetime,
                            batch: int, provider_code: str) -> tuple[int, int]:
    """(queued, unbuildable)."""
    created = failed = 0
    for return_id, original_id in await source.find_returns_to_adjust(
            db, store_id, registered_at, batch, provider_code):
        original_invoice_id = await db.scalar(select(InvoiceEinvoice.invoice_id).where(
            InvoiceEinvoice.id == original_id, InvoiceEinvoice.store_id == store_id))
        try:
            async with db.begin_nested():
                prepared = await documents.prepare_adjustment(db, store_id, return_id)
        except Exception as exc:  # noqa: BLE001 - see _scan_originals
            error = exc if isinstance(exc, documents.PayloadInvariantError) else documents.PayloadInvariantError(
                f"Không dựng được chứng từ điện tử ({type(exc).__name__})")
            logger.error("Phiếu trả %s không dựng được chứng từ điện tử (%s), ghi nhận FAILED", return_id, type(exc).__name__)
            await _record_unbuildable(db, store_id, provider_code, now, error, kind=EinvoiceKind.ADJUSTMENT,
                                      invoice_id=original_invoice_id,
                                      amount=await _return_amount_or_zero(db, store_id, return_id),
                                      return_id=return_id, original_id=original_id)
            failed += 1
            continue
        einvoice_id = new_uuid7()
        inserted = await _insert_einvoice(db, {
            "id": einvoice_id, "store_id": store_id, "invoice_id": original_invoice_id, "kind": EinvoiceKind.ADJUSTMENT.value,
            "return_order_id": return_id, "original_id": original_id, "status": EinvoiceStatus.PENDING.value,
            "amount_total": prepared.amount_total, "vat_reduction_noted": False,
            "provider_code": provider_code},
            "return_order_id", f"kind = '{EinvoiceKind.ADJUSTMENT.value}'")
        if inserted:
            _enqueue(db, einvoice_id, store_id, OutboxOperation.ADJUST, prepared.payload, now)
            created += 1
    return created, failed


"""chạy một lượt quét cho tất cả cửa hàng"""
async def scan_once(
    session_factory: async_sessionmaker[AsyncSession], *, now: datetime, batch_size: int,
    store_id: Optional[uuid.UUID] = None,
) -> ScanResult:
    """One scan pass. `store_id` restricts the pass to one store (tests, manual runs); `now` is injected."""
    async with session_factory() as db:
        stores = await _registered_stores(db, store_id)
    originals = adjustments = unbuildable = 0
    for current, registered_at, provider_code in stores:
        async with session_factory() as db:
            try:
                made_originals, bad_originals = await _scan_originals(
                    db, current, registered_at, now, batch_size, provider_code)
                made_adjustments, bad_adjustments = await _scan_adjustments(
                    db, current, registered_at, now, batch_size, provider_code)
                await db.commit()
                originals += made_originals
                adjustments += made_adjustments
                unbuildable += bad_originals + bad_adjustments
            except Exception:  # one bad store must not stop the others
                logger.exception("Quét hóa đơn điện tử thất bại cho cửa hàng %s", current)
                await db.rollback()
    return ScanResult(originals, adjustments, unbuildable)
