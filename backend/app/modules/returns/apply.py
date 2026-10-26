"""Áp dụng một phiếu trả hàng vào kho, sổ quỹ, hóa đơn và điểm tích lũy (một giao dịch, người gọi commit).

Dùng chung cho tạo phiếu (không cần duyệt) và duyệt phiếu. Người gọi đã khóa dòng hóa đơn.
Thứ tự khóa của M8 cùng chiều với M5: hóa đơn → sản phẩm → lô → tài khoản → mã chứng từ → khách / voucher.

Ghi kho (D16, M8-R3):
- `restock = true` và lô còn hạn: một dòng `RETURN_IN` (tồn bán được tăng).
- `restock = false` hoặc lô đã hết hạn: `RETURN_IN` rồi `WRITE_OFF` cùng số lượng. Hai dòng bù nhau nên
  tồn bán được không tăng (I-01 vẫn đúng) và sổ kho vẫn thấy hàng hủy hỏng.
"""
from __future__ import annotations

import uuid
from datetime import datetime, timedelta
from decimal import Decimal
from typing import Optional

from sqlalchemy import func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError
from app.db.enum import (
    AccountStatus, AccountTxnType, AccountType, InvoiceLineType, InvoiceReturnStatus, RefundMethod,
    ReturnStatus, StockMovementType,
)
from app.db.models.account import Account
from app.db.models.customer import Customer
from app.db.models.invoice import Invoice
from app.db.models.return_order import ReturnOrder
from app.modules.pos.stock import lock_batches_by_id, lock_products
from app.services.audit import audit
from app.services.ledger import (
    VN_TZ, lock_account, next_document_code, post_stock_movement, post_transaction,
)
from app.services.loyalty import adjust_points
from app.services.vouchers import release_voucher

AUDIT_MODULE = "RETURN"
REF_TYPE = "RETURN_ORDER"
CODE_DOC_TYPE = "RETURN_ORDER"
CODE_PREFIX = "TH"

# Loại tài khoản chi tiền hoàn theo hình thức hoàn (BR-RET-03)
ACCOUNT_TYPES_FOR_REFUND: dict[str, frozenset[str]] = {
    RefundMethod.CASH.value: frozenset({AccountType.CASH.value}),
    RefundMethod.BANK_TRANSFER.value: frozenset({AccountType.BANK.value, AccountType.E_WALLET.value}),
}


def validate_refund_account(method: str, account: Account) -> None:
    if account.status != AccountStatus.ACTIVE.value:
        raise AppError("PAYMENT_ACCOUNT_INVALID", "Tài khoản chi tiền hoàn không hoạt động.", 422,
                       {"account_id": str(account.id), "reason": "ACCOUNT_NOT_ACTIVE"})
    if account.account_type not in ACCOUNT_TYPES_FOR_REFUND[method]:
        raise AppError("PAYMENT_ACCOUNT_INVALID", "Tài khoản chi tiền hoàn không phù hợp với hình thức hoàn tiền.", 422,
                       {"account_id": str(account.id), "reason": "ACCOUNT_TYPE_MISMATCH"})


def top_level_details(invoice: Invoice):
    """Dòng được phép trả trực tiếp: hàng thường và dòng cha combo (dòng con đi theo dòng cha)."""
    return [d for d in invoice.details if d.line_type != InvoiceLineType.COMBO_CHILD.value]


def recompute_return_status(invoice: Invoice) -> str:
    lines = top_level_details(invoice)
    if all(d.returned_quantity >= d.quantity for d in lines):
        return InvoiceReturnStatus.FULL.value
    if any(d.returned_quantity > 0 for d in lines):
        return InvoiceReturnStatus.PARTIAL.value
    return InvoiceReturnStatus.NONE.value


async def _prior_totals(db: AsyncSession, order: ReturnOrder) -> tuple[int, int, int]:
    """Tổng tiền hoàn, điểm đã thu hồi, điểm đã hoàn của các phiếu COMPLETED trước của hóa đơn."""
    row = (await db.execute(
        select(
            func.coalesce(func.sum(ReturnOrder.total_refund_amount), 0),
            func.coalesce(func.sum(ReturnOrder.loyalty_points_reversed), 0),
            func.coalesce(func.sum(ReturnOrder.loyalty_points_restored), 0),
        ).where(ReturnOrder.invoice_id == order.invoice_id, ReturnOrder.status == ReturnStatus.COMPLETED.value,
                ReturnOrder.id != order.id)
    )).one()
    return int(row[0]), int(row[1]), int(row[2])


