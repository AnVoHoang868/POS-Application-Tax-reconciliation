"""Khoản thanh toán của hóa đơn: kiểm tra tài khoản nhận, phí, mã QR và ghi sổ quỹ (BR-POS-06..08, BR-PAY)."""
from __future__ import annotations

import uuid
from datetime import datetime
from decimal import Decimal
from typing import Iterable, Optional

from sqlalchemy.ext.asyncio import AsyncSession

from app.core.config import settings
from app.core.errors import AppError
from app.db.enum import (
    AccountStatus, AccountTxnType, AccountType, ConfirmationSource, PaymentMethod, PaymentStatus,
)
from app.db.models.account import Account
from app.db.models.invoice import Invoice, InvoicePayment
from app.services.ledger import lock_account, post_transaction, round_vnd
from app.services.vietqr import build_transfer_qr_url

INVOICE_REF_TYPE = "INVOICE"

# Khoản xác nhận ngay tại quầy; còn lại (chuyển khoản) chờ xác nhận (M5-R7)
INSTANT_METHODS = frozenset({PaymentMethod.CASH, PaymentMethod.CARD, PaymentMethod.E_WALLET})
TRANSFER_METHODS = frozenset({PaymentMethod.VIETQR, PaymentMethod.BANK_TRANSFER})

# Loại tài khoản được nhận tiền theo từng phương thức (thẻ quẹt qua máy POS về tài khoản ngân hàng)
ACCOUNT_TYPES_FOR_METHOD: dict[PaymentMethod, frozenset[str]] = {
    PaymentMethod.CASH: frozenset({AccountType.CASH.value}),
    PaymentMethod.CARD: frozenset({AccountType.BANK.value}),
    PaymentMethod.E_WALLET: frozenset({AccountType.E_WALLET.value}),
    PaymentMethod.VIETQR: frozenset({AccountType.BANK.value}),
    PaymentMethod.BANK_TRANSFER: frozenset({AccountType.BANK.value}),
}


def is_transfer(method: str) -> bool:
    return PaymentMethod(method) in TRANSFER_METHODS


def supports_qr(account: Account) -> bool:
    """Tạo được mã QR khi là tài khoản ngân hàng đang hoạt động có mã ngân hàng và số tài khoản (BR-PAY-02)."""
    return (
        account.account_type == AccountType.BANK.value
        and account.status == AccountStatus.ACTIVE.value
        and bool(account.bank_code)
        and bool(account.account_number)
    )


def _invalid_account(account: Account, reason: str) -> AppError:
    return AppError(
        "PAYMENT_ACCOUNT_INVALID", "Tài khoản nhận tiền không phù hợp với phương thức thanh toán.", 422,
        {"account_id": str(account.id), "reason": reason},
    )


def validate_account(method: PaymentMethod, account: Account) -> None:
    if account.status != AccountStatus.ACTIVE.value:
        raise _invalid_account(account, "ACCOUNT_NOT_ACTIVE")
    if account.account_type not in ACCOUNT_TYPES_FOR_METHOD[method]:
        raise _invalid_account(account, "ACCOUNT_TYPE_MISMATCH")
    if method in TRANSFER_METHODS and not supports_qr(account):
        raise _invalid_account(account, "ACCOUNT_WITHOUT_QR_INFO")


async def lock_accounts(
    db: AsyncSession, store_id: uuid.UUID, account_ids: Iterable[uuid.UUID]
) -> dict[uuid.UUID, Account]:
    """Khóa tài khoản theo thứ tự id tăng dần; id không thuộc cửa hàng báo NOT_FOUND."""
    return {account_id: await lock_account(db, store_id, account_id) for account_id in sorted(set(account_ids), key=str)}


def payment_fee(account: Account, amount: int) -> int:
    """Phí thanh toán theo tỷ lệ của tài khoản (BR-PAY-03)."""
    return round_vnd(Decimal(amount) * Decimal(account.fee_rate))


def qr_payload(account: Account, payment: InvoicePayment) -> dict[str, object]:
    """Dữ liệu QR VietQR của khoản chuyển khoản; nội dung chuyển khoản chỉ gồm mã chuyển khoản (BR-PAY-01)."""
    holder = account.account_holder or account.name
    return {
        "qr_payload": build_transfer_qr_url(
            account.bank_code, account.account_number, holder, payment.payment_amount,
            payment.transfer_code, settings.VIETQR_TEMPLATE,
        ),
        "bank_code": account.bank_code,
        "account_number": account.account_number,
        "account_name": holder,
        "transfer_content": payment.transfer_code,
    }


def new_payment(
    *, payment_id: uuid.UUID, invoice: Invoice, account: Account, method: PaymentMethod, amount: int,
    tendered_amount: Optional[int], transfer_code: Optional[str], expires_at: Optional[datetime], now: datetime,
) -> InvoicePayment:
    """Khoản thanh toán mới ở trạng thái chờ; tiền thừa chỉ có với tiền mặt có nhập số khách đưa."""
    change = tendered_amount - amount if tendered_amount is not None else None
    return InvoicePayment(
        id=payment_id, store_id=invoice.store_id, invoice_id=invoice.id, account_id=account.id,
        payment_method=method.value, payment_amount=amount, tendered_amount=tendered_amount,
        change_amount=change, transfer_code=transfer_code, status=PaymentStatus.PENDING.value,
        expires_at=expires_at, payment_fee=payment_fee(account, amount), created_at=now,
    )


async def confirm_into_ledger(
    db: AsyncSession, payment: InvoicePayment, account: Account, invoice: Invoice, *,
    user_id: uuid.UUID, source: ConfirmationSource, now: datetime,
) -> None:
    """Xác nhận khoản thanh toán: ghi tiền vào tài khoản nhận (I-05) và đánh dấu nguồn xác nhận."""
    await post_transaction(
        db, account, txn_type=AccountTxnType.PAYMENT_IN.value, signed_amount=payment.payment_amount,
        ref_type=INVOICE_REF_TYPE, ref_id=invoice.id, created_by=user_id, occurred_at=now,
        note=f"Thu tiền hóa đơn {invoice.invoice_code}",
    )
    payment.status = PaymentStatus.CONFIRMED.value
    payment.confirmation_source = source.value
    payment.confirmed_at = now
    payment.confirmed_by = user_id


async def refund_from_ledger(
    db: AsyncSession, payment: InvoicePayment, account: Account, invoice: Invoice, *,
    user_id: Optional[uuid.UUID], now: datetime,
) -> None:
    """Hoàn khoản đã xác nhận khi hủy hóa đơn chờ (M5-R11). Không chặn theo số dư: hủy đơn luôn phải hoàn tất."""
    await post_transaction(
        db, account, txn_type=AccountTxnType.REFUND_OUT.value, signed_amount=-payment.payment_amount,
        ref_type=INVOICE_REF_TYPE, ref_id=invoice.id, created_by=user_id, occurred_at=now,
        enforce_balance=False, note=f"Hoàn tiền hủy hóa đơn {invoice.invoice_code}",
    )
    payment.status = PaymentStatus.REFUNDED.value
