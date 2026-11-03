"""POST /reconciliation/rematch: match again the CREDIT transactions that are still unmatched (SPEC M10 7.6.7, BR-M10-18).

Candidates: `result = UNMATCHED` AND `processing_status = UNHANDLED` of CREDIT transactions. MATCHED, MANUAL_CONFIRMED,
UNDERPAID, OVERPAID and every result already resolved or ignored are never touched. The algorithm is the SAME as the
import (`settle.decide_and_lock`, `settle.confirm_all`, `matching.match_lines`): this module only selects the rows and
writes the difference.

One database transaction per account, lock order of ADR 8.1: advisory lock of the account (level 0, never waits) ->
the candidate `reconciliations` rows `FOR UPDATE` by id (level 1) -> invoices by id (level 2, M5) -> account (level 4, M5).
With `account_id`: an account busy with another writer answers `409 IMPORT_IN_PROGRESS` (when it is busy before the
first batch). Without it: every BANK account of the store; a busy account is skipped and listed in `skipped_accounts`.

Load control (round C, L-4; round D, R3-07): BOTH forms cut the work into batches of at most REMATCH_BATCH_ROWS rows
(keyset on `reconciliations.id`, one transaction per account and batch, so no transaction holds locks for a whole
account or store). The advisory lock stays ONE lock per account (same key, level 0): each batch transaction takes it
and releases it at commit, so a writer that gets in between two batches is possible and is handled: if the account is
busy (or an invoice lock times out) AFTER some batches were committed, the account is listed in `skipped_accounts`
and the audit row carries `partial: true` together with the skipped accounts, even though part of its rows was
already rematched. Busy before the first batch: `account_id` form 409, all-accounts form skipped.
A failure midway (any other error, or a client that disconnects): the committed batches stay (each batch is its own
atomic unit and a rematch is idempotent, so a repeated call finishes the rest), the client gets the error, and a
`partial` audit row records what was committed.
Without `account_id` a store may run only ONE global rematch at a time: the next call gets
`409 IMPORT_IN_PROGRESS {reason: REMATCH_RUNNING}`. The guard is a session-level advisory lock on a dedicated
connection, so it holds across worker processes and is freed by the server if the process dies.

Idempotent: a result whose outcome is unchanged is not written, so a second run without a newly matching payment changes
nothing (no row, no `reconciliation_time`). A changed row gets the new result, reason, payment, expected amount and
`reconciliation_time = now`; `changed` counts rows whose `result` or `payment_id` changed.

ONE OperationHistory row per call (counts only). With `account_id` and a single batch it is written in the same
transaction as the data; otherwise in a final transaction (a failure in the middle, a busy account between batches, or
a client that disconnects, still writes a `partial` row for the batches already committed; if even that fails it is
logged with `logger.exception`).
"""
from __future__ import annotations

import asyncio
import logging
import uuid
from collections import Counter
from dataclasses import dataclass
from datetime import datetime
from typing import Optional

from sqlalchemy import select, text
from sqlalchemy.exc import DBAPIError
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError
from app.db.enum import AccountType, BankTxnType, ReconciliationProcessingStatus, ReconciliationResult
from app.db.models.bank import BankTransaction
from app.db.models.reconciliation import Reconciliation
from app.db.models.user import User
from app.modules.accounts.service import AccountService
from app.modules.reconciliation import settle, txn_guard
from app.modules.reconciliation.matching import BankLine
from app.modules.reconciliation.schemas import RematchResponse, ResultCounts
from app.modules.reconciliation.statement.errors import account_not_bank, import_in_progress
from app.services.audit import audit
from app.services.ledger import utcnow

logger = logging.getLogger("app.reconciliation.rematch")

REMATCH_BATCH_ROWS = 1000        # rows per transaction when rematching every account of a store (L-4)


@dataclass(frozen=True)
class _Actor:
    """What the transactions below need from the caller. Read BEFORE any rollback: a rollback expires the ORM `User`."""
    id: uuid.UUID
    store_id: uuid.UUID


class _Tally:
    def __init__(self) -> None:
        self.checked = 0
        self.changed = 0
        self.results: Counter = Counter()
        self.skipped: list[uuid.UUID] = []
        self.interrupted = False       # an account went busy after some of its batches were committed (R3-07)

    def skip(self, account_id: uuid.UUID, *, midway: bool) -> None:
        if account_id not in self.skipped:
            self.skipped.append(account_id)
        if midway:
            self.interrupted = True

    def response(self) -> RematchResponse:
        return RematchResponse(checked=self.checked, changed=self.changed,
                               results=ResultCounts.from_counter(self.results), skipped_accounts=self.skipped)

    def summary(self, **extra) -> dict:
        return {"checked": self.checked, "changed": self.changed,
                "results": ResultCounts.from_counter(self.results).model_dump(),
                "skipped_accounts": [str(a) for a in self.skipped], **extra}


