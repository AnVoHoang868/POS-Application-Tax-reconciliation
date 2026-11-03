"""Statement import orchestration (SPEC M10 6.1, ADR-M10-0001 sections 7 and 8).

Both modes run the same pure matching (`matching.match_lines`) on the same snapshots:

* `dry_run=true` performs SELECTs only: it never inserts, updates, flushes or commits (AC-M10-7). It returns the REAL
  `expected_results`. It takes no advisory lock and no row lock, and never calls M5 `confirm_by_bank_match`.
* `dry_run=false` is ONE database transaction (D-04): advisory lock per account (`pg_try_advisory_xact_lock`, busy ->
  409 IMPORT_IN_PROGRESS at once) -> `bank_statement_imports` row -> `bank_transactions` (ON CONFLICT DO NOTHING) ->
  matching -> M5 `lock_invoices_of` (invoices by id ascending) -> `confirm_by_bank_match` (locks the account, ledger
  `PAYMENT_IN`) -> `reconciliations` -> audit -> commit. Any error rolls everything back. Lock order is never
  account-then-invoice (D-05); `lock_timeout` 5 s, `statement_timeout` 60 s.
* Idempotency (ADR 7): `import_batch_id` + `request_hash`; same hash -> stored `result_summary` with `replayed=true`;
  other hash, or another store's id -> 409 DUPLICATE_REQUEST.

Deviation from ADR 8.2 step "INSERT bank_statement_imports at the end": `bank_transactions.import_batch_id` is a
non-deferrable FK to it, so the row is inserted FIRST with an empty `result_summary` and updated once at the end of the
same transaction. Observable behaviour is identical (all or nothing).

Load control (ADR section 5 step 7, M10-4): the file is read INSIDE the analysis slot, so waiting requests hold no
file bytes. At most MAX_PARALLEL_ANALYSES run per process and event loop, at most MAX_QUEUED_ANALYSES wait (the next
one gets 429), and one analysis may take ANALYSIS_TIMEOUT_SECONDS. A timed-out analysis cannot be killed (it runs in a
thread), so its slot is released only when the thread really ends: the parallel limit is never exceeded.

TODO(M10-6, round B): spreadsheet formula injection. Text such as `=HYPERLINK(...)` is stored as plain text and the
API only returns JSON, but any CSV / Excel EXPORT of `description`, `counterparty_name` must neutralise a leading
`=`, `+`, `-`, `@` (prefix an apostrophe) before the write phase adds list / export endpoints.
"""
from __future__ import annotations

import asyncio
import dataclasses
import hashlib
import json
import logging
import uuid
import weakref
from collections import Counter, deque
from dataclasses import dataclass
from datetime import datetime
from typing import Awaitable, Callable, Optional

from fastapi.concurrency import run_in_threadpool
from sqlalchemy import select
from sqlalchemy.dialects.postgresql import insert as pg_insert
from sqlalchemy.exc import DBAPIError, IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError, is_unique_violation, validation_error
from app.core.ids import new_uuid7
from app.db.enum import AccountType, BankDataSource
from app.db.models.bank import BankStatementImport, BankTransaction
from app.db.models.reconciliation import Reconciliation
from app.db.models.user import User
from app.modules.accounts.service import AccountService
from app.modules.reconciliation import mapping as mapping_store, settle, txn_guard
from app.modules.reconciliation.matching import BankLine, Decision
from app.modules.reconciliation.schemas import DateRange, ImportPreviewResponse, InvalidRow, ResultCounts
from app.modules.reconciliation.statement.analysis import StatementAnalysis, analyze
from app.modules.reconciliation.statement.engine import MappingOverride
from app.modules.reconciliation.statement.errors import (
    account_not_bank, duplicate_request, file_invalid, import_busy, import_store_busy,
)
from app.modules.reconciliation.statement.profiles.base import TxnType
from app.modules.reconciliation.statement.values import vn_date
from app.services.audit import audit
from app.services.ledger import VN_TZ, utcnow

logger = logging.getLogger("app.reconciliation.import")

