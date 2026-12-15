"""M10 Đối soát ngân hàng: nhập sao kê, tự khớp theo mã chuyển khoản, xử lý sai lệch (BR-REC-01..09).

Quy tắc đáng chú ý:
- Chỉ khớp tiền vào (CREDIT) với MỘT khoản thanh toán (`InvoicePayment`) qua `transfer_code`; so số tiền của
  chính khoản đó, không so tổng hóa đơn (BR-REC-02).
- Xác nhận khoản thanh toán dùng lại đúng hàm của M5 (`confirm_into_ledger`, `finish_if_paid`), nên sổ quỹ chỉ
  đổi qua `post_transaction`. Nhập sao kê không bao giờ ghi đè số dư (BR-REC-06).
- Thứ tự khóa theo M5: hóa đơn -> tài khoản. Mỗi cửa hàng chỉ chạy một lần nhập tại một thời điểm.
- Xem trước (`dry_run`) chạy đúng đường ghi thật rồi ROLLBACK, nên kết quả dự kiến luôn bằng kết quả ghi.
"""
from __future__ import annotations

import asyncio
import hashlib
import re
import uuid
from datetime import date, datetime, timedelta, timezone
from typing import Optional

from sqlalchemy import and_, func, or_, select, tuple_
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError, not_found, validation_error
from app.core.ids import new_uuid7
from app.core.pagination import build_page, decode_cursor, decode_time_id_cursor, encode_time_id_cursor
from app.core.search import LIKE_ESCAPE, contains_pattern
from app.db.enum import (
    AccountStatus, AccountType, BankDataSource, BankTxnType, ConfirmationSource, ExpenseType, PaymentStatus,
    ProcessingStatus, ReconciliationResult, ResolutionAction,
)
from app.db.models.account import Account
from app.db.models.audit import AuditLog
from app.db.models.bank import BankTransaction
from app.db.models.expense import ExpenseCategory
from app.db.models.invoice import Invoice, InvoicePayment
from app.db.models.ledger import Reconciliation
from app.db.models.store import Store
from app.db.models.user import User
from app.modules.expenses.service import ExpenseService, ExpenseSpec
from app.modules.pos import lifecycle, payments as payment_ops, repository as pos_repository
from app.modules.pos.identifiers import TRANSFER_CODE_ALPHABET, TRANSFER_CODE_PREFIX, TRANSFER_CODE_RANDOM_LENGTH
from app.modules.reconciliation import statement
from app.modules.reconciliation.review import (
    DEFAULT_REVIEW_HOURS, SEEN_RESULTS, open_amount, open_amount_sql, seen_on_statement, unverified_manual_conditions,
)
from app.modules.reconciliation.schemas import (
    AccountBalanceCheck, BankTransactionOut, BankTransactionPage, ColumnMapping, Dashboard, ImportSummary,
    InvalidRow, ManualBankTransactionRequest, MatchCounts, PaymentBrief, ReconciliationDetail, ReconciliationOut,
    ResolveRequest, ResultCount, UnverifiedPayment, UnverifiedPaymentPage,
)
from app.modules.notifications.service import notify
from app.services.audit import audit
from app.services.ledger import utcnow, vn_day_start_utc, vn_next_day_start_utc

AUDIT_MODULE = "RECONCILIATION"
MAX_INVALID_ROWS_RETURNED = 100
SUGGESTION_LIMIT = 5

R = ReconciliationResult
UNHANDLED = ProcessingStatus.UNHANDLED.value
RESOLVED = ProcessingStatus.RESOLVED.value
MANUAL_SHORT = "MANUAL_CONFIRMED_SHORT"

_CLOSING_ACTIONS = [ResolutionAction.RECORD_OTHER_INCOME.value, ResolutionAction.REFUND_CUSTOMER.value,
                    ResolutionAction.CLASSIFY_NON_REVENUE.value]
_TRANSFER_CODE = re.compile(
    rf"(?=({TRANSFER_CODE_PREFIX}[{TRANSFER_CODE_ALPHABET}]{{{TRANSFER_CODE_RANDOM_LENGTH}}}))")


def transfer_code_candidates(description: Optional[str]) -> list[str]:
    """Possible transfer codes in a transfer content, ignoring case, spaces, punctuation and diacritics."""
    text = statement.fold(description or "").replace(" ", "").upper()
    return list(dict.fromkeys(m.group(1) for m in _TRANSFER_CODE.finditer(text)))


def allowed_actions(rec: Reconciliation, *, remainder_collectable: bool = True) -> list[str]:
    """What the owner may do with a result (M10-R6). `remainder_collectable` = the invoice of an UNDERPAID line is
    still waiting (see `_remainder_collectable`); once it expired, COLLECT_REMAINDER is no longer offered."""
    if rec.processing_status != UNHANDLED:
        return []
    if rec.result == R.UNMATCHED.value:
        return [ResolutionAction.MATCH_TO_PAYMENT.value, *_CLOSING_ACTIONS]
    if rec.result == R.UNDERPAID.value:
        if rec.discrepancy_reason == MANUAL_SHORT:
            # the full payment is already in the cashbook: posting an income here would count the money twice
            return [ResolutionAction.CLASSIFY_NON_REVENUE.value]
        return [*([ResolutionAction.COLLECT_REMAINDER.value] if remainder_collectable else []), *_CLOSING_ACTIONS]
    return list(_CLOSING_ACTIONS)


