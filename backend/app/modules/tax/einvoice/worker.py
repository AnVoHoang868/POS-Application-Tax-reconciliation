"""Outbox worker (ADR 9.3, D-08). `*_once` functions take `now` so tests drive them directly, without the loop.

Sending is two short transactions around an HTTP call that runs OUTSIDE any transaction:
  1. claim: `FOR UPDATE SKIP LOCKED`, mark SENDING, `locked_until`, `attempt += 1`, commit;
  2. settle: lock the e-invoice, then its outbox row (lock order of ADR 8), write the outcome, commit.
A crash between 1 and 2 leaves a SENDING row that becomes due again after `locked_until`; the provider receives the same
Idempotency-Key (= outbox id), so a timeout followed by a resend never produces a second invoice.
Jobs of one batch are sent one after another, so the lock of the n-th job also covers the n jobs sent before it.
The claim is fair between stores: at most `PER_STORE_LIMIT` rows per store, interleaved store by store.
Transient failures are retried forever (never DEAD). The worker does not check the store subscription: invoices are an
obligation from sales made before expiry.
"""
from __future__ import annotations

import asyncio
import logging
import math
import random
import time
import uuid
from dataclasses import dataclass
from datetime import datetime, timedelta
from typing import Optional

from sqlalchemy import func, or_, select
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.db.enum import EinvoiceKind, EinvoiceStatus, OutboxOperation, OutboxState
from app.db.models.einvoice import EinvoiceOutbox, InvoiceEinvoice
from app.modules.tax.einvoice import scanner
from app.modules.tax.einvoice.backoff import retry_delay
from app.modules.tax.einvoice.codes import ALERT_ATTEMPTS, LIVE_STATES
from app.modules.tax.einvoice.http_provider import WRITE_TIMEOUT_SECONDS
from app.modules.tax.einvoice.provider import (
    EinvoiceProvider, ProviderOk, ProviderRejected, ProviderResult, ProviderTransient,
)
from app.core.config import settings
from app.services.ledger import utcnow

logger = logging.getLogger(__name__)

LOCK_SECONDS = 120
DEFER_SECONDS = 60
SYNC_AFTER_SECONDS = 60
SYNC_LIMIT = 50
# Worst case of one provider call = connect + pool wait (both `connect`) + write + read timeouts: how long each job ahead
# of us may take.
SEND_BUDGET_SECONDS = math.ceil(2 * settings.EINVOICE_CONNECT_TIMEOUT_SECONDS + WRITE_TIMEOUT_SECONDS
                                + settings.EINVOICE_READ_TIMEOUT_SECONDS)
PER_STORE_LIMIT = 20      # rows of one store per batch (fairness: a backlog of one store cannot starve the others)
WAITING_FOR_ORIGINAL = "Chờ hóa đơn gốc được phát hành"
ORIGINAL_FAILED = "Hóa đơn gốc bị từ chối (FAILED): gửi lại hóa đơn gốc trước"


@dataclass(frozen=True, slots=True)
class DrainResult:
    sent: int = 0
    done: int = 0
    dead: int = 0
    retry: int = 0
    deferred: int = 0


@dataclass(frozen=True, slots=True)
class _Job:
    outbox_id: uuid.UUID
    einvoice_id: uuid.UUID
    operation: str
    payload: dict
    attempt: int
    original_ref: Optional[str]


def _due(now: datetime):
    return (EinvoiceOutbox.state.in_(LIVE_STATES), EinvoiceOutbox.next_attempt_at <= now,
            or_(EinvoiceOutbox.locked_until.is_(None), EinvoiceOutbox.locked_until < now))


