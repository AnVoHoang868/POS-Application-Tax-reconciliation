from __future__ import annotations

import uuid
from datetime import datetime
from typing import Optional, TYPE_CHECKING
from sqlalchemy import BigInteger, Boolean, DateTime, ForeignKey
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.db.session import Base

if TYPE_CHECKING:
    from app.db.models.order import Order


class SettlementLedger(Base):
    """
    Net Settlement Ledger (Sổ quyết toán thực nhận).
    Nt = Gt - Ft - Wt + At
    (M10: giữ nguyên bảng; `Reconciliation` / `ReconciliationException` cũ đã bị thay, xem db/models/reconciliation.py.)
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
