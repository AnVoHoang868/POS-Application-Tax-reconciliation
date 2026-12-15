"""Truy vấn hóa đơn: nạp kèm dòng, thanh toán, người lập và khách (quan hệ khai báo lazy="raise")."""
from __future__ import annotations

import uuid
from datetime import date, datetime, time, timedelta, timezone
from typing import Optional

from sqlalchemy import exists, func, or_, select
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.orm import selectinload

from app.core.search import LIKE_ESCAPE, contains_pattern
from app.db.models.customer import Customer
from app.db.models.invoice import Invoice, InvoiceDetail, InvoicePayment
from app.services.ledger import VN_TZ

LOAD_OPTIONS = (
    selectinload(Invoice.details).selectinload(InvoiceDetail.product),
    selectinload(Invoice.payments).selectinload(InvoicePayment.account),
    selectinload(Invoice.creator),
    selectinload(Invoice.customer),
    selectinload(Invoice.overpayments),
)


def vn_day_start_utc(day: date, days_after: int = 0) -> Optional[datetime]:
    """0 giờ (giờ Việt Nam) của ngày `day` + `days_after`, tính theo UTC; None khi vượt phạm vi datetime."""
    try:
        return datetime.combine(day + timedelta(days=days_after), time.min, VN_TZ).astimezone(timezone.utc)
    except OverflowError:
        return None


async def load_invoice(
    db: AsyncSession, store_id: uuid.UUID, invoice_id: uuid.UUID, *,
    for_update: bool = False, skip_locked: bool = False,
) -> Optional[Invoice]:
    """Hóa đơn của cửa hàng (None khi không có / thuộc cửa hàng khác). `for_update` khóa dòng hóa đơn."""
    stmt = (
        select(Invoice)
        .options(*LOAD_OPTIONS)
        .where(Invoice.id == invoice_id, Invoice.store_id == store_id)
        .execution_options(populate_existing=True)
    )
    if for_update:
        stmt = stmt.with_for_update(of=Invoice, skip_locked=skip_locked)
    return (await db.execute(stmt)).scalar_one_or_none()


async def list_invoices(
    db: AsyncSession, store_id: uuid.UUID, *, created_by: Optional[uuid.UUID], status: Optional[str],
    customer_id: Optional[uuid.UUID], from_date: Optional[date], to_date: Optional[date],
    q: Optional[str], limit: int, offset: int,
    product_id: Optional[uuid.UUID] = None, payment_method: Optional[str] = None, date_basis: str = "created",
) -> tuple[list[Invoice], int]:
    """Danh sách hóa đơn mới nhất trước. `q` tìm theo mã hóa đơn, serial hoặc số điện thoại khách.

    `product_id`: có ít nhất một dòng NORMAL/COMBO_CHILD của sản phẩm (EXISTS, không nhân dòng).
    `payment_method`: cùng điều kiện với báo cáo doanh thu (khoản đã CONFIRMED).
    """
    completed_basis = date_basis == "completed"
    date_col = Invoice.completed_at if completed_basis else Invoice.created_time
    conditions = [Invoice.store_id == store_id]
    if completed_basis:
        conditions.append(Invoice.completed_at.is_not(None))
    if created_by is not None:
        conditions.append(Invoice.created_by == created_by)
    if status is not None:
        conditions.append(Invoice.status == status)
    if customer_id is not None:
        conditions.append(Invoice.customer_id == customer_id)
    start = vn_day_start_utc(from_date) if from_date is not None else None
    end = vn_day_start_utc(to_date, days_after=1) if to_date is not None else None
    if start is not None:
        conditions.append(date_col >= start)
    if end is not None:
        conditions.append(date_col < end)
    if product_id is not None or payment_method is not None:
        # lazy import: reports.queries imports this module
        from app.modules.reports.queries import REVENUE_LINE_TYPES, invoice_scope
        if product_id is not None:
            conditions.append(exists().where(
                InvoiceDetail.invoice_id == Invoice.id, InvoiceDetail.product_id == product_id,
                InvoiceDetail.line_type.in_(REVENUE_LINE_TYPES)))
        if payment_method is not None:
            conditions.extend(invoice_scope(store_id, payment_method, None))
    if q and q.strip():
        pattern = contains_pattern(q)
        has_serial = exists().where(
            InvoiceDetail.invoice_id == Invoice.id,
            InvoiceDetail.serial_number.ilike(pattern, escape=LIKE_ESCAPE),
        )
        has_customer_phone = exists().where(
            Customer.id == Invoice.customer_id, Customer.phone.ilike(pattern, escape=LIKE_ESCAPE)
        )
        conditions.append(or_(Invoice.invoice_code.ilike(pattern, escape=LIKE_ESCAPE), has_serial, has_customer_phone))

    total = int((await db.execute(select(func.count(Invoice.id)).where(*conditions))).scalar_one())
    rows = (await db.execute(
        select(Invoice)
        .options(selectinload(Invoice.creator), selectinload(Invoice.customer), selectinload(Invoice.overpayments))
        .where(*conditions)
        .order_by(date_col.desc(), Invoice.id)
        .limit(limit).offset(offset)
    )).scalars().all()
    return list(rows), total
