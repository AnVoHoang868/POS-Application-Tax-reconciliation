from __future__ import annotations

import uuid

from datetime import datetime, timezone
from typing import Optional, List, TYPE_CHECKING
from sqlalchemy import (
    BigInteger, CheckConstraint, Index, Integer, String, DateTime, func, ForeignKey,
)
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.core.ids import new_uuid7
from app.db.session import Base

if TYPE_CHECKING:
    from app.db.models.store import Store
    from app.db.models.order import Order


class Voucher(Base):
    """
    Promotional voucher (M4) with structured conditions (DATABASE_SPECIFICATION section 5).
    `status` stores only ACTIVE / INACTIVE; "EXPIRED" is computed from `end_date` at read time.
    `used_count` is changed only by the sale transaction (M5) / return (M8) through app.services.vouchers.
    """
    __tablename__ = "vouchers"
    __table_args__ = (
        # M4-R3: code is unique per store; case-insensitivity comes from storing it upper-case
        Index("uq_vouchers_store_code", "store_id", "code", unique=True),
        CheckConstraint("used_count >= 0", name="ck_vouchers_used_non_negative"),
    )

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=new_uuid7)
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), index=True, nullable=False)
    code: Mapped[str] = mapped_column(String(100), nullable=False)  # stored upper-case
    name: Mapped[Optional[str]] = mapped_column(String(255), nullable=True)
    discount_type: Mapped[str] = mapped_column(String(30), nullable=False)  # PERCENT, FIXED_AMOUNT
    discount_value: Mapped[int] = mapped_column(BigInteger, nullable=False)  # PERCENT: 1..100; FIXED_AMOUNT: VND
    max_discount_amount: Mapped[Optional[int]] = mapped_column(BigInteger, nullable=True)  # cap for PERCENT
    min_order_amount: Mapped[int] = mapped_column(BigInteger, default=0, server_default="0", nullable=False)
    usage_limit: Mapped[Optional[int]] = mapped_column(Integer, nullable=True)
    per_customer_limit: Mapped[Optional[int]] = mapped_column(Integer, nullable=True)
    used_count: Mapped[int] = mapped_column(Integer, default=0, server_default="0", nullable=False)
    start_date: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
    end_date: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
    status: Mapped[str] = mapped_column(String(30), default="ACTIVE", index=True, nullable=False)

    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        server_default=func.now(),
        default=lambda: datetime.now(timezone.utc),
        nullable=False,
    )
    updated_at: Mapped[Optional[datetime]] = mapped_column(
        DateTime(timezone=True),
        onupdate=lambda: datetime.now(timezone.utc),
        nullable=True,
    )

    store: Mapped[Optional[Store]] = relationship("Store", back_populates="vouchers")
    orders: Mapped[List[Order]] = relationship("Order", back_populates="voucher")
