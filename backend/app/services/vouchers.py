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
from app.db.enum import InvoiceStatus
from app.db.models.invoice import Invoice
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


MAX_AVAILABLE_SCAN = 200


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
    """How many times this customer already used the voucher (pending and completed invoices count)."""
    stmt = select(func.count(Invoice.id)).where(
        Invoice.store_id == store_id, Invoice.voucher_id == voucher_id, Invoice.customer_id == customer_id,
        Invoice.status != InvoiceStatus.CANCELLED.value,
    )
    return int((await db.execute(stmt)).scalar_one())


async def count_customer_usage_bulk(db: AsyncSession, store_id: uuid.UUID, voucher_ids: list[uuid.UUID],
                                    customer_id: uuid.UUID) -> dict[uuid.UUID, int]:
    """Lượt dùng của một khách cho nhiều voucher trong một truy vấn (cùng cách đếm với count_customer_usage)."""
    if not voucher_ids:
        return {}
    stmt = (
        select(Invoice.voucher_id, func.count(Invoice.id))
        .where(Invoice.store_id == store_id, Invoice.voucher_id.in_(voucher_ids),
               Invoice.customer_id == customer_id, Invoice.status != InvoiceStatus.CANCELLED.value)
        .group_by(Invoice.voucher_id)
    )
    return {vid: int(n) for vid, n in (await db.execute(stmt)).all()}


def check_voucher_rules(voucher: Voucher, order_amount: int, now: datetime,
                        customer_used: Optional[int] = None) -> VoucherCheck:
    """Quy tắc áp dụng voucher, không chạm DB. `customer_used` = số lượt khách này đã dùng (None = chưa biết/không có khách)."""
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
    if (voucher.per_customer_limit is not None and customer_used is not None
            and customer_used >= voucher.per_customer_limit):
        return VoucherCheck(False, voucher, 0, "VOUCHER_CUSTOMER_LIMIT_EXCEEDED")
    return VoucherCheck(True, voucher, compute_discount(voucher, order_amount), None)


async def evaluate_voucher(db: AsyncSession, store_id: uuid.UUID, code: str, order_amount: int,
                           customer_id: Optional[uuid.UUID] = None,
                           now: Optional[datetime] = None) -> VoucherCheck:
    now = now or _now()
    voucher = (await db.execute(
        select(Voucher).where(Voucher.store_id == store_id, Voucher.code == normalize_code(code))
    )).scalar_one_or_none()
    if voucher is None:
        return VoucherCheck(False, None, 0, "VOUCHER_NOT_FOUND")
    customer_used = None
    if voucher.per_customer_limit is not None and customer_id is not None:
        customer_used = await count_customer_usage(db, store_id, voucher.id, customer_id)
    return check_voucher_rules(voucher, order_amount, now, customer_used)


async def list_available_vouchers(db: AsyncSession, store_id: uuid.UUID, order_amount: int,
                                  customer_id: Optional[uuid.UUID] = None, limit: int = 50,
                                  now: Optional[datetime] = None) -> list[VoucherCheck]:
    """Voucher đang hiệu lực của cửa hàng kèm kết quả kiểm tra cho giỏ hiện tại (dùng được xếp trước, giảm nhiều nhất lên đầu).

    Chỉ lấy voucher ACTIVE, đã đến ngày, chưa hết hạn, chưa hết lượt; voucher chưa đạt đơn tối thiểu
    hoặc khách hết lượt vẫn trả về với `valid=False` và lý do.
    """
    now = now or _now()
    vouchers = (await db.execute(
        select(Voucher).where(
            Voucher.store_id == store_id, Voucher.status == "ACTIVE",
            or_(Voucher.start_date.is_(None), Voucher.start_date <= now),
            or_(Voucher.end_date.is_(None), Voucher.end_date >= now),
            or_(Voucher.usage_limit.is_(None), Voucher.used_count < Voucher.usage_limit),
        ).order_by(Voucher.created_at.desc(), Voucher.id).limit(MAX_AVAILABLE_SCAN)
    )).scalars().all()
    used: dict[uuid.UUID, int] = {}
    if customer_id is not None:
        limited = [v.id for v in vouchers if v.per_customer_limit is not None]
        used = await count_customer_usage_bulk(db, store_id, limited, customer_id)
    checks = [
        check_voucher_rules(v, order_amount, now,
                            used.get(v.id, 0) if customer_id is not None and v.per_customer_limit is not None else None)
        for v in vouchers
    ]
    checks.sort(key=lambda c: (not c.valid, -c.discount_amount, c.voucher.min_order_amount, c.voucher.code))
    return checks[:limit]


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
