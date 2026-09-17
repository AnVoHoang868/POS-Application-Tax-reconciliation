from __future__ import annotations

import uuid
from datetime import datetime, timezone
from decimal import Decimal
from typing import Optional, List, TYPE_CHECKING
from sqlalchemy import String, BigInteger, Integer, Numeric, Text, DateTime, func, ForeignKey
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.db.session import Base

if TYPE_CHECKING:
    from app.db.models.store import Store
    from app.db.models.user import User
    from app.db.models.customer import Customer
    from app.db.models.voucher import Voucher
    from app.db.models.product import Product
    from app.db.models.payment import Payment
    from app.db.models.ledger import SettlementLedger, Reconciliation


class Order(Base):
    """
    POS / Omnichannel Sales Order entity (Hóa đơn bán hàng).
    Amounts stored as BIGINT (VNĐ).
    """
    __tablename__ = "orders"

    id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), primary_key=True, default=uuid.uuid4
    )
    store_id: Mapped[Optional[int]] = mapped_column(
        BigInteger, ForeignKey("stores.id"), index=True, nullable=True
    )
    creator_id: Mapped[Optional[int]] = mapped_column(
        BigInteger, ForeignKey("users.id"), index=True, nullable=True
    )
    customer_id: Mapped[Optional[int]] = mapped_column(
        BigInteger, ForeignKey("customers.id"), index=True, nullable=True
    )
    voucher_id: Mapped[Optional[int]] = mapped_column(
        BigInteger, ForeignKey("vouchers.id"), index=True, nullable=True
    )

    order_code: Mapped[str] = mapped_column(String(50), unique=True, index=True, nullable=False)
    source_platform: Mapped[str] = mapped_column(String(50), default="POS", nullable=False)  # POS, SHOPEE, TIKTOK, LAZADA
    status: Mapped[str] = mapped_column(String(50), default="PENDING", index=True, nullable=False)  # PENDING, PAID, CANCELLED, REFUNDED

    gross_amount: Mapped[int] = mapped_column(BigInteger, nullable=False)  # Tổng tiền hàng (Gt)
    discount_amount: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)  # Giảm giá voucher/chiết khấu
    net_payable: Mapped[int] = mapped_column(BigInteger, nullable=False)  # Khách phải thanh toán (Pt)

    note: Mapped[Optional[str]] = mapped_column(Text, nullable=True)

    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        server_default=func.now(),
        default=lambda: datetime.now(timezone.utc),
        nullable=False,
    )
    completed_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
    updated_at: Mapped[Optional[datetime]] = mapped_column(
        DateTime(timezone=True),
        onupdate=lambda: datetime.now(timezone.utc),
        nullable=True,
    )

    # Relationships
    store: Mapped[Optional[Store]] = relationship("Store", back_populates="orders")
    creator: Mapped[Optional[User]] = relationship("User", back_populates="created_orders")
    customer: Mapped[Optional[Customer]] = relationship("Customer", back_populates="orders")
    voucher: Mapped[Optional[Voucher]] = relationship("Voucher", back_populates="orders")

    items: Mapped[List[OrderItem]] = relationship("OrderItem", back_populates="order", cascade="all, delete-orphan")
    payments: Mapped[List[Payment]] = relationship("Payment", back_populates="order", cascade="all, delete-orphan")
    settlement: Mapped[Optional[SettlementLedger]] = relationship("SettlementLedger", back_populates="order", uselist=False)
    reconciliations: Mapped[List[Reconciliation]] = relationship("Reconciliation", back_populates="order")


class OrderItem(Base):
    """
    Order Line Item with immutable tax rate snapshots at point of sale (Chi tiết hóa đơn).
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
    cost_price: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)  # COGS snapshot for gross profit
    total_price: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)  # Line total

    tax_category_id: Mapped[str] = mapped_column(
        String(50), ForeignKey("tax_categories.id"), nullable=False
    )
    vat_rate_snapshot: Mapped[Decimal] = mapped_column(Numeric(5, 4), nullable=False)
    pit_rate_snapshot: Mapped[Decimal] = mapped_column(Numeric(5, 4), nullable=False)

    order: Mapped[Order] = relationship("Order", back_populates="items")
    product: Mapped[Product] = relationship("Product", back_populates="order_items")
