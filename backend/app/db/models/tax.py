from __future__ import annotations

import uuid
from datetime import datetime, timezone, date
from decimal import Decimal
from typing import Optional, List, TYPE_CHECKING
from sqlalchemy import String, Numeric, BigInteger, Integer, Boolean, Text, Date, DateTime, func, ForeignKey
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column, relationship
from app.db.session import Base

if TYPE_CHECKING:
    from app.db.models.store import Store
    from app.db.models.user import User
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
    Quarterly Form 01/CNKD Tax Declaration Record & Tax Synthesis (Dữ liệu thuế).
    Complies with Circular 40/2021/TT-BTC and Decree 141/2026/ND-CP (1B VND annual threshold).
    """
    __tablename__ = "tax_declarations"

    id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), primary_key=True, default=uuid.uuid4
    )
    store_id: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("stores.id"), index=True, nullable=True
    )
    created_by: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("users.id"), index=True, nullable=True
    )

    period: Mapped[str] = mapped_column(String(20), index=True, nullable=False)  # e.g., '2026-Q3'
    from_date: Mapped[Optional[date]] = mapped_column(Date, nullable=True)  # Từ ngày
    to_date: Mapped[Optional[date]] = mapped_column(Date, nullable=True)  # Đến ngày

    # Revenue metrics
    total_gross_revenue: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)  # Tổng doanh thu
    pos_gross_revenue: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)
    platform_gross_revenue: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)
    total_purchase_cost: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)  # Tổng giá trị nhập
    total_refund_amount: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)  # Tổng tiền hoàn trả
    total_net_received: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)  # Tổng tiền thực nhận

    # Operations & reconciliation counts
    total_orders: Mapped[int] = mapped_column(Integer, default=0, nullable=False)  # Tổng số đơn hàng
    total_transactions: Mapped[int] = mapped_column(Integer, default=0, nullable=False)  # Tổng số giao dịch
    unreconciled_amount: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)  # Giá trị chưa đối soát
    discrepancy_amount: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)  # Giá trị sai lệch

    # Tax calculation
    total_vat_due: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)  # Thuế GTGT
    total_pit_due: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)  # Thuế TNCN
    tax_withheld_total: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)  # Thuế đã bị khấu trừ
    tax_payable: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)  # Thuế phải nộp còn lại

    is_above_threshold: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)  # Vượt ngưỡng 1 tỷ/năm
    data_to_verify: Mapped[Optional[str]] = mapped_column(Text, nullable=True)  # Dữ liệu cần kiểm tra
    status: Mapped[str] = mapped_column(String(30), default="DRAFT", index=True, nullable=False)  # DRAFT, FINALIZED, SUBMITTED
    xml_export_path: Mapped[Optional[str]] = mapped_column(String(500), nullable=True)

    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        server_default=func.now(),
        default=lambda: datetime.now(timezone.utc),
        nullable=False,
    )

    # Relationships
    store: Mapped[Optional[Store]] = relationship("Store", back_populates="tax_declarations")
    creator: Mapped[Optional[User]] = relationship("User", back_populates="tax_declarations")
