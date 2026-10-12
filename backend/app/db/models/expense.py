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
    from app.db.models.user import User
    from app.db.models.account import Account


class ExpenseCategory(Base):
    """
    Expense Category entity (Danh mục Thu - Chi nội bộ).
    Types: EXPENSE (Khoản chi: điện, nước, mặt bằng, thuế khoán), OTHER_INCOME (Thu nhập khác).
    """
    __tablename__ = "expense_categories"

    id: Mapped[int] = mapped_column(BigInteger, primary_key=True, autoincrement=True)
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), index=True, nullable=False)
    name: Mapped[str] = mapped_column(String(255), nullable=False)
    type: Mapped[str] = mapped_column(String(30), default="EXPENSE", nullable=False)  # EXPENSE, OTHER_INCOME

    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        server_default=func.now(),
        default=lambda: datetime.now(timezone.utc),
        nullable=False,
    )

    store: Mapped[Optional[Store]] = relationship("Store", back_populates="expense_categories")
    expenses: Mapped[List[Expense]] = relationship("Expense", back_populates="category")


class Expense(Base):
    """
    Expense & Other Income entity (Phiếu Chi & Phiếu Thu khác).
    Updates cashbook balance Account.current_balance directly.
    Follows Circular 88/2021/TT-BTC cost ledger format (Mẫu S3-HKD).
    Amounts stored as BIGINT (VNĐ).
    """
    __tablename__ = "expenses"

    id: Mapped[int] = mapped_column(BigInteger, primary_key=True, autoincrement=True)
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), index=True, nullable=False)
    category_id: Mapped[int] = mapped_column(BigInteger, ForeignKey("expense_categories.id"), index=True, nullable=False)
    account_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("accounts.id"), index=True, nullable=False)
    created_by: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id"), index=True, nullable=False)

    amount: Mapped[int] = mapped_column(BigInteger, nullable=False)  # Số tiền chi hoặc thu (VNĐ)
    payment_method: Mapped[str] = mapped_column(String(50), nullable=False)  # CASH, BANK_TRANSFER
    expense_time: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        server_default=func.now(),
        default=lambda: datetime.now(timezone.utc),
        nullable=False,
    )
    recipient_name: Mapped[Optional[str]] = mapped_column(String(255), nullable=True)  # Người nhận tiền hoặc nộp tiền
    description: Mapped[Optional[str]] = mapped_column(Text, nullable=True)

    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        server_default=func.now(),
        default=lambda: datetime.now(timezone.utc),
        nullable=False,
    )

    store: Mapped[Optional[Store]] = relationship("Store", back_populates="expenses")
    category: Mapped[ExpenseCategory] = relationship("ExpenseCategory", back_populates="expenses")
    account: Mapped[Account] = relationship("Account", back_populates="expenses")
    creator: Mapped[User] = relationship("User")
