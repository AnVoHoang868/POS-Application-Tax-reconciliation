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


def _enqueue(db: AsyncSession, einvoice_id: uuid.UUID, store_id: uuid.UUID, operation: OutboxOperation, payload: dict,
             now: datetime) -> None:
    db.add(EinvoiceOutbox(id=new_uuid7(), store_id=store_id, einvoice_id=einvoice_id, operation=operation.value,
                          payload=payload, state=OutboxState.PENDING.value, attempt=0, next_attempt_at=now))


async def _insert_einvoice(db: AsyncSession, values: dict, conflict_index: str, where: str) -> bool:
    """True when the row was inserted (False: another scan or server got there first)."""
    stmt = (pg_insert(InvoiceEinvoice).values(**values)
            .on_conflict_do_nothing(index_elements=[conflict_index], index_where=text(where))
            .returning(InvoiceEinvoice.id))
    return (await db.execute(stmt)).scalar_one_or_none() is not None


async def _scan_originals(db: AsyncSession, store_id: uuid.UUID, registered_at: datetime, now: datetime,
                          batch: int, provider_code: str) -> int:
    created = 0
    for invoice_id in await source.find_sale_ids_to_issue(db, store_id, registered_at, batch):
        try:
            prepared = await documents.prepare_sale(db, store_id, invoice_id)
        except documents.PayloadInvariantError:
            # One inconsistent invoice must not block the store: it stays out of the queue and shows up as missing.
            logger.exception("Hóa đơn %s không dựng được chứng từ điện tử (tổng không khớp)", invoice_id)
            continue
        einvoice_id = new_uuid7()
        inserted = await _insert_einvoice(db, {
            "id": einvoice_id, "store_id": store_id, "invoice_id": invoice_id, "kind": EinvoiceKind.ORIGINAL.value,
            "status": EinvoiceStatus.PENDING.value, "amount_total": prepared.amount_total,
            "vat_reduction_noted": prepared.vat_reduction_noted, "provider_code": provider_code}, "invoice_id", f"kind = '{EinvoiceKind.ORIGINAL.value}'")
        if inserted:
            _enqueue(db, einvoice_id, store_id, OutboxOperation.ISSUE, prepared.payload, now)
            created += 1
    return created


async def _scan_adjustments(db: AsyncSession, store_id: uuid.UUID, registered_at: datetime, now: datetime,
                            batch: int, provider_code: str) -> int:
    created = 0
    for return_id, original_id in await source.find_returns_to_adjust(db, store_id, registered_at, batch):
        try:
            prepared = await documents.prepare_adjustment(db, store_id, return_id)
        except documents.PayloadInvariantError:
            logger.exception("Phiếu trả %s không dựng được chứng từ điện tử", return_id)
            continue
        original_invoice_id = await db.scalar(select(InvoiceEinvoice.invoice_id).where(
            InvoiceEinvoice.id == original_id, InvoiceEinvoice.store_id == store_id))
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
    return created


async def scan_once(
    session_factory: async_sessionmaker[AsyncSession], *, now: datetime, batch_size: int,
    store_id: Optional[uuid.UUID] = None,
) -> ScanResult:
    """One scan pass. `store_id` restricts the pass to one store (tests, manual runs); `now` is injected."""
    async with session_factory() as db:
        stores = await _registered_stores(db, store_id)
    originals = adjustments = 0
    for current, registered_at, provider_code in stores:
        async with session_factory() as db:
            try:
                made_originals = await _scan_originals(db, current, registered_at, now, batch_size, provider_code)
                made_adjustments = await _scan_adjustments(db, current, registered_at, now, batch_size, provider_code)
                await db.commit()
                originals += made_originals
                adjustments += made_adjustments
            except Exception:  # one bad store must not stop the others
                logger.exception("Quét hóa đơn điện tử thất bại cho cửa hàng %s", current)
                await db.rollback()
    return ScanResult(originals, adjustments)
