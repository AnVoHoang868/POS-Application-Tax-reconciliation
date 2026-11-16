from __future__ import annotations

import uuid
from datetime import datetime, date
from decimal import Decimal
from typing import Optional, List, TYPE_CHECKING
from sqlalchemy import (
    String, Numeric, SmallInteger, Boolean, Text, Date, DateTime, CHAR, CheckConstraint, Index, UniqueConstraint,
    func, text, ForeignKey,
)
from sqlalchemy.dialects.postgresql import UUID, JSONB
from sqlalchemy.orm import Mapped, mapped_column, relationship
from app.core.ids import new_uuid7
from app.db.mixins import TimestampMixin
from app.db.session import Base

if TYPE_CHECKING:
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


# ---------------------------------------------------------------------------
# M11: bảng luật toàn hệ thống (ADR-M11-0001 3.1). Không có store_id. Phải khớp migration m7c9e1a3b5d7.
# ---------------------------------------------------------------------------
_INDUSTRY_CODES = "'DISTRIBUTION','SERVICE_NO_MATERIAL','LEASING','MANUFACTURING','DIGITAL_CONTENT','OTHER'"
_VERIFICATION = "verification IN ('N','U','S','D','A')"


class TaxRuleSet(Base, TimestampMixin):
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


class TaxIndustryRate(Base, TimestampMixin):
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


class TaxRuleParameter(Base, TimestampMixin):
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


class TaxReductionProgram(Base, TimestampMixin):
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


# ---------------------------------------------------------------------------
# M11 S4: hồ sơ thuế theo năm, tồn đầu kỳ, tờ khai (ADR-M11-0001 3.2, 3.3). Phải khớp migration o9e1a3c5d7f9.
# ---------------------------------------------------------------------------
_MONEY = Numeric(20, 0)


class TaxProfile(Base, TimestampMixin):
    """Hồ sơ thuế của một cửa hàng trong một năm. MST và `is_new_business` ở `stores`; trạng thái hóa đơn điện tử tính khi đọc."""
    __tablename__ = "tax_profiles"
    __table_args__ = (
        UniqueConstraint("store_id", "tax_year", name="uq_tax_profiles_store_year"),
        CheckConstraint("tax_year BETWEEN 2026 AND 2100", name="ck_tax_profiles_year"),
        CheckConstraint("pit_method IN ('REVENUE_PERCENT','PROFIT_BASED')", name="ck_tax_profiles_pit_method"),
        CheckConstraint("pit_method <> 'PROFIT_BASED' OR method_locked_until_year IS NOT NULL",
                        name="ck_tax_profiles_method_lock"),
        CheckConstraint("method_source IN ('CHOSEN','FORCED_OVER_3B')", name="ck_tax_profiles_method_source"),
        CheckConstraint("prior_year_revenue IS NULL OR prior_year_revenue >= 0", name="ck_tax_profiles_prior_revenue"),
        CheckConstraint(
            "provisional_mode IN ('INDUSTRY_RATE_ON_REVENUE','PROFIT_RATE_ON_REVENUE','NONE')",
            name="ck_tax_profiles_provisional_mode"),
    )

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=new_uuid7)
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), nullable=False)
    tax_year: Mapped[int] = mapped_column(SmallInteger, nullable=False)
    pit_method: Mapped[str] = mapped_column(
        String(20), nullable=False, default="REVENUE_PERCENT", server_default=text("'REVENUE_PERCENT'"))
    method_locked_until_year: Mapped[Optional[int]] = mapped_column(SmallInteger, nullable=True)
    method_source: Mapped[str] = mapped_column(
        String(20), nullable=False, default="CHOSEN", server_default=text("'CHOSEN'"))
    prior_year_revenue: Mapped[Optional[Decimal]] = mapped_column(_MONEY, nullable=True)
    business_start_date: Mapped[Optional[date]] = mapped_column(Date, nullable=True)
    location_code: Mapped[Optional[str]] = mapped_column(String(20), nullable=True)
    provisional_mode: Mapped[str] = mapped_column(
        String(30), nullable=False, default="INDUSTRY_RATE_ON_REVENUE",
        server_default=text("'INDUSTRY_RATE_ON_REVENUE'"))
    vat_reduction_enabled: Mapped[bool] = mapped_column(
        Boolean, nullable=False, default=False, server_default=text("false"))
    pit_reduction_enabled: Mapped[bool] = mapped_column(
        Boolean, nullable=False, default=True, server_default=text("true"))
    updated_by: Mapped[Optional[uuid.UUID]] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id"), nullable=True)


