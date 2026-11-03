"""Bề mặt công khai của M5 cho M10 Đối soát ngân hàng (ADR-M10-0001 mục 3.2, D-07).

M10 không đọc bảng `invoices` / `invoice_payments` và không gọi `InvoiceService.confirm_payment` (hàm đó tự commit và tự
hủy hóa đơn quá hạn, làm vỡ "một giao dịch dữ liệu" của một lần nhập sao kê). Mọi thao tác của M10 trên khoản thanh toán
đi qua các hàm dưới đây. Không hàm nào commit; người gọi (M10) giữ giao dịch.

Thứ tự khóa (ADR 8.1): hóa đơn theo `id` tăng dần (`lock_invoices_of`) rồi tài khoản (`confirm_by_bank_match` gọi
`ledger.lock_account` qua `confirm_into_ledger`). Không bao giờ khóa hóa đơn sau khi đã khóa tài khoản.
"""
from __future__ import annotations

import uuid
from dataclasses import dataclass
from datetime import datetime, timedelta
from enum import StrEnum
from typing import Iterable, Optional

from sqlalchemy import Select, case, event, func, select, tuple_
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.orm import Session

from app.db.enum import ConfirmationSource, InvoiceStatus, PaymentMethod, PaymentStatus
from app.db.models.account import Account
from app.db.models.invoice import Invoice, InvoicePayment
from app.db.models.user import User
from app.modules.pos import lifecycle, payments as payment_ops, repository
from app.modules.pos.identifiers import new_transfer_code
from app.services.audit import audit

SUGGESTION_WINDOW = timedelta(days=7)
SUGGESTION_LIMIT = 5
_LOCKED_KEY = "m5_bank_match_locked_invoices"   # session.info: invoice_id -> Invoice locked in this transaction
_IN_CHUNK = 1000
_LOCK_CHUNK = 200


@dataclass(frozen=True)
class PaymentSnapshot:
    """Ảnh chụp bất biến một khoản thanh toán cùng trạng thái hóa đơn của nó (không chứa dữ liệu cá nhân)."""
    payment_id: uuid.UUID
    invoice_id: uuid.UUID
    invoice_code: str
    account_id: uuid.UUID
    method: str
    amount: int                                # payment_amount: số cần thu của CHÍNH khoản này
    transfer_code: Optional[str]
    status: str                                # PaymentStatus
    confirmation_source: Optional[str]         # ConfirmationSource khi đã xác nhận
    confirmed_at: Optional[datetime]
    invoice_status: str                        # InvoiceStatus
    pending_expires_at: Optional[datetime]     # hạn chờ của hóa đơn
    created_at: datetime


class ConfirmStatus(StrEnum):
    CONFIRMED = "CONFIRMED"                    # đã ghi PAYMENT_IN và đánh dấu BANK_MATCH
    ALREADY_CONFIRMED = "ALREADY_CONFIRMED"    # đã xác nhận từ trước (xem confirmation_source)
    EXPIRED = "EXPIRED"                        # khoản EXPIRED/CANCELLED hoặc quá pending_expires_at: không đổi gì
    NOT_PENDING = "NOT_PENDING"                # trạng thái khác: không đổi gì


@dataclass(frozen=True)
class ConfirmOutcome:
    status: ConfirmStatus
    confirmation_source: Optional[str] = None  # có khi ALREADY_CONFIRMED


def _snapshot(payment: InvoicePayment, invoice: Invoice) -> PaymentSnapshot:
    return PaymentSnapshot(
        payment_id=payment.id, invoice_id=invoice.id, invoice_code=invoice.invoice_code,
        account_id=payment.account_id, method=payment.payment_method, amount=payment.payment_amount,
        transfer_code=payment.transfer_code, status=payment.status,
        confirmation_source=payment.confirmation_source, confirmed_at=payment.confirmed_at,
        invoice_status=invoice.status, pending_expires_at=invoice.pending_expires_at, created_at=payment.created_at,
    )


_SNAPSHOT_COLUMNS = (
    InvoicePayment.id, InvoicePayment.invoice_id, Invoice.invoice_code, InvoicePayment.account_id,
    InvoicePayment.payment_method, InvoicePayment.payment_amount, InvoicePayment.transfer_code,
    InvoicePayment.status, InvoicePayment.confirmation_source, InvoicePayment.confirmed_at, Invoice.status,
    Invoice.pending_expires_at, InvoicePayment.created_at,
)


