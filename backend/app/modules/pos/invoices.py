"""Thao tác trên hóa đơn sau khi chốt: xem, thêm / hủy / xác nhận khoản thanh toán, hủy đơn chờ, biên lai."""
from __future__ import annotations

import uuid
from datetime import date
from typing import Optional

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError, not_found
from app.db.enum import AccountStatus, AccountType, ConfirmationSource, InvoiceStatus, PaymentMethod, PaymentStatus
from app.db.models.account import Account
from app.db.models.invoice import Invoice, InvoicePayment
from app.db.models.store import Store
from app.modules.pos import lifecycle, payments as payment_ops, repository
from app.modules.pos.actor import Actor
from app.modules.pos.identifiers import new_transfer_code
from app.modules.pos.schemas import PaymentInput, PaymentOptionResponse
from app.services.audit import audit
from app.services.ledger import utcnow
from app.services.subscription import ensure_writable


def _not_pending(invoice: Invoice, reason: str) -> AppError:
    return AppError("INVOICE_NOT_PENDING", "Hóa đơn không còn ở trạng thái chờ thanh toán.", 409,
                    {"status": invoice.status, "reason": reason})


class InvoiceService:
    # ==========================================
    # TRUY VẤN
    # ==========================================
    @staticmethod
    async def _load_visible(
        db: AsyncSession, actor: Actor, invoice_id: uuid.UUID, *, for_update: bool = False
    ) -> Invoice:
        """STAFF chỉ thấy hóa đơn của mình; hóa đơn người khác không phân biệt được với không tồn tại."""
        invoice = await repository.load_invoice(db, actor.store_id, invoice_id, for_update=for_update)
        if invoice is None or (not actor.can_view_all_invoices and invoice.created_by != actor.user_id):
            raise not_found("Không tìm thấy hóa đơn.")
        return invoice

    @staticmethod
    async def get_invoice(db: AsyncSession, actor: Actor, invoice_id: uuid.UUID) -> Invoice:
        """Xem hóa đơn; hóa đơn chờ đã quá hạn được hủy ngay lúc truy cập (M5-R7)."""
        invoice = await InvoiceService._load_visible(db, actor, invoice_id)
        if lifecycle.is_due(invoice, utcnow()):
            await lifecycle.expire_invoice_by_id(db, actor.store_id, invoice_id)
            invoice = await InvoiceService._load_visible(db, actor, invoice_id)
        return invoice

    @staticmethod
    async def list_invoices(
        db: AsyncSession, actor: Actor, *, status: Optional[str], customer_id: Optional[uuid.UUID],
        created_by: Optional[uuid.UUID], from_date: Optional[date], to_date: Optional[date], q: Optional[str],
        limit: int, offset: int, product_id: Optional[uuid.UUID] = None, payment_method: Optional[str] = None,
        date_basis: str = "created",
    ) -> tuple[list[Invoice], int]:
        return await repository.list_invoices(
            db, actor.store_id, created_by=created_by if actor.can_view_all_invoices else actor.user_id,
            status=status, customer_id=customer_id, from_date=from_date, to_date=to_date, q=q,
            limit=limit, offset=offset, product_id=product_id, payment_method=payment_method,
            date_basis=date_basis,
        )

    @staticmethod
    async def payment_options(db: AsyncSession, store_id: uuid.UUID) -> list[PaymentOptionResponse]:
        """Tài khoản nhận tiền đang hoạt động, không kèm số dư (STAFF không được xem số dư)."""
        accounts = (await db.execute(
            select(Account).where(Account.store_id == store_id, Account.status == AccountStatus.ACTIVE.value)
            .order_by(Account.is_default.desc(), Account.name)
        )).scalars().all()
        return [
            PaymentOptionResponse(
                id=a.id, name=a.name, account_type=a.account_type, bank_name=a.bank_name,
                supports_qr=payment_ops.supports_qr(a), methods=_methods_of(a),
            ) for a in accounts
        ]

    @staticmethod
    async def receipt(db: AsyncSession, actor: Actor, invoice_id: uuid.UUID) -> tuple[Invoice, Store]:
        invoice = await InvoiceService.get_invoice(db, actor, invoice_id)
        store = (await db.execute(select(Store).where(Store.id == actor.store_id))).scalar_one()
        return invoice, store

    # ==========================================
    # KHÓA VÀ ĐIỀU KIỆN TRẠNG THÁI
    # ==========================================
    @staticmethod
    async def _lock(db: AsyncSession, actor: Actor, invoice_id: uuid.UUID) -> Invoice:
        return await InvoiceService._load_visible(db, actor, invoice_id, for_update=True)

    @staticmethod
    async def _require_open(db: AsyncSession, invoice: Invoice) -> None:
        """Chỉ hóa đơn đang chờ và chưa quá hạn mới nhận thao tác; quá hạn thì hủy ngay rồi báo lỗi."""
        if invoice.status == InvoiceStatus.COMPLETED.value:
            raise AppError("INVOICE_COMPLETED_IMMUTABLE", "Hóa đơn đã hoàn tất, không thể sửa hoặc hủy.", 409)
        if invoice.status == InvoiceStatus.CANCELLED.value:
            raise _not_pending(invoice, "CANCELLED")
        if await lifecycle.expire_invoice_if_due(db, invoice):
            await db.commit()
            raise _not_pending(invoice, "EXPIRED")

    @staticmethod
    async def _finish(db: AsyncSession, actor: Actor, invoice_id: uuid.UUID) -> Invoice:
        await db.commit()
        return await InvoiceService._load_visible(db, actor, invoice_id)

    # ==========================================
    # KHOẢN THANH TOÁN
    # ==========================================
    @staticmethod
    async def add_payment(
        db: AsyncSession, actor: Actor, invoice_id: uuid.UUID, spec: PaymentInput
    ) -> Invoice:
        """Thêm khoản thanh toán cho phần còn thiếu của hóa đơn đang chờ (M5-R10)."""
        await ensure_writable(db, actor.store_id)
        invoice = await InvoiceService._lock(db, actor, invoice_id)
        existing = next((p for p in invoice.payments if p.id == spec.id), None)
        if existing is not None:
            return InvoiceService._replay_payment(invoice, existing, spec)
        await InvoiceService._require_open(db, invoice)

        committed = sum(
            p.payment_amount for p in invoice.payments
            if p.status in (PaymentStatus.PENDING.value, PaymentStatus.CONFIRMED.value))
        remaining = invoice.payment_amount - committed
        if spec.amount > remaining:
            raise AppError("PAYMENT_AMOUNT_INVALID", "Số tiền vượt phần còn thiếu của hóa đơn.", 422,
                           {"remaining": remaining, "requested": spec.amount})

        accounts = await payment_ops.lock_accounts(db, actor.store_id, [spec.account_id])
        account = accounts[spec.account_id]
        payment_ops.validate_account(spec.method, account)
        now = utcnow()
        transfer = spec.method in payment_ops.TRANSFER_METHODS
        db.add(payment_ops.new_payment(
            payment_id=spec.id, invoice=invoice, account=account, method=spec.method, amount=spec.amount,
            tendered_amount=spec.tendered_amount,
            transfer_code=await new_transfer_code(db, actor.store_id) if transfer else None,
            expires_at=invoice.pending_expires_at if transfer else None, now=now,
        ))
        await db.flush()
        invoice = await repository.load_invoice(db, actor.store_id, invoice_id, for_update=True)
        await lifecycle.settle_invoice(db, invoice, accounts, now=now, actor_id=actor.user_id)
        audit(db, store_id=actor.store_id, user_id=actor.user_id, module=lifecycle.AUDIT_MODULE,
              action="ADD_PAYMENT", entity="Invoice", entity_id=invoice.id,
              summary=f"{invoice.invoice_code}: thêm khoản {spec.method.value} {spec.amount:,}")
        return await InvoiceService._finish(db, actor, invoice_id)

    @staticmethod
    def _replay_payment(invoice: Invoice, existing: InvoicePayment, spec: PaymentInput) -> Invoice:
        """Gửi lại cùng mã khoản: cùng nội dung thì trả hóa đơn hiện tại, khác nội dung thì từ chối."""
        same = (existing.payment_method == spec.method.value and existing.account_id == spec.account_id
                and existing.payment_amount == spec.amount)
        if not same:
            raise AppError("DUPLICATE_REQUEST", "Mã khoản thanh toán này đã được dùng với nội dung khác.", 409,
                           {"id": str(spec.id)})
        return invoice

    @staticmethod
    def _find_payment(invoice: Invoice, payment_id: uuid.UUID) -> InvoicePayment:
        payment = next((p for p in invoice.payments if p.id == payment_id), None)
        if payment is None:
            raise not_found("Không tìm thấy khoản thanh toán.")
        return payment

    @staticmethod
    async def cancel_payment(
        db: AsyncSession, actor: Actor, invoice_id: uuid.UUID, payment_id: uuid.UUID
    ) -> Invoice:
        """Hủy khoản chuyển khoản đang chờ để đổi phương thức (M5-R10)."""
        await ensure_writable(db, actor.store_id)
        invoice = await InvoiceService._lock(db, actor, invoice_id)
        payment = InvoiceService._find_payment(invoice, payment_id)
        await InvoiceService._require_open(db, invoice)
        if payment.status != PaymentStatus.PENDING.value:
            raise AppError("PAYMENT_NOT_PENDING", "Khoản thanh toán không còn ở trạng thái chờ.", 409,
                           {"status": payment.status})
        payment.status = PaymentStatus.CANCELLED.value
        audit(db, store_id=actor.store_id, user_id=actor.user_id, module=lifecycle.AUDIT_MODULE,
              action="CANCEL_PAYMENT", entity="Invoice", entity_id=invoice.id,
              summary=f"{invoice.invoice_code}: hủy khoản {payment.payment_method} {payment.payment_amount:,}")
        return await InvoiceService._finish(db, actor, invoice_id)

    @staticmethod
    async def confirm_payment(
        db: AsyncSession, actor: Actor, invoice_id: uuid.UUID, payment_id: uuid.UUID, note: Optional[str]
    ) -> Invoice:
        """Xác nhận thủ công khoản chuyển khoản (BR-POS-08); đủ 100% thì hóa đơn hoàn tất."""
        await ensure_writable(db, actor.store_id)
        invoice = await InvoiceService._lock(db, actor, invoice_id)
        payment = InvoiceService._find_payment(invoice, payment_id)
        if payment.status == PaymentStatus.CONFIRMED.value:
            return invoice  # gửi lại sau khi mạng chập chờn
        await InvoiceService._require_open(db, invoice)
        if payment.status != PaymentStatus.PENDING.value:
            raise AppError("PAYMENT_NOT_PENDING", "Khoản thanh toán không còn ở trạng thái chờ.", 409,
                           {"status": payment.status})

        now = utcnow()
        accounts = await payment_ops.lock_accounts(db, actor.store_id, [payment.account_id])
        await payment_ops.confirm_into_ledger(
            db, payment, accounts[payment.account_id], invoice, user_id=actor.user_id,
            source=ConfirmationSource.MANUAL, now=now)
        payment.note = note
        await lifecycle.finish_if_paid(db, invoice, now=now, actor_id=actor.user_id)
        audit(db, store_id=actor.store_id, user_id=actor.user_id, module=lifecycle.AUDIT_MODULE,
              action="CONFIRM_PAYMENT", entity="Invoice", entity_id=invoice.id,
              summary=(f"{invoice.invoice_code}: xác nhận thủ công khoản {payment.payment_method} "
                       f"{payment.payment_amount:,} (mã {payment.transfer_code})"))
        return await InvoiceService._finish(db, actor, invoice_id)

    @staticmethod
    async def cancel_pending(db: AsyncSession, actor: Actor, invoice_id: uuid.UUID, reason: str) -> Invoice:
        """Hủy hóa đơn đang chờ: hoàn tồn, hoàn khoản đã thu, trả voucher và điểm (M5-R11)."""
        await ensure_writable(db, actor.store_id)
        invoice = await InvoiceService._lock(db, actor, invoice_id)
        if invoice.status == InvoiceStatus.COMPLETED.value:
            raise AppError("INVOICE_COMPLETED_IMMUTABLE", "Hóa đơn đã hoàn tất, không thể sửa hoặc hủy.", 409)
        await lifecycle.cancel_pending_invoice(
            db, invoice, now=utcnow(), reason=reason, cancelled_by=actor.user_id, expired=False)
        return await InvoiceService._finish(db, actor, invoice_id)


def _methods_of(account: Account) -> list[str]:
    """Phương thức dùng được với tài khoản (thẻ về tài khoản ngân hàng; QR cần thông tin ngân hàng)."""
    if account.account_type == AccountType.CASH.value:
        return [PaymentMethod.CASH.value]
    if account.account_type == AccountType.E_WALLET.value:
        return [PaymentMethod.E_WALLET.value]
    methods = [PaymentMethod.CARD.value]
    if payment_ops.supports_qr(account):
        methods += [PaymentMethod.BANK_TRANSFER.value, PaymentMethod.VIETQR.value]
    return methods