MAX_PARALLEL_ANALYSES = 2        # per process and event loop (ADR section 5 step 7)
MAX_QUEUED_ANALYSES = 4          # waiting behind the running ones; beyond this: 429
ANALYSIS_TIMEOUT_SECONDS = 30.0
_IN_CLAUSE_CHUNK = 1000


class _AnalysisGate:
    """Bounded concurrency for the analyses of one event loop: at most MAX_PARALLEL_ANALYSES running, at most
    MAX_QUEUED_ANALYSES waiting. Written without `asyncio.Semaphore` on purpose: a semaphore keeps a strong reference
    to its event loop, which would keep a closed loop alive in the WeakKeyDictionary below."""

    def __init__(self) -> None:
        self.running = 0
        self._waiters: deque[asyncio.Future] = deque()
        self.stores: set[uuid.UUID] = set()      # stores with an analysis running or waiting (R2-02)

    @property
    def waiting(self) -> int:
        return len(self._waiters)

    @property
    def saturated(self) -> bool:
        return self.running >= MAX_PARALLEL_ANALYSES

    def claim_store(self, store_id: Optional[uuid.UUID]) -> None:
        """At most one analysis running or waiting per store; the claim ends when the thread really ends."""
        if store_id is None:
            return
        if store_id in self.stores:
            raise import_store_busy()
        self.stores.add(store_id)

    def release_store(self, store_id: Optional[uuid.UUID]) -> None:
        if store_id is not None:
            self.stores.discard(store_id)

    async def acquire(self) -> None:
        if not self.saturated and not self._waiters:
            self.running += 1
            return
        if len(self._waiters) >= MAX_QUEUED_ANALYSES:
            raise import_busy()
        waiter: asyncio.Future = asyncio.get_running_loop().create_future()
        self._waiters.append(waiter)
        try:
            await waiter                       # release() hands its slot over: `running` stays unchanged
        except asyncio.CancelledError:
            if waiter.done() and not waiter.cancelled():
                self.release()                 # the slot had just been handed to us: pass it on
            else:
                self._waiters.remove(waiter)
            raise

    def release(self) -> None:
        while self._waiters:
            waiter = self._waiters.popleft()
            if not waiter.done():
                waiter.set_result(None)
                return
        self.running -= 1


_gates: "weakref.WeakKeyDictionary[asyncio.AbstractEventLoop, _AnalysisGate]" = weakref.WeakKeyDictionary()


def _gate() -> _AnalysisGate:
    """One gate per running event loop; a closed loop (tests, reload) drops its gate with it."""
    loop = asyncio.get_running_loop()
    gate = _gates.get(loop)
    if gate is None:
        gate = _gates[loop] = _AnalysisGate()
    return gate


@dataclass(frozen=True)
class ImportRequest:
    """Everything a preview needs besides the DB session and the caller.

    `data_loader` returns the file bytes; it runs only after the account checks and inside an analysis slot, so a
    request naming another store's account never costs a file read."""
    account_id: uuid.UUID
    data_loader: Callable[[], Awaitable[bytes]]
    import_batch_id: Optional[uuid.UUID]
    override: Optional[MappingOverride]
    dry_run: bool
    mapping_payload: Optional[dict] = None     # the `mapping` JSON as sent: part of `request_hash` (ADR 6.1)


def _count_by_direction(valid_rows, txn_type: TxnType) -> int:
    return sum(1 for r in valid_rows if r.txn.transaction_type is txn_type)