class TaxOpeningInventoryItem(Base, TimestampMixin):
    """Dòng của biểu mẫu 01/BK-HTK (hàng tồn và máy móc đầu kỳ khi chuyển sang tính theo lợi nhuận)."""
    __tablename__ = "tax_opening_inventory_items"
    __table_args__ = (
        CheckConstraint("quantity > 0", name="ck_tax_opening_inventory_quantity"),
        CheckConstraint("unit_value >= 0", name="ck_tax_opening_inventory_unit_value"),
        CheckConstraint("type IN ('INVENTORY','MACHINE')", name="ck_tax_opening_inventory_type"),
        Index("ix_tax_opening_inventory_store_date", "store_id", "as_of_date"),
    )

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=new_uuid7)
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), nullable=False)
    as_of_date: Mapped[date] = mapped_column(Date, nullable=False)
    item_name: Mapped[str] = mapped_column(String(255), nullable=False)
    unit: Mapped[Optional[str]] = mapped_column(String(50), nullable=True)
    quantity: Mapped[Decimal] = mapped_column(Numeric(18, 3), nullable=False)
    unit_value: Mapped[Decimal] = mapped_column(_MONEY, nullable=False)
    type: Mapped[str] = mapped_column(String(10), nullable=False)


class TaxDeclaration(Base, TimestampMixin):
    """Tờ khai M11 (bảng mới; bảng cũ cùng tên đã đổi thành `legacy_tax_declarations`, không còn model)."""
    __tablename__ = "tax_declarations"
    __table_args__ = (
        UniqueConstraint("store_id", "tax_year", "period_type", "period_no", "amendment_no",
                         name="uq_tax_declarations_period_amendment"),
        CheckConstraint("period_type IN ('QUARTER','ANNUAL_NOTICE','ANNUAL_SETTLEMENT')",
                        name="ck_tax_declarations_period_type"),
        CheckConstraint(
            "(period_type = 'QUARTER' AND period_no BETWEEN 1 AND 4) OR (period_type <> 'QUARTER' AND period_no = 0)",
            name="ck_tax_declarations_period"),
        CheckConstraint("amendment_no >= 0", name="ck_tax_declarations_amendment_no"),
        CheckConstraint("(amendment_no = 0) = (supersedes_id IS NULL)", name="ck_tax_declarations_supersedes"),
        CheckConstraint("status IN ('DRAFT','FINALIZED','SUBMITTED')", name="ck_tax_declarations_status"),
        CheckConstraint("(status = 'DRAFT') = (finalized_at IS NULL)", name="ck_tax_declarations_finalized_at"),
        CheckConstraint("(status = 'SUBMITTED') = (submitted_at IS NOT NULL)", name="ck_tax_declarations_submitted_at"),
        Index("uq_tax_declarations_one_draft", "store_id", "tax_year", "period_type", "period_no", unique=True,
              postgresql_where=text("status = 'DRAFT'")),
    )

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=new_uuid7)
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), nullable=False)
    tax_year: Mapped[int] = mapped_column(SmallInteger, nullable=False)
    period_type: Mapped[str] = mapped_column(String(20), nullable=False)
    period_no: Mapped[int] = mapped_column(SmallInteger, nullable=False)
    form_code: Mapped[str] = mapped_column(String(30), nullable=False)
    amendment_no: Mapped[int] = mapped_column(SmallInteger, nullable=False, default=0, server_default=text("0"))
    supersedes_id: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("tax_declarations.id"), nullable=True)
    status: Mapped[str] = mapped_column(String(12), nullable=False, default="DRAFT", server_default=text("'DRAFT'"))
    due_date: Mapped[date] = mapped_column(Date, nullable=False)
    finalized_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
    submitted_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
    submission_ref: Mapped[Optional[str]] = mapped_column(String(100), nullable=True)
    rule_set_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("tax_rule_sets.id"), nullable=False)
    engine_version: Mapped[str] = mapped_column(String(30), nullable=False)
    inputs_hash: Mapped[str] = mapped_column(CHAR(64), nullable=False)
    result_json: Mapped[dict] = mapped_column(JSONB, nullable=False)
    revenue_total: Mapped[Decimal] = mapped_column(_MONEY, nullable=False, default=0, server_default=text("0"))
    vat_payable: Mapped[Decimal] = mapped_column(_MONEY, nullable=False, default=0, server_default=text("0"))
    pit_payable: Mapped[Decimal] = mapped_column(_MONEY, nullable=False, default=0, server_default=text("0"))
    pit_reduction_amount: Mapped[Decimal] = mapped_column(
        _MONEY, nullable=False, default=0, server_default=text("0"))
    deductible_total: Mapped[Optional[Decimal]] = mapped_column(_MONEY, nullable=True)
    pit_provisional_suggested: Mapped[Optional[Decimal]] = mapped_column(_MONEY, nullable=True)
    pit_provisional_paid: Mapped[Optional[Decimal]] = mapped_column(_MONEY, nullable=True)
    pit_overpaid: Mapped[Optional[Decimal]] = mapped_column(_MONEY, nullable=True)
    created_by: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id"), nullable=False)

    lines: Mapped[List[TaxDeclarationLine]] = relationship(
        "TaxDeclarationLine", cascade="all, delete-orphan", passive_deletes=True)


