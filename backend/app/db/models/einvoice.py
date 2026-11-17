"""
Hóa đơn điện tử mô phỏng của M11 (ADR-M11-0001 3.4). Lát S4 chỉ cần các bảng này để `collector.revenue` đọc
`invoice_einvoices`; worker, outbox và provider thuộc lát S6. Phải khớp migration o9e1a3c5d7f9.
"""
import uuid
from datetime import datetime
from decimal import Decimal
from typing import Optional

from sqlalchemy import Boolean, CheckConstraint, DateTime, ForeignKey, Index, Integer, Numeric, String, Text, text
from sqlalchemy.dialects.postgresql import JSONB, UUID
from sqlalchemy.orm import Mapped, mapped_column

from app.core.ids import new_uuid7
from app.db.mixins import TimestampMixin
from app.db.session import Base


class EinvoiceProviderConfig(Base, TimestampMixin):
    """Cấu hình và sự kiện đăng ký hóa đơn điện tử của một cửa hàng (không theo năm)."""
    __tablename__ = "einvoice_provider_configs"
    __table_args__ = (
        CheckConstraint("provider_code IN ('MOCK')", name="ck_einvoice_provider_configs_provider"),
        CheckConstraint("registration_status IN ('NONE','ACCEPTED','REJECTED')",
                        name="ck_einvoice_provider_configs_registration_status"),
        CheckConstraint("(registration_status = 'ACCEPTED') = (registered_at IS NOT NULL)",
                        name="ck_einvoice_provider_configs_registered_at"),
        # One accepted registration per tax code: a store cannot take over the identity of another one.
        Index("uq_einvoice_provider_configs_tax_code", "registered_tax_code", unique=True,
              postgresql_where=text("registration_status = 'ACCEPTED' AND registered_tax_code IS NOT NULL")),
    )

    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), primary_key=True)
    provider_code: Mapped[str] = mapped_column(
        String(20), nullable=False, default="MOCK", server_default=text("'MOCK'"))
    config_json: Mapped[dict] = mapped_column(JSONB, nullable=False, default=dict, server_default=text("'{}'::jsonb"))
    registration_status: Mapped[str] = mapped_column(
        String(10), nullable=False, default="NONE", server_default=text("'NONE'"))
    registered_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
    registration_ref: Mapped[Optional[str]] = mapped_column(String(100), nullable=True)
    # Normalized tax code the provider accepted. Every e-invoice payload uses it, never `stores.tax_code`.
    registered_tax_code: Mapped[Optional[str]] = mapped_column(String(20), nullable=True)


class InvoiceEinvoice(Base, TimestampMixin):
    """Một hóa đơn điện tử: bản gốc (`ORIGINAL`), điều chỉnh theo phiếu trả (`ADJUSTMENT`) hoặc thay thế."""
    __tablename__ = "invoice_einvoices"
    __table_args__ = (
        CheckConstraint("kind IN ('ORIGINAL','ADJUSTMENT','REPLACEMENT')", name="ck_invoice_einvoices_kind"),
        CheckConstraint("(kind = 'ADJUSTMENT') = (return_order_id IS NOT NULL)",
                        name="ck_invoice_einvoices_return_order"),
        CheckConstraint("(kind = 'ORIGINAL') = (original_id IS NULL)", name="ck_invoice_einvoices_original"),
        CheckConstraint("status IN ('PENDING','ISSUED','FAILED','CANCELLED')", name="ck_invoice_einvoices_status"),
        CheckConstraint(
            "status <> 'ISSUED' OR (issued_at IS NOT NULL AND provider_ref IS NOT NULL "
            "AND tax_authority_code IS NOT NULL)", name="ck_invoice_einvoices_issued"),
        Index("uq_invoice_einvoices_original", "invoice_id", unique=True, postgresql_where=text("kind = 'ORIGINAL'")),
        Index("uq_invoice_einvoices_adjustment", "return_order_id", unique=True,
              postgresql_where=text("kind = 'ADJUSTMENT'")),
        Index("uq_invoice_einvoices_provider_ref", "provider_ref", unique=True,
              postgresql_where=text("provider_ref IS NOT NULL")),
        Index("ix_invoice_einvoices_store_status", "store_id", "status", "created_at"),
    )

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=new_uuid7)
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), nullable=False)
    invoice_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("invoices.id"), nullable=False)
    kind: Mapped[str] = mapped_column(String(12), nullable=False)
    return_order_id: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("return_orders.id"), nullable=True)
    original_id: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("invoice_einvoices.id"), nullable=True)
    status: Mapped[str] = mapped_column(String(12), nullable=False, default="PENDING", server_default=text("'PENDING'"))
    amount_total: Mapped[Decimal] = mapped_column(Numeric(20, 0), nullable=False)
    vat_reduction_noted: Mapped[bool] = mapped_column(
        Boolean, nullable=False, default=False, server_default=text("false"))
    series: Mapped[Optional[str]] = mapped_column(String(20), nullable=True)
    number: Mapped[Optional[int]] = mapped_column(Integer, nullable=True)
    tax_authority_code: Mapped[Optional[str]] = mapped_column(String(100), nullable=True)
    provider_ref: Mapped[Optional[str]] = mapped_column(String(100), nullable=True)
    issued_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
    error_code: Mapped[Optional[str]] = mapped_column(String(50), nullable=True)
    error_message: Mapped[Optional[str]] = mapped_column(Text, nullable=True)
    first_failed_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)


class EinvoiceOutbox(Base, TimestampMixin):
    """Hàng đợi gửi hóa đơn điện tử; `id` đồng thời là Idempotency-Key gửi nhà cung cấp."""
    __tablename__ = "einvoice_outbox"
    __table_args__ = (
        CheckConstraint("operation IN ('ISSUE','ADJUST','REPLACE','ERROR_NOTICE')",
                        name="ck_einvoice_outbox_operation"),
        CheckConstraint("state IN ('PENDING','SENDING','DONE','DEAD')", name="ck_einvoice_outbox_state"),
        Index("ix_einvoice_outbox_due", "next_attempt_at", postgresql_where=text("state IN ('PENDING','SENDING')")),
        Index("uq_einvoice_outbox_live", "einvoice_id", unique=True,
              postgresql_where=text("state IN ('PENDING','SENDING')")),
    )

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=new_uuid7)
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), nullable=False)
    einvoice_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("invoice_einvoices.id"), nullable=False)
    operation: Mapped[str] = mapped_column(String(15), nullable=False)
    payload: Mapped[dict] = mapped_column(JSONB, nullable=False)
    state: Mapped[str] = mapped_column(String(10), nullable=False, default="PENDING", server_default=text("'PENDING'"))
    attempt: Mapped[int] = mapped_column(Integer, nullable=False, default=0, server_default=text("0"))
    next_attempt_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)
    locked_until: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
    last_error: Mapped[Optional[str]] = mapped_column(Text, nullable=True)