def _from_row(row) -> PaymentSnapshot:
    return PaymentSnapshot(*row)


def _chunks(items: list, size: int = _IN_CHUNK) -> Iterable[list]:
    for start in range(0, len(items), size):
        yield items[start:start + size]


async def find_by_transfer_codes(
    db: AsyncSession, store_id: uuid.UUID, codes: Iterable[str],
) -> dict[str, PaymentSnapshot]:
    """Khoản thanh toán của cửa hàng theo mã chuyển khoản (unique trong cửa hàng, I-11). Không khóa."""
    wanted = sorted(set(codes))
    found: dict[str, PaymentSnapshot] = {}
    for chunk in _chunks(wanted):
        rows = (await db.execute(
            select(*_SNAPSHOT_COLUMNS).join(Invoice, Invoice.id == InvoicePayment.invoice_id)
            .where(InvoicePayment.store_id == store_id, Invoice.store_id == store_id,
                   InvoicePayment.transfer_code.in_(chunk))
        )).all()
        for row in rows:
            snap = _from_row(row)
            found[snap.transfer_code] = snap
    return found


async def get_snapshots(
    db: AsyncSession, store_id: uuid.UUID, payment_ids: Iterable[uuid.UUID],
) -> dict[uuid.UUID, PaymentSnapshot]:
    """Trạng thái hiện tại của khoản và hóa đơn (không khóa), cho chi tiết kết quả đối soát."""
    wanted = sorted(set(payment_ids), key=str)
    found: dict[uuid.UUID, PaymentSnapshot] = {}
    for chunk in _chunks(wanted):
        rows = (await db.execute(
            select(*_SNAPSHOT_COLUMNS).join(Invoice, Invoice.id == InvoicePayment.invoice_id)
            .where(InvoicePayment.store_id == store_id, Invoice.store_id == store_id, InvoicePayment.id.in_(chunk))
        )).all()
        for row in rows:
            snap = _from_row(row)
            found[snap.payment_id] = snap
    return found


@event.listens_for(Session, "after_transaction_end")
def _forget_locks(session: Session, transaction) -> None:
    """Hết giao dịch gốc (commit / rollback) thì khóa đã nhả: quên sổ khóa để tiền điều kiện không bị đánh lừa."""
    if transaction.parent is None:
        session.info.pop(_LOCKED_KEY, None)


async def lock_invoices_of(
    db: AsyncSession, store_id: uuid.UUID, payment_ids: Iterable[uuid.UUID],
) -> dict[uuid.UUID, PaymentSnapshot]:
    """Khóa (`FOR UPDATE`) mọi hóa đơn chứa các khoản, theo `invoice_id` tăng dần, nạp lại từ DB (`populate_existing`).

    Trả ảnh chụp SAU khóa theo `payment_id` (chỉ các khoản được hỏi và thuộc cửa hàng). Id lạ bị bỏ qua."""
    wanted = sorted(set(payment_ids), key=str)
    invoice_ids: set[uuid.UUID] = set()
    for chunk in _chunks(wanted):
        invoice_ids.update((await db.execute(
            select(InvoicePayment.invoice_id).where(
                InvoicePayment.store_id == store_id, InvoicePayment.id.in_(chunk)))).scalars().all())
    registry: dict[uuid.UUID, Invoice] = db.info.setdefault(_LOCKED_KEY, {})
    # Từng lô theo id tăng dần; trong lô `ORDER BY id` chạy trước `FOR UPDATE` nên khóa cũng theo id tăng dần.
    for chunk in _chunks(sorted(invoice_ids, key=str), _LOCK_CHUNK):
        locked = (await db.execute(
            select(Invoice).options(*repository.LOAD_OPTIONS)
            .where(Invoice.store_id == store_id, Invoice.id.in_(chunk)).order_by(Invoice.id)
            .with_for_update(of=Invoice).execution_options(populate_existing=True)
        )).scalars().all()
        for invoice in locked:
            registry[invoice.id] = invoice
    wanted_set = set(wanted)
    return {
        p.id: _snapshot(p, inv) for inv in registry.values() if inv.id in invoice_ids
        for p in inv.payments if p.id in wanted_set
    }


