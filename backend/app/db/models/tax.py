from __future__ import annotations

import uuid
from datetime import datetime, timezone, date
from decimal import Decimal
from typing import Optional, List, TYPE_CHECKING
from sqlalchemy import (
    String, Numeric, BigInteger, Integer, Boolean, Text, Date, DateTime, CHAR, CheckConstraint, UniqueConstraint,
    func, text, ForeignKey,
)
from sqlalchemy.dialects.postgresql import UUID, JSONB
from sqlalchemy.orm import Mapped, mapped_column, relationship
from app.core.ids import new_uuid7
from app.db.session import Base

if TYPE_CHECKING:
    from app.db.models.store import Store
    from app.db.models.user import User
    from app.db.models.product import Product


class TaxCategory(Base):
    """
    Product tax group (FK target of products, invoice_details, order_items). Since M11 it is only a product
    classification mapped to an industry (`industry_code`); the tax rate used for tax comes from
    `tax_industry_rates` (ADR-M11-0001 D-03). The vat/pit rates here are kept for the sale-time audit snapshot.
    """
    __tablename__ = "tax_categories"

    id: Mapped[str] = mapped_column(String(50), primary_key=True, index=True)
    name: Mapped[str] = mapped_column(String(255), nullable=False)
    vat_rate: Mapped[Decimal] = mapped_column(Numeric(5, 4), nullable=False)
    pit_rate: Mapped[Decimal] = mapped_column(Numeric(5, 4), nullable=False)
    rule_version: Mapped[str] = mapped_column(String(50), default="HKD_2026_V1", nullable=False)
    industry_code: Mapped[str] = mapped_column(String(30), nullable=False)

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


# ---------------------------------------------------------------------------
# M11: bảng luật toàn hệ thống (ADR-M11-0001 3.1). Không có store_id. Phải khớp migration m7c9e1a3b5d7.
# ---------------------------------------------------------------------------
_INDUSTRY_CODES = "'DISTRIBUTION','SERVICE_NO_MATERIAL','LEASING','MANUFACTURING','DIGITAL_CONTENT','OTHER'"
_VERIFICATION = "verification IN ('N','U','S','D','A')"


class _Timestamps:
    """created_at / updated_at của bảng luật (updated_at cập nhật ở ORM `onupdate`)."""

    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now(), nullable=False)
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(), onupdate=func.now(), nullable=False)


class TaxRuleSet(Base, _Timestamps):
    """Một phiên bản bộ luật (ví dụ HKD_2026_V1). Chọn bản ACTIVE có khoảng hiệu lực chứa ngày cuối kỳ."""
    __tablename__ = "tax_rule_sets"
    __table_args__ = (
        UniqueConstraint("code", name="uq_tax_rule_sets_code"),
        CheckConstraint("effective_to IS NULL OR effective_to >= effective_from", name="ck_tax_rule_sets_range"),
        CheckConstraint("status IN ('DRAFT','ACTIVE','RETIRED')", name="ck_tax_rule_sets_status"),
        CheckConstraint("return_period_mode IN ('RETURN_DATE','ORIGINAL_SALE_DATE')",
                        name="ck_tax_rule_sets_return_period_mode"),
    )

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=new_uuid7)
    code: Mapped[str] = mapped_column(String(30), nullable=False)
    effective_from: Mapped[date] = mapped_column(Date, nullable=False)
    effective_to: Mapped[Optional[date]] = mapped_column(Date, nullable=True)
    status: Mapped[str] = mapped_column(String(10), nullable=False)
    return_period_mode: Mapped[str] = mapped_column(
        String(20), nullable=False, default="RETURN_DATE", server_default=text("'RETURN_DATE'"))
    note: Mapped[Optional[str]] = mapped_column(Text, nullable=True)

    industry_rates: Mapped[List[TaxIndustryRate]] = relationship(
        "TaxIndustryRate", cascade="all, delete-orphan", passive_deletes=True, order_by="TaxIndustryRate.industry_code")
    parameters: Mapped[List[TaxRuleParameter]] = relationship(
        "TaxRuleParameter", cascade="all, delete-orphan", passive_deletes=True, order_by="TaxRuleParameter.code")
    reduction_programs: Mapped[List[TaxReductionProgram]] = relationship(
        "TaxReductionProgram", cascade="all, delete-orphan", passive_deletes=True, order_by="TaxReductionProgram.code")


