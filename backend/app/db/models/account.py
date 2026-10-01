from __future__ import annotations

from datetime import datetime, timezone
from typing import Optional, List, TYPE_CHECKING
from sqlalchemy import String, BigInteger, Text, Boolean, DateTime, func, ForeignKey, UniqueConstraint
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.db.session import Base
from app.db.enum import AccountType, AccountStatus

if TYPE_CHECKING:
    from app.db.models.store import Store
    from app.db.models.payment import Payment
    from app.db.models.debt import SupplierDebtPayment
    from app.db.models.expense import Expense
    from app.db.models.bank import BankTransaction
    from app.db.models.return_order import ReturnOrder


class Account(Base):
    """
    Account entity (Sổ quỹ tiền mặt, Tài khoản ngân hàng, Ví điện tử).
    Represents financial accounts owned by a store/merchant.
    Tracks balances and is used for payments, refunds, expenses, and reconciliation.
    """
    __tablename__ = "accounts"
    __table_args__ = (
        UniqueConstraint("store_id", "name", name="uq_accounts_store_name"),
    )

    id: Mapped[int] = mapped_column(BigInteger, primary_key=True, autoincrement=True)
    store_id: Mapped[int] = mapped_column(
        BigInteger, ForeignKey("stores.id", ondelete="CASCADE"), index=True, nullable=False
    )
    name: Mapped[str] = mapped_column(String(255), nullable=False)
    account_type: Mapped[str] = mapped_column(
        String(50), default=AccountType.CASH.value, index=True, nullable=False
    )  # CASH, BANK, E_WALLET
    account_number: Mapped[Optional[str]] = mapped_column(String(100), nullable=True)
    bank_name: Mapped[Optional[str]] = mapped_column(String(100), nullable=True)
    branch: Mapped[Optional[str]] = mapped_column(String(255), nullable=True)
    account_holder_name: Mapped[Optional[str]] = mapped_column(String(255), nullable=True)
    initial_balance: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)
    current_balance: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)
    currency: Mapped[str] = mapped_column(String(10), default="VND", nullable=False)
    is_default: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    status: Mapped[str] = mapped_column(
        String(30), default=AccountStatus.ACTIVE.value, index=True, nullable=False
    )  # ACTIVE, INACTIVE, CLOSED
    description: Mapped[Optional[str]] = mapped_column(Text, nullable=True)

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

    store: Mapped[Store] = relationship("Store", back_populates="accounts")
    payments: Mapped[List[Payment]] = relationship("Payment", back_populates="account")
    supplier_debt_payments: Mapped[List[SupplierDebtPayment]] = relationship(
        "SupplierDebtPayment", back_populates="account"
    )
    expenses: Mapped[List[Expense]] = relationship("Expense", back_populates="account")
    bank_transactions: Mapped[List[BankTransaction]] = relationship(
        "BankTransaction", back_populates="account"
    )
    return_orders: Mapped[List[ReturnOrder]] = relationship("ReturnOrder", back_populates="account")