def _locked_invoice(db: AsyncSession, invoice_id: uuid.UUID) -> Invoice:
    invoice = db.info.get(_LOCKED_KEY, {}).get(invoice_id)
    if invoice is None:
        # Lỗi lập trình: gọi confirm mà chưa lock_invoices_of trong giao dịch này (sẽ phá thứ tự khóa)
        raise RuntimeError("confirm_by_bank_match: invoice is not locked by lock_invoices_of in this transaction")
    return invoice


async def confirm_by_bank_match(
    db: AsyncSession, *, store_id: uuid.UUID, payment_id: uuid.UUID, actor_id: uuid.UUID, now: datetime,
) -> ConfirmOutcome:
    """Xác nhận khoản chuyển khoản theo dữ liệu ngân hàng (`confirmation_source = BANK_MATCH`).

    Tiền điều kiện: hóa đơn đã khóa bởi `lock_invoices_of` trong cùng giao dịch. KHÔNG commit, KHÔNG `ensure_writable`,
    KHÔNG hủy hóa đơn quá hạn (D-10: coi `pending_expires_at <= now` là hết hạn và trả EXPIRED, không đổi gì).
    Khi xác nhận: một dòng `PAYMENT_IN` bằng đúng `payment_amount` qua `ledger.post_transaction` (qua
    `confirm_into_ledger`), hóa đơn đủ 100% thì COMPLETED theo `finish_if_paid` (đúng luồng xác nhận tay M5)."""
    invoice_id = (await db.execute(
        select(InvoicePayment.invoice_id).where(InvoicePayment.id == payment_id, InvoicePayment.store_id == store_id)
    )).scalar_one_or_none()
    if invoice_id is None:
        raise RuntimeError("confirm_by_bank_match: payment not found in store")
    invoice = _locked_invoice(db, invoice_id)
    payment = next(p for p in invoice.payments if p.id == payment_id)

    if payment.status == PaymentStatus.CONFIRMED.value:
        return ConfirmOutcome(ConfirmStatus.ALREADY_CONFIRMED, payment.confirmation_source)
    if payment.status in (PaymentStatus.EXPIRED.value, PaymentStatus.CANCELLED.value):
        return ConfirmOutcome(ConfirmStatus.EXPIRED)
    if (payment.status != PaymentStatus.PENDING.value or invoice.status != InvoiceStatus.PENDING_PAYMENT.value
            or not payment_ops.is_transfer(payment.payment_method)):
        return ConfirmOutcome(ConfirmStatus.NOT_PENDING)
    if lifecycle.is_due(invoice, now):
        return ConfirmOutcome(ConfirmStatus.EXPIRED)

    accounts = await payment_ops.lock_accounts(db, store_id, [payment.account_id])
    await payment_ops.confirm_into_ledger(
        db, payment, accounts[payment.account_id], invoice, user_id=actor_id,
        source=ConfirmationSource.BANK_MATCH, now=now)
    await lifecycle.finish_if_paid(db, invoice, now=now, actor_id=actor_id)
    audit(db, store_id=store_id, user_id=actor_id, module=lifecycle.AUDIT_MODULE, action="CONFIRM_PAYMENT_BANK_MATCH",
          entity="Invoice", entity_id=invoice.id,
          summary=f"{invoice.invoice_code}: xác nhận theo sao kê ngân hàng khoản {payment.payment_method} "
                  f"{payment.payment_amount:,}")
    return ConfirmOutcome(ConfirmStatus.CONFIRMED)


