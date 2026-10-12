from __future__ import annotations

import uuid
from datetime import datetime, timezone, date
from decimal import Decimal
from typing import Optional, List, TYPE_CHECKING
from sqlalchemy import String, BigInteger, Text, Boolean, Numeric, Date, DateTime, func, ForeignKey
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.db.session import Base

if TYPE_CHECKING:
    from app.db.models.store import Store
    from app.db.models.user import User
    from app.db.models.product import Product
    from app.db.models.debt import SupplierDebt


class Supplier(Base):
    """
    Supplier entity (Nhà cung cấp).
    Includes current_debt tracking per Database Spec.
    """
    __tablename__ = "suppliers"

    id: Mapped[int] = mapped_column(BigInteger, primary_key=True, autoincrement=True)
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), index=True, nullable=False)
    name: Mapped[str] = mapped_column(String(255), nullable=False)
    phone: Mapped[Optional[str]] = mapped_column(String(20), nullable=True)
    email: Mapped[Optional[str]] = mapped_column(String(255), nullable=True)
    address: Mapped[Optional[str]] = mapped_column(String(500), nullable=True)
    current_debt: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)  # Tiền shop đang nợ NCC (VNĐ)
    note: Mapped[Optional[str]] = mapped_column(Text, nullable=True)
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

    store: Mapped[Optional[Store]] = relationship("Store", back_populates="suppliers")
    purchase_orders: Mapped[List[PurchaseOrder]] = relationship("PurchaseOrder", back_populates="supplier")
    debts: Mapped[List[SupplierDebt]] = relationship("SupplierDebt", back_populates="supplier")


class PurchaseOrder(Base):
    """
    Purchase Order / Goods Receipt (Phiếu nhập kho).
    Supports partial payments and auto-generation of Supplier Debt.
    """
    __tablename__ = "purchase_orders"

    id: Mapped[int] = mapped_column(BigInteger, primary_key=True, autoincrement=True)
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), index=True, nullable=False)
    supplier_id: Mapped[int] = mapped_column(BigInteger, ForeignKey("suppliers.id"), index=True, nullable=False)
    creator_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id"), index=True, nullable=False)

    received_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)
    total_amount: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)  # Tổng tiền phiếu nhập
    paid_amount: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)   # Tiền đã trả ngay cho NCC
    debt_amount: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)   # Tiền còn nợ lại NCC (total - paid)
    status: Mapped[str] = mapped_column(String(30), default="COMPLETED", index=True, nullable=False)  # PENDING, COMPLETED, CANCELLED
    note: Mapped[Optional[str]] = mapped_column(Text, nullable=True)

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

    store: Mapped[Optional[Store]] = relationship("Store", back_populates="purchase_orders")
    supplier: Mapped[Optional[Supplier]] = relationship("Supplier", back_populates="purchase_orders")
    creator: Mapped[Optional[User]] = relationship("User", back_populates="purchase_orders")
    items: Mapped[List[PurchaseOrderItem]] = relationship(
        "PurchaseOrderItem", back_populates="purchase_order", cascade="all, delete-orphan"
    )
    debts: Mapped[List[SupplierDebt]] = relationship("SupplierDebt", back_populates="purchase_order")


class PurchaseOrderItem(Base):
    """
    Purchase Order Line Item (Chi tiết phiếu nhập kho).
    Includes batch code & expiry date.
    """
    __tablename__ = "purchase_order_items"

    id: Mapped[int] = mapped_column(BigInteger, primary_key=True, autoincrement=True)
    purchase_order_id: Mapped[int] = mapped_column(
        BigInteger, ForeignKey("purchase_orders.id", ondelete="CASCADE"), index=True, nullable=False
    )
    product_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("products.id"), index=True, nullable=False
    )
    batch_code: Mapped[Optional[str]] = mapped_column(String(100), nullable=True)
    expiry_date: Mapped[Optional[date]] = mapped_column(Date, nullable=True)
    quantity: Mapped[Decimal] = mapped_column(Numeric(18, 3), nullable=False)
    purchase_price: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)  # Đơn giá nhập
    amount: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)  # Thành tiền = quantity * purchase_price

    purchase_order: Mapped[PurchaseOrder] = relationship("PurchaseOrder", back_populates="items")
    product: Mapped[Product] = relationship("Product", back_populates="purchase_order_items")
