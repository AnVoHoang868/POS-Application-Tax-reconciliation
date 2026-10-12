from __future__ import annotations

import uuid
from datetime import datetime, timezone
from typing import Any, Dict, Optional, List, TYPE_CHECKING
from sqlalchemy import String, BigInteger, DateTime, func, JSON, ForeignKey
from sqlalchemy.dialects.postgresql import UUID, JSONB
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.db.session import Base

if TYPE_CHECKING:
    from app.db.models.store import Store
    from app.db.models.account import Account
    from app.db.models.ledger import Reconciliation, ReconciliationException


class BankTransaction(Base):
    """
    Log of inbound and outbound bank transactions from SePay / VietQR webhook or Excel import (Giao dịch ngân hàng).
    Linked to destination Account.
    Amount stored as BIGINT (VNĐ).
    """
    __tablename__ = "bank_transactions"

    id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), primary_key=True, default=uuid.uuid4
    )
    store_id: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("stores.id"), index=True, nullable=True
    )
    account_id: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("accounts.id"), index=True, nullable=True
    )  # Tài khoản thụ hưởng trong sổ quỹ
    bank_ref: Mapped[str] = mapped_column(String(100), unique=True, index=True, nullable=False)
    gateway: Mapped[str] = mapped_column(String(50), nullable=False)
    account_number: Mapped[str] = mapped_column(String(50), nullable=False)
    amount: Mapped[int] = mapped_column(BigInteger, nullable=False)
    description: Mapped[str] = mapped_column(String(500), nullable=False)
    transaction_time: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)
    transaction_type: Mapped[str] = mapped_column(String(30), default="IN", nullable=False)  # IN (tiền vào), OUT (tiền ra)
    data_source: Mapped[Optional[str]] = mapped_column(String(100), default="SEPAY_WEBHOOK", nullable=True)  # WEBHOOK, EXCEL_IMPORT
    status: Mapped[str] = mapped_column(String(50), default="PENDING", index=True, nullable=False)  # MATCHED, DISCREPANCY, UNMATCHED
    raw_payload: Mapped[Dict[str, Any]] = mapped_column(
        JSON().with_variant(JSONB, "postgresql"), nullable=False
    )
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        server_default=func.now(),
        default=lambda: datetime.now(timezone.utc),
        nullable=False,
    )

    # Relationships
    store: Mapped[Optional[Store]] = relationship("Store", back_populates="bank_transactions")
    account: Mapped[Optional[Account]] = relationship("Account", back_populates="bank_transactions")
    reconciliations: Mapped[List[Reconciliation]] = relationship("Reconciliation", back_populates="bank_transaction")
    exceptions: Mapped[List[ReconciliationException]] = relationship("ReconciliationException", back_populates="bank_transaction")
