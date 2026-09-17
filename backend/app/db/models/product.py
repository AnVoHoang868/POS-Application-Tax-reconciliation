from __future__ import annotations

import uuid
from datetime import datetime, timezone
from decimal import Decimal
from typing import Optional, List, TYPE_CHECKING
from sqlalchemy import String, BigInteger, Numeric, Boolean, DateTime, func, ForeignKey
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.db.session import Base

if TYPE_CHECKING:
    from app.db.models.store import Store
    from app.db.models.category import Category
    from app.db.models.tax import TaxCategory
    from app.db.models.order import OrderItem
    from app.db.models.inventory import PurchaseOrderItem


class Product(Base):
    """
    Product item in inventory / catalog (Mặt hàng).
    Price and cost stored as BIGINT (VNĐ) to prevent floating point inaccuracies.
    Tax category defaults to DISTRIBUTION_GOODS per Circular 40/2021/TT-BTC.
    """
    __tablename__ = "products"

    id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), primary_key=True, default=uuid.uuid4
    )
    store_id: Mapped[Optional[int]] = mapped_column(
        BigInteger, ForeignKey("stores.id"), index=True, nullable=True
    )
    category_id: Mapped[Optional[int]] = mapped_column(
        BigInteger, ForeignKey("categories.id"), index=True, nullable=True
    )

    barcode: Mapped[Optional[str]] = mapped_column(String(100), index=True, nullable=True)  # POS barcode scanning
    sku: Mapped[str] = mapped_column(String(100), unique=True, index=True, nullable=False)
    name: Mapped[str] = mapped_column(String(255), nullable=False)
    unit: Mapped[Optional[str]] = mapped_column(String(50), default="cái", nullable=True)  # Đơn vị tính

    cost_price: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)  # Giá nhập (COGS)
    price: Mapped[int] = mapped_column(BigInteger, nullable=False)  # Giá bán (Selling price)
    stock_quantity: Mapped[Decimal] = mapped_column(
        Numeric(18, 3), default=Decimal("0.000"), nullable=False
    )  # Số lượng tồn kho

    status: Mapped[str] = mapped_column(
        String(30), default="ACTIVE", index=True, nullable=False
    )  # ACTIVE, INACTIVE, OUT_OF_STOCK
    tax_category_id: Mapped[str] = mapped_column(
        String(50), ForeignKey("tax_categories.id"), default="DISTRIBUTION_GOODS", nullable=False
    )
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

    # Relationships
    store: Mapped[Optional[Store]] = relationship("Store", back_populates="products")
    category: Mapped[Optional[Category]] = relationship("Category", back_populates="products")
    tax_category: Mapped[TaxCategory] = relationship("TaxCategory", back_populates="products")
    order_items: Mapped[List[OrderItem]] = relationship("OrderItem", back_populates="product")
    purchase_order_items: Mapped[List[PurchaseOrderItem]] = relationship("PurchaseOrderItem", back_populates="product")