async def _fair_ids(db: AsyncSession, now: datetime, batch: int, store_id: Optional[uuid.UUID]) -> list[uuid.UUID]:
    """Ids of due rows, at most `PER_STORE_LIMIT` per store, ordered rank-within-store first (round robin)."""
    rank = func.row_number().over(partition_by=EinvoiceOutbox.store_id,
                                  order_by=(EinvoiceOutbox.next_attempt_at, EinvoiceOutbox.id)).label("rank")
    stmt = select(EinvoiceOutbox.id, EinvoiceOutbox.next_attempt_at, rank).where(*_due(now))
    if store_id is not None:
        stmt = stmt.where(EinvoiceOutbox.store_id == store_id)
    ranked = stmt.subquery()
    cap = batch if store_id is not None else PER_STORE_LIMIT
    rows = await db.execute(select(ranked.c.id).where(ranked.c.rank <= cap)
                            .order_by(ranked.c.rank, ranked.c.next_attempt_at, ranked.c.id).limit(batch))
    return list(rows.scalars())


async def _original_ref(db: AsyncSession, row: EinvoiceOutbox, einvoice: InvoiceEinvoice) -> tuple[Optional[str], str]:
    """(provider_ref the call needs, reason to wait when it is not available)."""
    if row.operation in (OutboxOperation.ADJUST, OutboxOperation.REPLACE):
        original = await db.get(InvoiceEinvoice, einvoice.original_id) if einvoice.original_id else None
        if original is not None and original.status == EinvoiceStatus.ISSUED:
            return original.provider_ref, ""
        failed = original is not None and original.status == EinvoiceStatus.FAILED
        return None, ORIGINAL_FAILED if failed else WAITING_FOR_ORIGINAL
    if row.operation == OutboxOperation.ERROR_NOTICE:
        return einvoice.provider_ref, WAITING_FOR_ORIGINAL
    return None, ""


async def _claim(db: AsyncSession, now: datetime, batch: int, store_id: Optional[uuid.UUID]) -> tuple[list[_Job], int]:
    ids = await _fair_ids(db, now, batch, store_id)
    rows = list((await db.scalars(select(EinvoiceOutbox).where(EinvoiceOutbox.id.in_(ids), *_due(now))
                                  .with_for_update(skip_locked=True))).all()) if ids else []
    position = {outbox_id: n for n, outbox_id in enumerate(ids)}
    rows.sort(key=lambda row: position[row.id])  # keep the round-robin order chosen by `_fair_ids`
    jobs: list[_Job] = []
    deferred = 0
    for row in rows:
        einvoice = await db.get(InvoiceEinvoice, row.einvoice_id)
        original_ref, wait_reason = await _original_ref(db, row, einvoice)
        if row.operation != OutboxOperation.ISSUE and original_ref is None:
            # The original is not ISSUED yet: wait without counting an attempt (ADR 9.2).
            row.state, row.locked_until, row.last_error = OutboxState.PENDING.value, None, wait_reason
            row.next_attempt_at = now + timedelta(seconds=DEFER_SECONDS)
            deferred += 1
            continue
        lock = LOCK_SECONDS + len(jobs) * SEND_BUDGET_SECONDS
        row.state, row.locked_until, row.attempt = OutboxState.SENDING.value, now + timedelta(seconds=lock), row.attempt + 1
        jobs.append(_Job(row.id, row.einvoice_id, row.operation, dict(row.payload), row.attempt, original_ref))
    await db.commit()
    return jobs, deferred


async def _send(provider: EinvoiceProvider, job: _Job) -> ProviderResult:
    key = job.outbox_id
    try:
        if job.operation == OutboxOperation.ISSUE:
            return await provider.issue(job.payload, key)
        assert job.original_ref is not None
        if job.operation == OutboxOperation.ADJUST:
            return await provider.adjust(job.original_ref, job.payload, key)
        if job.operation == OutboxOperation.REPLACE:
            return await provider.replace(job.original_ref, job.payload, key)
        return await provider.notify_error(job.original_ref, job.payload, key)
    except Exception as exc:  # a provider bug must not stop the loop; the document stays queued
        logger.exception("Provider hóa đơn điện tử lỗi không lường trước")
        return ProviderTransient(f"Lỗi nội bộ khi gọi nhà cung cấp: {type(exc).__name__}")