def _out(txn: BankTransaction, rec: Optional[Reconciliation]) -> dict:
    return {
        "id": txn.id, "account_id": txn.account_id, "transaction_time": txn.transaction_time,
        "imported_at": txn.imported_at, "amount": txn.amount, "transaction_type": txn.transaction_type,
        "description": txn.description, "balance_after_txn": txn.balance_after_txn,
        "data_source": txn.data_source, "import_batch_id": txn.import_batch_id,
        "reconciliation": ReconciliationOut.model_validate(rec) if rec is not None else None,
    }


def _payment_brief(payment: InvoicePayment, invoice_code: str, invoice_status: str) -> PaymentBrief:
    return PaymentBrief(
        id=payment.id, invoice_id=payment.invoice_id, invoice_code=invoice_code, invoice_status=invoice_status,
        payment_amount=payment.payment_amount, status=payment.status,
        confirmation_source=payment.confirmation_source, transfer_code=payment.transfer_code,
        created_at=payment.created_at, confirmed_at=payment.confirmed_at)


class ReconciliationService:
    # ------------------------------------------------------------------ dùng chung
    @staticmethod
    async def _bank_account(db: AsyncSession, store_id: uuid.UUID, account_id: uuid.UUID) -> Account:
        account = (await db.execute(
            select(Account).where(Account.id == account_id, Account.store_id == store_id))).scalar_one_or_none()
        if account is None:
            raise not_found("Không tìm thấy tài khoản.")
        if account.account_type != AccountType.BANK.value:
            raise AppError("IMPORT_ACCOUNT_NOT_BANK", "Chỉ nhập sao kê cho tài khoản ngân hàng.", 422,
                           {"account_type": account.account_type})
        return account

    @staticmethod
    async def _remainder_collectable(db: AsyncSession, store_id: uuid.UUID, rec: Reconciliation,
                                     now: datetime) -> bool:
        """COLLECT_REMAINDER needs the invoice still waiting and its transfer payment still pending (M10-R6).
        Read only: an overdue invoice is reported as not collectable here and expired by the next write."""
        if (rec.result != R.UNDERPAID.value or rec.discrepancy_reason == MANUAL_SHORT
                or rec.processing_status != UNHANDLED or rec.invoice_id is None):
            return False
        invoice = await pos_repository.load_invoice(db, store_id, rec.invoice_id)
        if invoice is None or not invoice.is_pending or lifecycle.is_due(invoice, now):
            return False
        payment = next((p for p in invoice.payments if p.id == rec.payment_id), None)
        return payment is not None and payment.status == PaymentStatus.PENDING.value

    @staticmethod
    async def _lock_store(db: AsyncSession, store_id: uuid.UUID) -> None:
        """One writer of bank lines at a time per store (import, webhook), so two never lock the same invoices in
        opposite order and a line delivered twice at once is inserted once."""
        await db.execute(select(func.pg_advisory_xact_lock(func.hashtext(f"m10-import:{store_id}"))))

    @staticmethod
    async def _reconcile(
        db: AsyncSession, store_id: uuid.UUID, user_id: Optional[uuid.UUID], txn: BankTransaction,
        payment_id: Optional[uuid.UUID], now: datetime, *, manual: bool = False,
    ) -> dict:
        """
        Decide the result of one money-in line against a payment and apply its cashbook effect (BR-REC-02/03/09).
        Returns the fields of the Reconciliation row. `manual` = the owner picked the payment by hand: a payment
        that cannot take the money is then an error instead of an UNMATCHED result.
        """
        def unmatched(reason: str, **link) -> dict:
            if manual:
                raise AppError("PAYMENT_NOT_PENDING", "Khoản thanh toán này không nhận được giao dịch.", 409,
                               {"reason": reason})
            return {"result": R.UNMATCHED.value, "discrepancy_reason": reason, "processing_status": UNHANDLED,
                    **link}

        if payment_id is None:
            return unmatched("NO_TRANSFER_CODE")
        invoice_id = await db.scalar(select(InvoicePayment.invoice_id).where(
            InvoicePayment.id == payment_id, InvoicePayment.store_id == store_id,
            InvoicePayment.transfer_code.is_not(None)))
        if invoice_id is None:
            raise not_found("Không tìm thấy khoản thanh toán chuyển khoản.")
        invoice = await pos_repository.load_invoice(db, store_id, invoice_id, for_update=True)
        payment = next(p for p in invoice.payments if p.id == payment_id)
        link = {"payment_id": payment.id, "invoice_id": invoice.id, "expected_amount": payment.payment_amount}
        if payment.account_id != txn.account_id:
            return unmatched("ACCOUNT_MISMATCH", **link)
        await lifecycle.expire_invoice_if_due(db, invoice, now=now)  # an overdue invoice never comes back to life

        link["difference_amount"] = diff = txn.amount - payment.payment_amount
        if payment.status == PaymentStatus.PENDING.value:
            if diff < 0:
                return {"result": R.UNDERPAID.value, "processing_status": UNHANDLED, **link}
            accounts = await payment_ops.lock_accounts(db, store_id, [payment.account_id])
            await payment_ops.confirm_into_ledger(
                db, payment, accounts[payment.account_id], invoice, user_id=user_id,
                source=ConfirmationSource.BANK_MATCH, now=now)
            await lifecycle.finish_if_paid(db, invoice, now=now, actor_id=user_id)
            result = R.MATCHED if diff == 0 else R.OVERPAID
        elif payment.status == PaymentStatus.CONFIRMED.value:
            already = await db.scalar(select(Reconciliation.id).where(
                Reconciliation.payment_id == payment.id, Reconciliation.result.in_(SEEN_RESULTS),
                Reconciliation.bank_transaction_id != txn.id).limit(1))
            if already is not None:
                del link["difference_amount"]
                return unmatched("PAYMENT_ALREADY_MATCHED", **link)
            if diff < 0:
                return {"result": R.UNDERPAID.value, "discrepancy_reason": MANUAL_SHORT,
                        "processing_status": UNHANDLED, **link}
            result = R.MANUAL_CONFIRMED  # money is already in the cashbook: no second ledger row
        else:
            del link["difference_amount"]
            expired = payment.status == PaymentStatus.EXPIRED.value
            return unmatched("EXPIRED_PAYMENT" if expired else "PAYMENT_CANCELLED", **link)
        return {"result": result.value, "processing_status": RESOLVED if diff == 0 else UNHANDLED, **link}

    @staticmethod
    async def _reconcile_new(
        db: AsyncSession, store_id: uuid.UUID, user_id: Optional[uuid.UUID], txn: BankTransaction,
        payment_by_code: dict[str, uuid.UUID], now: datetime,
    ) -> Reconciliation:
        codes = transfer_code_candidates(txn.description)
        payment_id = next((payment_by_code[c] for c in codes if c in payment_by_code), None)
        fields = await ReconciliationService._reconcile(db, store_id, user_id, txn, payment_id, now)
        rec = Reconciliation(id=new_uuid7(), store_id=store_id, bank_transaction_id=txn.id,
                             reconciliation_time=now, actual_amount=txn.amount, **fields)
        db.add(rec)
        await db.flush()  # the next line of the same statement must see this result
        return rec

    @staticmethod
    async def _payments_by_code(db: AsyncSession, store_id: uuid.UUID,
                                txns: list[BankTransaction]) -> dict[str, uuid.UUID]:
        codes = {c for t in txns for c in transfer_code_candidates(t.description)}
        if not codes:
            return {}
        rows = (await db.execute(select(InvoicePayment.transfer_code, InvoicePayment.id).where(
            InvoicePayment.store_id == store_id, InvoicePayment.transfer_code.in_(codes)))).all()
        return {code: payment_id for code, payment_id in rows}

    # ------------------------------------------------------------------ nhập sao kê
    @staticmethod
    async def get_mapping(db: AsyncSession, user: User, account_id: uuid.UUID) -> Optional[ColumnMapping]:
        await ReconciliationService._bank_account(db, user.store_id, account_id)
        settings = await lifecycle.load_store_settings(db, user.store_id)
        saved = (settings.get("bank_import_mapping") or {}).get(str(account_id))
        return ColumnMapping.model_validate(saved) if saved else None

    @staticmethod
    async def _save_mapping(db: AsyncSession, store_id: uuid.UUID, account_id: uuid.UUID,
                            mapping: ColumnMapping) -> None:
        store = (await db.execute(select(Store).where(Store.id == store_id).with_for_update())).scalar_one()
        settings = store.settings or {}
        store.settings = {**settings, "bank_import_mapping": {
            **(settings.get("bank_import_mapping") or {}), str(account_id): mapping.model_dump()}}

    @staticmethod
    async def put_mapping(db: AsyncSession, user: User, account_id: uuid.UUID,
                          mapping: ColumnMapping) -> ColumnMapping:
        await ReconciliationService._bank_account(db, user.store_id, account_id)
        await ReconciliationService._save_mapping(db, user.store_id, account_id, mapping)
        audit(db, store_id=user.store_id, user_id=user.id, module=AUDIT_MODULE, action="UPDATE",
              entity="BankImportMapping", entity_id=account_id, summary="Cập nhật cột sao kê của tài khoản")
        await db.commit()
        return mapping

    @staticmethod
    async def import_statement(
        db: AsyncSession, user: User, *, content: bytes, filename: str, import_batch_id: uuid.UUID,
        account_id: uuid.UUID, mapping: Optional[ColumnMapping], dry_run: bool,
    ) -> ImportSummary:
        store_id, user_id = user.store_id, user.id  # plain values: `user` is expired by the dry-run rollback
        await ReconciliationService._lock_store(db, store_id)
        previous = await db.scalar(select(AuditLog.after_data).where(
            AuditLog.store_id == store_id, AuditLog.function_module == AUDIT_MODULE,
            AuditLog.action_type == "IMPORT", AuditLog.target_id == str(import_batch_id)))
        if previous is not None:  # same batch sent again: the stored result, nothing is written
            return ImportSummary.model_validate(previous)

        await ReconciliationService._bank_account(db, store_id, account_id)
        grid = await asyncio.to_thread(statement.read_table, content, filename)
        explicit = mapping is not None
        mapping = (mapping or await ReconciliationService.get_mapping(db, user, account_id)
                   or statement.detect_mapping(grid))
        if mapping is None:
            raise AppError("IMPORT_MAPPING_REQUIRED", "Chưa xác định được các cột của tệp sao kê.", 422,
                           {"preview": statement.preview(grid)})
        rows, invalid = statement.parse_rows(grid, mapping)
        if not rows:
            raise AppError("IMPORT_FILE_INVALID", "Không đọc được dòng giao dịch nào theo các cột đã chọn.", 422,
                           {"reason": "NO_ROWS", "invalid_rows": invalid[:MAX_INVALID_ROWS_RETURNED],
                            "preview": statement.preview(grid)})

        ids = [r.source_transaction_id for r in rows]
        existing = set((await db.execute(select(BankTransaction.source_transaction_id).where(
            BankTransaction.account_id == account_id, BankTransaction.source_transaction_id.in_(ids)))).scalars())
        now = utcnow()
        txns = [
            BankTransaction(
                id=new_uuid7(), store_id=store_id, account_id=account_id,
                source_transaction_id=r.source_transaction_id, transaction_time=r.transaction_time,
                imported_at=now, amount=r.amount, balance_after_txn=r.balance, description=r.description,
                transaction_type=r.transaction_type, data_source=BankDataSource.STATEMENT_IMPORT.value,
                import_batch_id=import_batch_id, batch_seq=seq, raw_payload={"row": r.row, "file": filename[:255]})
            for seq, r in enumerate(rows) if r.source_transaction_id not in existing
        ]
        db.add_all(txns)
        await db.flush()

        credits = [t for t in txns if t.transaction_type == BankTxnType.CREDIT.value]
        payment_by_code = await ReconciliationService._payments_by_code(db, store_id, credits)
        counts: dict[str, int] = {}
        for txn in credits:
            rec = await ReconciliationService._reconcile_new(db, store_id, user_id, txn, payment_by_code, now)
            counts[rec.result.lower()] = counts.get(rec.result.lower(), 0) + 1

        summary = ImportSummary(
            import_batch_id=import_batch_id, dry_run=dry_run, account_id=account_id, mapping=mapping,
            date_from=rows[0].transaction_time, date_to=rows[-1].transaction_time, total_rows=len(rows),
            credit_rows=sum(r.transaction_type == BankTxnType.CREDIT.value for r in rows),
            debit_rows=sum(r.transaction_type == BankTxnType.DEBIT.value for r in rows),
            new_rows=len(txns), duplicate_rows=len(rows) - len(txns), invalid_count=len(invalid),
            invalid_rows=[InvalidRow(**i) for i in invalid[:MAX_INVALID_ROWS_RETURNED]],
            results=MatchCounts(**counts),
            statement_end_balance=next((r.balance for r in reversed(rows) if r.balance is not None), None))
        if dry_run:
            await db.rollback()
            return summary

        if explicit:
            await ReconciliationService._save_mapping(db, store_id, account_id, mapping)
        audit(db, store_id=store_id, user_id=user_id, module=AUDIT_MODULE, action="IMPORT", entity="BankImport",
              entity_id=import_batch_id, after=summary.model_dump(mode="json"),
              summary=(f"Nhập sao kê {filename[:100]}: {len(txns)} dòng mới, {summary.duplicate_rows} dòng đã có, "
                       f"{len(invalid)} dòng lỗi"))
        needs_review = sum(counts.get(k, 0) for k in ("unmatched", "underpaid", "overpaid"))
        if needs_review:
            await notify(db, store_id=store_id, event_type="BANK_TRANSFER_REVIEW", entity_type="bank_import",
                         entity_id=import_batch_id, permission="reconciliation.manage", exclude_user_id=user_id,
                         data={"count": needs_review})
        await db.commit()
        return summary

    @staticmethod
    async def create_manual(db: AsyncSession, user: User,
                            payload: ManualBankTransactionRequest) -> tuple[ReconciliationDetail, bool]:
        """Type one bank line by hand when there is no file. Returns (line, created)."""
        store_id = user.store_id
        await ReconciliationService._bank_account(db, store_id, payload.account_id)
        moment = payload.transaction_time.astimezone(timezone.utc)
        existing = await db.get(BankTransaction, payload.id)
        if existing is not None:
            same = (existing.store_id == store_id and existing.account_id == payload.account_id
                    and existing.amount == payload.amount and existing.transaction_time == moment
                    and existing.transaction_type == payload.transaction_type.value
                    and existing.description == payload.description)
            if not same:
                raise AppError("DUPLICATE_REQUEST", "Mã giao dịch này đã được dùng với nội dung khác.", 409,
                               {"id": str(payload.id)})
            return await ReconciliationService._detail(db, store_id, existing), False

        now = utcnow()
        txn = BankTransaction(
            id=payload.id, store_id=store_id, account_id=payload.account_id,
            source_transaction_id=f"M:{payload.id}", transaction_time=moment, imported_at=now,
            amount=payload.amount, description=payload.description,
            transaction_type=payload.transaction_type.value, data_source=BankDataSource.MANUAL.value)
        db.add(txn)
        await db.flush()
        if txn.transaction_type == BankTxnType.CREDIT.value:
            payment_by_code = await ReconciliationService._payments_by_code(db, store_id, [txn])
            await ReconciliationService._reconcile_new(db, store_id, user.id, txn, payment_by_code, now)
        audit(db, store_id=store_id, user_id=user.id, module=AUDIT_MODULE, action="CREATE",
              entity="BankTransaction", entity_id=txn.id,
              summary=f"Nhập tay giao dịch ngân hàng {txn.transaction_type} {txn.amount:,}")
        await db.commit()
        return await ReconciliationService._detail(db, store_id, txn), True

    @staticmethod
    async def record_provider_line(
        db: AsyncSession, *, store_id: uuid.UUID, account_id: uuid.UUID, source_transaction_id: str,
        transaction_time: datetime, amount: int, transaction_type: BankTxnType, description: Optional[str],
        balance: Optional[int], data_source: BankDataSource, raw_payload: dict,
    ) -> tuple[BankTransaction, Optional[Reconciliation], bool]:
        """
        Record one line pushed by a provider (webhook) and match it like a statement line, with no acting user.
        Same (account, source id) again: the stored line, nothing written. Returns (line, result, created);
        the caller audits and commits.
        """
        await ReconciliationService._lock_store(db, store_id)
        existing = (await db.execute(select(BankTransaction).where(
            BankTransaction.account_id == account_id,
            BankTransaction.source_transaction_id == source_transaction_id))).scalar_one_or_none()
        if existing is not None:
            if existing.amount != amount or existing.transaction_type != transaction_type.value:
                raise AppError("DUPLICATE_REQUEST", "Mã giao dịch này đã được ghi với nội dung khác.", 409,
                               {"source_transaction_id": source_transaction_id})
            rec = await db.scalar(select(Reconciliation).where(Reconciliation.bank_transaction_id == existing.id))
            return existing, rec, False

        now = utcnow()
        txn = BankTransaction(
            id=new_uuid7(), store_id=store_id, account_id=account_id, source_transaction_id=source_transaction_id,
            transaction_time=transaction_time, imported_at=now, amount=amount, balance_after_txn=balance,
            description=description, transaction_type=transaction_type.value, data_source=data_source.value,
            raw_payload=raw_payload)
        db.add(txn)
        await db.flush()
        rec = None
        if transaction_type == BankTxnType.CREDIT:
            payment_by_code = await ReconciliationService._payments_by_code(db, store_id, [txn])
            rec = await ReconciliationService._reconcile_new(db, store_id, None, txn, payment_by_code, now)
            if rec.processing_status == UNHANDLED:
                # nobody is watching the reconciliation screen when a webhook arrives: push it to the owner
                await notify(db, store_id=store_id, event_type="BANK_TRANSFER_REVIEW", entity_type="reconciliation",
                             entity_id=rec.id, permission="reconciliation.manage")
        return txn, rec, True

    # ------------------------------------------------------------------ đọc
    @staticmethod
    async def list_transactions(
        db: AsyncSession, user: User, *, only_reconciled: bool, account_id: Optional[uuid.UUID],
        transaction_type: Optional[BankTxnType], result: Optional[ReconciliationResult],
        processing_status: Optional[ProcessingStatus], date_from: Optional[date], date_to: Optional[date],
        import_batch_id: Optional[uuid.UUID], q: Optional[str], limit: int, cursor: Optional[str],
    ) -> BankTransactionPage:
        """Bank lines, newest first, each with its reconciliation result (none for money-out lines)."""
        after = decode_time_id_cursor(cursor)
        conds = [BankTransaction.store_id == user.store_id]
        if account_id is not None:
            conds.append(BankTransaction.account_id == account_id)
        if transaction_type is not None:
            conds.append(BankTransaction.transaction_type == transaction_type.value)
        if result is not None:
            conds.append(Reconciliation.result == result.value)
        if processing_status is not None:
            conds.append(Reconciliation.processing_status == processing_status.value)
        if date_from is not None:
            conds.append(BankTransaction.transaction_time >= vn_day_start_utc(date_from))
        if date_to is not None:
            conds.append(BankTransaction.transaction_time < vn_next_day_start_utc(date_to))
        if import_batch_id is not None:
            conds.append(BankTransaction.import_batch_id == import_batch_id)
        if q and q.strip():
            conds.append(BankTransaction.description.ilike(contains_pattern(q), escape=LIKE_ESCAPE))
        if after is not None:
            conds.append(tuple_(BankTransaction.transaction_time, BankTransaction.id) < tuple_(*after))

        rows = (await db.execute(
            select(BankTransaction, Reconciliation)
            .join(Reconciliation, Reconciliation.bank_transaction_id == BankTransaction.id,
                  isouter=not only_reconciled)
            .where(*conds).order_by(BankTransaction.transaction_time.desc(), BankTransaction.id.desc())
            .limit(limit + 1))).all()
        page = rows[:limit]
        return BankTransactionPage(
            items=[BankTransactionOut(**_out(txn, rec)) for txn, rec in page],
            next_cursor=(encode_time_id_cursor(page[-1][0].transaction_time, page[-1][0].id)
                         if len(rows) > limit else None))

    @staticmethod
    async def _detail(db: AsyncSession, store_id: uuid.UUID, txn: BankTransaction) -> ReconciliationDetail:
        rec = (await db.execute(select(Reconciliation).where(Reconciliation.bank_transaction_id == txn.id)
                                .execution_options(populate_existing=True))).scalar_one_or_none()
        payment = None
        suggestions: list[PaymentBrief] = []
        brief = select(InvoicePayment, Invoice.invoice_code, Invoice.status).join(
            Invoice, Invoice.id == InvoicePayment.invoice_id).where(InvoicePayment.store_id == store_id)
        if rec is not None and rec.payment_id is not None:
            row = (await db.execute(brief.where(InvoicePayment.id == rec.payment_id)
                                    .execution_options(populate_existing=True))).one()
            payment = _payment_brief(*row)
        if rec is not None and rec.result == R.UNMATCHED.value and rec.processing_status == UNHANDLED:
            # BR-REC-02 step 5: same amount, nearest in time; shown to the owner, never matched automatically
            waiting = or_(
                InvoicePayment.status == PaymentStatus.PENDING.value,
                and_(InvoicePayment.status == PaymentStatus.CONFIRMED.value,
                     InvoicePayment.confirmation_source == ConfirmationSource.MANUAL.value, ~seen_on_statement()))
            distance = func.abs(func.extract("epoch", InvoicePayment.created_at - txn.transaction_time))
            rows = (await db.execute(brief.where(
                InvoicePayment.account_id == txn.account_id, InvoicePayment.transfer_code.is_not(None),
                InvoicePayment.payment_amount == txn.amount, waiting,
            ).order_by(distance).limit(SUGGESTION_LIMIT))).all()
            suggestions = [_payment_brief(*row) for row in rows]
        actions: list[str] = []
        if rec is not None:
            collectable = await ReconciliationService._remainder_collectable(db, store_id, rec, utcnow())
            actions = allowed_actions(rec, remainder_collectable=collectable)
        return ReconciliationDetail(**_out(txn, rec), payment=payment, suggestions=suggestions, allowed_actions=actions)

    @staticmethod
    async def get(db: AsyncSession, user: User, reconciliation_id: uuid.UUID) -> ReconciliationDetail:
        txn = (await db.execute(
            select(BankTransaction).join(Reconciliation, Reconciliation.bank_transaction_id == BankTransaction.id)
            .where(Reconciliation.id == reconciliation_id, Reconciliation.store_id == user.store_id)
        )).scalar_one_or_none()
        if txn is None:
            raise not_found("Không tìm thấy kết quả đối soát.")
        return await ReconciliationService._detail(db, user.store_id, txn)

    @staticmethod
    async def unverified_payments(db: AsyncSession, user: User, *, limit: int,
                                  cursor: Optional[str]) -> UnverifiedPaymentPage:
        """Payments confirmed by hand whose money has not shown up on any statement after the grace time (M10-R9)."""
        store_id = user.store_id
        offset = decode_cursor(cursor)
        settings = await lifecycle.load_store_settings(db, store_id)
        now = utcnow()
        deadline = now - timedelta(hours=settings.get("manual_confirm_review_hours", DEFAULT_REVIEW_HOURS))
        conds = unverified_manual_conditions(store_id, deadline)
        total, total_amount = (await db.execute(select(
            func.count(), func.coalesce(func.sum(InvoicePayment.payment_amount), 0)).where(*conds))).one()
        rows = (await db.execute(
            select(InvoicePayment, Invoice.invoice_code, Account.name, User.full_name)
            .join(Invoice, Invoice.id == InvoicePayment.invoice_id)
            .join(Account, Account.id == InvoicePayment.account_id)
            .outerjoin(User, User.id == InvoicePayment.confirmed_by)
            .where(*conds).order_by(InvoicePayment.confirmed_at, InvoicePayment.id)
            .limit(limit + 1).offset(offset))).all()
        items = [
            UnverifiedPayment(
                payment_id=p.id, invoice_id=p.invoice_id, invoice_code=code, account_id=p.account_id,
                account_name=account_name, payment_amount=p.payment_amount, transfer_code=p.transfer_code,
                confirmed_at=p.confirmed_at, confirmed_by=p.confirmed_by, confirmed_by_name=confirmer,
                hours_waiting=int((now - p.confirmed_at).total_seconds() // 3600))
            for p, code, account_name, confirmer in rows
        ]
        page = build_page(items, limit, offset, int(total))
        return UnverifiedPaymentPage(**page, total_amount=int(total_amount))

    @staticmethod
    async def dashboard(db: AsyncSession, user: User, *, date_from: Optional[date],
                        date_to: Optional[date]) -> Dashboard:
        store_id = user.store_id
        conds = [Reconciliation.store_id == store_id]
        if date_from is not None:
            conds.append(BankTransaction.transaction_time >= vn_day_start_utc(date_from))
        if date_to is not None:
            conds.append(BankTransaction.transaction_time < vn_next_day_start_utc(date_to))
        waiting = func.sum(open_amount_sql())
        grouped = (await db.execute(
            select(Reconciliation.result, Reconciliation.processing_status, func.count(),
                   func.sum(Reconciliation.actual_amount), waiting)
            .join(BankTransaction, BankTransaction.id == Reconciliation.bank_transaction_id).where(*conds)
            .group_by(Reconciliation.result, Reconciliation.processing_status)
            .order_by(Reconciliation.result, Reconciliation.processing_status))).all()
        pending = [g for g in grouped if g[1] == UNHANDLED]

        latest = {row.account_id: row for row in (await db.execute(
            select(BankTransaction.account_id, BankTransaction.balance_after_txn, BankTransaction.transaction_time)
            .where(BankTransaction.store_id == store_id, BankTransaction.balance_after_txn.is_not(None))
            .distinct(BankTransaction.account_id)
            .order_by(BankTransaction.account_id, BankTransaction.transaction_time.desc(),
                      BankTransaction.imported_at.desc(), BankTransaction.batch_seq.desc()))).all()}
        imported = dict((await db.execute(
            select(BankTransaction.account_id, func.max(BankTransaction.imported_at))
            .where(BankTransaction.store_id == store_id).group_by(BankTransaction.account_id))).all())
        accounts = (await db.execute(select(Account).where(
            Account.store_id == store_id, Account.account_type == AccountType.BANK.value,
            Account.status != AccountStatus.CLOSED.value).order_by(Account.name, Account.id))).scalars().all()
        unverified = await ReconciliationService.unverified_payments(db, user, limit=1, cursor=None)
        return Dashboard(
            counts=[ResultCount(result=g[0], processing_status=g[1], count=g[2], amount=int(g[3])) for g in grouped],
            pending_count=sum(g[2] for g in pending), pending_amount=sum(int(g[4]) for g in pending),
            unverified_payment_count=unverified.total,
            accounts=[
                AccountBalanceCheck(
                    account_id=a.id, account_name=a.name, book_balance=a.current_balance,
                    statement_balance=latest[a.id].balance_after_txn if a.id in latest else None,
                    statement_time=latest[a.id].transaction_time if a.id in latest else None,
                    difference=latest[a.id].balance_after_txn - a.current_balance if a.id in latest else None,
                    last_imported_at=imported.get(a.id))
                for a in accounts
            ])

    # ------------------------------------------------------------------ xử lý sai lệch
    @staticmethod
    async def resolve(db: AsyncSession, user: User, reconciliation_id: uuid.UUID,
                      payload: ResolveRequest) -> ReconciliationDetail:
        """Handle one discrepancy by a named action with a reason, written to the operation history (M10-R6)."""
        store_id = user.store_id
        rec = (await db.execute(select(Reconciliation).where(
            Reconciliation.id == reconciliation_id, Reconciliation.store_id == store_id)
            .with_for_update().execution_options(populate_existing=True))).scalar_one_or_none()
        if rec is None:
            raise not_found("Không tìm thấy kết quả đối soát.")
        if rec.processing_status != UNHANDLED:
            raise AppError("RECONCILIATION_ALREADY_RESOLVED", "Kết quả đối soát này đã được xử lý.", 409)
        now = utcnow()
        allowed = allowed_actions(
            rec, remainder_collectable=await ReconciliationService._remainder_collectable(db, store_id, rec, now))
        action = payload.action
        if action.value not in allowed:
            raise AppError("RESOLUTION_NOT_ALLOWED", "Hành động không phù hợp với kết quả đối soát.", 422,
                           {"result": rec.result, "allowed_actions": allowed})
        txn = await db.get(BankTransaction, rec.bank_transaction_id)
        before = {"result": rec.result, "processing_status": rec.processing_status,
                  "payment_id": str(rec.payment_id) if rec.payment_id else None}
        status = RESOLVED

        if action == ResolutionAction.MATCH_TO_PAYMENT:
            if payload.payment_id is None:
                raise validation_error("payment_id", "required")
            fields = await ReconciliationService._reconcile(
                db, store_id, user.id, txn, payload.payment_id, now, manual=True)
            status = fields.pop("processing_status")
            rec.discrepancy_reason = None
            for name, value in fields.items():
                setattr(rec, name, value)
            rec.reconciliation_time = now
        elif action == ResolutionAction.COLLECT_REMAINDER:
            await ReconciliationService._collect_remainder(db, user, rec, txn, now)
        elif action == ResolutionAction.RECORD_OTHER_INCOME:
            if payload.category_id is None:
                raise validation_error("category_id", "required")
            category_type = await db.scalar(select(ExpenseCategory.type).where(
                ExpenseCategory.id == payload.category_id, ExpenseCategory.store_id == store_id))
            if category_type is None:
                raise not_found("Không tìm thấy danh mục.")
            if category_type != ExpenseType.OTHER_INCOME.value:
                raise validation_error("category_id", "must be an OTHER_INCOME category")
            expense = await ExpenseService.post_expense(db, user, ExpenseSpec(
                id=new_uuid7(), category_id=payload.category_id, account_id=txn.account_id,
                amount=open_amount(rec), expense_time=txn.transaction_time, recipient_name=None,
                description=f"Đối soát ngân hàng: {payload.note}",
                request_hash=hashlib.sha256(f"reconciliation:{rec.id}".encode()).hexdigest()))
            rec.expense_id = expense.id
        elif action == ResolutionAction.CLASSIFY_NON_REVENUE:
            if payload.non_revenue_reason is None:
                raise validation_error("non_revenue_reason", "required")
            rec.non_revenue_reason = payload.non_revenue_reason.value
        # REFUND_CUSTOMER: the excess never entered the cashbook, so there is nothing to post (M10-R6)

        rec.processing_status = status
        rec.resolution_action = action.value
        rec.resolution_note = payload.note
        rec.processed_by = user.id
        rec.processed_at = now
        audit(db, store_id=store_id, user_id=user.id, module=AUDIT_MODULE, action="RESOLVE",
              entity="Reconciliation", entity_id=rec.id, before=before,
              after={"result": rec.result, "processing_status": rec.processing_status, "action": action.value,
                     "payment_id": str(rec.payment_id) if rec.payment_id else None,
                     "expense_id": str(rec.expense_id) if rec.expense_id else None,
                     "non_revenue_reason": rec.non_revenue_reason},
              summary=f"Xử lý đối soát {action.value} cho giao dịch {txn.amount:,}: {payload.note}")
        await db.commit()
        return await ReconciliationService._detail(db, store_id, txn)

    @staticmethod
    async def _collect_remainder(db: AsyncSession, user: User, rec: Reconciliation, txn: BankTransaction,
                                 now: datetime) -> None:
        """
        Underpaid transfer on an invoice still waiting: take what arrived as the transfer payment and leave the
        rest of the invoice to be collected another way (M5-R10). The pending payment is lowered to the amount
        received instead of being cancelled and recreated; the original amount stays in the operation history.
        """
        invoice = await pos_repository.load_invoice(db, user.store_id, rec.invoice_id, for_update=True)
        payment = next(p for p in invoice.payments if p.id == rec.payment_id)
        if not invoice.is_pending or lifecycle.is_due(invoice, now) or payment.status != PaymentStatus.PENDING.value:
            raise AppError("PAYMENT_NOT_PENDING", "Hóa đơn không còn chờ thanh toán nên không thu tiếp được.", 409,
                           {"invoice_status": invoice.status, "payment_status": payment.status})
        accounts = await payment_ops.lock_accounts(db, user.store_id, [payment.account_id])
        account = accounts[payment.account_id]
        audit(db, store_id=user.store_id, user_id=user.id, module=AUDIT_MODULE, action="COLLECT_REMAINDER",
              entity="InvoicePayment", entity_id=payment.id,
              before={"payment_amount": payment.payment_amount}, after={"payment_amount": txn.amount},
              summary=f"{invoice.invoice_code}: nhận {txn.amount:,} thay cho khoản {payment.payment_amount:,}")
        payment.payment_amount = txn.amount
        payment.payment_fee = payment_ops.payment_fee(account, txn.amount)
        await payment_ops.confirm_into_ledger(
            db, payment, account, invoice, user_id=user.id, source=ConfirmationSource.BANK_MATCH, now=now)
        await lifecycle.finish_if_paid(db, invoice, now=now, actor_id=user.id)
        rec.result = R.MATCHED.value
        rec.expected_amount = txn.amount
        rec.difference_amount = 0
        rec.discrepancy_reason = "COLLECTED_PARTIAL"
