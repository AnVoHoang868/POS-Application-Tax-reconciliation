"""POST /reconciliation/{id}/resolve (SPEC M10 5.5, 7.6.5; ADR-M10-0001 8.1, 8.3, D-05, D-07).

One database transaction per call. Lock order (ADR 8.1): the `reconciliations` row first (level 1), then the invoice
(level 2, M5 `lock_invoices_of`), then the account (level 4, through M5 / M9). No advisory lock: a resolve never touches
rows of an import that is still running. `lock_timeout` 5 s and `statement_timeout` 60 s; a lock that is not granted in
time answers `409 STATE_CONFLICT {reason: LOCK_TIMEOUT}` (Q-M10-30).

Each result is resolved ONCE: the second call gets `409 RECONCILIATION_ALREADY_RESOLVED`. Exactly one OperationHistory row
of module RECONCILIATION per resolve (before / after data, the note); M5 and M9 still write their own domain rows
(`CONFIRM_PAYMENT_BANK_MATCH`, `COLLECT_REMAINDER_BANK_MATCH`, expense `CREATE`) in the same transaction, as the import does.

Actions (table 5.5, P-09: OVERPAID has no MATCH_TO_PAYMENT):
 * MATCH_TO_PAYMENT   UNMATCHED (not EXPIRED_PAYMENT): a PENDING payment of the same account whose `payment_amount` equals
                      the transaction amount (Q-M10-20), confirmed through `bank_match.confirm_by_bank_match`.
 * RECORD_OTHER_INCOME UNMATCHED, OVERPAID: M9 `post_expense` into the transaction's account (the whole amount, or the
                      excess for OVERPAID), dated `transaction_time`, description = the note (Q-M10-31).
 * REFUND_CUSTOMER    UNMATCHED + EXPIRED_PAYMENT, OVERPAID: a decision only, no ledger row (BR-M10-21).
 * COLLECT_REMAINDER  UNDERPAID while the invoice is still PENDING_PAYMENT: M5 `collect_remainder`.
 * IGNORE             any unhandled result.
"""
from __future__ import annotations

import hashlib
import logging
import uuid

from sqlalchemy import select
from sqlalchemy.exc import DBAPIError, IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError, not_found, validation_error
from app.core.ids import new_uuid7
from app.db.enum import ExpenseType, ReconciliationProcessingStatus, ReconciliationResult
from app.db.models.bank import BankTransaction
from app.db.models.reconciliation import Reconciliation
from app.db.models.user import User
from app.modules.expenses.categories import CategoryService
from app.modules.expenses.service import ExpenseService, ExpenseSpec
from app.modules.pos import bank_match
from app.modules.pos.bank_match import CollectStatus, ConfirmStatus
from app.modules.reconciliation import queries, rules
from app.modules.reconciliation import txn_guard
from app.modules.reconciliation.rules import Action
from app.modules.reconciliation.schemas import ReconDetail, ResolveRequest
from app.services.audit import audit
from app.services.ledger import utcnow

logger = logging.getLogger("app.reconciliation.resolve")


def _not_allowed(reason: str, **details) -> AppError:
    return AppError("RESOLUTION_NOT_ALLOWED", "Hành động không phù hợp với kết quả đối soát này", 422,
                    {"reason": reason, **details})


def _payment_not_pending() -> AppError:
    return AppError("PAYMENT_NOT_PENDING", "Khoản thanh toán không còn ở trạng thái chờ", 409)


def _already_resolved() -> AppError:
    return AppError("RECONCILIATION_ALREADY_RESOLVED", "Kết quả đối soát này đã được xử lý", 409)


def check_shape(req: ResolveRequest) -> None:
    """`payment_id` only with MATCH_TO_PAYMENT, `category_id` only with RECORD_OTHER_INCOME; each required where used."""
    action = Action(req.action)
    if action is Action.MATCH_TO_PAYMENT and req.payment_id is None:
        raise validation_error("payment_id", "Bắt buộc khi khớp tay với một khoản thanh toán")
    if action is not Action.MATCH_TO_PAYMENT and req.payment_id is not None:
        raise validation_error("payment_id", "Chỉ dùng với MATCH_TO_PAYMENT")
    if action is Action.RECORD_OTHER_INCOME and req.category_id is None:
        raise validation_error("category_id", "Bắt buộc khi ghi khoản thu khác")
    if action is not Action.RECORD_OTHER_INCOME and req.category_id is not None:
        raise validation_error("category_id", "Chỉ dùng với RECORD_OTHER_INCOME")