def _build_preview(analysis: StatementAnalysis, *, batch_id: uuid.UUID, account_id: uuid.UUID,
                   stored_ids: set[str], expected_results: Optional[ResultCounts] = None,
                   results: Optional[ResultCounts] = None) -> ImportPreviewResponse:
    """Pure: analysis + the source ids already stored for the account -> the response body (preview or written).
    `results` set means the batch was written (`dry_run=false`); otherwise it is a preview.

    Counter definitions (see `ImportPreviewResponse`): `credit_rows` / `debit_rows` count VALID rows only, so
    `total_rows = credit_rows + debit_rows + len(invalid_rows)`; `duplicate_rows` = valid in-file repeats + valid rows
    whose source id is already stored; `new_rows` = valid rows - duplicate_rows."""
    rows = analysis.rows
    valid = [r for r in rows if r.txn is not None]
    duplicate_rows = sum(1 for r in valid if r.in_file_duplicate) + len(stored_ids)
    times = [r.txn.transaction_time for r in valid]
    result = analysis.integrity
    return ImportPreviewResponse(
        import_batch_id=batch_id, dry_run=results is None, account_id=account_id, profile_code=analysis.profile_code,
        date_range=DateRange(from_=vn_date(min(times)).isoformat() if times else None,
                             to=vn_date(max(times)).isoformat() if times else None),
        total_rows=len(rows), credit_rows=_count_by_direction(valid, TxnType.CREDIT),
        debit_rows=_count_by_direction(valid, TxnType.DEBIT),
        new_rows=len(valid) - duplicate_rows, duplicate_rows=duplicate_rows,
        invalid_rows=[InvalidRow(row=r.row_number, reason=r.issues[0]) for r in rows if r.issues],
        balance_check=result.balance_check, opening_balance=result.opening_balance,
        closing_balance=result.closing_balance, statement_end_balance=result.statement_end_balance,
        warnings=analysis.warnings, expected_results=expected_results, results=results,
    )


def _release_when_done(task: "asyncio.Future", gate: _AnalysisGate,
                       store_id: Optional[uuid.UUID] = None) -> None:
    """The analysis thread cannot be stopped: hand the slot back only when it really ends."""
    def _done(finished: "asyncio.Future") -> None:
        if not finished.cancelled():
            finished.exception()     # mark it retrieved: nobody awaits this result any more
        gate.release()
        gate.release_store(store_id)
    task.add_done_callback(_done)


async def _analyze_in_slot(request: ImportRequest, account_number: Optional[str],
                           saved: Optional[MappingOverride] = None, *,
                           store_id: Optional[uuid.UUID] = None) -> StatementAnalysis:
    """Read the file and analyse it while holding one analysis slot (see module docstring). With `store_id`, a store
    may have one analysis running or waiting at a time (R2-02): the next one gets 429 IMPORT_STORE_BUSY."""
    gate = _gate()
    gate.claim_store(store_id)
    try:
        await gate.acquire()
    except BaseException:
        gate.release_store(store_id)
        raise
    task: Optional[asyncio.Future] = None
    try:
        data = await request.data_loader()
        task = asyncio.ensure_future(run_in_threadpool(analyze, data, account_number, request.override, saved))
        return await asyncio.wait_for(asyncio.shield(task), ANALYSIS_TIMEOUT_SECONDS)
    except asyncio.TimeoutError:
        raise file_invalid("ANALYSIS_TIMEOUT") from None
    finally:
        if task is not None and not task.done():
            _release_when_done(task, gate, store_id)    # timeout or client disconnect while the thread still runs
        else:
            gate.release()
            gate.release_store(store_id)


_INSERT_CHUNK = 500                 # 15 columns x 500 rows stays far below the 32,767 bind parameter limit


def request_hash_of(account_id: uuid.UUID, file_sha256: str, profile_code: str, mapping: Optional[dict]) -> str:
    """SHA-256 hex of the canonical JSON `{account_id, file_sha256, profile_code, mapping}` (ADR 6.1; keys sorted)."""
    payload = {"account_id": str(account_id), "file_sha256": file_sha256, "profile_code": profile_code,
               "mapping": mapping}
    return hashlib.sha256(json.dumps(payload, sort_keys=True, separators=(",", ":"),
                                     ensure_ascii=False).encode("utf-8")).hexdigest()


def _count_results(decisions: list[Decision]) -> ResultCounts:
    return ResultCounts.from_counter(Counter(decision.result for decision in decisions))


def _id_of_row(fresh: list, inserted: dict[uuid.UUID, str]) -> dict[int, uuid.UUID]:
    """{file row number: new bank transaction id}, linear in the number of rows (W-8). Source ids of `fresh` are unique
    (in-file repeats are already excluded), so each inserted source maps to exactly one row."""
    row_of_source = {r.source_transaction_id: r.row_number for r in fresh}
    return {row_of_source[source]: txn_id for txn_id, source in inserted.items()}


