from __future__ import annotations

import uuid
from datetime import datetime, timezone
from decimal import Decimal
from typing import Optional, List, TYPE_CHECKING
from sqlalchemy import String, BigInteger, Numeric, Text, DateTime, func, ForeignKey
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.db.session import Base

if TYPE_CHECKING:
    from app.db.models.store import Store
    from app.db.models.user import User
    from app.db.models.customer import Customer
    from app.db.models.order import Order
    from app.db.models.product import Product
    from app.db.models.account import Account


class ReturnOrder(Base):
    """
    Return Order & Refund entity (Đổi trả hàng & Hoàn tiền).
    Refunds payment from Account and returns stock back to Product.
    Amounts stored as BIGINT (VNĐ).
    """
    __tablename__ = "return_orders"

    id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), primary_key=True, default=uuid.uuid4
    )
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), index=True, nullable=False)
    order_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("orders.id"), index=True, nullable=False
    )
    customer_id: Mapped[Optional[uuid.UUID]] = mapped_column(UUID(as_uuid=True), ForeignKey("customers.id"), nullable=True)
    created_by: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id"), index=True, nullable=False)
    account_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("accounts.id"), index=True, nullable=False)

    return_time: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        server_default=func.now(),
        default=lambda: datetime.now(timezone.utc),
        nullable=False,
    )
    total_refund_amount: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)  # Tiền hoàn trả khách
    refund_method: Mapped[str] = mapped_column(String(50), nullable=False)  # CASH, BANK_TRANSFER
    reason: Mapped[Optional[str]] = mapped_column(Text, nullable=True)
    status: Mapped[str] = mapped_column(String(30), default="COMPLETED", nullable=False)  # COMPLETED, CANCELLED

    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        server_default=func.now(),
        default=lambda: datetime.now(timezone.utc),
        nullable=False,
    )

    store: Mapped[Optional[Store]] = relationship("Store", back_populates="return_orders")
    order: Mapped[Order] = relationship("Order", back_populates="return_orders")
    customer: Mapped[Optional[Customer]] = relationship("Customer")
    creator: Mapped[User] = relationship("User")
    account: Mapped[Account] = relationship("Account", back_populates="return_orders")
    items: Mapped[List[ReturnOrderDetail]] = relationship(
        "ReturnOrderDetail", back_populates="return_order", cascade="all, delete-orphan"
    )


class ReturnOrderDetail(Base):
    """
    Return Order Line Item (Chi tiết sản phẩm khách trả lại).
    Re-increments Product stock quantity.
    """
    __tablename__ = "return_order_details"

    id: Mapped[int] = mapped_column(BigInteger, primary_key=True, autoincrement=True)
    return_order_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("return_orders.id", ondelete="CASCADE"), index=True, nullable=False
    )
    product_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("products.id"), index=True, nullable=False
    )
    quantity: Mapped[Decimal] = mapped_column(Numeric(18, 3), nullable=False)
    refund_price: Mapped[int] = mapped_column(BigInteger, nullable=False)  # Đơn giá hoàn lại
    amount: Mapped[int] = mapped_column(BigInteger, nullable=False)  # Thành tiền = quantity * refund_price

    return_order: Mapped[ReturnOrder] = relationship("ReturnOrder", back_populates="items")
    product: Mapped[Product] = relationship("Product", back_populates="return_order_items")
