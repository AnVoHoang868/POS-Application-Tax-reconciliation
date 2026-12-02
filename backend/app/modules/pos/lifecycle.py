"""Vòng đời hóa đơn: hoàn tất, hủy khi còn chờ thanh toán và hết hạn (D9, M5-R7, M5-R11).

Mọi hàm giả định hóa đơn đã nạp đủ dòng, thanh toán và được khóa dòng (`FOR UPDATE`) bởi người gọi,
và người gọi commit sau khi hàm chạy xong.

Thứ tự khóa của M5: hóa đơn → sản phẩm → lô → tài khoản → (mã chứng từ) → voucher / điểm khách.
"""
from __future__ import annotations

import logging
import uuid
from datetime import datetime, time, timedelta, timezone
from typing import Optional

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError
from app.db.enum import ConfirmationSource, InvoiceLineType, InvoiceStatus, PaymentStatus, StockMovementType
from app.db.models.invoice import Invoice, InvoiceDetail
from app.db.models.store import Store
from app.modules.pos import payments as payment_ops
from app.modules.pos import repository
from app.modules.pos.stock import lock_batches_by_id, lock_products
from app.services.audit import audit
from app.services.ledger import VN_TZ, post_stock_movement, utcnow
from app.services.loyalty import adjust_points, loyalty_config
from app.services.vouchers import release_voucher

logger = logging.getLogger(__name__)

DEFAULT_PENDING_TIMEOUT_MINUTES = 15
AUDIT_MODULE = "POS"
WARRANTY_END_OF_DAY = time(23, 59, 59)


async def load_store_settings(db: AsyncSession, store_id: uuid.UUID) -> dict:
    return (await db.execute(select(Store.settings).where(Store.id == store_id))).scalar_one() or {}


def pending_timeout(store_settings: dict) -> timedelta:
    minutes = store_settings.get("pending_payment_timeout_minutes", DEFAULT_PENDING_TIMEOUT_MINUTES)
    return timedelta(minutes=minutes)


def warranty_end(sold_at: datetime, warranty_days: int) -> datetime:
    """Hết hạn bảo hành: cuối ngày (giờ Việt Nam) của ngày bán cộng số ngày bảo hành (M5-R5)."""
    last_day = sold_at.astimezone(VN_TZ).date() + timedelta(days=warranty_days)
    return datetime.combine(last_day, WARRANTY_END_OF_DAY, VN_TZ).astimezone(timezone.utc)


def is_due(invoice: Invoice, now: datetime) -> bool:
    return invoice.is_pending and invoice.pending_expires_at is not None and invoice.pending_expires_at <= now


async def settle_invoice(
    db: AsyncSession, invoice: Invoice, accounts: dict, *, now: datetime, actor_id: uuid.UUID,
) -> None:
    """
    Ghi sổ các khoản xác nhận ngay tại quầy (tiền mặt, thẻ, ví) đang chờ, cập nhật số đã thu;
    đủ 100% thì hoàn tất hóa đơn, còn khoản chuyển khoản thì giữ trạng thái chờ (M5-R7).
    """
    for payment in invoice.payments:
        if payment.status == PaymentStatus.PENDING.value and payment.payment_method in payment_ops.INSTANT_METHODS:
            await payment_ops.confirm_into_ledger(
                db, payment, accounts[payment.account_id], invoice, user_id=actor_id,
                source=ConfirmationSource.INSTANT, now=now)
    await finish_if_paid(db, invoice, now=now, actor_id=actor_id)


async def finish_if_paid(db: AsyncSession, invoice: Invoice, *, now: datetime, actor_id: uuid.UUID) -> None:
    """Cập nhật số đã thu từ các khoản đã xác nhận; đủ 100% thì hoàn tất hóa đơn."""
    invoice.paid_amount = sum(
        p.payment_amount for p in invoice.payments if p.status == PaymentStatus.CONFIRMED.value)
    if invoice.paid_amount == invoice.payment_amount:
        await complete_invoice(db, invoice, now=now, actor_id=actor_id)


async def complete_invoice(db: AsyncSession, invoice: Invoice, *, now: datetime, actor_id: uuid.UUID) -> None:
    """Mọi khoản đã xác nhận đủ 100%: hóa đơn hoàn tất, chụp hạn bảo hành, cộng điểm tích lũy (BR-POS-07)."""
    invoice.status = InvoiceStatus.COMPLETED.value
    invoice.completed_at = now
    invoice.pending_expires_at = None
    invoice.paid_amount = invoice.payment_amount

    for detail in invoice.details:
        if detail.serial_number and detail.warranty_days > 0:
            detail.warranty_start_date = now
            detail.warranty_end_date = warranty_end(now, detail.warranty_days)

    if invoice.customer_id is not None:
        config = loyalty_config(await load_store_settings(db, invoice.store_id))
        earned = config.points_earned(invoice.payment_amount)
        if earned > 0:
            try:
                await adjust_points(db, invoice.store_id, invoice.customer_id, earned)
            except AppError as exc:
                if exc.code != "NOT_FOUND":  # customer soft-deleted after the invoice was opened: no points, still complete
                    raise
            else:
                invoice.loyalty_points_earned = earned

    audit(db, store_id=invoice.store_id, user_id=actor_id, module=AUDIT_MODULE, action="COMPLETE",
          entity="Invoice", entity_id=invoice.id,
          summary=f"Hoàn tất hóa đơn {invoice.invoice_code}: thu {invoice.payment_amount:,}")