class TaxDeclarationLine(Base, TimestampMixin):
    """Dòng chi tiết của tờ khai (không có store_id, cùng cách với invoice_details)."""
    __tablename__ = "tax_declaration_lines"
    __table_args__ = (
        CheckConstraint("line_kind IN ('INDUSTRY','EXPENSE_GROUP')", name="ck_tax_declaration_lines_line_kind"),
        CheckConstraint("expense_group IS NULL OR expense_group IN ('A','B','C','D','DD','E')",
                        name="ck_tax_declaration_lines_expense_group"),
        CheckConstraint(
            "(line_kind = 'INDUSTRY' AND industry_code IS NOT NULL AND expense_group IS NULL) OR "
            "(line_kind = 'EXPENSE_GROUP' AND expense_group IS NOT NULL AND expense_amount IS NOT NULL "
            "AND industry_code IS NULL)",
            name="ck_tax_declaration_lines_kind"),
        Index("uq_tax_declaration_lines_industry", "declaration_id", "industry_code", "is_vat_reduced_20",
              unique=True, postgresql_where=text("line_kind = 'INDUSTRY'")),
        Index("uq_tax_declaration_lines_expense_group", "declaration_id", "expense_group", unique=True,
              postgresql_where=text("line_kind = 'EXPENSE_GROUP'")),
    )

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=new_uuid7)
    declaration_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("tax_declarations.id", ondelete="CASCADE"), nullable=False)
    line_kind: Mapped[str] = mapped_column(String(15), nullable=False)
    industry_code: Mapped[Optional[str]] = mapped_column(String(30), nullable=True)
    is_vat_reduced_20: Mapped[bool] = mapped_column(
        Boolean, nullable=False, default=False, server_default=text("false"))
    revenue_cum: Mapped[Optional[Decimal]] = mapped_column(_MONEY, nullable=True)
    revenue_period: Mapped[Optional[Decimal]] = mapped_column(_MONEY, nullable=True)
    vat_cum: Mapped[Optional[Decimal]] = mapped_column(_MONEY, nullable=True)
    vat_period: Mapped[Optional[Decimal]] = mapped_column(_MONEY, nullable=True)
    pit_taxable_revenue: Mapped[Optional[Decimal]] = mapped_column(_MONEY, nullable=True)
    pit_cum: Mapped[Optional[Decimal]] = mapped_column(_MONEY, nullable=True)
    pit_period: Mapped[Optional[Decimal]] = mapped_column(_MONEY, nullable=True)
    expense_group: Mapped[Optional[str]] = mapped_column(String(4), nullable=True)
    expense_amount: Mapped[Optional[Decimal]] = mapped_column(_MONEY, nullable=True)
