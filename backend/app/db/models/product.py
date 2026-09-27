from __future__ import annotations

import uuid
from datetime import datetime, timezone, date
from decimal import Decimal
from typing import Optional, List, TYPE_CHECKING
from sqlalchemy import String, BigInteger, Numeric, Integer, Boolean, DateTime, Date, func, ForeignKey
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.db.session import Base

if TYPE_CHECKING:
    from app.db.models.store import Store
    from app.db.models.category import Category
    from app.db.models.tax import TaxCategory
    from app.db.models.order import OrderItem
    from app.db.models.inventory import PurchaseOrderItem
    from app.db.models.return_order import ReturnOrderDetail


class Product(Base):
    """
    Product item in inventory / catalog (Chuyên biệt Hàng hóa bán lẻ - Physical Goods).
    Always tracked in inventory.
    Price and cost stored as BIGINT (VNĐ) to prevent floating point inaccuracies.
    Tax category defaults to DISTRIBUTION_GOODS per Circular 40/2021/TT-BTC & TT 50/2026.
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
    sku: Mapped[str] = mapped_column(String(100), index=True, nullable=False)
    name: Mapped[str] = mapped_column(String(255), nullable=False)
    unit: Mapped[Optional[str]] = mapped_column(String(50), default="cái", nullable=True)  # Đơn vị tính (hộp, chai, cái, kg...)

    cost_price: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)  # Giá vốn / Giá nhập (COGS)
    price: Mapped[int] = mapped_column(BigInteger, nullable=False)  # Giá bán lẻ (Selling price)
    stock_quantity: Mapped[Decimal] = mapped_column(
        Numeric(18, 3), default=Decimal("0.000"), nullable=False
    )  # Số lượng tồn kho
    min_stock_alert: Mapped[Decimal] = mapped_column(
        Numeric(18, 3), default=Decimal("0.000"), nullable=False
    )  # Ngưỡng cảnh báo tồn tối thiểu

    # Warranty & Expiry
    track_warranty: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    warranty_days: Mapped[int] = mapped_column(Integer, default=0, nullable=False)  # Số ngày bảo hành
    track_expiry: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)  # Quản lý HSD

    status: Mapped[str] = mapped_column(
        String(30), default="ACTIVE", index=True, nullable=False
    )  # ACTIVE, INACTIVE, OUT_OF_STOCK
    business_status: Mapped[str] = mapped_column(
        String(30), default="ON_SALE", nullable=False
    )  # ON_SALE, STOP_SELLING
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
    images: Mapped[List[ProductImage]] = relationship("ProductImage", back_populates="product", cascade="all, delete-orphan")
    order_items: Mapped[List[OrderItem]] = relationship("OrderItem", back_populates="product")
    purchase_order_items: Mapped[List[PurchaseOrderItem]] = relationship("PurchaseOrderItem", back_populates="product")
    batches: Mapped[List[InventoryBatch]] = relationship("InventoryBatch", back_populates="product", cascade="all, delete-orphan")
    combo_components: Mapped[List[ComboComponent]] = relationship(
        "ComboComponent", foreign_keys="ComboComponent.parent_product_id", back_populates="parent_product"
    )
    return_order_items: Mapped[List[ReturnOrderDetail]] = relationship("ReturnOrderDetail", back_populates="product")


class ProductImage(Base):
    """
    Product Image entity (Hình ảnh sản phẩm).
    """
    __tablename__ = "product_images"

    id: Mapped[int] = mapped_column(BigInteger, primary_key=True, autoincrement=True)
    product_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("products.id", ondelete="CASCADE"), index=True, nullable=False
    )
    image_url: Mapped[str] = mapped_column(String(1000), nullable=False)
    is_primary: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        server_default=func.now(),
        default=lambda: datetime.now(timezone.utc),
        nullable=False,
    )

    product: Mapped[Product] = relationship("Product", back_populates="images")


class ComboComponent(Base):
    """
    Combo Component entity (Linh kiện con cấu thành Combo).
    """
    __tablename__ = "combo_components"

    id: Mapped[int] = mapped_column(BigInteger, primary_key=True, autoincrement=True)
    parent_product_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("products.id", ondelete="CASCADE"), index=True, nullable=False
    )
    component_product_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("products.id"), index=True, nullable=False
    )
    quantity: Mapped[Decimal] = mapped_column(Numeric(18, 3), default=Decimal("1.000"), nullable=False)

    parent_product: Mapped[Product] = relationship(
        "Product", foreign_keys=[parent_product_id], back_populates="combo_components"
    )
    component_product: Mapped[Product] = relationship("Product", foreign_keys=[component_product_id])


class InventoryBatch(Base):
    """
    Inventory Batch entity (Lô hàng & Hạn sử dụng - FEFO).
    """
    __tablename__ = "inventory_batches"

    id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), primary_key=True, default=uuid.uuid4
    )
    store_id: Mapped[int] = mapped_column(BigInteger, ForeignKey("stores.id"), index=True, nullable=False)
    product_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("products.id", ondelete="CASCADE"), index=True, nullable=False
    )
    batch_code: Mapped[str] = mapped_column(String(100), index=True, nullable=False)
    manufacturing_date: Mapped[Optional[date]] = mapped_column(Date, nullable=True)
    expiry_date: Mapped[date] = mapped_column(Date, index=True, nullable=False)
    quantity: Mapped[Decimal] = mapped_column(Numeric(18, 3), default=Decimal("0.000"), nullable=False)

    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        server_default=func.now(),
        default=lambda: datetime.now(timezone.utc),
        nullable=False,
    )

    product: Mapped[Product] = relationship("Product", back_populates="batches")


class StockAdjustment(Base):
    """
    Stock Adjustment entity (Phiếu kiểm kê kho thực tế vs máy tính).
    """
    __tablename__ = "stock_adjustments"

    id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), primary_key=True, default=uuid.uuid4
    )
    store_id: Mapped[int] = mapped_column(BigInteger, ForeignKey("stores.id"), index=True, nullable=False)
    created_by: Mapped[int] = mapped_column(BigInteger, ForeignKey("users.id"), index=True, nullable=False)
    adjustment_time: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        server_default=func.now(),
        default=lambda: datetime.now(timezone.utc),
        nullable=False,
    )
    reason: Mapped[Optional[str]] = mapped_column(String(500), nullable=True)
    status: Mapped[str] = mapped_column(String(30), default="COMPLETED", nullable=False)  # COMPLETED, CANCELLED

    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        server_default=func.now(),
        default=lambda: datetime.now(timezone.utc),
        nullable=False,
    )

    details: Mapped[List[StockAdjustmentDetail]] = relationship(
        "StockAdjustmentDetail", back_populates="adjustment", cascade="all, delete-orphan"
    )


class StockAdjustmentDetail(Base):
    """
    Stock Adjustment Line Item (Chi tiết lệch kiểm kê).
    """
    __tablename__ = "stock_adjustment_details"

    id: Mapped[int] = mapped_column(BigInteger, primary_key=True, autoincrement=True)
    adjustment_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("stock_adjustments.id", ondelete="CASCADE"), index=True, nullable=False
    )
    product_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("products.id"), index=True, nullable=False
    )
    batch_id: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("inventory_batches.id"), nullable=True
    )
    system_quantity: Mapped[Decimal] = mapped_column(Numeric(18, 3), nullable=False)
    actual_quantity: Mapped[Decimal] = mapped_column(Numeric(18, 3), nullable=False)
    diff_quantity: Mapped[Decimal] = mapped_column(Numeric(18, 3), nullable=False)

    adjustment: Mapped[StockAdjustment] = relationship("StockAdjustment", back_populates="details")
    product: Mapped[Product] = relationship("Product")
