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
    from app.db.models.return_order import ReturnOrder


class Order(Base):
    """
    POS / Omnichannel Sales Order entity (Hóa đơn bán hàng).
    Amounts stored as BIGINT (VNĐ).
    Follows NO CUSTOMER DEBT principle (paid_amount == net_payable upon completion).
    """
    __tablename__ = "orders"

    id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), primary_key=True, default=uuid.uuid4
    )
    store_id: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("stores.id"), index=True, nullable=True
    )
    creator_id: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("users.id"), index=True, nullable=True
    )
    customer_id: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("customers.id"), index=True, nullable=True
    )
    voucher_id: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("vouchers.id"), index=True, nullable=True
    )

    order_code: Mapped[str] = mapped_column(String(50), unique=True, index=True, nullable=False)
    source_platform: Mapped[str] = mapped_column(String(50), default="POS", nullable=False)  # POS, SHOPEE, TIKTOK, LAZADA
    status: Mapped[str] = mapped_column(String(50), default="PENDING", index=True, nullable=False)  # PENDING, PAID, CANCELLED, REFUNDED

    gross_amount: Mapped[int] = mapped_column(BigInteger, nullable=False)  # Tổng tiền hàng (Gt)
    discount_amount: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)  # Giảm giá voucher/chiết khấu
    net_payable: Mapped[int] = mapped_column(BigInteger, nullable=False)  # Khách phải thanh toán 100% (Pt)
    paid_amount: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)  # Thực tế đã trả (bằng net_payable khi xong)

    note: Mapped[Optional[str]] = mapped_column(Text, nullable=True)

    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        server_default=func.now(),
        default=lambda: datetime.now(timezone.utc),
        nullable=False,
    )
    completed_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)

    # Relationships
    store: Mapped[Optional[Store]] = relationship("Store", back_populates="orders")
    creator: Mapped[Optional[User]] = relationship("User", back_populates="created_orders")
    customer: Mapped[Optional[Customer]] = relationship("Customer", back_populates="orders")
    voucher: Mapped[Optional[Voucher]] = relationship("Voucher", back_populates="orders")
    items: Mapped[List[OrderItem]] = relationship(
        "OrderItem", back_populates="order", cascade="all, delete-orphan"
    )
    payments: Mapped[List[Payment]] = relationship(
        "Payment", back_populates="order", cascade="all, delete-orphan"
    )
    settlement: Mapped[Optional[SettlementLedger]] = relationship(
        "SettlementLedger", back_populates="order", uselist=False
    )
    reconciliations: Mapped[List[Reconciliation]] = relationship("Reconciliation", back_populates="order")
    return_orders: Mapped[List[ReturnOrder]] = relationship("ReturnOrder", back_populates="order")


class OrderItem(Base):
    """
    Order Line Item entity (Chi tiết dòng hóa đơn).
    Tracks warranty, Serial/IMEI, tax_category, and snapshots VAT/PIT tax rates per Database Spec.
    """
    __tablename__ = "order_items"

    id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), primary_key=True, default=uuid.uuid4
    )
    order_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("orders.id", ondelete="CASCADE"), index=True, nullable=False
    )
    product_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("products.id"), index=True, nullable=False
    )

    quantity: Mapped[int] = mapped_column(Integer, nullable=False)
    unit_price: Mapped[int] = mapped_column(BigInteger, nullable=False)
    cost_price: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)  # Giá vốn tại thời điểm bán
    discount: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)
    total_price: Mapped[int] = mapped_column(BigInteger, nullable=False)  # Thành tiền dòng đơn hàng

    # Tax category snapshot & rates
    tax_category_id: Mapped[str] = mapped_column(
        String(50), ForeignKey("tax_categories.id"), nullable=False
    )
    vat_rate_snapshot: Mapped[Decimal] = mapped_column(Numeric(5, 4), default=Decimal("0.0100"), nullable=False)
    pit_rate_snapshot: Mapped[Decimal] = mapped_column(Numeric(5, 4), default=Decimal("0.0050"), nullable=False)

    # Warranty & Serial/IMEI Tracking
    serial_number: Mapped[Optional[str]] = mapped_column(String(100), index=True, nullable=True)
    warranty_months: Mapped[int] = mapped_column(Integer, default=0, nullable=False)
    warranty_start_date: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
    warranty_end_date: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)

    # Relationships
    order: Mapped[Order] = relationship("Order", back_populates="items")
    product: Mapped[Product] = relationship("Product", back_populates="order_items")
