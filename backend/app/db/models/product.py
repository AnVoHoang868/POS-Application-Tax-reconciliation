from __future__ import annotations

import uuid
from datetime import datetime, timezone, date
from decimal import Decimal
from typing import Optional, List, TYPE_CHECKING
from sqlalchemy import (
    String, BigInteger, SmallInteger, Numeric, Integer, Boolean, DateTime, Date, Text, func, ForeignKey, Identity,
    Index, text, UniqueConstraint, CheckConstraint,
)
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.db.session import Base
from app.core.ids import new_uuid7

if TYPE_CHECKING:
    from app.db.models.store import Store
    from app.db.models.category import Category
    from app.db.models.tax import TaxCategory
    from app.db.models.order import OrderItem
    from app.db.models.inventory import ImportReceiptDetail
    from app.db.models.return_order import ReturnOrderDetail
    from app.db.models.user import User


class Product(Base):
    """
    Product entity specialized for physical retail goods.
    Always tracked in inventory via StockMovement ledger.
    Prices and costs stored as BIGINT (VNĐ) to prevent floating-point errors.
    Tax category defaults to DISTRIBUTION_GOODS per Circular 40/2021/TT-BTC & TT 50/2026.
    """
    __tablename__ = "products"
    __table_args__ = (
        # BR-PRD-04: SKU and barcode are unique per store, case-insensitively (ABC-1 == abc-1).
        Index("uq_products_store_sku_ci", "store_id", text("lower(sku)"), unique=True,
              postgresql_where=text("is_deleted = false")),
        Index("uq_products_store_barcode_ci", "store_id", text("lower(barcode)"), unique=True,
              postgresql_where=text("is_deleted = false AND barcode IS NOT NULL")),
        Index("ix_products_store_business_status", "store_id", "business_status"),
        CheckConstraint("vat_reduction_status IN ('ELIGIBLE','EXCLUDED','UNREVIEWED')",
                        name="ck_products_vat_reduction_status"),
    )

    id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), primary_key=True, default=new_uuid7
    )
    store_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("stores.id"), index=True, nullable=False
    )
    category_id: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("categories.id"), index=True, nullable=True
    )

    sku: Mapped[str] = mapped_column(String(100), nullable=False)
    barcode: Mapped[Optional[str]] = mapped_column(String(100), nullable=True)
    name: Mapped[str] = mapped_column(String(255), nullable=False)
    unit: Mapped[Optional[str]] = mapped_column(String(50), default="cái", nullable=True)

    product_type: Mapped[str] = mapped_column(
        String(20), default="GOODS", server_default="GOODS", nullable=False
    )  # GOODS, SERVICE, COMBO (BR-PRD-01)
    is_inventory_tracked: Mapped[bool] = mapped_column(
        Boolean, default=True, server_default=text("true"), nullable=False
    )  # false for SERVICE and COMBO

    # Prices (VNĐ - BigInteger)
    selling_price: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)
    purchase_price: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)  # latest purchase price
    average_cost: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)  # moving average (BR-PRD-06)
    stock_quantity: Mapped[Decimal] = mapped_column(
        Numeric(18, 3), default=Decimal("0.000"), nullable=False
    )  # Cache = sum(StockMovement)
    min_stock_alert: Mapped[Decimal] = mapped_column(
        Numeric(18, 3), default=Decimal("0.000"), nullable=False
    )  # Min stock alert threshold

    # Warranty & Expiry
    track_warranty: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    warranty_days: Mapped[int] = mapped_column(Integer, default=0, nullable=False)
    track_expiry: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)

    # Status
    business_status: Mapped[str] = mapped_column(
        String(30), default="ON_SALE", nullable=False
    )  # ON_SALE, STOP_SELLING
    tax_category_code: Mapped[str] = mapped_column(
        "tax_category_code", String(50), ForeignKey("tax_categories.id"), default="DISTRIBUTION_GOODS", nullable=False
    )
    vat_reduction_status: Mapped[str] = mapped_column(
        String(12), default="UNREVIEWED", server_default=text("'UNREVIEWED'"), nullable=False
    )  # M11: ELIGIBLE, EXCLUDED, UNREVIEWED (giảm VAT 20%, ND174)
    is_deleted: Mapped[bool] = mapped_column(Boolean, default=False, index=True, nullable=False)

    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        server_default=func.now(),
        default=lambda: datetime.now(timezone.utc),
        nullable=False,
    )
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        server_default=func.now(),
        default=lambda: datetime.now(timezone.utc),
        onupdate=lambda: datetime.now(timezone.utc),
        nullable=False,
    )

    # Relationships
    store: Mapped[Optional[Store]] = relationship("Store", back_populates="products")
    category: Mapped[Optional[Category]] = relationship("Category", back_populates="products")
    tax_category: Mapped[TaxCategory] = relationship("TaxCategory", back_populates="products")
    combo_components: Mapped[List["ComboComponent"]] = relationship(
        "ComboComponent", back_populates="parent", cascade="all, delete-orphan",
        foreign_keys="ComboComponent.parent_product_id", lazy="selectin",
    )
    images: Mapped[List[ProductImage]] = relationship(
        "ProductImage", back_populates="product", cascade="all, delete-orphan"
    )
    batches: Mapped[List[InventoryBatch]] = relationship(
        "InventoryBatch", back_populates="product", cascade="all, delete-orphan"
    )
    stock_movements: Mapped[List[StockMovement]] = relationship(
        "StockMovement", back_populates="product", cascade="all, delete-orphan"
    )
    order_items: Mapped[List[OrderItem]] = relationship("OrderItem", back_populates="product")
    import_receipt_details: Mapped[List[ImportReceiptDetail]] = relationship(
        "ImportReceiptDetail", back_populates="product"
    )
    return_order_items: Mapped[List[ReturnOrderDetail]] = relationship("ReturnOrderDetail", back_populates="product")


