from __future__ import annotations

import uuid
from datetime import datetime, timezone, date
from decimal import Decimal
from typing import Optional, List, TYPE_CHECKING
from sqlalchemy import (
    String,
    BigInteger,
    SmallInteger,
    Text,
    Numeric,
    Date,
    DateTime,
    func,
    text,
    ForeignKey,
    CheckConstraint,
    UniqueConstraint,
    Index,
)
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.db.session import Base
from app.core.ids import new_uuid7

if TYPE_CHECKING:
    from app.db.models.store import Store
    from app.db.models.user import User
    from app.db.models.account import Account
    from app.db.models.product import Product, InventoryBatch
    from app.db.models.debt import SupplierDebt


class Supplier(Base):
    """
    Supplier entity (Nhà cung cấp).
    current_debt là cache của Σ remain_amount các khoản nợ UNPAID/PARTIAL (I-07).
    Xóa mềm qua deleted_at; ngừng hợp tác qua status = INACTIVE (D-M3-01).
    """
    __tablename__ = "suppliers"
    __table_args__ = (
        CheckConstraint("current_debt >= 0", name="ck_suppliers_current_debt"),
        Index(
            "ix_suppliers_store_status",
            "store_id",
            "status",
            postgresql_where=text("deleted_at IS NULL"),
        ),
    )

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=new_uuid7)
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), index=True, nullable=False)
    name: Mapped[str] = mapped_column(String(255), nullable=False)
    phone: Mapped[Optional[str]] = mapped_column(String(20), nullable=True)
    email: Mapped[Optional[str]] = mapped_column(String(255), nullable=True)
    address: Mapped[Optional[str]] = mapped_column(String(500), nullable=True)
    current_debt: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)  # Tiền shop đang nợ NCC (VNĐ)
    note: Mapped[Optional[str]] = mapped_column(Text, nullable=True)
    status: Mapped[str] = mapped_column(String(30), default="ACTIVE", index=True, nullable=False)  # ACTIVE, INACTIVE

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
    deleted_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)

    store: Mapped[Optional[Store]] = relationship("Store", back_populates="suppliers")
    import_receipts: Mapped[List[ImportReceipt]] = relationship("ImportReceipt", back_populates="supplier")
    debts: Mapped[List[SupplierDebt]] = relationship("SupplierDebt", back_populates="supplier")


class ImportReceipt(Base):
    """
    Phiếu nhập kho (ImportReceipt). Khóa chính UUID do máy khách sinh để chống gửi trùng (SYSTEM_SPEC 4.7).
    Không xóa vật lý; sai sót xử lý bằng hủy phiếu (CANCELLED) hoặc kiểm kê.
    """
    __tablename__ = "import_receipts"
    __table_args__ = (
        UniqueConstraint("store_id", "receipt_code", name="uq_import_receipts_store_code"),
        CheckConstraint(
            "total_amount >= 0 AND paid_amount >= 0 AND paid_amount <= total_amount "
            "AND debt_amount = total_amount - paid_amount",
            name="ck_import_receipts_amounts",
        ),
        CheckConstraint(
            "paid_amount = 0 OR account_id IS NOT NULL",
            name="ck_import_receipts_account",
        ),
        Index("ix_import_receipts_store_time", "store_id", "import_time"),
        Index("ix_import_receipts_store_supplier", "store_id", "supplier_id"),
        Index("ix_import_receipts_store_status", "store_id", "status"),
    )

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True)
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), nullable=False)
    receipt_code: Mapped[str] = mapped_column(String(50), nullable=False)  # PN000001...
    supplier_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("suppliers.id"), nullable=False)
    created_by: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id"), nullable=False)
    account_id: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("accounts.id"), nullable=True
    )  # Tài khoản trả ngay; NULL khi paid_amount = 0
    import_time: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)  # Ngày chứng từ
    total_amount: Mapped[int] = mapped_column(BigInteger, nullable=False)
    paid_amount: Mapped[int] = mapped_column(BigInteger, nullable=False)
    debt_amount: Mapped[int] = mapped_column(BigInteger, nullable=False)  # = total_amount - paid_amount
    status: Mapped[str] = mapped_column(String(20), default="COMPLETED", nullable=False)  # COMPLETED, CANCELLED
    request_hash: Mapped[str] = mapped_column(String(64), nullable=False)  # SHA-256 nội dung request
    note: Mapped[Optional[str]] = mapped_column(Text, nullable=True)
    cancelled_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
    cancelled_by: Mapped[Optional[uuid.UUID]] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id"), nullable=True)
    cancel_reason: Mapped[Optional[str]] = mapped_column(Text, nullable=True)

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

    store: Mapped[Optional[Store]] = relationship("Store", back_populates="import_receipts")
    supplier: Mapped[Supplier] = relationship("Supplier", back_populates="import_receipts")
    creator: Mapped[Optional[User]] = relationship("User", foreign_keys=[created_by])
    account: Mapped[Optional[Account]] = relationship("Account")
    details: Mapped[List[ImportReceiptDetail]] = relationship(
        "ImportReceiptDetail",
        back_populates="import_receipt",
        order_by="ImportReceiptDetail.line_no",
    )
    debt: Mapped[Optional[SupplierDebt]] = relationship(
        "SupplierDebt", back_populates="import_receipt", uselist=False
    )


class ImportReceiptDetail(Base):
    """
    Dòng hàng của phiếu nhập. Lưu ảnh chụp giá vốn / giá nhập TRƯỚC khi áp dòng
    để hủy phiếu đảo lại được (D-M3-04).
    """
    __tablename__ = "import_receipt_details"
    __table_args__ = (
        UniqueConstraint("import_receipt_id", "line_no", name="uq_import_detail_line"),
        CheckConstraint(
            "quantity > 0 AND unit_price >= 0 AND amount >= 0",
            name="ck_import_detail_values",
        ),
    )

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=new_uuid7)
    import_receipt_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("import_receipts.id"), nullable=False
    )
    line_no: Mapped[int] = mapped_column(SmallInteger, nullable=False)
    product_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("products.id"), index=True, nullable=False
    )
    batch_id: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("inventory_batches.id"), nullable=True
    )
    batch_code: Mapped[Optional[str]] = mapped_column(String(100), nullable=True)
    expiry_date: Mapped[Optional[date]] = mapped_column(Date, nullable=True)
    quantity: Mapped[Decimal] = mapped_column(Numeric(18, 3), nullable=False)
    unit_price: Mapped[int] = mapped_column(BigInteger, nullable=False)  # Đơn giá nhập (VNĐ)
    amount: Mapped[int] = mapped_column(BigInteger, nullable=False)  # round_half_up(quantity * unit_price)
    prev_average_cost: Mapped[int] = mapped_column(BigInteger, nullable=False)
    prev_purchase_price: Mapped[int] = mapped_column(BigInteger, nullable=False)

    import_receipt: Mapped[ImportReceipt] = relationship("ImportReceipt", back_populates="details")
    product: Mapped[Product] = relationship("Product", back_populates="import_receipt_details")
    batch: Mapped[Optional[InventoryBatch]] = relationship("InventoryBatch")