def apply_issued(einvoice: InvoiceEinvoice, ok: ProviderOk, now: datetime) -> bool:
    """Copy an ISSUED answer onto the row. False (row left PENDING with the reference) when the authority code is
    missing, because `ck_invoice_einvoices_issued` requires it."""
    einvoice.provider_ref = ok.provider_ref
    einvoice.updated_at = now
    if ok.status != "ISSUED" or not ok.tax_authority_code:
        return False
    einvoice.status, einvoice.series, einvoice.number = EinvoiceStatus.ISSUED.value, ok.series, ok.number
    einvoice.tax_authority_code, einvoice.issued_at = ok.tax_authority_code, ok.issued_at or now
    einvoice.error_code = einvoice.error_message = None
    return True


async def _cancel_original(db: AsyncSession, einvoice: InvoiceEinvoice, now: datetime) -> None:
    original = await db.get(InvoiceEinvoice, einvoice.original_id, with_for_update=True)
    original.status, original.updated_at = EinvoiceStatus.CANCELLED.value, now


def _settle_ok(einvoice: InvoiceEinvoice, outbox: EinvoiceOutbox, notice: bool, ok: ProviderOk, now: datetime) -> bool:
    """True when a REPLACEMENT became ISSUED (its original must then be cancelled)."""
    issued = not notice and apply_issued(einvoice, ok, now)
    outbox.state, outbox.last_error = OutboxState.DONE.value, None
    return issued and outbox.operation == OutboxOperation.REPLACE and einvoice.original_id is not None


def _settle_rejected(einvoice: InvoiceEinvoice, outbox: EinvoiceOutbox, notice: bool, result: ProviderRejected,
                     now: datetime) -> None:
    if not notice and einvoice.status == EinvoiceStatus.PENDING:
        einvoice.status, einvoice.error_code = EinvoiceStatus.FAILED.value, result.code[:50]
        einvoice.error_message, einvoice.updated_at = result.message, now
        einvoice.first_failed_at = einvoice.first_failed_at or now
    outbox.state, outbox.last_error = OutboxState.DEAD.value, f"{result.code}: {result.message}"


def _settle_transient(einvoice: InvoiceEinvoice, outbox: EinvoiceOutbox, notice: bool, result: ProviderTransient,
                      attempt: int, now: datetime, rng: random.Random) -> None:
    if not notice and einvoice.status == EinvoiceStatus.PENDING:
        einvoice.error_message, einvoice.updated_at = result.message, now
        einvoice.first_failed_at = einvoice.first_failed_at or now
    outbox.state, outbox.last_error = OutboxState.PENDING.value, result.message
    outbox.next_attempt_at = now + retry_delay(attempt, rng)
    if attempt >= ALERT_ATTEMPTS:
        logger.warning("EINVOICE_MISSING: outbox %s đã thử %d lần", outbox.id, attempt)


async def _settle(
    session_factory: async_sessionmaker[AsyncSession], job: _Job, result: ProviderResult, now: datetime,
    rng: random.Random,
) -> str:
    """Write the outcome. `now` is the moment the answer arrived (the caller adds the real time spent sending)."""
    async with session_factory() as db:
        einvoice = await db.get(InvoiceEinvoice, job.einvoice_id, with_for_update=True)
        outbox = await db.get(EinvoiceOutbox, job.outbox_id, with_for_update=True)
        if outbox is None or outbox.state != OutboxState.SENDING or outbox.attempt != job.attempt:
            await db.rollback()
            return "stale"  # another worker or a retry took over
        notice = job.operation == OutboxOperation.ERROR_NOTICE  # acts on an ISSUED row: never change its state
        outbox.locked_until = None
        if isinstance(result, ProviderOk):
            outcome = "done"
            if _settle_ok(einvoice, outbox, notice, result, now):
                await _cancel_original(db, einvoice, now)
        elif isinstance(result, ProviderRejected):
            outcome = "dead"
            _settle_rejected(einvoice, outbox, notice, result, now)
        else:
            outcome = "retry"
            _settle_transient(einvoice, outbox, notice, result, job.attempt, now, rng)
        await db.commit()
        return outcome