# ------------------------------------------------------------------ one global rematch per store (L-4)
def _guard_key(store_id: uuid.UUID) -> str:
    return f"m10:rematch-all:{store_id}"


async def _drop(conn) -> None:
    """Close the DBAPI connection for real: the server then frees any advisory lock it still holds."""
    try:
        await conn.invalidate()
    except Exception:
        logger.exception("m10 rematch guard connection could not be closed")


async def _acquire_store_guard(db: AsyncSession, store_id: uuid.UUID):
    """Returns the dedicated connection that owns the store's lock, or raises 409 REMATCH_RUNNING."""
    conn = await db.bind.connect()
    try:
        got = (await conn.execute(text("SELECT pg_try_advisory_lock(hashtextextended(:k, 0))"),
                                  {"k": _guard_key(store_id)})).scalar_one()
        await conn.rollback()
    except BaseException:
        await asyncio.shield(_drop(conn))
        raise
    if not got:
        await asyncio.shield(_drop(conn))
        raise import_in_progress("REMATCH_RUNNING")
    return conn


async def _release_store_guard(conn, store_id: uuid.UUID) -> None:
    try:
        await conn.execute(text("SELECT pg_advisory_unlock(hashtextextended(:k, 0))"), {"k": _guard_key(store_id)})
        await conn.rollback()
        await conn.close()
    except Exception:
        logger.exception("m10 rematch guard release failed store=%s", store_id)
        await _drop(conn)