async def find_pending_suggestions(
    db: AsyncSession, store_id: uuid.UUID, account_id: uuid.UUID, amount: int, before: datetime,
    limit: int = SUGGESTION_LIMIT,
) -> list[PaymentSnapshot]:
    """BR-M10-16: khoản chuyển khoản PENDING của tài khoản, cùng số tiền hoặc lệch dưới 1% (`|amount - payment_amount|
    * 100 < payment_amount`, Q-M10-23), tạo trong [before - 7 ngày, before]. Cùng số tiền trước, rồi gần `before` hơn trước."""
    transfer = [PaymentMethod.VIETQR.value, PaymentMethod.BANK_TRANSFER.value]
    rows = (await db.execute(
        select(*_SNAPSHOT_COLUMNS).join(Invoice, Invoice.id == InvoicePayment.invoice_id)
        .where(
            InvoicePayment.store_id == store_id, Invoice.store_id == store_id,
            InvoicePayment.account_id == account_id, InvoicePayment.status == PaymentStatus.PENDING.value,
            InvoicePayment.payment_method.in_(transfer), Invoice.status == InvoiceStatus.PENDING_PAYMENT.value,
            InvoicePayment.created_at >= before - SUGGESTION_WINDOW, InvoicePayment.created_at <= before,
            func.abs(InvoicePayment.payment_amount - amount) * 100 < InvoicePayment.payment_amount,
        )
        .order_by(case((InvoicePayment.payment_amount == amount, 0), else_=1), InvoicePayment.created_at.desc(),
                  InvoicePayment.id)
        .limit(limit)
    )).all()
    return [_from_row(r) for r in rows]


class CollectStatus(StrEnum):
    COLLECTED = "COLLECTED"                                # khoản cũ đã hủy, khoản mới đã xác nhận BANK_MATCH
    INVOICE_NOT_PENDING = "INVOICE_NOT_PENDING"            # hóa đơn không còn chờ thanh toán (hoặc quá hạn): không đổi gì
    PAYMENT_MANUAL_CONFIRMED = "PAYMENT_MANUAL_CONFIRMED"  # đã xác nhận tay (BR-M10-14): không có COLLECT_REMAINDER
    PAYMENT_NOT_PENDING = "PAYMENT_NOT_PENDING"            # khoản đã hủy / hết hạn / đã xác nhận: không đổi gì


@dataclass(frozen=True)
class CollectOutcome:
    status: CollectStatus
    new_payment: Optional[PaymentSnapshot] = None          # có khi COLLECTED


async def collect_remainder(
    db: AsyncSession, *, store_id: uuid.UUID, payment_id: uuid.UUID, received_amount: int,
    new_payment_id: uuid.UUID, actor_id: uuid.UUID, now: datetime,
) -> CollectOutcome:
    """`COLLECT_REMAINDER` (Q-M10-03): hủy khoản chờ cũ, tạo khoản `BANK_TRANSFER` đúng số đã nhận (`received_amount`,
    thấp hơn `payment_amount` của khoản cũ) cùng tài khoản, xác nhận `BANK_MATCH` (một dòng `PAYMENT_IN` bằng số đã
    nhận). Phần còn thiếu của hóa đơn tiếp tục chờ thu bằng cách khác (M5-R10); hóa đơn không hoàn tất vì chưa đủ 100%.

    Tiền điều kiện như `confirm_by_bank_match`: hóa đơn đã khóa bởi `lock_invoices_of` trong cùng giao dịch. KHÔNG
    commit, KHÔNG `ensure_writable`. Điều kiện không thỏa trả trạng thái tương ứng và KHÔNG đổi gì."""
    invoice_id = (await db.execute(
        select(InvoicePayment.invoice_id).where(InvoicePayment.id == payment_id, InvoicePayment.store_id == store_id)
    )).scalar_one_or_none()
    if invoice_id is None:
        raise RuntimeError("collect_remainder: payment not found in store")
    invoice = _locked_invoice(db, invoice_id)
    payment = next(p for p in invoice.payments if p.id == payment_id)
    if not 0 < received_amount < payment.payment_amount:
        raise RuntimeError("collect_remainder: received_amount must be in (0, payment_amount)")

    if invoice.status != InvoiceStatus.PENDING_PAYMENT.value or lifecycle.is_due(invoice, now):
        return CollectOutcome(CollectStatus.INVOICE_NOT_PENDING)
    if (payment.status == PaymentStatus.CONFIRMED.value
            and payment.confirmation_source == ConfirmationSource.MANUAL.value):
        return CollectOutcome(CollectStatus.PAYMENT_MANUAL_CONFIRMED)
    if payment.status != PaymentStatus.PENDING.value or not payment_ops.is_transfer(payment.payment_method):
        return CollectOutcome(CollectStatus.PAYMENT_NOT_PENDING)

    payment.status = PaymentStatus.CANCELLED.value
    accounts = await payment_ops.lock_accounts(db, store_id, [payment.account_id])
    account = accounts[payment.account_id]
    fresh = payment_ops.new_payment(
        payment_id=new_payment_id, invoice=invoice, account=account, method=PaymentMethod.BANK_TRANSFER,
        amount=received_amount, tendered_amount=None, transfer_code=await new_transfer_code(db, store_id),
        expires_at=invoice.pending_expires_at, now=now)
    invoice.payments.append(fresh)
    await db.flush()
    await payment_ops.confirm_into_ledger(
        db, fresh, account, invoice, user_id=actor_id, source=ConfirmationSource.BANK_MATCH, now=now)
    await lifecycle.finish_if_paid(db, invoice, now=now, actor_id=actor_id)
    audit(db, store_id=store_id, user_id=actor_id, module=lifecycle.AUDIT_MODULE,
          action="COLLECT_REMAINDER_BANK_MATCH", entity="Invoice", entity_id=invoice.id,
          summary=f"{invoice.invoice_code}: thu theo sao kê {received_amount:,} thay khoản chờ "
                  f"{payment.payment_amount:,}")
    return CollectOutcome(CollectStatus.COLLECTED, _snapshot(fresh, invoice))