async def drain_outbox_once(
    session_factory: async_sessionmaker[AsyncSession], provider: EinvoiceProvider, *, now: datetime,
    batch_size: int, store_id: Optional[uuid.UUID] = None, rng: Optional[random.Random] = None,
) -> DrainResult:
    """Send one batch of due outbox rows. `store_id` restricts the pass (tests); `now` is injected and the results are
    stamped with `now` plus the real time elapsed since the pass started."""
    rng = rng or random.Random()
    started = time.monotonic()
    async with session_factory() as db:
        jobs, deferred = await _claim(db, now, batch_size, store_id)
    counts = {"done": 0, "dead": 0, "retry": 0, "stale": 0}
    for job in jobs:
        result = await _send(provider, job)
        settled_at = now + timedelta(seconds=time.monotonic() - started)
        try:
            counts[await _settle(session_factory, job, result, settled_at, rng)] += 1
        except Exception:
            # Row stays SENDING and is resent after `locked_until` with the same key; the other jobs go on.
            logger.exception("Không ghi được kết quả gửi hóa đơn điện tử (outbox %s)", job.outbox_id)
            counts["stale"] += 1
    return DrainResult(sent=len(jobs), done=counts["done"], dead=counts["dead"], retry=counts["retry"],
                       deferred=deferred)


async def sync_pending_once(
    session_factory: async_sessionmaker[AsyncSession], provider: EinvoiceProvider, *, now: datetime,
    limit: int = SYNC_LIMIT, store_id: Optional[uuid.UUID] = None,
) -> int:
    """Poll the provider for PENDING documents it already received (RECEIVED, e.g. end-of-day mode)."""
    async with session_factory() as db:
        stmt = (select(InvoiceEinvoice.id, InvoiceEinvoice.provider_ref)
                .where(InvoiceEinvoice.status == EinvoiceStatus.PENDING.value, InvoiceEinvoice.provider_ref.is_not(None),
                       InvoiceEinvoice.updated_at < now - timedelta(seconds=SYNC_AFTER_SECONDS))
                .order_by(InvoiceEinvoice.updated_at).limit(limit))
        if store_id is not None:
            stmt = stmt.where(InvoiceEinvoice.store_id == store_id)
        pending = [(i, r) for i, r in (await db.execute(stmt)).all()]
    issued = 0
    for einvoice_id, provider_ref in pending:
        try:
            result = await provider.status(provider_ref)
        except Exception:
            logger.exception("Tra cứu trạng thái hóa đơn điện tử lỗi")
            continue
        async with session_factory() as db:
            einvoice = await db.get(InvoiceEinvoice, einvoice_id, with_for_update=True)
            if einvoice.status != EinvoiceStatus.PENDING:
                await db.rollback()
                continue
            if isinstance(result, ProviderOk) and apply_issued(einvoice, result, now):
                issued += 1
                if einvoice.kind == EinvoiceKind.REPLACEMENT and einvoice.original_id:
                    await _cancel_original(db, einvoice, now)
            else:
                einvoice.updated_at = now  # check again in SYNC_AFTER_SECONDS
            await db.commit()
    return issued


async def run_cycle(
    session_factory: async_sessionmaker[AsyncSession], provider: EinvoiceProvider, *, batch_size: int,
    now: Optional[datetime] = None,
) -> None:
    """scan, drain, sync: a failing step never prevents the next ones (ADR 9.3)."""
    now = now or utcnow()
    for name, step in (
        ("quét", lambda: scanner.scan_once(session_factory, now=now, batch_size=batch_size)),
        ("gửi", lambda: drain_outbox_once(session_factory, provider, now=now, batch_size=batch_size)),
        ("đồng bộ", lambda: sync_pending_once(session_factory, provider, now=now)),
    ):
        try:
            await step()
        except Exception:
            logger.exception("Bước %s hóa đơn điện tử thất bại", name)


async def run_einvoice_loop(
    session_factory: async_sessionmaker[AsyncSession], provider: EinvoiceProvider, interval_seconds: int,
    batch_size: int,
) -> None:
    """Endless background loop (started by `lifespan`); stop it by cancelling the task."""
    while True:
        await run_cycle(session_factory, provider, batch_size=batch_size)
        await asyncio.sleep(interval_seconds)
