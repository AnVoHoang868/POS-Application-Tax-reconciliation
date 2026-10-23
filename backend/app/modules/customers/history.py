"""Lịch sử mua hàng của khách, đọc từ hóa đơn M5 (hóa đơn `COMPLETED` = đã bán)."""
from __future__ import annotations

import uuid

from sqlalchemy import func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.db.enum import InvoiceStatus
from app.db.models.invoice import Invoice


async def purchase_stats(db: AsyncSession, store_id: uuid.UUID, customer_id: uuid.UUID) -> tuple[int, int]:
    """(số hóa đơn đã hoàn tất, tổng tiền đã thu)"""
    row = (await db.execute(
        select(func.count(Invoice.id), func.coalesce(func.sum(Invoice.payment_amount), 0)).where(
            Invoice.store_id == store_id, Invoice.customer_id == customer_id,
            Invoice.status == InvoiceStatus.COMPLETED.value)
    )).one()
    return int(row[0]), int(row[1])


async def list_invoices(db: AsyncSession, store_id: uuid.UUID, customer_id: uuid.UUID,
                        limit: int, offset: int) -> tuple[list[Invoice], int]:
    base = (Invoice.store_id == store_id, Invoice.customer_id == customer_id)
    total = int((await db.execute(select(func.count(Invoice.id)).where(*base))).scalar_one())
    rows = (await db.execute(
        select(Invoice).where(*base).order_by(Invoice.created_time.desc(), Invoice.id).limit(limit + 1).offset(offset)
    )).scalars().all()
    return list(rows), total
