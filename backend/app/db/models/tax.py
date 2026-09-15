from __future__ import annotations

import uuid
from datetime import datetime, timezone
from decimal import Decimal
from typing import Optional, List, TYPE_CHECKING
from sqlalchemy import String, Numeric, BigInteger, Boolean, DateTime
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column, relationship
from app.db.session import Base

if TYPE_CHECKING:
    from app.db.models.product import Product


class TaxCategory(Base):
    """
    Tax category under Circular 40/2021/TT-BTC:
    - DISTRIBUTION_GOODS (1% VAT, 0.5% PIT)
    - SERVICES_CONSTRUCTION (5% VAT, 2% PIT)
    - MANUFACTURING_TRANSPORT (3% VAT, 1.5% PIT)
    - OTHER_ACTIVITIES (2% VAT, 1% PIT)
    """
    __tablename__ = "tax_categories"

    id: Mapped[str] = mapped_column(String(50), primary_key=True, index=True)
    name: Mapped[str] = mapped_column(String(255), nullable=False)
    vat_rate: Mapped[Decimal] = mapped_column(Numeric(5, 4), nullable=False)
    pit_rate: Mapped[Decimal] = mapped_column(Numeric(5, 4), nullable=False)
    rule_version: Mapped[str] = mapped_column(String(50), default="TT40/2021/TT-BTC", nullable=False)

    products: Mapped[List[Product]] = relationship("Product", back_populates="tax_category")


class TaxDeclaration(Base):
    """
    Quarterly Form 01/CNKD Tax Declaration Record.
    """
    __tablename__ = "tax_declarations"

    id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), primary_key=True, default=uuid.uuid4
    )
    period: Mapped[str] = mapped_column(String(20), index=True, nullable=False)  # e.g., '2026-Q3'
    total_gross_revenue: Mapped[int] = mapped_column(BigInteger, nullable=False)
    pos_gross_revenue: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)
    platform_gross_revenue: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)
    total_vat_due: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)
    total_pit_due: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)
    tax_withheld_total: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)
    tax_payable: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)
    is_above_threshold: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    xml_export_path: Mapped[Optional[str]] = mapped_column(String(500), nullable=True)
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), default=lambda: datetime.now(timezone.utc), nullable=False
    )