class RematchService:
    @staticmethod
    async def run(db: AsyncSession, user: User, account_id: Optional[uuid.UUID],
                  now: Optional[datetime] = None) -> RematchResponse:
        now = now or utcnow()
        tally = _Tally()
        actor = _Actor(user.id, user.store_id)
        if account_id is not None:
            account = await AccountService.get(db, user, account_id)              # 404 for another store
            if account.account_type != AccountType.BANK.value:
                raise account_not_bank()
            await RematchService._all_accounts(db, actor, [account.id], now, tally, explicit=True)
        else:
            guard = await _acquire_store_guard(db, actor.store_id)
            try:
                ids = [row[0] for row in await AccountService.bank_balances(db, actor.store_id)]
                await db.rollback()          # end the read transaction: each account and batch below runs in its own
                await RematchService._all_accounts(db, actor, ids, now, tally)
            finally:
                await asyncio.shield(_release_store_guard(guard, actor.store_id))
        logger.info("m10 rematch store=%s checked=%d changed=%d skipped=%d", actor.store_id, tally.checked,
                    tally.changed, len(tally.skipped))
        return tally.response()

    @staticmethod
    async def _all_accounts(db: AsyncSession, actor: _Actor, ids: list[uuid.UUID], now: datetime,
                            tally: _Tally, *, explicit: bool = False) -> None:
        """Every account in batches of REMATCH_BATCH_ROWS; the audit row says `partial` if anything fails midway or an
        account went busy between batches. `explicit`: the caller named the account (busy before batch 1 is a 409)."""
        audited = False
        try:
            for acc_id in ids:
                after: Optional[uuid.UUID] = None
                while True:
                    fetched, after, audited = await RematchService._one_account(
                        db, actor, acc_id, now, tally, single=explicit and after is None, after=after,
                        limit=REMATCH_BATCH_ROWS, audit_last=explicit)
                    if fetched < REMATCH_BATCH_ROWS:       # last batch (or a skipped / empty account)
                        break
        except Exception:
            if tally.checked or tally.changed:
                await RematchService._write_audit(db, actor, tally, partial=True)
            raise
        except asyncio.CancelledError:
            # The client is gone: committed batches still deserve their audit row, written on its own task.
            if tally.checked or tally.changed:
                writer = asyncio.ensure_future(RematchService._write_audit(db, actor, tally, partial=True))
                try:
                    await asyncio.shield(writer)
                except BaseException:     # never mask the cancellation; a failure is logged inside _write_audit
                    pass
            raise
        if not audited:
            await RematchService._write_audit(db, actor, tally, partial=tally.interrupted)

    @staticmethod
    async def _one_account(db: AsyncSession, user: _Actor, account_id: uuid.UUID, now: datetime, tally: _Tally,
                           *, single: bool, after: Optional[uuid.UUID] = None, limit: Optional[int] = None,
                           audit_last: bool = False) -> tuple[int, Optional[uuid.UUID], bool]:
        """One batch of one account (`limit` rows after `after`), one transaction. `single`: a busy account is an
        error instead of a skip (first batch of an explicit account). `audit_last`: when this batch is the last, the
        audit row joins its transaction. Returns (rows read, last reconciliation id read, audit row written)."""
        mine = _Tally()
        audited = False
        try:
            try:
                await txn_guard.begin_account_write(db, account_id)
            except AppError as exc:
                if exc.code == "IMPORT_IN_PROGRESS" and not single:
                    await db.rollback()
                    tally.skip(account_id, midway=after is not None)
                    return 0, after, False
                raise
            last_id = await RematchService._process(db, user, account_id, now, mine, after=after, limit=limit)
            if audit_last and (limit is None or mine.checked < limit):
                total = _Tally()
                total.checked, total.changed = tally.checked + mine.checked, tally.changed + mine.changed
                total.results.update(tally.results)
                total.results.update(mine.results)
                total.skipped = tally.skipped
                RematchService._add_audit(db, user, total, partial=tally.interrupted)
                audited = True
            await db.commit()
        except AppError:
            await db.rollback()
            raise
        except DBAPIError as exc:
            await db.rollback()
            mapped = txn_guard.map_db_error(exc)
            if mapped is not None and mapped.code == "IMPORT_IN_PROGRESS" and not single:
                tally.skip(account_id, midway=after is not None)   # lock_timeout on an invoice of this account
                return 0, after, False
            if mapped is not None:
                raise mapped from None
            raise
        except Exception:
            await db.rollback()
            raise
        tally.checked += mine.checked
        tally.changed += mine.changed
        tally.results.update(mine.results)
        return mine.checked, last_id, audited

    @staticmethod
    async def _process(db: AsyncSession, user: _Actor, account_id: uuid.UUID, now: datetime, tally: _Tally, *,
                       after: Optional[uuid.UUID] = None, limit: Optional[int] = None) -> Optional[uuid.UUID]:
        """Rematch the candidate rows (at most `limit`, ids greater than `after`). Returns the last id read."""
        store_id = user.store_id
        query = (
            select(Reconciliation, BankTransaction)
            .join(BankTransaction, BankTransaction.id == Reconciliation.bank_transaction_id)
            .where(Reconciliation.store_id == store_id, BankTransaction.store_id == store_id,
                   BankTransaction.account_id == account_id,
                   BankTransaction.transaction_type == BankTxnType.CREDIT.value,
                   Reconciliation.result == ReconciliationResult.UNMATCHED.value,
                   Reconciliation.processing_status == ReconciliationProcessingStatus.UNHANDLED.value)
            .order_by(Reconciliation.id).with_for_update(of=Reconciliation)           # level 1, by id ascending
            .execution_options(populate_existing=True))
        if after is not None:
            query = query.where(Reconciliation.id > after)
        if limit is not None:
            query = query.limit(limit)
        rows = (await db.execute(query)).all()
        tally.checked = len(rows)
        if not rows:
            return after
        last_id = rows[-1][0].id
        recs = {rec.id: rec for rec, _ in rows}
        lines = [BankLine(key=rec.id, transaction_time=txn.transaction_time, row_number=i, amount=txn.amount,
                          is_credit=True, description=txn.description or "") for i, (rec, txn) in enumerate(rows)]
        decisions = await settle.decide_and_lock(db, user, account_id, lines, now)   # level 2
        final = await settle.confirm_all(db, user, decisions, now)                    # level 4 (M5)
        for decision in final:
            rec = recs[decision.key]
            core_changed = decision.result.value != rec.result or decision.payment_id != rec.payment_id
            if not (core_changed or decision.reason_value != rec.discrepancy_reason
                    or decision.expected_amount != rec.expected_amount):
                continue                                                               # same outcome: write nothing
            rec.result = decision.result.value
            rec.discrepancy_reason = decision.reason_value
            rec.payment_id = decision.payment_id
            rec.expected_amount = decision.expected_amount
            rec.processing_status = settle.processing_status_of(decision.result)
            rec.reconciliation_time = now
            rec.updated_at = now
            if core_changed:
                tally.changed += 1
                tally.results[decision.result] += 1
        await db.flush()
        return last_id

    @staticmethod
    def _add_audit(db: AsyncSession, user: _Actor, tally: _Tally, *, partial: bool) -> None:
        audit(db, store_id=user.store_id, user_id=user.id, module="RECONCILIATION", action="REMATCH",
              entity="Reconciliation", entity_id=None,
              summary=f"Khớp lại đối soát: xét {tally.checked}, đổi {tally.changed}",
              after=tally.summary(partial=True) if partial else tally.summary())

    @staticmethod
    async def _write_audit(db: AsyncSession, user: _Actor, tally: _Tally, *, partial: bool) -> None:
        try:
            RematchService._add_audit(db, user, tally, partial=partial)
            await db.commit()
        except Exception:
            await db.rollback()
            if not partial:
                raise
            # The data of the committed batches stays; only its summary row is missing. Counts only, no personal data.
            logger.exception("m10 rematch partial audit not written store=%s checked=%d changed=%d accounts_skipped=%d",
                             user.store_id, tally.checked, tally.changed, len(tally.skipped))