class TaxIndustryRate(Base, _Timestamps):
    """Thuế suất theo ngành. `vat_rate` NULL nghĩa là chưa xác minh; ngành đó không được `supported_v1`."""
    __tablename__ = "tax_industry_rates"
    __table_args__ = (
        CheckConstraint(f"industry_code IN ({_INDUSTRY_CODES})", name="ck_tax_industry_rates_code"),
        CheckConstraint(_VERIFICATION, name="ck_tax_industry_rates_verification"),
        CheckConstraint("NOT supported_v1 OR vat_rate IS NOT NULL", name="ck_tax_industry_rates_supported"),
    )

    rule_set_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("tax_rule_sets.id", ondelete="CASCADE"), primary_key=True)
    industry_code: Mapped[str] = mapped_column(String(30), primary_key=True)
    name: Mapped[str] = mapped_column(String(255), nullable=False)
    vat_rate: Mapped[Optional[Decimal]] = mapped_column(Numeric(6, 4), nullable=True)
    pit_rate: Mapped[Decimal] = mapped_column(Numeric(6, 4), nullable=False)
    vat_source_ref: Mapped[Optional[str]] = mapped_column(String(200), nullable=True)
    pit_source_ref: Mapped[Optional[str]] = mapped_column(String(200), nullable=True)
    verification: Mapped[str] = mapped_column(CHAR(1), nullable=False)
    supported_v1: Mapped[bool] = mapped_column(Boolean, nullable=False, default=False, server_default=text("false"))


class TaxRuleParameter(Base, _Timestamps):
    """Ngưỡng và tham số luật (thay `tax_threshold` của spec, ADR 12.2)."""
    __tablename__ = "tax_rule_parameters"
    __table_args__ = (
        CheckConstraint("unit IN ('VND','RATE','DAYS')", name="ck_tax_rule_parameters_unit"),
        CheckConstraint(_VERIFICATION, name="ck_tax_rule_parameters_verification"),
    )

    rule_set_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("tax_rule_sets.id", ondelete="CASCADE"), primary_key=True)
    code: Mapped[str] = mapped_column(String(40), primary_key=True)
    value: Mapped[Decimal] = mapped_column(Numeric(20, 6), nullable=False)
    unit: Mapped[str] = mapped_column(String(10), nullable=False)
    source_ref: Mapped[str] = mapped_column(String(200), nullable=False)
    verification: Mapped[str] = mapped_column(CHAR(1), nullable=False)


class TaxReductionProgram(Base, _Timestamps):
    """Chương trình giảm thuế có hiệu lực (giảm 30% TNCN, giảm 20% VAT)."""
    __tablename__ = "tax_reduction_programs"
    __table_args__ = (
        CheckConstraint("code IN ('PIT_REDUCTION_30','VAT_REDUCTION_20')", name="ck_tax_reduction_programs_code"),
        CheckConstraint("rate > 0 AND rate < 1", name="ck_tax_reduction_programs_rate"),
        CheckConstraint("valid_to >= valid_from", name="ck_tax_reduction_programs_range"),
        CheckConstraint(_VERIFICATION, name="ck_tax_reduction_programs_verification"),
    )

    rule_set_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("tax_rule_sets.id", ondelete="CASCADE"), primary_key=True)
    code: Mapped[str] = mapped_column(String(30), primary_key=True)
    rate: Mapped[Decimal] = mapped_column(Numeric(6, 4), nullable=False)
    valid_from: Mapped[date] = mapped_column(Date, nullable=False)
    valid_to: Mapped[date] = mapped_column(Date, nullable=False)
    enabled_default: Mapped[bool] = mapped_column(Boolean, nullable=False)
    conditions_json: Mapped[dict] = mapped_column(
        JSONB, nullable=False, default=dict, server_default=text("'{}'::jsonb"))
    source_ref: Mapped[str] = mapped_column(String(200), nullable=False)
    verification: Mapped[str] = mapped_column(CHAR(1), nullable=False)
