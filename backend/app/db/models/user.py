from __future__ import annotations

from datetime import datetime, timezone
from typing import Optional
from sqlalchemy import String, BigInteger, DateTime, func
from sqlalchemy.orm import Mapped, mapped_column

from app.db.session import Base


class User(Base):
    """
    User entity representing store staff, cashiers, and business owners.
    Optimized for retail POS with multi-store support and soft-delete capabilities.
    """
    __tablename__ = "users"

    # Primary key & Multi-tenancy
    id: Mapped[int] = mapped_column(BigInteger, primary_key=True, autoincrement=True)
    store_id: Mapped[int] = mapped_column(BigInteger, index=True, nullable=False)

    # User identification & POS login
    full_name: Mapped[str] = mapped_column(String(255), nullable=False)
    username: Mapped[str] = mapped_column(String(100), unique=True, index=True, nullable=False)
    phone_number: Mapped[Optional[str]] = mapped_column(String(20), unique=True, index=True, nullable=True)
    email: Mapped[Optional[str]] = mapped_column(String(255), unique=True, index=True, nullable=True)
    hashed_password: Mapped[str] = mapped_column(String(255), nullable=False)
    avatar: Mapped[Optional[str]] = mapped_column(String(500), nullable=True)

    # Role & Status
    role: Mapped[str] = mapped_column(
        String(30), default="CASHIER", nullable=False
    )  # OWNER, MANAGER, CASHIER, ACCOUNTANT
    status: Mapped[str] = mapped_column(
        String(30), default="ACTIVE", index=True, nullable=False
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
