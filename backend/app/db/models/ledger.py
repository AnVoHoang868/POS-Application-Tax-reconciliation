from __future__ import annotations

import uuid
from datetime import datetime, timezone
from typing import Optional, TYPE_CHECKING
from sqlalchemy import String, BigInteger, Boolean, Text, DateTime, func, ForeignKey
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.db.session import Base

if TYPE_CHECKING:
    from app.db.models.store import Store
    from app.db.models.user import User
    from app.db.models.order import Order
    from app.db.models.bank import BankTransaction


class Reconciliation(Base):
    """
    Direct Reconciliation between Sales Order and Bank Transaction (Bảng Đối Soát).
    Supports partial payments, unmatched/suspicious transactions, and immutable audit amount snapshots.
    """
    __tablename__ = "reconciliations"

    id: Mapped[int] = mapped_column(BigInteger, primary_key=True, autoincrement=True)
    store_id: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("stores.id"), index=True, nullable=True
    )
    order_id: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("orders.id"), index=True, nullable=True
    )
    bank_transaction_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("bank_transactions.id"), index=True, nullable=False
    )

    reconciled_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        server_default=func.now(),
        default=lambda: datetime.now(timezone.utc),
        nullable=False,
    )
    expected_amount: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)  # Snapshot số tiền hóa đơn
    actual_amount: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)  # Snapshot số tiền giao dịch
    discrepancy_amount: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)  # Chênh lệch (actual - expected)

    result: Mapped[str] = mapped_column(
        String(50), nullable=False
    )  # MATCHED, DISCREPANCY, UNMATCHED, DUPLICATE
    discrepancy_reason: Mapped[Optional[str]] = mapped_column(Text, nullable=True)

    handled_by: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("users.id"), nullable=True
    )
    handled_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
    handling_status: Mapped[str] = mapped_column(
        String(30), default="UNHANDLED", index=True, nullable=False
    )  # UNHANDLED, IN_PROGRESS, RESOLVED, IGNORED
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
    store: Mapped[Optional[Store]] = relationship("Store", back_populates="reconciliations")
    order: Mapped[Optional[Order]] = relationship("Order", back_populates="reconciliations")
    bank_transaction: Mapped[BankTransaction] = relationship("BankTransaction", back_populates="reconciliations")
    handler: Mapped[Optional[User]] = relationship("User", back_populates="handled_reconciliations")


class SettlementLedger(Base):
    """
    Net Settlement Ledger (Sổ quyết toán thực nhận).
    Nt = Gt - Ft - Wt + At
    """
    __tablename__ = "settlement_ledgers"

    id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), primary_key=True, default=uuid.uuid4
    )
    order_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("orders.id"), unique=True, index=True, nullable=False
    )
    gross_revenue: Mapped[int] = mapped_column(BigInteger, nullable=False)
    platform_fee: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)
    tax_withheld_vat: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)
    tax_withheld_pit: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)
    actual_received: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)
    discrepancy_amount: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)
    is_reconciled: Mapped[bool] = mapped_column(Boolean, default=False, index=True, nullable=False)
    reconciled_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)

    order: Mapped[Order] = relationship("Order", back_populates="settlement")


class ReconciliationException(Base):
    """
    Reconciliation Exception Log for underpayments, overpayments, or syntax errors.
    """
    __tablename__ = "reconciliation_exceptions"

    id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), primary_key=True, default=uuid.uuid4
    )
    bank_transaction_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("bank_transactions.id"), nullable=False
    )
    order_id: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("orders.id"), nullable=True
    )
    exception_type: Mapped[str] = mapped_column(String(50), nullable=False)  # UNDER_PAID, OVER_PAID, SYNTAX_ERROR, DUPLICATE_REF
    expected_amount: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)
    actual_amount: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)
    amount_difference: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)
    status: Mapped[str] = mapped_column(String(50), default="PENDING", index=True, nullable=False)  # PENDING, RESOLVED, IGNORED
    note: Mapped[Optional[str]] = mapped_column(String(500), nullable=True)
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), default=lambda: datetime.now(timezone.utc), nullable=False
    )

    bank_transaction: Mapped[BankTransaction] = relationship("BankTransaction", back_populates="exceptions")