class ComboComponent(Base):
    """Combo composition (BR-PRD-01): components are GOODS/SERVICE only, never nested combos."""
    __tablename__ = "combo_components"
    __table_args__ = (
        UniqueConstraint("parent_product_id", "component_product_id", name="uq_combo_parent_component"),
    )

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=new_uuid7)
    parent_product_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("products.id", ondelete="CASCADE"), index=True, nullable=False
    )
    component_product_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("products.id"), index=True, nullable=False
    )
    quantity: Mapped[Decimal] = mapped_column(Numeric(18, 3), default=Decimal("1.000"), nullable=False)

    parent: Mapped[Product] = relationship("Product", back_populates="combo_components",
                                           foreign_keys=[parent_product_id])
    component: Mapped[Product] = relationship("Product", foreign_keys=[component_product_id], lazy="selectin")


class ProductImage(Base):
    """
    Product image entity. Maximum 5 images per product.
    """
    __tablename__ = "product_images"

    id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), primary_key=True, default=new_uuid7
    )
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


class InventoryBatch(Base):
    """
    Inventory Batch entity for FEFO (First-Expired-First-Out) expiry tracking.
    """
    __tablename__ = "inventory_batches"
    __table_args__ = (
        UniqueConstraint(
            "store_id", "product_id", "batch_code", name="uq_inventory_batches_store_product_code"
        ),
    )

    id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), primary_key=True, default=new_uuid7
    )
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), index=True, nullable=False)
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


class StockMovement(Base):
    """
    Central append-only stock movement ledger.
    Invariant I-01: Product.stock_quantity = sum(StockMovement.quantity)
    """
    __tablename__ = "stock_movements"
    __table_args__ = (
        Index("ix_stock_movements_product_seq", "product_id", "seq"),
        Index("ix_stock_movements_ref", "ref_type", "ref_id"),
        Index("ix_stock_movements_store_time", "store_id", "occurred_at"),  # M11 S2d book: window scan per store
    )

    id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), primary_key=True, default=new_uuid7
    )
    # Thứ tự ghi sổ thật của từng sản phẩm (DB cấp lúc INSERT, khi đang giữ khóa dòng sản phẩm)
    seq: Mapped[int] = mapped_column(BigInteger, Identity(always=False), nullable=False)
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), index=True, nullable=False)
    product_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("products.id", ondelete="CASCADE"), index=True, nullable=False
    )
    batch_id: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("inventory_batches.id", ondelete="SET NULL"), nullable=True
    )
    movement_type: Mapped[str] = mapped_column(String(30), nullable=False)
    # IMPORT_IN, SALE_OUT, RETURN_IN, ADJUST_IN, ADJUST_OUT, WRITE_OFF, IMPORT_CANCEL_OUT
    quantity: Mapped[Decimal] = mapped_column(Numeric(18, 3), nullable=False)
    balance_after: Mapped[Decimal] = mapped_column(Numeric(18, 3), nullable=False)
    unit_cost: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)
    ref_type: Mapped[Optional[str]] = mapped_column(String(50), nullable=True)
    ref_id: Mapped[Optional[uuid.UUID]] = mapped_column(UUID(as_uuid=True), nullable=True)
    created_by: Mapped[Optional[uuid.UUID]] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id"), nullable=True)
    occurred_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        default=lambda: datetime.now(timezone.utc),
        nullable=False,
    )
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        server_default=func.now(),
        default=lambda: datetime.now(timezone.utc),
        nullable=False,
    )

    product: Mapped[Product] = relationship("Product", back_populates="stock_movements")
    batch: Mapped[Optional[InventoryBatch]] = relationship("InventoryBatch")
    creator: Mapped[Optional[User]] = relationship("User")


