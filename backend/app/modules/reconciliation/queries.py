"""Read APIs of M10 (SPEC 7.6.3 - 7.6.9): bank transactions, reconciliation list and detail, manual confirmations
without money, dashboard. Read only: no INSERT / UPDATE / lock, no log of contents (R-09). `store_id` always from the
token; another store's id is indistinguishable from a missing one (404). Never returns `raw_payload` (the column does
not exist) nor a full counterparty account number (stored masked, `ck_bank_txn_counterparty_masked`).

Dates `from` / `to` are Vietnam calendar days, both ends included (spec 7.0). Money is an integer VND.
"""
from __future__ import annotations

import uuid
from datetime import date, datetime, timedelta
from typing import Iterable, Optional

from sqlalchemy import func, select, tuple_
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.db_snapshot import begin_snapshot
from app.core.errors import not_found, validation_error
from app.core.pagination import decode_time_id_cursor, encode_time_id_cursor
from app.db.enum import BankTxnType, ReconciliationProcessingStatus, ReconciliationResult
from app.db.models.bank import BankStatementImport, BankTransaction
from app.db.models.reconciliation import Reconciliation
from app.db.models.user import User
from app.modules.accounts.service import AccountService
from app.modules.pos import bank_match
from app.modules.reconciliation import matching, rules
from app.modules.reconciliation.schemas import (
    BankTxnBrief, BankTxnFull, BankTxnItem, BankTxnPage, Dashboard, DashboardAccount, ResultCounts,
    DashboardCountsByStatus, DashboardPending, DashboardUnverified, DateRange, ReconBrief, ReconDetail, ReconItem,
    ReconPage, RelatedPayment, ResolutionOut, SuggestionOut, UnverifiedItem, UnverifiedPage, UserRef,
)
from app.services import store_settings
from app.services.ledger import VN_TZ, vn_day_start_utc, vn_next_day_start_utc

IMPORT_WARNING_DAYS = 7                                   # Q-M10-10
RESULTS = tuple(r.value for r in ReconciliationResult)
STATUSES = tuple(s.value for s in ReconciliationProcessingStatus)
BANK_TXN_STATUSES = RESULTS + ("NOT_APPLICABLE",)
SETTLING = tuple(r.value for r in matching.SETTLING_RESULTS)    # the results behind `uq_recon_payment_settled`


def vn_iso(moment: Optional[datetime]) -> Optional[str]:
    return moment.astimezone(VN_TZ).isoformat() if moment is not None else None


def parse_csv(value: Optional[str], allowed: Iterable[str], field: str) -> Optional[list[str]]:
    """`a,b` -> ['a', 'b'] (spec 7.0). Absent / blank -> None; any value outside `allowed` -> 400 naming the field."""
    if value is None or not value.strip():
        return None
    allowed = tuple(allowed)
    items = [part.strip() for part in value.split(",") if part.strip()]
    if not items or any(item not in allowed for item in items):
        raise validation_error(field, "Giá trị không hợp lệ")
    return list(dict.fromkeys(items))


def day_bounds(date_from: Optional[date], date_to: Optional[date]) -> tuple[Optional[datetime], Optional[datetime]]:
    """[start of `from`, start of the day after `to`) in UTC; `from > to` -> 400."""
    if date_from is not None and date_to is not None and date_from > date_to:
        raise validation_error("from", "from phải nhỏ hơn hoặc bằng to")
    return (vn_day_start_utc(date_from) if date_from is not None else None,
            vn_next_day_start_utc(date_to) if date_to is not None else None)


def _brief(txn: BankTransaction, account_name: str) -> BankTxnBrief:
    return BankTxnBrief(
        id=txn.id, account_id=txn.account_id, account_name=account_name, transaction_time=vn_iso(txn.transaction_time),
        amount=txn.amount, description=txn.description, counterparty_name=txn.counterparty_name,
        counterparty_account=txn.counterparty_account)


def _full(txn: BankTransaction, account_name: str) -> BankTxnFull:
    return BankTxnFull(
        **_brief(txn, account_name).model_dump(), provider=txn.provider, imported_at=vn_iso(txn.imported_at),
        balance_after_txn=txn.balance_after_txn, transaction_type=txn.transaction_type, data_source=txn.data_source)


