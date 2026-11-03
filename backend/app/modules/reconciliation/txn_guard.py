"""Shared rules of every M10 write transaction (ADR-M10-0001 8.1, D-05; SPEC M10 6.2): timeouts, the per-account
advisory lock and the mapping of database errors to stable API errors.

* `SET LOCAL lock_timeout = 5s`, `SET LOCAL statement_timeout = 60s` at the start of the transaction.
* Advisory lock per account (`pg_try_advisory_xact_lock`, never waits): busy -> `409 IMPORT_IN_PROGRESS`.
* `lock_timeout` expired (SQLSTATE 55P03) -> `409 IMPORT_IN_PROGRESS {reason: LOCK_TIMEOUT}` (import, manual, rematch).
* `statement_timeout` expired (SQLSTATE 57014, asyncpg `QueryCanceledError`) -> `503 OPERATION_TIMEOUT`.

DECISION (round B2b, item 5): a statement cancelled by `statement_timeout` is a transient overload of the server, not a
bug of the caller and not a conflict with another request, so it is `503 Service Unavailable` with the fixed
`error.code = OPERATION_TIMEOUT` (not 504: no gateway is involved; not 409: nothing to resolve by the client; not 500:
the situation is known). The whole transaction is rolled back before the error is raised, so nothing was written and
the client may retry the same request (same `import_batch_id` / `id`) after a short wait. The message never contains
SQL text or parameters.

DECISION (round C, L-2): every other database error that can come from a race between two writers is mapped too, always
after a full rollback (nothing written) and always safe to retry with the same `import_batch_id` / `id`:
* SQLSTATE 40P01 (deadlock_detected): `409 IMPORT_IN_PROGRESS {reason: DEADLOCK}`. The server killed this transaction as
  the victim of a lock cycle; it is a conflict with another writer exactly like a lock timeout, so it shares the code
  the client already retries on (resolve keeps its own `STATE_CONFLICT`, see `lock_busy`).
* SQLSTATE 40001 (serialization_failure): `409 IMPORT_IN_PROGRESS {reason: SERIALIZATION_FAILURE}` (same reasoning).
* IntegrityError, unique violation 23505: `409 STATE_CONFLICT {reason: PAYMENT_ALREADY_SETTLED}` when the index is
  `uq_recon_payment_settled` (another bank transaction settled that payment first), else
  `409 STATE_CONFLICT {reason: UNIQUE_CONFLICT}`. Foreign key violation 23503 (a parent row vanished in the race):
  `409 STATE_CONFLICT {reason: REFERENCE_CONFLICT}`. A retry re-reads the new state and answers correctly.
* Any other integrity error (CHECK, NOT NULL) is a defect, not a race: it stays a 500 so that it is noticed.
The messages never contain SQL text, constraint names or parameters.
"""
from __future__ import annotations

import uuid
from typing import Optional

from sqlalchemy import text
from sqlalchemy.exc import DBAPIError, IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError
from app.modules.reconciliation.statement.errors import import_in_progress

LOCK_NOT_AVAILABLE = "55P03"        # lock_timeout expired (PostgreSQL SQLSTATE lock_not_available)
QUERY_CANCELED = "57014"            # statement_timeout expired (query_canceled)
DEADLOCK_DETECTED = "40P01"
SERIALIZATION_FAILURE = "40001"
UNIQUE_VIOLATION = "23505"
FOREIGN_KEY_VIOLATION = "23503"
LOCK_TIMEOUT = "5s"                 # ADR 8.1
STATEMENT_TIMEOUT = "60s"           # ADR 8.1


def sqlstate(exc: DBAPIError) -> Optional[str]:
    orig = exc.orig
    return getattr(orig, "sqlstate", None) or getattr(orig, "pgcode", None)


def operation_timeout() -> AppError:
    """503 OPERATION_TIMEOUT: a statement ran longer than `statement_timeout`; everything was rolled back."""
    return AppError("OPERATION_TIMEOUT", "Hệ thống xử lý quá lâu nên đã hủy thao tác, chưa có gì được ghi. "
                    "Vui lòng thử lại sau ít phút.", 503, {"reason": "STATEMENT_TIMEOUT"})


def _conflict(code: str, message: str, reason: str) -> AppError:
    return AppError(code, message, 409, {"reason": reason})


def map_db_error(exc: DBAPIError, *, lock_busy: Optional[AppError] = None) -> Optional[AppError]:
    """The API error for a database error of a write transaction, or None when it is not one we know.
    `lock_busy` replaces the default `409 IMPORT_IN_PROGRESS {LOCK_TIMEOUT}` for 55P03 (resolve uses STATE_CONFLICT);
    deadlock and serialization failures use the same code with their own `reason`."""
    state = sqlstate(exc)
    if state == QUERY_CANCELED:
        return operation_timeout()
    if state == LOCK_NOT_AVAILABLE:
        return lock_busy or import_in_progress("LOCK_TIMEOUT")
    if state in (DEADLOCK_DETECTED, SERIALIZATION_FAILURE):
        reason = "DEADLOCK" if state == DEADLOCK_DETECTED else "SERIALIZATION_FAILURE"
        if lock_busy is not None:
            return _conflict(lock_busy.code, lock_busy.message, reason)
        return import_in_progress(reason)
    if isinstance(exc, IntegrityError):
        text_of_error = str(exc.orig)
        if state == UNIQUE_VIOLATION:
            if "uq_recon_payment_settled" in text_of_error:
                return _conflict("STATE_CONFLICT", "Khoản thanh toán này đã được một giao dịch khác chốt, "
                                 "vui lòng tải lại và thử lại", "PAYMENT_ALREADY_SETTLED")
            return _conflict("STATE_CONFLICT", "Dữ liệu vừa bị thao tác khác thay đổi, vui lòng tải lại và thử lại",
                             "UNIQUE_CONFLICT")
        if state == FOREIGN_KEY_VIOLATION:
            return _conflict("STATE_CONFLICT", "Dữ liệu vừa bị thao tác khác thay đổi, vui lòng tải lại và thử lại",
                             "REFERENCE_CONFLICT")
    return None


async def set_local_timeouts(db: AsyncSession) -> None:
    """Module attributes are read at call time on purpose: tests lower `STATEMENT_TIMEOUT` with monkeypatch."""
    await db.execute(text(f"SET LOCAL lock_timeout = '{LOCK_TIMEOUT}'"))
    await db.execute(text(f"SET LOCAL statement_timeout = '{STATEMENT_TIMEOUT}'"))


async def try_account_lock(db: AsyncSession, account_id: uuid.UUID) -> bool:
    """Level 0 of the lock order: advisory lock of the account for this transaction, without waiting."""
    return bool((await db.execute(text("SELECT pg_try_advisory_xact_lock(hashtextextended(:k, 0))"),
                                  {"k": f"m10:account:{account_id}"})).scalar_one())


async def begin_account_write(db: AsyncSession, account_id: uuid.UUID) -> None:
    """Timeouts, then the advisory lock; raises `409 IMPORT_IN_PROGRESS` when another M10 writer holds the account."""
    await set_local_timeouts(db)
    if not await try_account_lock(db, account_id):
        raise import_in_progress()
