from __future__ import annotations

import uuid

from datetime import datetime, timezone
from typing import Optional, List, TYPE_CHECKING
from sqlalchemy import String, BigInteger, DateTime, func, text
from sqlalchemy.dialects.postgresql import UUID, JSONB
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.db.session import Base
from app.core.ids import new_uuid7
import secrets

if TYPE_CHECKING:
    from app.db.models.user import User
    from app.db.models.category import Category
    from app.db.models.product import Product
    from app.db.models.customer import Customer
    from app.db.models.inventory import Supplier, ImportReceipt
    from app.db.models.voucher import Voucher
    from app.db.models.order import Order
    from app.db.models.bank import BankTransaction
    from app.db.models.ledger import Reconciliation
    from app.db.models.tax import TaxDeclaration
    from app.db.models.audit import AuditLog
    from app.db.models.account import Account
    from app.db.models.debt import SupplierDebt
    from app.db.models.expense import ExpenseCategory, Expense
    from app.db.models.return_order import ReturnOrder


class Store(Base):
    """
    Store / Shop entity (Cửa hàng).
    Root tenant entity for multi-tenant retail operations.
    """
    __tablename__ = "stores"

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=new_uuid7)
    name: Mapped[str] = mapped_column(String(255), nullable=False)
    phone: Mapped[Optional[str]] = mapped_column(String(20), nullable=True)
    email: Mapped[Optional[str]] = mapped_column(String(255), nullable=True)
    address: Mapped[Optional[str]] = mapped_column(String(500), nullable=True)
    status: Mapped[str] = mapped_column(String(30), default="ACTIVE", index=True, nullable=False)  # ACTIVE, INACTIVE, SUSPENDED
    tax_code: Mapped[Optional[str]] = mapped_column(String(50), nullable=True)
    business_type: Mapped[Optional[str]] = mapped_column(String(100), nullable=True)
    default_tax_category_code: Mapped[Optional[str]] = mapped_column(String(50), nullable=True)
    tax_filing_period: Mapped[str] = mapped_column(String(20), default="QUARTER", server_default="QUARTER", nullable=False)
    timezone: Mapped[str] = mapped_column(String(50), default="Asia/Ho_Chi_Minh", server_default="Asia/Ho_Chi_Minh", nullable=False)
    webhook_key: Mapped[str] = mapped_column(
        String(100), unique=True, nullable=False, default=lambda: secrets.token_urlsafe(24)
    )
    webhook_secret_hash: Mapped[Optional[str]] = mapped_column(String(255), nullable=True)
    settings: Mapped[dict] = mapped_column(JSONB, default=dict, server_default=text("'{}'::jsonb"), nullable=False)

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

    # Multi-tenancy Relationships
    users: Mapped[List[User]] = relationship("User", back_populates="store")
    categories: Mapped[List[Category]] = relationship("Category", back_populates="store")
    products: Mapped[List[Product]] = relationship("Product", back_populates="store")
    customers: Mapped[List[Customer]] = relationship("Customer", back_populates="store")
    suppliers: Mapped[List[Supplier]] = relationship("Supplier", back_populates="store")
    import_receipts: Mapped[List[ImportReceipt]] = relationship("ImportReceipt", back_populates="store")
    vouchers: Mapped[List[Voucher]] = relationship("Voucher", back_populates="store")
    orders: Mapped[List[Order]] = relationship("Order", back_populates="store")
    bank_transactions: Mapped[List[BankTransaction]] = relationship("BankTransaction", back_populates="store")
    reconciliations: Mapped[List[Reconciliation]] = relationship("Reconciliation", back_populates="store")
    tax_declarations: Mapped[List[TaxDeclaration]] = relationship("TaxDeclaration", back_populates="store")
    audit_logs: Mapped[List[AuditLog]] = relationship("AuditLog", back_populates="store")
    accounts: Mapped[List[Account]] = relationship("Account", back_populates="store", cascade="all, delete-orphan")
    supplier_debts: Mapped[List[SupplierDebt]] = relationship("SupplierDebt", back_populates="store")
    expense_categories: Mapped[List[ExpenseCategory]] = relationship("ExpenseCategory", back_populates="store")
    expenses: Mapped[List[Expense]] = relationship("Expense", back_populates="store")
    return_orders: Mapped[List[ReturnOrder]] = relationship("ReturnOrder", back_populates="store")
