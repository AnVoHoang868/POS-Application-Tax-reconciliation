"""M10: one normalized bank statement line (DATABASE_SPECIFICATION 3.9)."""
from __future__ import annotations

import uuid
from datetime import datetime
from typing import Any, Optional

from sqlalchemy import BigInteger, CheckConstraint, Integer, DateTime, ForeignKey, Index, String, Text, UniqueConstraint
from sqlalchemy.dialects.postgresql import JSONB, UUID
from sqlalchemy.orm import Mapped, mapped_column

from app.db.session import Base


class BankTransaction(Base):
    """
    A line of a bank statement (file import or typed by hand). `amount` is always positive;
    the direction is `transaction_type`. Never changes an account balance by itself (BR-REC-06).
    """
    __tablename__ = "bank_transactions"
    __table_args__ = (
        # Re-importing the same or an overlapping statement never creates a second row (BR-REC-01)
        UniqueConstraint("account_id", "source_transaction_id", name="uq_bank_transactions_account_source"),
        CheckConstraint("amount > 0", name="ck_bank_transactions_amount"),
        CheckConstraint("transaction_type IN ('CREDIT','DEBIT')", name="ck_bank_transactions_type"),
        Index("ix_bank_transactions_store_time", "store_id", "transaction_time"),
        Index("ix_bank_transactions_batch", "import_batch_id"),
    )

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True)
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), nullable=False)
    account_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("accounts.id"), nullable=False)
    source_transaction_id: Mapped[str] = mapped_column(String(255), nullable=False)
    transaction_time: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)  # milestone 1
    imported_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)  # milestone 2
    amount: Mapped[int] = mapped_column(BigInteger, nullable=False)
    balance_after_txn: Mapped[Optional[int]] = mapped_column(BigInteger, nullable=True)  # reference only
    description: Mapped[Optional[str]] = mapped_column(Text, nullable=True)
    transaction_type: Mapped[str] = mapped_column(String(10), nullable=False)
    data_source: Mapped[str] = mapped_column(String(20), nullable=False)
    import_batch_id: Mapped[Optional[uuid.UUID]] = mapped_column(UUID(as_uuid=True), nullable=True)
    # Chronological position inside the import: orders lines that share one transaction_time (date-only statements)
    batch_seq: Mapped[int] = mapped_column(Integer, default=0, server_default="0", nullable=False)
    raw_payload: Mapped[Optional[dict[str, Any]]] = mapped_column(JSONB, nullable=True)