async def cancel_pending_invoice(
    db: AsyncSession, invoice: Invoice, *, now: datetime, reason: str,
    cancelled_by: Optional[uuid.UUID], expired: bool,
) -> None:
    """
    Hủy hóa đơn đang chờ thanh toán (hủy tay hoặc hết hạn): hoàn tồn, hoàn khoản đã xác nhận,
    đóng khoản đang chờ, trả voucher và điểm đã đổi.
    """
    if not invoice.is_pending:
        raise AppError("INVOICE_NOT_PENDING", "Hóa đơn không còn ở trạng thái chờ thanh toán.", 409,
                       {"status": invoice.status})
    store_id = invoice.store_id

    stock_lines = [d for d in invoice.details if d.line_type != InvoiceLineType.COMBO_PARENT.value]
    products = await lock_products(db, store_id, (d.product_id for d in stock_lines))
    batches = await lock_batches_by_id(db, store_id, (d.batch_id for d in stock_lines if d.batch_id))
    confirmed = [p for p in invoice.payments if p.status == PaymentStatus.CONFIRMED.value]
    accounts = await payment_ops.lock_accounts(db, store_id, (p.account_id for p in confirmed))

    _restock(db, invoice, stock_lines, products, batches, now=now, actor_id=cancelled_by)

    for payment in invoice.payments:
        if payment.status == PaymentStatus.CONFIRMED.value:
            await payment_ops.refund_from_ledger(
                db, payment, accounts[payment.account_id], invoice, user_id=cancelled_by, now=now)
        elif payment.status == PaymentStatus.PENDING.value:
            payment.status = PaymentStatus.EXPIRED.value if expired else PaymentStatus.CANCELLED.value

    if invoice.voucher_id is not None:
        await release_voucher(db, store_id, invoice.voucher_id)
    if invoice.customer_id is not None and invoice.loyalty_points_redeemed > 0:
        await _return_points(db, invoice)

    invoice.status = InvoiceStatus.CANCELLED.value
    invoice.cancelled_at = now
    invoice.cancelled_by = cancelled_by
    invoice.cancel_reason = reason
    invoice.paid_amount = 0

    audit(db, store_id=store_id, user_id=cancelled_by, module=AUDIT_MODULE,
          action="EXPIRE" if expired else "CANCEL", entity="Invoice", entity_id=invoice.id,
          summary=f"{'Hết hạn' if expired else 'Hủy'} hóa đơn chờ thanh toán {invoice.invoice_code}: {reason}")


def _restock(
    db: AsyncSession, invoice: Invoice, lines: list[InvoiceDetail], products: dict, batches: dict, *,
    now: datetime, actor_id: Optional[uuid.UUID],
) -> None:
    for line_no, line in enumerate(lines, start=1):
        product = products[line.product_id]
        if not product.is_inventory_tracked:
            continue
        post_stock_movement(
            db, product=product, quantity=line.quantity, movement_type=StockMovementType.SALE_CANCEL_IN.value,
            unit_cost=line.cost_price, ref_type=payment_ops.INVOICE_REF_TYPE, ref_id=invoice.id,
            created_by=actor_id, batch=batches.get(line.batch_id) if line.batch_id else None,
            occurred_at=now + timedelta(microseconds=line_no),
        )


async def _return_points(db: AsyncSession, invoice: Invoice) -> None:
    """Trả lại điểm đã đổi; khách đã xóa thì bỏ qua (điểm không còn ý nghĩa)."""
    try:
        await adjust_points(db, invoice.store_id, invoice.customer_id, invoice.loyalty_points_redeemed)
    except AppError as exc:
        if exc.code != "NOT_FOUND":
            raise


async def expire_invoice_if_due(db: AsyncSession, invoice: Invoice, *, now: Optional[datetime] = None) -> bool:
    """Hết hạn chờ thanh toán thì hủy hóa đơn (chưa commit). True khi đã hủy."""
    now = now or utcnow()
    if not is_due(invoice, now):
        return False
    await cancel_pending_invoice(db, invoice, now=now, reason="Quá hạn chờ thanh toán", cancelled_by=None,
                                 expired=True)
    return True


async def expire_invoice_by_id(db: AsyncSession, store_id: uuid.UUID, invoice_id: uuid.UUID) -> bool:
    """Tác vụ nền: khóa và hủy một hóa đơn quá hạn (bỏ qua nếu nơi khác đang xử lý). Tự commit."""
    invoice = await repository.load_invoice(db, store_id, invoice_id, for_update=True, skip_locked=True)
    if invoice is None or not await expire_invoice_if_due(db, invoice):
        await db.rollback()
        return False
    await db.commit()
    logger.info("Đã hủy hóa đơn quá hạn %s", invoice.invoice_code)
    return True