def recon_item(rec: Reconciliation, txn: BankTransaction, account_name: str) -> ReconItem:
    return ReconItem(
        id=rec.id, result=rec.result, discrepancy_reason=rec.discrepancy_reason,
        processing_status=rec.processing_status, resolution_action=rec.resolution_action, payment_id=rec.payment_id,
        expected_amount=rec.expected_amount, actual_amount=rec.actual_amount,
        difference_amount=rec.actual_amount - rec.expected_amount, bank_transaction=_brief(txn, account_name))


async def _user_names(db: AsyncSession, store_id: uuid.UUID, ids: Iterable[Optional[uuid.UUID]]) -> dict[uuid.UUID, str]:
    wanted = {i for i in ids if i is not None}
    if not wanted:
        return {}
    rows = (await db.execute(select(User.id, User.full_name).where(
        User.store_id == store_id, User.id.in_(wanted)))).all()
    return {r[0]: r[1] for r in rows}


# ------------------------------------------------------------------------------------------------------ GET /reconciliation
async def list_reconciliations(
    db: AsyncSession, store_id: uuid.UUID, *, results: Optional[list[str]], statuses: Optional[list[str]],
    date_from: Optional[date], date_to: Optional[date], limit: int, cursor: Optional[str],
) -> ReconPage:
    start, end = day_bounds(date_from, date_to)
    after = decode_time_id_cursor(cursor)
    q = (select(Reconciliation, BankTransaction)
         .join(BankTransaction, BankTransaction.id == Reconciliation.bank_transaction_id)
         .where(Reconciliation.store_id == store_id, BankTransaction.store_id == store_id))
    if results:
        q = q.where(Reconciliation.result.in_(results))
    if statuses:
        q = q.where(Reconciliation.processing_status.in_(statuses))
    if start is not None:
        q = q.where(BankTransaction.transaction_time >= start)
    if end is not None:
        q = q.where(BankTransaction.transaction_time < end)
    if after is not None:
        q = q.where(tuple_(BankTransaction.transaction_time, Reconciliation.id) < tuple_(*after))
    rows = (await db.execute(
        q.order_by(BankTransaction.transaction_time.desc(), Reconciliation.id.desc()).limit(limit + 1))).all()
    next_cursor = None
    if len(rows) > limit:
        rows = rows[:limit]
        next_cursor = encode_time_id_cursor(rows[-1][1].transaction_time, rows[-1][0].id)
    names = await AccountService.names(db, store_id, [txn.account_id for _, txn in rows])
    return ReconPage(items=[recon_item(rec, txn, names.get(txn.account_id, "")) for rec, txn in rows],
                     next_cursor=next_cursor, total=None)


# ------------------------------------------------------------------------------------------- GET /reconciliation/{id}
def _related(snap: bank_match.PaymentSnapshot) -> RelatedPayment:
    return RelatedPayment(
        payment_id=snap.payment_id, invoice_id=snap.invoice_id, invoice_code=snap.invoice_code,
        invoice_status=snap.invoice_status, transfer_code=snap.transfer_code, payment_amount=snap.amount,
        payment_status=snap.status, confirmation_source=snap.confirmation_source,
        confirmed_at=vn_iso(snap.confirmed_at), account_id=snap.account_id,
        pending_expires_at=vn_iso(snap.pending_expires_at))


def invoice_is_due(snap: Optional[bank_match.PaymentSnapshot], now: datetime) -> bool:
    return (snap is not None and snap.invoice_status == "PENDING_PAYMENT" and snap.pending_expires_at is not None
            and snap.pending_expires_at <= now)


