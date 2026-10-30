from __future__ import annotations

import uuid
from datetime import datetime, timezone
from typing import Optional

from sqlalchemy import BigInteger, DateTime, ForeignKey, Index, String, Text, func, text
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column

from app.core.ids import new_uuid7
from app.db.session import Base


class AccountTransaction(Base):
    """
    Money ledger (I-05, I-13): every balance change is one append-only row.
    Account.current_balance == Account.opening_balance + SUM(signed_amount).
    """
    __tablename__ = "account_transactions"
    __table_args__ = (
        Index("ix_account_txn_account_time", "account_id", "occurred_at"),
        Index("ix_account_txn_store_time", "store_id", "occurred_at"),
        Index("ix_account_txn_ref", "ref_type", "ref_id"),
        # SEC-M9-01: a transfer id posts at most one row per account (blocks double posting on concurrent replays)
        Index("uq_account_txn_transfer_once", "ref_type", "ref_id", "account_id", unique=True,
              postgresql_where=text("ref_type = 'ACCOUNT_TRANSFER'")),
    )

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=new_uuid7)
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), nullable=False)
    account_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("accounts.id"), nullable=False)
    txn_type: Mapped[str] = mapped_column(String(30), nullable=False)
    signed_amount: Mapped[int] = mapped_column(BigInteger, nullable=False)  # + in, - out
    balance_after: Mapped[int] = mapped_column(BigInteger, nullable=False)
    ref_type: Mapped[Optional[str]] = mapped_column(String(50), nullable=True)
    ref_id: Mapped[Optional[uuid.UUID]] = mapped_column(UUID(as_uuid=True), nullable=True)
    note: Mapped[Optional[str]] = mapped_column(Text, nullable=True)
    created_by: Mapped[Optional[uuid.UUID]] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id"), nullable=True)
    occurred_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), default=lambda: datetime.now(timezone.utc), nullable=False
    )
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(),
        default=lambda: datetime.now(timezone.utc), nullable=False,
    )
