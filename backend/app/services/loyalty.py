"""Loyalty points helpers (M4-R2, invariant I-08).

Points feature is OFF unless the store sets both `loyalty_earn_per_amount` and `loyalty_redeem_value`.
`adjust_points` must be called inside the same transaction as the invoice / return that causes it.
"""
from __future__ import annotations

import uuid
from dataclasses import dataclass
from typing import Optional

from sqlalchemy import select, update
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError
from app.db.models.customer import Customer


@dataclass(frozen=True)
class LoyaltyConfig:
    earn_per_amount: Optional[int] = None   # VND spent to earn 1 point
    redeem_value: Optional[int] = None      # VND discount per 1 point

    @property
    def enabled(self) -> bool:
        return bool(self.earn_per_amount) and bool(self.redeem_value)

    def points_earned(self, paid_amount: int) -> int:
        if not self.enabled or paid_amount <= 0:
            return 0
        return paid_amount // int(self.earn_per_amount)

    def redeem_amount(self, points: int) -> int:
        if not self.enabled or points <= 0:
            return 0
        return points * int(self.redeem_value)


def loyalty_config(store_settings: Optional[dict]) -> LoyaltyConfig:
    s = store_settings or {}
    return LoyaltyConfig(s.get("loyalty_earn_per_amount"), s.get("loyalty_redeem_value"))


async def adjust_points(db: AsyncSession, store_id: uuid.UUID, customer_id: uuid.UUID, delta: int) -> int:
    """Add (delta > 0) or take (delta < 0) points atomically; returns the new balance."""
    result = await db.execute(
        update(Customer)
        .where(Customer.id == customer_id, Customer.store_id == store_id, Customer.is_deleted.is_(False),
               Customer.loyalty_points + delta >= 0)
        .values(loyalty_points=Customer.loyalty_points + delta)
        .returning(Customer.loyalty_points)
    )
    row = result.first()
    if row is not None:
        return int(row[0])
    exists = (await db.execute(
        select(Customer.id).where(Customer.id == customer_id, Customer.store_id == store_id,
                                  Customer.is_deleted.is_(False))
    )).first()
    if exists is None:
        raise AppError("NOT_FOUND", "Không tìm thấy khách hàng trong cửa hàng", 404)
    raise AppError("LOYALTY_POINTS_INSUFFICIENT", "Khách hàng không đủ điểm tích lũy", 422)