async def _settle_loyalty(db: AsyncSession, order: ReturnOrder, invoice: Invoice, fully_returned: bool) -> None:
    """Thu hồi điểm đã tích và hoàn điểm khách đã đổi, theo tỷ lệ tiền đã hoàn (M8-R2, I-08)."""
    if invoice.customer_id is None or (invoice.loyalty_points_earned == 0 and invoice.loyalty_points_redeemed == 0):
        return
    prior_refund, prior_reversed, prior_restored = await _prior_totals(db, order)
    if fully_returned:
        reverse_cum, restore_cum = invoice.loyalty_points_earned, invoice.loyalty_points_redeemed
    elif invoice.payment_amount > 0:
        cum = prior_refund + order.total_refund_amount
        reverse_cum = invoice.loyalty_points_earned * cum // invoice.payment_amount
        restore_cum = invoice.loyalty_points_redeemed * cum // invoice.payment_amount
    else:
        return
    reverse = max(0, reverse_cum - prior_reversed)
    restore = max(0, restore_cum - prior_restored)
    if reverse == 0 and restore == 0:
        return

    customer = (await db.execute(
        select(Customer).where(Customer.id == invoice.customer_id, Customer.store_id == invoice.store_id)
        .with_for_update().execution_options(populate_existing=True)
    )).scalar_one_or_none()
    if customer is None or customer.is_deleted:
        return  # khách đã xóa: điểm không còn ý nghĩa
    reverse = min(reverse, customer.loyalty_points + restore)  # khách đã tiêu điểm: chỉ thu hồi phần còn lại
    delta = restore - reverse
    if delta != 0:
        await adjust_points(db, invoice.store_id, invoice.customer_id, delta)
    order.loyalty_points_reversed = reverse
    order.loyalty_points_restored = restore


async def apply_return(
    db: AsyncSession, order: ReturnOrder, invoice: Invoice, *, actor_id: uuid.UUID, now: datetime,
    action: str,
) -> None:
    """
    Ghi kho, sổ quỹ, hóa đơn cho phiếu `order` (chưa/đã ở trong session). Đặt trạng thái COMPLETED.
    `invoice` đã được khóa và nạp đủ dòng. Lỗi nghiệp vụ ném AppError (người gọi rollback).
    """
    store_id = order.store_id
    details = {d.id: d for d in invoice.details}
    items = list(order.items)

    # Kiểm lại số lượng còn trả được (với phiếu chờ duyệt, tình hình có thể đã đổi)
    for item in items:
        dd = details.get(item.invoice_detail_id)
        if dd is None or dd.returned_quantity + item.quantity > dd.quantity:
            raise AppError("RETURN_QUANTITY_EXCEEDED", "Số lượng trả vượt quá số lượng còn trả được.", 422,
                           {"invoice_detail_id": str(item.invoice_detail_id)})

    stock_items = [i for i in items if i.line_type != InvoiceLineType.COMBO_PARENT.value]
    products = await lock_products(db, store_id, (i.product_id for i in stock_items))
    batches = await lock_batches_by_id(db, store_id, (i.batch_id for i in stock_items if i.batch_id))
    account = await lock_account(db, store_id, order.account_id)
    validate_refund_account(order.refund_method, account)

    if not order.return_code:
        order.return_code = await next_document_code(db, store_id, CODE_DOC_TYPE, CODE_PREFIX)

    today = now.astimezone(VN_TZ).date()
    seq = 0
    for item in items:
        details[item.invoice_detail_id].returned_quantity += item.quantity
        if item.line_type == InvoiceLineType.COMBO_PARENT.value:
            continue
        product = products.get(item.product_id)
        if product is None:
            raise AppError("NOT_FOUND", "Không tìm thấy sản phẩm của dòng trả.", 404)
        if not product.is_inventory_tracked:
            continue
        batch = batches.get(item.batch_id) if item.batch_id else None
        write_off = (not item.restock) or (batch is not None and batch.expiry_date < today)
        seq += 1
        post_stock_movement(
            db, product=product, quantity=item.quantity, movement_type=StockMovementType.RETURN_IN.value,
            unit_cost=item.unit_cost, ref_type=REF_TYPE, ref_id=order.id, created_by=actor_id, batch=batch,
            occurred_at=now + timedelta(microseconds=seq),
        )
        if write_off:
            seq += 1
            post_stock_movement(
                db, product=product, quantity=-item.quantity, movement_type=StockMovementType.WRITE_OFF.value,
                unit_cost=item.unit_cost, ref_type=REF_TYPE, ref_id=order.id, created_by=actor_id, batch=batch,
                occurred_at=now + timedelta(microseconds=seq),
            )

    if order.total_refund_amount > 0:
        await post_transaction(
            db, account, txn_type=AccountTxnType.REFUND_OUT.value, signed_amount=-order.total_refund_amount,
            ref_type=REF_TYPE, ref_id=order.id, note=f"Hoàn tiền trả hàng {order.return_code}",
            created_by=actor_id, occurred_at=now,
        )

    invoice.return_status = recompute_return_status(invoice)
    fully_returned = invoice.return_status == InvoiceReturnStatus.FULL.value
    order.status = ReturnStatus.COMPLETED.value
    order.return_time = now
    await db.flush()

    await _settle_loyalty(db, order, invoice, fully_returned)
    if fully_returned and invoice.voucher_id is not None:
        await release_voucher(db, store_id, invoice.voucher_id)

    audit(db, store_id=store_id, user_id=actor_id, module=AUDIT_MODULE, action=action, entity="ReturnOrder",
          entity_id=order.id,
          summary=f"{action} phiếu trả {order.return_code} hóa đơn {invoice.invoice_code}: "
                  f"hoàn {order.total_refund_amount:,} VNĐ")
