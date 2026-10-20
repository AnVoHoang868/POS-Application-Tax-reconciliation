"""Voucher rules shared by M4 (`/vouchers/validate`) and the sale/return transactions (M5/M8).

`evaluate_voucher` only computes (M4-R4). The checkout transaction must call `ensure_voucher_usable`
and then `consume_voucher`; the latter is one atomic UPDATE so two devices cannot both take the last use.
"""
from __future__ import annotations

import uuid
from dataclasses import dataclass
from datetime import datetime, timezone
from typing import Optional

from sqlalchemy import func, or_, select, update
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError
from app.db.models.order import Order
from app.db.models.voucher import Voucher

REASON_MESSAGES = {
    "VOUCHER_NOT_FOUND": "Không tìm thấy voucher",
    "VOUCHER_INACTIVE": "Voucher đã bị ngừng áp dụng",
    "VOUCHER_NOT_STARTED": "Voucher chưa đến ngày áp dụng",
    "VOUCHER_EXPIRED": "Voucher đã hết hạn",
    "VOUCHER_MIN_ORDER_NOT_MET": "Đơn hàng chưa đạt giá trị tối thiểu để dùng voucher",
    "VOUCHER_USAGE_EXCEEDED": "Voucher đã hết lượt sử dụng",
    "VOUCHER_CUSTOMER_LIMIT_EXCEEDED": "Khách hàng đã dùng hết số lượt cho phép của voucher này",
}


def normalize_code(code: str) -> str:
    """Voucher codes are case-insensitive: stored and compared upper-case."""
    return code.strip().upper()


def _now() -> datetime:
    return datetime.now(timezone.utc)


def effective_status(voucher: Voucher, now: Optional[datetime] = None) -> str:
    """ACTIVE / INACTIVE are stored; EXPIRED is derived from end_date (M4-R3)."""
    now = now or _now()
    if voucher.status == "ACTIVE" and voucher.end_date is not None and voucher.end_date < now:
        return "EXPIRED"
    return voucher.status


def compute_discount(voucher: Voucher, order_amount: int) -> int:
    """Integer VND discount, never more than the order amount."""
    if voucher.discount_type == "PERCENT":
        amount = order_amount * voucher.discount_value // 100
        if voucher.max_discount_amount is not None:
            amount = min(amount, voucher.max_discount_amount)
    else:
        amount = voucher.discount_value
    return max(0, min(amount, order_amount))


@dataclass
class VoucherCheck:
    valid: bool
    voucher: Optional[Voucher] = None
    discount_amount: int = 0
    reason: Optional[str] = None

    @property
    def message(self) -> Optional[str]:
        return REASON_MESSAGES.get(self.reason) if self.reason else None


async def count_customer_usage(db: AsyncSession, store_id: uuid.UUID, voucher_id: uuid.UUID,
                               customer_id: uuid.UUID) -> int:
    """How many times this customer already used the voucher.

    TODO(M5): the legacy `orders` table is the only sales record today; when M5 replaces it with
    `invoices`, change only this function.
    """
    stmt = select(func.count(Order.id)).where(
        Order.store_id == store_id, Order.voucher_id == voucher_id, Order.customer_id == customer_id,
        Order.status.notin_(("CANCELLED", "REFUNDED")),
    )
    return int((await db.execute(stmt)).scalar_one())


async def evaluate_voucher(db: AsyncSession, store_id: uuid.UUID, code: str, order_amount: int,
                           customer_id: Optional[uuid.UUID] = None,
                           now: Optional[datetime] = None) -> VoucherCheck:
    now = now or _now()
    voucher = (await db.execute(
        select(Voucher).where(Voucher.store_id == store_id, Voucher.code == normalize_code(code))
    )).scalar_one_or_none()
    if voucher is None:
        return VoucherCheck(False, None, 0, "VOUCHER_NOT_FOUND")
    if voucher.status != "ACTIVE":
        return VoucherCheck(False, voucher, 0, "VOUCHER_INACTIVE")
    if voucher.start_date is not None and voucher.start_date > now:
        return VoucherCheck(False, voucher, 0, "VOUCHER_NOT_STARTED")
    if voucher.end_date is not None and voucher.end_date < now:
        return VoucherCheck(False, voucher, 0, "VOUCHER_EXPIRED")
    if order_amount < voucher.min_order_amount:
        return VoucherCheck(False, voucher, 0, "VOUCHER_MIN_ORDER_NOT_MET")
    if voucher.usage_limit is not None and voucher.used_count >= voucher.usage_limit:
        return VoucherCheck(False, voucher, 0, "VOUCHER_USAGE_EXCEEDED")
    if voucher.per_customer_limit is not None and customer_id is not None:
        used = await count_customer_usage(db, store_id, voucher.id, customer_id)
        if used >= voucher.per_customer_limit:
            return VoucherCheck(False, voucher, 0, "VOUCHER_CUSTOMER_LIMIT_EXCEEDED")
    return VoucherCheck(True, voucher, compute_discount(voucher, order_amount), None)


async def ensure_voucher_usable(db: AsyncSession, store_id: uuid.UUID, code: str, order_amount: int,
                                customer_id: Optional[uuid.UUID] = None) -> VoucherCheck:
    """Same rules as validate, raised as 422 for the checkout transaction (M5)."""
    check = await evaluate_voucher(db, store_id, code, order_amount, customer_id)
    if not check.valid:
        status = 404 if check.reason == "VOUCHER_NOT_FOUND" else 422
        raise AppError(check.reason, check.message, status)
    return check


async def consume_voucher(db: AsyncSession, store_id: uuid.UUID, voucher_id: uuid.UUID) -> None:
    """Take one use atomically (no read-then-write race). Call inside the checkout transaction."""
    result = await db.execute(
        update(Voucher)
        .where(Voucher.id == voucher_id, Voucher.store_id == store_id, Voucher.status == "ACTIVE",
               or_(Voucher.usage_limit.is_(None), Voucher.used_count < Voucher.usage_limit))
        .values(used_count=Voucher.used_count + 1)
        .returning(Voucher.id)
    )
    if result.first() is not None:
        return
    exists = (await db.execute(
        select(Voucher.id).where(Voucher.id == voucher_id, Voucher.store_id == store_id)
    )).first()
    if exists is None:
        raise AppError("VOUCHER_NOT_FOUND", REASON_MESSAGES["VOUCHER_NOT_FOUND"], 404)
    raise AppError("VOUCHER_USAGE_EXCEEDED", REASON_MESSAGES["VOUCHER_USAGE_EXCEEDED"], 422)


async def release_voucher(db: AsyncSession, store_id: uuid.UUID, voucher_id: uuid.UUID) -> None:
    """Give one use back (return/refund, M8). Never goes below zero."""
    await db.execute(
        update(Voucher)
        .where(Voucher.id == voucher_id, Voucher.store_id == store_id, Voucher.used_count > 0)
        .values(used_count=Voucher.used_count - 1)
    )