class StockAdjustment(Base):
    """
    Phiếu kiểm kê (M8): `COUNT` đếm định kỳ, `OPENING_BALANCE` nhập tồn đầu kỳ. DRAFT -> APPROVED / CANCELLED.
    Chênh lệch tính tại thời điểm đếm; duyệt ghi bút toán vào sổ kho, không ghi đè tồn (D13, BR-STK-03).
    """
    __tablename__ = "stock_adjustments"
    __table_args__ = (
        UniqueConstraint("store_id", "adjustment_code", name="uq_stock_adjustments_store_code"),
        Index("ix_stock_adjustments_store_status", "store_id", "status"),
        Index("ix_stock_adjustments_store_time", "store_id", "adjustment_time"),
    )

    id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), primary_key=True, default=new_uuid7
    )
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), index=True, nullable=False)
    adjustment_code: Mapped[str] = mapped_column(String(50), nullable=False)  # KK000001
    adjustment_type: Mapped[str] = mapped_column(String(20), default="COUNT", server_default="COUNT", nullable=False)
    created_by: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id"), index=True, nullable=False)
    adjustment_time: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        server_default=func.now(),
        default=lambda: datetime.now(timezone.utc),
        nullable=False,
    )
    reason: Mapped[Optional[str]] = mapped_column(String(500), nullable=True)
    status: Mapped[str] = mapped_column(String(30), default="DRAFT", nullable=False)
    request_hash: Mapped[str] = mapped_column(String(64), default="", server_default="", nullable=False)

    approved_by: Mapped[Optional[uuid.UUID]] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id"), nullable=True)
    approved_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
    cancelled_by: Mapped[Optional[uuid.UUID]] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id"), nullable=True)
    cancelled_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
    cancel_reason: Mapped[Optional[str]] = mapped_column(Text, nullable=True)

    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        server_default=func.now(),
        default=lambda: datetime.now(timezone.utc),
        nullable=False,
    )
    updated_at: Mapped[Optional[datetime]] = mapped_column(
        DateTime(timezone=True), onupdate=lambda: datetime.now(timezone.utc), nullable=True)

    creator: Mapped[User] = relationship("User", foreign_keys=[created_by], lazy="raise")
    details: Mapped[List[StockAdjustmentDetail]] = relationship(
        "StockAdjustmentDetail", back_populates="adjustment", order_by="StockAdjustmentDetail.line_no",
        cascade="all, delete-orphan", lazy="raise",
    )


class StockAdjustmentDetail(Base):
    """
    Dòng kiểm kê. `system_quantity` là tồn của sản phẩm (hoặc lô) trong sổ kho tại `counted_at`;
    `diff_quantity = actual_quantity - system_quantity`.
    """
    __tablename__ = "stock_adjustment_details"
    __table_args__ = (
        UniqueConstraint("adjustment_id", "line_no", name="uq_stock_adjustment_details_line"),
        CheckConstraint("actual_quantity >= 0", name="ck_stock_adjustment_details_actual"),
    )

    id: Mapped[int] = mapped_column(BigInteger, primary_key=True, autoincrement=True)
    adjustment_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("stock_adjustments.id", ondelete="CASCADE"), index=True, nullable=False
    )
    line_no: Mapped[int] = mapped_column(SmallInteger, default=1, server_default="1", nullable=False)
    product_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("products.id"), index=True, nullable=False
    )
    batch_id: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("inventory_batches.id"), nullable=True
    )
    counted_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(), default=lambda: datetime.now(timezone.utc), nullable=False)
    system_quantity: Mapped[Decimal] = mapped_column(Numeric(18, 3), nullable=False)
    actual_quantity: Mapped[Decimal] = mapped_column(Numeric(18, 3), nullable=False)
    diff_quantity: Mapped[Decimal] = mapped_column(Numeric(18, 3), nullable=False)
    unit_cost: Mapped[int] = mapped_column(BigInteger, default=0, server_default="0", nullable=False)

    adjustment: Mapped[StockAdjustment] = relationship("StockAdjustment", back_populates="details", lazy="raise")
    product: Mapped[Product] = relationship("Product", lazy="raise")