def _statement_end_time(analysis: StatementAnalysis) -> Optional[str]:
    """Time of the last row (file order = balance chain order) that carries a balance (Q-M10-27): stored with the
    import so the dashboard can show the statement balance of the latest import. None when no row has both."""
    for row in reversed(analysis.rows):
        if row.txn is not None and row.money is not None and row.money.balance_after_txn is not None:
            return row.txn.transaction_time.astimezone(VN_TZ).isoformat()
    return None


def _line_of(row, key: object) -> BankLine:
    txn = row.txn
    return BankLine(key=key, transaction_time=txn.transaction_time, row_number=row.row_number, amount=txn.amount,
                    is_credit=txn.transaction_type is TxnType.CREDIT, description=txn.description)


class StatementImportService:
    @staticmethod
    async def preview(db: AsyncSession, user: User, request: ImportRequest) -> ImportPreviewResponse:
        """Entry point of POST /reconciliation/imports for both modes (name kept from round A)."""
        if not request.dry_run and request.import_batch_id is None:
            raise validation_error("import_batch_id", "Bắt buộc khi ghi sao kê (dry_run=false)")
        account = await AccountService.get(db, user, request.account_id)  # 404 for another store (BR-SEC-02)
        if account.account_type != AccountType.BANK.value:
            raise account_not_bank()

        batch_id = request.import_batch_id or new_uuid7()
        digest: dict[str, str] = {}

        async def hashing_loader() -> bytes:
            data = await request.data_loader()
            digest["sha256"] = hashlib.sha256(data).hexdigest()
            return data

        saved = None            # D-02 step 3: the account configuration, only when the request sent no mapping
        if request.override is None:
            saved = await mapping_store.load_saved_override(db, user.store_id, account.id)
        try:
            analysis = await _analyze_in_slot(dataclasses.replace(request, data_loader=hashing_loader),
                                              account.account_number, saved, store_id=user.store_id)
        except AppError as exc:
            logger.info("m10 import rejected batch=%s store=%s account=%s code=%s",
                        batch_id, user.store_id, request.account_id, exc.code)
            raise
        digest_hex = digest["sha256"]
        request_hash = request_hash_of(request.account_id, digest_hex, analysis.profile_code, request.mapping_payload)

        if request.import_batch_id is not None:
            earlier = await StatementImportService._find_import(db, batch_id)
            if earlier is not None:
                return StatementImportService._replay(earlier, user.store_id, request_hash, batch_id)
        if request.dry_run:
            return await StatementImportService._dry_run(db, user, request, analysis, batch_id)
        return await StatementImportService._write(db, user, request, analysis, batch_id, request_hash)

    # ------------------------------------------------------------------ idempotency (ADR 7)
    @staticmethod
    async def _find_import(db: AsyncSession, batch_id: uuid.UUID) -> Optional[BankStatementImport]:
        return (await db.execute(
            select(BankStatementImport).where(BankStatementImport.id == batch_id)
            .execution_options(populate_existing=True))).scalar_one_or_none()

    @staticmethod
    def _replay(earlier: BankStatementImport, store_id: uuid.UUID, request_hash: str,
                batch_id: uuid.UUID) -> ImportPreviewResponse:
        """Same id and content -> the stored result (also for a dry-run request: the client learns it was written).
        Another store's id or other content -> 409 DUPLICATE_REQUEST, with nothing about the other store."""
        if earlier.store_id != store_id or earlier.request_hash != request_hash:
            raise duplicate_request(batch_id)
        body = {**earlier.result_summary, "replayed": True, "dry_run": False}
        return ImportPreviewResponse.model_validate(body)

    # ------------------------------------------------------------------ dry run: reads only
    @staticmethod
    async def _dry_run(db: AsyncSession, user: User, request: ImportRequest, analysis: StatementAnalysis,
                       batch_id: uuid.UUID) -> ImportPreviewResponse:
        store_id = user.store_id
        candidates = [r for r in analysis.rows if r.txn is not None and not r.in_file_duplicate]
        stored = await StatementImportService._existing_ids(
            db, store_id, request.account_id, [r.source_transaction_id for r in candidates])
        lines = [_line_of(r, r.row_number) for r in candidates if r.source_transaction_id not in stored]
        decisions, _ = await settle.match_on_snapshots(db, store_id, request.account_id, lines, utcnow())
        response = _build_preview(analysis, batch_id=batch_id, account_id=request.account_id, stored_ids=stored,
                                  expected_results=_count_results(decisions))
        logger.info("m10 import preview batch=%s store=%s account=%s rows=%d invalid=%d duplicates=%d check=%s",
                    batch_id, store_id, request.account_id, response.total_rows, len(response.invalid_rows),
                    response.duplicate_rows, response.balance_check)
        return response

    # ------------------------------------------------------------------ write: one transaction
    @staticmethod
    async def _write(db: AsyncSession, user: User, request: ImportRequest, analysis: StatementAnalysis,
                     batch_id: uuid.UUID, request_hash: str) -> ImportPreviewResponse:
        store_id = user.store_id
        try:
            await txn_guard.begin_account_write(db, request.account_id)   # timeouts + advisory lock (level 0)
            earlier = await StatementImportService._find_import(db, batch_id)   # again, now holding the lock
            if earlier is not None:
                replay = StatementImportService._replay(earlier, store_id, request_hash, batch_id)
                await db.rollback()
                return replay
            response = await StatementImportService._write_batch(db, user, request, analysis, batch_id, request_hash)
            await db.commit()
        except IntegrityError as exc:
            await db.rollback()
            if is_unique_violation(exc) and "bank_statement_imports_pkey" in str(exc.orig):
                # Same id on two different accounts raced past the advisory lock: the loser answers like a replay
                earlier = await StatementImportService._find_import(db, batch_id)
                if earlier is not None:
                    return StatementImportService._replay(earlier, store_id, request_hash, batch_id)
            mapped = txn_guard.map_db_error(exc)      # uq_recon_payment_settled etc. -> 409 STATE_CONFLICT (L-2)
            if mapped is not None:
                raise mapped from None
            raise
        except DBAPIError as exc:
            await db.rollback()
            mapped = txn_guard.map_db_error(exc)      # 55P03 -> 409 IMPORT_IN_PROGRESS, 57014 -> 503 OPERATION_TIMEOUT
            if mapped is not None:
                raise mapped from None
            raise
        except Exception:
            await db.rollback()
            raise
        logger.info("m10 import written batch=%s store=%s account=%s rows=%d new=%d duplicates=%d results=%s",
                    batch_id, store_id, request.account_id, response.total_rows, response.new_rows,
                    response.duplicate_rows, response.results.model_dump() if response.results else None)
        return response

    @staticmethod
    async def _write_batch(db: AsyncSession, user: User, request: ImportRequest, analysis: StatementAnalysis,
                           batch_id: uuid.UUID, request_hash: str) -> ImportPreviewResponse:
        store_id, account_id, now = user.store_id, request.account_id, utcnow()
        # LOCK ORDER (ADR D-05): every invoice is locked BEFORE any row that references the account. An INSERT into
        # bank_transactions / bank_statement_imports takes a FOR KEY SHARE lock on the `accounts` row (foreign key),
        # which blocks a cashier's `SELECT ... FOR UPDATE` on that account; a cashier holding an invoice and waiting
        # for the account while we wait for that invoice would be a deadlock. So: decide, lock invoices, only then insert.
        candidates = [r for r in analysis.rows if r.txn is not None and not r.in_file_duplicate]
        stored = await StatementImportService._existing_ids(
            db, store_id, account_id, [r.source_transaction_id for r in candidates])   # stable: advisory lock held
        fresh = [r for r in candidates if r.source_transaction_id not in stored]
        decisions = await settle.decide_and_lock(
            db, user, account_id, [_line_of(r, r.row_number) for r in fresh], now)

        batch = BankStatementImport(
            id=batch_id, store_id=store_id, account_id=account_id, profile_code=analysis.profile_code,
            request_hash=request_hash, result_summary={}, imported_by=user.id, imported_at=now)
        db.add(batch)
        await db.flush()                      # FK target of bank_transactions.import_batch_id (see module docstring)
        inserted = await StatementImportService._insert_transactions(db, user, request, analysis, fresh,
                                                                     batch_id, now)
        new_sources = set(inserted.values())
        stored_ids = {r.source_transaction_id for r in candidates} - new_sources
        id_of_row = _id_of_row(fresh, inserted)
        decisions = [d for d in decisions if d.key in id_of_row]    # a row lost to ON CONFLICT gets no result
        final = await settle.confirm_all(db, user, decisions, now)
        final = [dataclasses.replace(d, key=id_of_row[d.key]) for d in final]
        if final:
            await db.execute(Reconciliation.__table__.insert(),
                             [settle.reconciliation_values(store_id, d, now) for d in final])

        results = _count_results(final)
        response = _build_preview(analysis, batch_id=batch_id, account_id=account_id, stored_ids=stored_ids,
                                  results=results)
        summary = response.model_dump(mode="json", by_alias=True)
        summary["statement_end_time"] = _statement_end_time(analysis)      # Q-M10-27 (spec 8, ADR header)
        batch.result_summary = summary
        audit(db, store_id=store_id, user_id=user.id, module="RECONCILIATION", action="IMPORT_STATEMENT",
              entity="BankStatementImport", entity_id=batch_id,
              summary=(f"Nhập sao kê {analysis.profile_code}: {response.new_rows} dòng mới, "
                       f"{response.duplicate_rows} dòng trùng, {len(response.invalid_rows)} dòng lỗi"),
              after={"import_batch_id": str(batch_id), "account_id": str(account_id),
                     "profile_code": analysis.profile_code, "total_rows": response.total_rows,
                     "credit_rows": response.credit_rows, "debit_rows": response.debit_rows,
                     "new_rows": response.new_rows, "duplicate_rows": response.duplicate_rows,
                     "results": results.model_dump()})
        await db.flush()
        return response

    @staticmethod
    async def _insert_transactions(db: AsyncSession, user: User, request: ImportRequest,
                                   analysis: StatementAnalysis, candidates: list, batch_id: uuid.UUID,
                                   now: datetime) -> dict[uuid.UUID, str]:
        """INSERT ... ON CONFLICT DO NOTHING RETURNING: a row already stored for the account is not returned (it is a
        duplicate row: not written, earlier result untouched, BR-M10-08). Returns {new id: source_transaction_id}."""
        inserted: dict[uuid.UUID, str] = {}
        for start in range(0, len(candidates), _INSERT_CHUNK):
            chunk = candidates[start:start + _INSERT_CHUNK]
            values = [{
                "id": new_uuid7(), "store_id": user.store_id, "account_id": request.account_id,
                "source_transaction_id": r.source_transaction_id, "provider": analysis.provider,
                "transaction_time": r.txn.transaction_time, "imported_at": now, "amount": r.txn.amount,
                "balance_after_txn": r.txn.balance_after_txn, "description": r.txn.description or None,
                "counterparty_name": r.txn.counterparty_name, "counterparty_account": r.txn.counterparty_account_masked,
                "transaction_type": r.txn.transaction_type.value, "data_source": BankDataSource.STATEMENT_IMPORT.value,
                "import_batch_id": batch_id,
            } for r in chunk]
            rows = (await db.execute(
                pg_insert(BankTransaction).values(values)
                .on_conflict_do_nothing(index_elements=["account_id", "source_transaction_id"])
                .returning(BankTransaction.id, BankTransaction.source_transaction_id))).all()
            inserted.update({row[0]: row[1] for row in rows})
        return inserted

    @staticmethod
    async def _existing_ids(db: AsyncSession, store_id: uuid.UUID, account_id: uuid.UUID,
                            ids: list[str]) -> set[str]:
        found: set[str] = set()
        for start in range(0, len(ids), _IN_CLAUSE_CHUNK):
            chunk = ids[start:start + _IN_CLAUSE_CHUNK]
            rows = await db.scalars(select(BankTransaction.source_transaction_id).where(
                BankTransaction.store_id == store_id, BankTransaction.account_id == account_id,
                BankTransaction.source_transaction_id.in_(chunk)))
            found.update(rows.all())
        return found