async def get_detail(db: AsyncSession, store_id: uuid.UUID, recon_id: uuid.UUID, now: datetime) -> ReconDetail:
    row = (await db.execute(
        select(Reconciliation, BankTransaction)
        .join(BankTransaction, BankTransaction.id == Reconciliation.bank_transaction_id)
        .where(Reconciliation.id == recon_id, Reconciliation.store_id == store_id,
               BankTransaction.store_id == store_id)
        .execution_options(populate_existing=True))).first()
    if row is None:
        raise not_found("Không tìm thấy kết quả đối soát.")
    rec, txn = row
    account_name = (await AccountService.names(db, store_id, [txn.account_id])).get(txn.account_id, "")

    related = None
    if rec.payment_id is not None:
        related = (await bank_match.get_snapshots(db, store_id, [rec.payment_id])).get(rec.payment_id)

    suggestions: list[SuggestionOut] = []
    if (rec.result == ReconciliationResult.UNMATCHED and rec.processing_status == rules.UNHANDLED
            and rec.discrepancy_reason != rules.EXPIRED_PAYMENT):
        found = await bank_match.find_pending_suggestions(
            db, store_id, txn.account_id, txn.amount, txn.transaction_time)
        suggestions = [SuggestionOut(
            payment_id=s.payment_id, invoice_id=s.invoice_id, invoice_code=s.invoice_code,
            transfer_code=s.transfer_code, payment_amount=s.amount, created_at=vn_iso(s.created_at),
            same_amount=s.amount == txn.amount, difference_bp=abs(txn.amount - s.amount) * 10000 // s.amount)
            for s in found]

    resolution = None
    if rec.processed_at is not None:
        who = (await _user_names(db, store_id, [rec.processed_by])).get(rec.processed_by, "")
        resolution = ResolutionOut(action=rec.resolution_action, note=rec.resolution_note,
                                   processed_at=vn_iso(rec.processed_at),
                                   processed_by=UserRef(id=rec.processed_by, display_name=who))
    allowed = rules.dynamic_actions(rec.result, rec.discrepancy_reason, rec.processing_status, related,
                                    invoice_is_due=invoice_is_due(related, now))
    return ReconDetail(
        id=rec.id, result=rec.result, discrepancy_reason=rec.discrepancy_reason,
        processing_status=rec.processing_status, reconciliation_time=vn_iso(rec.reconciliation_time),
        expected_amount=rec.expected_amount, actual_amount=rec.actual_amount,
        difference_amount=rec.actual_amount - rec.expected_amount, bank_transaction=_full(txn, account_name),
        related_payment=_related(related) if related is not None else None, suggestions=suggestions,
        allowed_actions=[a.value for a in allowed], resolution=resolution)


# ------------------------------------------------------------------------------------------------- GET /bank-transactions
def _like_pattern(text: str) -> str:
    escaped = text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
    return f"%{escaped}%"


async def list_bank_transactions(
    db: AsyncSession, store_id: uuid.UUID, *, account_id: Optional[uuid.UUID], status: Optional[str],
    transaction_type: Optional[str], date_from: Optional[date], date_to: Optional[date],
    import_batch_id: Optional[uuid.UUID], q: Optional[str], limit: int, cursor: Optional[str],
) -> BankTxnPage:
    """`status` is the CURRENT reconciliation result, or NOT_APPLICABLE for a transaction without one (DEBIT).
    `q` (1..100 chars) searches `description` and `counterparty_name`, case-insensitive; never logged."""
    if status is not None and status not in BANK_TXN_STATUSES:
        raise validation_error("status", "Giá trị không hợp lệ")
    if transaction_type is not None and transaction_type not in tuple(t.value for t in BankTxnType):
        raise validation_error("transaction_type", "Giá trị không hợp lệ")
    start, end = day_bounds(date_from, date_to)
    needle = q.strip() if q is not None else None
    if needle is not None and not 1 <= len(needle) <= 100:
        raise validation_error("q", "q phải dài 1 đến 100 ký tự")
    after = decode_time_id_cursor(cursor)
    if account_id is not None and not await AccountService.exists_in_store(db, store_id, account_id):
        raise not_found("Không tìm thấy tài khoản.")

    query = (select(BankTransaction, Reconciliation)
             .outerjoin(Reconciliation, Reconciliation.bank_transaction_id == BankTransaction.id)
             .where(BankTransaction.store_id == store_id))
    if account_id is not None:
        query = query.where(BankTransaction.account_id == account_id)
    if status == "NOT_APPLICABLE":
        query = query.where(Reconciliation.id.is_(None))
    elif status is not None:
        query = query.where(Reconciliation.result == status)
    if transaction_type is not None:
        query = query.where(BankTransaction.transaction_type == transaction_type)
    if start is not None:
        query = query.where(BankTransaction.transaction_time >= start)
    if end is not None:
        query = query.where(BankTransaction.transaction_time < end)
    if import_batch_id is not None:
        query = query.where(BankTransaction.import_batch_id == import_batch_id)
    if needle:
        pattern = _like_pattern(needle)
        query = query.where(BankTransaction.description.ilike(pattern, escape="\\")
                            | BankTransaction.counterparty_name.ilike(pattern, escape="\\"))
    if after is not None:
        query = query.where(tuple_(BankTransaction.transaction_time, BankTransaction.id) < tuple_(*after))
    rows = (await db.execute(
        query.order_by(BankTransaction.transaction_time.desc(), BankTransaction.id.desc()).limit(limit + 1))).all()
    next_cursor = None
    if len(rows) > limit:
        rows = rows[:limit]
        next_cursor = encode_time_id_cursor(rows[-1][0].transaction_time, rows[-1][0].id)
    names = await AccountService.names(db, store_id, [txn.account_id for txn, _ in rows])
    items = []
    for txn, rec in rows:
        items.append(BankTxnItem(
            **_full(txn, names.get(txn.account_id, "")).model_dump(), source_transaction_id=txn.source_transaction_id,
            import_batch_id=txn.import_batch_id,
            reconciliation=ReconBrief(id=rec.id, result=rec.result, discrepancy_reason=rec.discrepancy_reason,
                                      processing_status=rec.processing_status) if rec is not None else None))
    return BankTxnPage(items=items, next_cursor=next_cursor, total=None)


# ------------------------------------------------------------------------------------ GET /reconciliation/unverified-payments
def settled_payment_ids(store_id: uuid.UUID):
    """The `Select` M10 hands to M5 (`list_unverified_manual`): payments already closed by a bank transaction."""
    return select(Reconciliation.payment_id).where(
        Reconciliation.store_id == store_id, Reconciliation.payment_id.is_not(None),
        Reconciliation.result.in_(SETTLING))


async def list_unverified(db: AsyncSession, store_id: uuid.UUID, *, limit: int, cursor: Optional[str],
                          now: datetime) -> UnverifiedPage:
    """M10-R9 / BR-REC-09: MANUAL confirmations older than `manual_confirm_review_hours` with no settling result.
    Exactly the grace period is not yet listed (strict `<`); `overdue_hours` is whole hours past the grace end."""
    grace_hours = store_settings.manual_confirm_review_hours(await store_settings.get(db, store_id))
    grace = timedelta(hours=grace_hours)
    after = decode_time_id_cursor(cursor)
    found = await bank_match.list_unverified_manual(
        db, store_id, now - grace, settled_payment_ids(store_id), after, limit + 1)
    next_cursor = None
    if len(found) > limit:
        found = found[:limit]
        last = found[-1].snapshot
        next_cursor = encode_time_id_cursor(last.confirmed_at, last.payment_id)
    items = []
    for item in found:
        snap = item.snapshot
        overdue = max(0, int((now - (snap.confirmed_at + grace)).total_seconds() // 3600))
        items.append(UnverifiedItem(
            payment_id=snap.payment_id, invoice_id=snap.invoice_id, invoice_code=snap.invoice_code,
            transfer_code=snap.transfer_code, payment_amount=snap.amount, account_id=snap.account_id,
            account_name=item.account_name, confirmed_at=vn_iso(snap.confirmed_at),
            confirmed_by=(UserRef(id=item.confirmed_by, display_name=item.confirmed_by_name or "")
                          if item.confirmed_by is not None else None),
            overdue_hours=overdue))
    return UnverifiedPage(grace_hours=grace_hours, items=items, next_cursor=next_cursor, total=None)


# --------------------------------------------------------------------------------------------- GET /reconciliation/dashboard
def _as_int(value) -> Optional[int]:
    try:
        return int(value) if value is not None else None
    except (TypeError, ValueError):
        return None


def _statement_time(value) -> Optional[str]:
    """`statement_end_time` as stored in the import summary (ISO with offset); re-rendered at +07:00, else None."""
    if not isinstance(value, str):
        return None
    try:
        return vn_iso(datetime.fromisoformat(value))
    except ValueError:
        return None


async def dashboard(db: AsyncSession, store_id: uuid.UUID, *, date_from: Optional[date], date_to: Optional[date],
                    now: datetime) -> Dashboard:
    """Overview (7.6.9). `counts_by_*` and `pending` honour `from`/`to` (on `transaction_time`); the rest does not.
    Writes nothing, never touches `Account.current_balance`. "Statement balance" comes from the LATEST import of each
    account (`result_summary.statement_end_balance` / `statement_end_time`, Q-M10-27), not from per-row balances."""
    start, end = day_bounds(date_from, date_to)
    await begin_snapshot(db)          # one consistent snapshot for every query below (caller read store_id already)

    q = select(Reconciliation.result, Reconciliation.processing_status, func.count(),
               func.coalesce(func.sum(Reconciliation.actual_amount), 0),
               func.coalesce(func.sum(Reconciliation.expected_amount), 0)).where(Reconciliation.store_id == store_id)
    if start is not None or end is not None:
        q = q.join(BankTransaction, BankTransaction.id == Reconciliation.bank_transaction_id)
        if start is not None:
            q = q.where(BankTransaction.transaction_time >= start)
        if end is not None:
            q = q.where(BankTransaction.transaction_time < end)
    groups = (await db.execute(q.group_by(Reconciliation.result, Reconciliation.processing_status))).all()

    by_result: dict[str, int] = {}
    by_status: dict[str, int] = {}
    pending_count = pending_amount = 0
    for result, status, count, actual, expected in groups:
        by_result[result] = by_result.get(result, 0) + count
        by_status[status] = by_status.get(status, 0) + count
        if status == rules.UNHANDLED:         # BR-M10-35: the part not yet in the books
            pending_count += count
            pending_amount += rules.recorded_income_amount(result, int(expected), int(actual))

    settings = await store_settings.get(db, store_id)
    grace_hours = store_settings.manual_confirm_review_hours(settings)
    unverified = await bank_match.count_unverified_manual(
        db, store_id, now - timedelta(hours=grace_hours), settled_payment_ids(store_id))

    newest = (select(
        BankStatementImport.account_id.label("account_id"), BankStatementImport.imported_at.label("imported_at"),
        BankStatementImport.result_summary["statement_end_balance"].astext.label("end_balance"),
        BankStatementImport.result_summary["statement_end_time"].astext.label("end_time"),
        func.row_number().over(partition_by=BankStatementImport.account_id,
                               order_by=(BankStatementImport.imported_at.desc(), BankStatementImport.id.desc()))
        .label("rn"))
        .where(BankStatementImport.store_id == store_id).subquery())
    latest = {row[0]: row for row in (await db.execute(
        select(newest.c.account_id, newest.c.imported_at, newest.c.end_balance, newest.c.end_time)
        .where(newest.c.rn == 1))).all()}

    accounts = []
    for account_id, name, status, book in await AccountService.bank_balances(db, store_id):
        last = latest.get(account_id)
        last_at = last[1] if last else None
        balance = _as_int(last[2]) if last else None
        accounts.append(DashboardAccount(
            account_id=account_id, account_name=name, account_status=status, last_import_at=vn_iso(last_at),
            import_overdue=last_at is None or now - last_at > timedelta(days=IMPORT_WARNING_DAYS),
            book_balance=book, statement_balance=balance,
            statement_balance_at=_statement_time(last[3]) if last and balance is not None else None,
            difference=balance - book if balance is not None else None))

    return Dashboard(
        period=DateRange(from_=date_from.isoformat() if date_from else None,
                         to=date_to.isoformat() if date_to else None),
        counts_by_result=ResultCounts.from_counter(by_result),
        counts_by_status=DashboardCountsByStatus(
            unhandled=by_status.get(ReconciliationProcessingStatus.UNHANDLED.value, 0),
            resolved=by_status.get(ReconciliationProcessingStatus.RESOLVED.value, 0),
            ignored=by_status.get(ReconciliationProcessingStatus.IGNORED.value, 0)),
        pending=DashboardPending(count=pending_count, amount=pending_amount),
        unverified_payments=DashboardUnverified(count=unverified, grace_hours=grace_hours),
        import_warning_days=IMPORT_WARNING_DAYS, accounts=accounts)


async def bank_txn_item(db: AsyncSession, store_id: uuid.UUID, txn_id: uuid.UUID) -> BankTxnItem:
    """One bank transaction as a list element of GET /bank-transactions (answer of POST /bank-transactions)."""
    row = (await db.execute(
        select(BankTransaction, Reconciliation)
        .outerjoin(Reconciliation, Reconciliation.bank_transaction_id == BankTransaction.id)
        .where(BankTransaction.id == txn_id, BankTransaction.store_id == store_id)
        .execution_options(populate_existing=True))).first()
    if row is None:
        raise not_found("Không tìm thấy giao dịch ngân hàng.")
    txn, rec = row
    name = (await AccountService.names(db, store_id, [txn.account_id])).get(txn.account_id, "")
    return BankTxnItem(
        **_full(txn, name).model_dump(), source_transaction_id=txn.source_transaction_id,
        import_batch_id=txn.import_batch_id,
        reconciliation=ReconBrief(id=rec.id, result=rec.result, discrepancy_reason=rec.discrepancy_reason,
                                  processing_status=rec.processing_status) if rec is not None else None)
