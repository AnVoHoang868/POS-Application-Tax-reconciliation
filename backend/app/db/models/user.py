from __future__ import annotations

from datetime import datetime, timezone
from typing import Optional, List, TYPE_CHECKING
from sqlalchemy import String, BigInteger, DateTime, func, ForeignKey
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.db.session import Base
from app.db.enum import UserRole, UserStatus

if TYPE_CHECKING:
    from app.db.models.store import Store
    from app.db.models.order import Order
    from app.db.models.inventory import PurchaseOrder
    from app.db.models.ledger import Reconciliation
    from app.db.models.tax import TaxDeclaration
    from app.db.models.audit import AuditLog


class User(Base):
    """
    User entity representing store staff, cashiers, and business owners.
    Optimized for retail POS with multi-store support and soft-delete capabilities.
    Roles:
      - ADMIN: Store Owner / Quản trị viên
      - STAFF: Cashier / Nhân viên bán hàng thông thường
    """
    __tablename__ = "users"

    # Primary key & Multi-tenancy
    id: Mapped[int] = mapped_column(BigInteger, primary_key=True, autoincrement=True)
    store_id: Mapped[int] = mapped_column(BigInteger, ForeignKey("stores.id"), index=True, nullable=False)

    # User identification & POS login
    full_name: Mapped[str] = mapped_column(String(255), nullable=False)
    username: Mapped[str] = mapped_column(String(100), unique=True, index=True, nullable=False)
    phone_number: Mapped[Optional[str]] = mapped_column(String(20), unique=True, index=True, nullable=True)
    email: Mapped[Optional[str]] = mapped_column(String(255), unique=True, index=True, nullable=True)
    hashed_password: Mapped[str] = mapped_column(String(255), nullable=False)
    avatar: Mapped[Optional[str]] = mapped_column(String(500), nullable=True)

    # Role & Status
    role: Mapped[str] = mapped_column(
        String(30), default=UserRole.STAFF.value, nullable=False
    )  # ADMIN, STAFF
    status: Mapped[str] = mapped_column(
        String(30), default=UserStatus.ACTIVE.value, index=True, nullable=False
    )  # ACTIVE, INACTIVE, SUSPENDED

    # Audit, Activity tracking & Soft delete
    last_login_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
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
    deleted_at: Mapped[Optional[datetime]] = mapped_column(
        DateTime(timezone=True), index=True, nullable=True
    )

    # Relationships
    store: Mapped[Optional[Store]] = relationship("Store", back_populates="users")
    created_orders: Mapped[List[Order]] = relationship("Order", back_populates="creator")
    purchase_orders: Mapped[List[PurchaseOrder]] = relationship("PurchaseOrder", back_populates="creator")
    handled_reconciliations: Mapped[List[Reconciliation]] = relationship("Reconciliation", back_populates="handler")
    tax_declarations: Mapped[List[TaxDeclaration]] = relationship("TaxDeclaration", back_populates="creator")
    audit_logs: Mapped[List[AuditLog]] = relationship("AuditLog", back_populates="user")