@dataclass(frozen=True)
class UnverifiedManual:
    """Khoản xác nhận tay quá hạn chưa thấy tiền về (M10-R9, BR-REC-09)."""
    snapshot: PaymentSnapshot
    account_name: str
    confirmed_by: Optional[uuid.UUID]
    confirmed_by_name: Optional[str]


def _unverified_where(store_id: uuid.UUID, confirmed_before: datetime, settled_payment_ids: Select) -> list:
    return [
        InvoicePayment.store_id == store_id, Invoice.store_id == store_id,
        InvoicePayment.status == PaymentStatus.CONFIRMED.value,
        InvoicePayment.confirmation_source == ConfirmationSource.MANUAL.value,
        InvoicePayment.confirmed_at < confirmed_before,
        InvoicePayment.id.not_in(settled_payment_ids),
    ]


async def list_unverified_manual(
    db: AsyncSession, store_id: uuid.UUID, confirmed_before: datetime, settled_payment_ids: Select,
    after: Optional[tuple[datetime, uuid.UUID]], limit: int,
) -> list[UnverifiedManual]:
    """M10-R9: khoản `CONFIRMED` + `MANUAL` có `confirmed_at < confirmed_before` (nghiêm ngặt: đúng mốc chưa vào danh
    sách) và `id NOT IN (settled_payment_ids)`; `settled_payment_ids` là `Select` M10 dựng trên bảng của mình. Sắp theo
    `(confirmed_at, id)` tăng dần; `after` là khóa của phần tử cuối trang trước. Không khóa."""
    q = (select(*_SNAPSHOT_COLUMNS, Account.name, InvoicePayment.confirmed_by, User.full_name)
         .join(Invoice, Invoice.id == InvoicePayment.invoice_id)
         .join(Account, Account.id == InvoicePayment.account_id)
         .outerjoin(User, User.id == InvoicePayment.confirmed_by)
         .where(*_unverified_where(store_id, confirmed_before, settled_payment_ids)))
    if after is not None:
        q = q.where(tuple_(InvoicePayment.confirmed_at, InvoicePayment.id) > tuple_(*after))
    rows = (await db.execute(q.order_by(InvoicePayment.confirmed_at, InvoicePayment.id).limit(limit))).all()
    width = len(_SNAPSHOT_COLUMNS)
    return [UnverifiedManual(_from_row(r[:width]), r[width], r[width + 1], r[width + 2]) for r in rows]


async def count_unverified_manual(
    db: AsyncSession, store_id: uuid.UUID, confirmed_before: datetime, settled_payment_ids: Select,
) -> int:
    return int((await db.execute(
        select(func.count()).select_from(InvoicePayment).join(Invoice, Invoice.id == InvoicePayment.invoice_id)
        .where(*_unverified_where(store_id, confirmed_before, settled_payment_ids)))).scalar_one())
