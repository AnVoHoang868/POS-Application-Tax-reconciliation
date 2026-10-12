from __future__ import annotations

import uuid
from datetime import datetime, timezone
from typing import Optional, List, TYPE_CHECKING
from sqlalchemy import String, BigInteger, Text, DateTime, func, ForeignKey
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.db.session import Base

if TYPE_CHECKING:
    from app.db.models.store import Store
    from app.db.models.inventory import Supplier, PurchaseOrder
    from app.db.models.account import Account


class SupplierDebt(Base):
    """
    Supplier Debt entity (Sổ nợ Nhà cung cấp).
    Tracks payable debts from purchase orders with due dates.
    Amounts stored as BIGINT (VNĐ).
    """
    __tablename__ = "supplier_debts"

    id: Mapped[int] = mapped_column(BigInteger, primary_key=True, autoincrement=True)
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), index=True, nullable=False)
    supplier_id: Mapped[int] = mapped_column(BigInteger, ForeignKey("suppliers.id"), index=True, nullable=False)
    purchase_order_id: Mapped[int] = mapped_column(BigInteger, ForeignKey("purchase_orders.id"), index=True, nullable=False)

    total_amount: Mapped[int] = mapped_column(BigInteger, nullable=False)  # Tổng tiền nợ ban đầu
    paid_amount: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)  # Đã trả qua các đợt
    remain_amount: Mapped[int] = mapped_column(BigInteger, nullable=False)  # Tiền nợ còn lại (total - paid)
    due_date: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)  # Hạn trả nợ
    status: Mapped[str] = mapped_column(
        String(30), default="UNPAID", index=True, nullable=False
    )  # UNPAID, PARTIAL, PAID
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
    purchase_order: Mapped[PurchaseOrder] = relationship("PurchaseOrder", back_populates="debts")
    payments: Mapped[List[SupplierDebtPayment]] = relationship(
        "SupplierDebtPayment", back_populates="debt", cascade="all, delete-orphan"
    )


class SupplierDebtPayment(Base):
    """
    Supplier Debt Payment History (Lịch sử trả nợ nhà cung cấp).
    Deducts balance from Account (Cash / Bank).
    """
    __tablename__ = "supplier_debt_payments"

    id: Mapped[int] = mapped_column(BigInteger, primary_key=True, autoincrement=True)
    debt_id: Mapped[int] = mapped_column(
        BigInteger, ForeignKey("supplier_debts.id", ondelete="CASCADE"), index=True, nullable=False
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
    note: Mapped[Optional[str]] = mapped_column(Text, nullable=True)

    debt: Mapped[SupplierDebt] = relationship("SupplierDebt", back_populates="payments")
    account: Mapped[Account] = relationship("Account", back_populates="supplier_debt_payments")
