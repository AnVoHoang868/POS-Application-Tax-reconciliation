from __future__ import annotations

import uuid
from datetime import datetime, timezone
from typing import Optional, TYPE_CHECKING
from sqlalchemy import String, BigInteger, Text, DateTime, func, ForeignKey
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.db.session import Base

if TYPE_CHECKING:
    from app.db.models.order import Order
    from app.db.models.account import Account


class Payment(Base):
    """
    Payment transaction for an order (Thanh toán đơn hàng - 100% trả đủ).
    Supports split payment / multi-tender methods (1 Order -> N Payments).
    Amounts stored as BIGINT (VNĐ).
    """
    __tablename__ = "payments"

    id: Mapped[int] = mapped_column(BigInteger, primary_key=True, autoincrement=True)
    order_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("orders.id", ondelete="CASCADE"), index=True, nullable=False
    )
    account_id: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("accounts.id"), index=True, nullable=True
    )  # Tiền chảy vào két tiền mặt hay tài khoản nào
    payment_method: Mapped[str] = mapped_column(
        String(50), nullable=False
    )  # CASH, BANK_TRANSFER, VIETQR, CREDIT_CARD, EWALLET
    amount: Mapped[int] = mapped_column(BigInteger, nullable=False)
    payment_time: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        server_default=func.now(),
        default=lambda: datetime.now(timezone.utc),
        nullable=False,
    )
    fee: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)
    status: Mapped[str] = mapped_column(
        String(30), default="SUCCESS", index=True, nullable=False
    )  # PENDING, SUCCESS, FAILED, CANCELLED
    note: Mapped[Optional[str]] = mapped_column(Text, nullable=True)

    order: Mapped[Order] = relationship("Order", back_populates="payments")
    account: Mapped[Optional[Account]] = relationship("Account", back_populates="payments")
