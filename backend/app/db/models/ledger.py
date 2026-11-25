from __future__ import annotations

import uuid
from datetime import datetime
from typing import Optional, TYPE_CHECKING
from sqlalchemy import String, BigInteger, Boolean, Text, DateTime, ForeignKey, Index
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.core.ids import new_uuid7
from app.db.session import Base

if TYPE_CHECKING:
    from app.db.models.order import Order


class Reconciliation(Base):
    """
    M10: the single current reconciliation result of one money-in bank transaction, linked to the
    invoice payment it was matched to (not to the invoice total, so split payments work, BR-REC-02).
    """
    __tablename__ = "reconciliations"
    __table_args__ = (
        Index("ix_reconciliations_store_result", "store_id", "result", "processing_status"),
        Index("ix_reconciliations_payment", "payment_id"),
    )

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=new_uuid7)
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), nullable=False)
    bank_transaction_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("bank_transactions.id"), unique=True, nullable=False
    )
    # Kept for context even when UNMATCHED (e.g. the payment the transfer code pointed to has expired)
    payment_id: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("invoice_payments.id"), nullable=True
    )
    invoice_id: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("invoices.id"), nullable=True
    )
    reconciliation_time: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)  # milestone 3
    result: Mapped[str] = mapped_column(String(20), nullable=False)
    expected_amount: Mapped[int] = mapped_column(BigInteger, default=0, server_default="0", nullable=False)
    actual_amount: Mapped[int] = mapped_column(BigInteger, default=0, server_default="0", nullable=False)
    difference_amount: Mapped[int] = mapped_column(BigInteger, default=0, server_default="0", nullable=False)
    discrepancy_reason: Mapped[Optional[str]] = mapped_column(String(50), nullable=True)
    processing_status: Mapped[str] = mapped_column(String(20), nullable=False)
    resolution_action: Mapped[Optional[str]] = mapped_column(String(30), nullable=True)
    non_revenue_reason: Mapped[Optional[str]] = mapped_column(String(30), nullable=True)
    resolution_note: Mapped[Optional[str]] = mapped_column(Text, nullable=True)
    expense_id: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("expenses.id"), nullable=True
    )  # the other-income voucher created by RECORD_OTHER_INCOME
    processed_by: Mapped[Optional[uuid.UUID]] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id"), nullable=True)
    processed_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)  # milestone 4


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
