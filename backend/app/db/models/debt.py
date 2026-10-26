from __future__ import annotations

import uuid
from datetime import datetime, timezone, date
from typing import Optional, List, TYPE_CHECKING
from sqlalchemy import String, BigInteger, Text, Date, DateTime, func, ForeignKey, CheckConstraint, Index
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.db.session import Base
from app.core.ids import new_uuid7

if TYPE_CHECKING:
    from app.db.models.store import Store
    from app.db.models.inventory import Supplier, ImportReceipt
    from app.db.models.account import Account


class SupplierDebt(Base):
    """
    Supplier Debt entity (Sổ nợ Nhà cung cấp).
    Tối đa một khoản nợ cho mỗi phiếu nhập. Amounts stored as BIGINT (VNĐ).
    Invariant I-07: remain_amount = total_amount - paid_amount.
    """
    __tablename__ = "supplier_debts"
    __table_args__ = (
        CheckConstraint(
            "total_amount > 0 AND paid_amount >= 0 AND paid_amount <= total_amount "
            "AND remain_amount = total_amount - paid_amount",
            name="ck_supplier_debts_amounts",
        ),
        Index("ix_supplier_debts_store_supplier_status", "store_id", "supplier_id", "status"),
    )

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=new_uuid7)
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), nullable=False)
    supplier_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("suppliers.id"), nullable=False)
    import_receipt_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("import_receipts.id"), unique=True, nullable=False
    )

    total_amount: Mapped[int] = mapped_column(BigInteger, nullable=False)  # Tổng tiền nợ ban đầu
    paid_amount: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)  # Đã trả qua các đợt (M7)
    remain_amount: Mapped[int] = mapped_column(BigInteger, nullable=False)  # Tiền nợ còn lại (total - paid)
    due_date: Mapped[Optional[date]] = mapped_column(Date, nullable=True)  # Hạn trả nợ
    status: Mapped[str] = mapped_column(
        String(20), default="UNPAID", nullable=False
    )  # UNPAID, PARTIAL, PAID, CANCELLED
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

    # Relationships
    store: Mapped[Optional[Store]] = relationship("Store", back_populates="supplier_debts")
    supplier: Mapped[Supplier] = relationship("Supplier", back_populates="debts")
    import_receipt: Mapped[ImportReceipt] = relationship("ImportReceipt", back_populates="debt")
    payments: Mapped[List[SupplierDebtPayment]] = relationship(
        "SupplierDebtPayment", back_populates="debt"
    )


class SupplierDebtPayment(Base):
    """
    Supplier Debt Payment History (Lịch sử trả nợ nhà cung cấp) — dùng ở Module M7.
    Khóa chính UUID do máy khách sinh để chống gửi trùng.
    """
    __tablename__ = "supplier_debt_payments"

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=new_uuid7)
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), index=True, nullable=False)
    debt_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("supplier_debts.id"), index=True, nullable=False
    )
    account_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("accounts.id"), index=True, nullable=False)
    paid_amount: Mapped[int] = mapped_column(BigInteger, nullable=False)  # Số tiền trả đợt này
    payment_method: Mapped[str] = mapped_column(String(50), nullable=False)  # CASH, BANK_TRANSFER
    payment_time: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        server_default=func.now(),
        default=lambda: datetime.now(timezone.utc),
        nullable=False,
    )
    created_by: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id"), nullable=False)
    note: Mapped[Optional[str]] = mapped_column(Text, nullable=True)

    debt: Mapped[SupplierDebt] = relationship("SupplierDebt", back_populates="payments")
    account: Mapped[Account] = relationship("Account", back_populates="supplier_debt_payments")
