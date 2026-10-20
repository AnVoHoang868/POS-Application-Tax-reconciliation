"""Purchase history of a customer.

TODO(M5): reads the legacy `orders` table (status PAID = sold). M5 replaces it with `invoices`
(status COMPLETED); only this file and `count_customer_usage` in app/services/vouchers.py change.
"""
from __future__ import annotations

import uuid

from sqlalchemy import func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.db.models.order import Order

SOLD_STATUS = "PAID"


async def purchase_stats(db: AsyncSession, store_id: uuid.UUID, customer_id: uuid.UUID) -> tuple[int, int]:
    """(number of paid orders, total amount paid)"""
    row = (await db.execute(
        select(func.count(Order.id), func.coalesce(func.sum(Order.net_payable), 0)).where(
            Order.store_id == store_id, Order.customer_id == customer_id, Order.status == SOLD_STATUS)
    )).one()
    return int(row[0]), int(row[1])


async def list_invoices(db: AsyncSession, store_id: uuid.UUID, customer_id: uuid.UUID,
                        limit: int, offset: int) -> tuple[list[Order], int]:
    base = (Order.store_id == store_id, Order.customer_id == customer_id)
    total = int((await db.execute(select(func.count(Order.id)).where(*base))).scalar_one())
    rows = (await db.execute(
        select(Order).where(*base).order_by(Order.created_at.desc(), Order.id).limit(limit + 1).offset(offset)
    )).scalars().all()
    return list(rows), total
