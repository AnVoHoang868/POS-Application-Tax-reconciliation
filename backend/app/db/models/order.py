from __future__ import annotations

import uuid
from datetime import datetime, timezone
from decimal import Decimal
from typing import Optional, List, TYPE_CHECKING
from sqlalchemy import String, BigInteger, Integer, Numeric, DateTime, ForeignKey
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.db.session import Base

if TYPE_CHECKING:
    from app.db.models.product import Product
    from app.db.models.ledger import SettlementLedger


class Order(Base):
    """
    POS / Omnichannel Sales Order.
    Amounts stored as BIGINT (VNĐ).
    """
    __tablename__ = "orders"

    id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), primary_key=True, default=uuid.uuid4
    )
    order_code: Mapped[str] = mapped_column(String(50), unique=True, index=True, nullable=False)
    source_platform: Mapped[str] = mapped_column(String(50), default="POS", nullable=False)  # POS, SHOPEE, TIKTOK, LAZADA
    status: Mapped[str] = mapped_column(String(50), default="PENDING", index=True, nullable=False)  # PENDING, PAID, CANCELLED, REFUNDED

    gross_amount: Mapped[int] = mapped_column(BigInteger, nullable=False)  # Total item values (Gt)
    discount_amount: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)
    net_payable: Mapped[int] = mapped_column(BigInteger, nullable=False)  # Customer to pay (Pt)

    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), default=lambda: datetime.now(timezone.utc), nullable=False
    )
    completed_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)

    items: Mapped[List[OrderItem]] = relationship("OrderItem", back_populates="order", cascade="all, delete-orphan")
    settlement: Mapped[Optional[SettlementLedger]] = relationship("SettlementLedger", back_populates="order", uselist=False)


class OrderItem(Base):
    """
    Order Line Item with immutable tax rate snapshots at point of sale.
    """
    __tablename__ = "order_items"

    id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), primary_key=True, default=uuid.uuid4
    )
    order_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("orders.id", ondelete="CASCADE"), index=True, nullable=False
    )
    product_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("products.id"), nullable=False
    )
    quantity: Mapped[int] = mapped_column(Integer, default=1, nullable=False)
    unit_price: Mapped[int] = mapped_column(BigInteger, nullable=False)

    tax_category_id: Mapped[str] = mapped_column(
        String(50), ForeignKey("tax_categories.id"), nullable=False
    )
    vat_rate_snapshot: Mapped[Decimal] = mapped_column(Numeric(5, 4), nullable=False)
    pit_rate_snapshot: Mapped[Decimal] = mapped_column(Numeric(5, 4), nullable=False)

    order: Mapped[Order] = relationship("Order", back_populates="items")
    product: Mapped[Product] = relationship("Product", back_populates="order_items")