def _state(rec: Reconciliation) -> dict:
    return {"result": rec.result, "discrepancy_reason": rec.discrepancy_reason,
            "processing_status": rec.processing_status,
            "payment_id": str(rec.payment_id) if rec.payment_id else None,
            "expected_amount": rec.expected_amount, "actual_amount": rec.actual_amount}


class ResolutionService:
    @staticmethod
    async def resolve(db: AsyncSession, user: User, recon_id: uuid.UUID, req: ResolveRequest) -> ReconDetail:
        store_id, actor_id = user.store_id, user.id
        check_shape(req)
        try:
            await txn_guard.set_local_timeouts(db)
            await ResolutionService._resolve(db, user, recon_id, req)
            await db.commit()
        except AppError:
            await db.rollback()
            raise
        except IntegrityError as exc:
            await db.rollback()
            if "uq_recon_payment_settled" in str(exc.orig):      # another bank transaction settled the payment first
                raise _payment_not_pending() from None
            mapped = txn_guard.map_db_error(exc)
            if mapped is not None:
                raise mapped from None
            raise
        except DBAPIError as exc:
            await db.rollback()
            mapped = txn_guard.map_db_error(exc, lock_busy=AppError(
                "STATE_CONFLICT", "Dữ liệu đang được thao tác khác giữ, vui lòng thử lại", 409,
                {"reason": "LOCK_TIMEOUT"}))                  # 55P03; 57014 -> 503 OPERATION_TIMEOUT
            if mapped is not None:
                raise mapped from None
            raise
        except Exception:
            await db.rollback()
            raise
        logger.info("m10 resolve store=%s reconciliation=%s action=%s", store_id, recon_id, req.action)
        return await queries.get_detail(db, store_id, recon_id, utcnow())

    @staticmethod
    async def _resolve(db: AsyncSession, user: User, recon_id: uuid.UUID, req: ResolveRequest) -> None:
        store_id = user.store_id
        rec = (await db.execute(                                                   # level 1: the result row
            select(Reconciliation).where(Reconciliation.id == recon_id, Reconciliation.store_id == store_id)
            .with_for_update().execution_options(populate_existing=True))).scalar_one_or_none()
        if rec is None:
            raise not_found("Không tìm thấy kết quả đối soát.")
        if rec.processing_status != rules.UNHANDLED:
            raise _already_resolved()
        action = Action(req.action)
        if action not in rules.static_actions(rec.result, rec.discrepancy_reason, rec.processing_status):
            raise _not_allowed("ACTION_NOT_ALLOWED_FOR_RESULT")
        txn = (await db.execute(select(BankTransaction).where(
            BankTransaction.id == rec.bank_transaction_id, BankTransaction.store_id == store_id))).scalar_one()
        now = utcnow()                                                             # after the lock: mốc 4
        before = _state(rec)

        if action is Action.MATCH_TO_PAYMENT:
            extra = await ResolutionService._match(db, user, rec, txn, req.payment_id, now)
        elif action is Action.RECORD_OTHER_INCOME:
            extra = await ResolutionService._income(db, user, rec, txn, req.category_id, req.note)
        elif action is Action.COLLECT_REMAINDER:
            extra = await ResolutionService._collect(db, user, rec, now)
        else:                                                                      # REFUND_CUSTOMER, IGNORE: no ledger
            extra = {}

        rec.processing_status = (ReconciliationProcessingStatus.IGNORED if action is Action.IGNORE
                                 else ReconciliationProcessingStatus.RESOLVED).value
        rec.resolution_action = action.value
        rec.resolution_note = req.note
        rec.processed_by = user.id
        rec.processed_at = now
        rec.updated_at = now
        audit(db, store_id=store_id, user_id=user.id, module="RECONCILIATION", action="RESOLVE",
              entity="Reconciliation", entity_id=rec.id, summary=f"Xử lý sai lệch đối soát: {action.value}",
              before=before,
              after={**_state(rec), "resolution_action": action.value, "resolution_note": req.note,
                     "processed_by": str(user.id), **extra})
        await db.flush()

    # ---------------------------------------------------------------------------------------------- MATCH_TO_PAYMENT
    @staticmethod
    async def _match(db: AsyncSession, user: User, rec: Reconciliation, txn: BankTransaction,
                     payment_id: uuid.UUID, now) -> dict:
        store_id = user.store_id
        first = (await bank_match.get_snapshots(db, store_id, [payment_id])).get(payment_id)
        if first is None:                                                          # unknown or another store: 404
            raise not_found("Không tìm thấy khoản thanh toán.")
        if first.account_id != txn.account_id:
            raise _not_allowed("PAYMENT_ACCOUNT_MISMATCH")
        snap = (await bank_match.lock_invoices_of(db, store_id, [payment_id])).get(payment_id)    # level 2
        if snap is None:
            raise not_found("Không tìm thấy khoản thanh toán.")
        if snap.status != "PENDING" or snap.invoice_status != "PENDING_PAYMENT":
            raise _payment_not_pending()
        if snap.amount != txn.amount:                                              # BR-M10-26, Q-M10-20
            raise _not_allowed("AMOUNT_MISMATCH", expected=snap.amount, actual=txn.amount)
        outcome = await bank_match.confirm_by_bank_match(
            db, store_id=store_id, payment_id=payment_id, actor_id=user.id, now=now)
        if outcome.status is not ConfirmStatus.CONFIRMED:
            raise _payment_not_pending()
        rec.result = ReconciliationResult.MATCHED.value
        rec.discrepancy_reason = None
        rec.payment_id = payment_id
        rec.expected_amount = snap.amount
        rec.actual_amount = txn.amount
        return {"confirmed_payment_id": str(payment_id)}

    # ---------------------------------------------------------------------------------------------- RECORD_OTHER_INCOME
    @staticmethod
    async def _income(db: AsyncSession, user: User, rec: Reconciliation, txn: BankTransaction,
                      category_id: uuid.UUID, note: str) -> dict:
        category = await CategoryService.get_in_store(db, user.store_id, category_id)
        if category is None:
            raise not_found("Không tìm thấy danh mục.")
        if category.type != ExpenseType.OTHER_INCOME.value:                        # Q-M10-31
            raise validation_error("category_id", "Danh mục phải là loại thu khác")
        amount = rules.recorded_income_amount(rec.result, rec.expected_amount, rec.actual_amount)
        spec = ExpenseSpec(
            id=new_uuid7(), category_id=category.id, account_id=txn.account_id, amount=amount,
            expense_time=txn.transaction_time, recipient_name=None, description=note,
            request_hash=hashlib.sha256(f"m10-resolve:{rec.id}".encode()).hexdigest())
        expense = await ExpenseService.post_expense(db, user, spec, commit=False)  # level 4 -> 5 (M9)
        return {"expense_id": str(expense.id), "expense_code": expense.expense_code, "recorded_amount": amount}

    # ---------------------------------------------------------------------------------------------- COLLECT_REMAINDER
    @staticmethod
    async def _collect(db: AsyncSession, user: User, rec: Reconciliation, now) -> dict:
        store_id = user.store_id
        if rec.payment_id is None or not 0 < rec.actual_amount < rec.expected_amount:
            raise _not_allowed("ACTION_NOT_ALLOWED_FOR_RESULT")
        old_id = rec.payment_id
        locked = await bank_match.lock_invoices_of(db, store_id, [old_id])         # level 2
        if old_id not in locked:
            raise _not_allowed("ACTION_NOT_ALLOWED_FOR_RESULT")
        outcome = await bank_match.collect_remainder(
            db, store_id=store_id, payment_id=old_id, received_amount=rec.actual_amount, new_payment_id=new_uuid7(),
            actor_id=user.id, now=now)
        if outcome.status is CollectStatus.INVOICE_NOT_PENDING:
            raise _not_allowed("INVOICE_NOT_PENDING")
        if outcome.status is CollectStatus.PAYMENT_MANUAL_CONFIRMED:
            raise _not_allowed("ACTION_NOT_ALLOWED_FOR_RESULT")
        if outcome.status is not CollectStatus.COLLECTED:
            raise _payment_not_pending()
        rec.payment_id = outcome.new_payment.payment_id     # the payment this bank transaction confirmed
        return {"cancelled_payment_id": str(old_id), "confirmed_payment_id": str(rec.payment_id),
                "received_amount": rec.actual_amount}
