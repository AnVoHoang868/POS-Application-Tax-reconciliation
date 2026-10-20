from __future__ import annotations

import uuid

from datetime import datetime, timezone
from typing import Optional, List, TYPE_CHECKING
from sqlalchemy import (
    CheckConstraint, Index, Integer, String, Text, Boolean, DateTime, func, ForeignKey, text,
)
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.core.ids import new_uuid7
from app.db.session import Base

if TYPE_CHECKING:
    from app.db.models.store import Store
    from app.db.models.order import Order


class Customer(Base):
    """
    Customer entity (Khách hàng) - M4.
    Strictly NO customer debt. `loyalty_points` is the current balance only (no history table, I-08).
    """
    __tablename__ = "customers"
    __table_args__ = (
        # M4-R1: phone is unique within a store among customers that are not deleted
        Index("uq_customers_store_phone", "store_id", "phone", unique=True,
              postgresql_where=text("is_deleted = false AND phone IS NOT NULL")),
        CheckConstraint("loyalty_points >= 0", name="ck_customers_points_non_negative"),
    )

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=new_uuid7)
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), index=True, nullable=False)
    name: Mapped[str] = mapped_column(String(255), nullable=False)
    phone: Mapped[Optional[str]] = mapped_column(String(20), nullable=True)
    email: Mapped[Optional[str]] = mapped_column(String(255), nullable=True)
    address: Mapped[Optional[str]] = mapped_column(String(500), nullable=True)
    note: Mapped[Optional[str]] = mapped_column(Text, nullable=True)
    loyalty_points: Mapped[int] = mapped_column(Integer, default=0, server_default="0", nullable=False)
    status: Mapped[str] = mapped_column(String(30), default="ACTIVE", index=True, nullable=False)
    is_deleted: Mapped[bool] = mapped_column(Boolean, default=False, index=True, nullable=False)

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

    store: Mapped[Optional[Store]] = relationship("Store", back_populates="customers")
    orders: Mapped[List[Order]] = relationship("Order", back_populates="customer")
