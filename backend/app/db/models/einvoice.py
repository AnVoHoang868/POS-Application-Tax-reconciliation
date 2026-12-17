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
        CheckConstraint("provider_code IN ('MOCK','SEPAY')", name="ck_einvoice_provider_configs_provider"),
        CheckConstraint("registration_status IN ('NONE','PENDING','ACCEPTED','REJECTED')",
                        name="ck_einvoice_provider_configs_registration_status"),
        CheckConstraint("(registration_status = 'ACCEPTED') = (registered_at IS NOT NULL)",
                        name="ck_einvoice_provider_configs_registered_at"),
        # [Deviation from ADR-M11-0002 4.1] no CHECK "ACCEPTED requires issuing_since": many existing rows and tests
        # insert ACCEPTED rows directly. Readers use COALESCE(issuing_since, registered_at).
        CheckConstraint(
            "provider_code <> 'SEPAY' OR registration_status <> 'ACCEPTED' OR "
            "(provider_account_id IS NOT NULL AND template_code IS NOT NULL AND invoice_series IS NOT NULL)",
            name="ck_einvoice_provider_configs_sepay_ready"),
        CheckConstraint("(suspended_reason IS NULL) = (suspended_at IS NULL)",
                        name="ck_einvoice_provider_configs_suspended"),
        CheckConstraint(
            "suspended_reason IS NULL OR suspended_reason IN ('BILLING_UNPAID','QUOTA_EXHAUSTED',"
            "'REGISTRATION_INCOMPLETE','NOT_TAX_APPROVED','ACCOUNT_NOT_FOUND','INVALID_CREDENTIALS','SERIES_EXPIRED',"
            "'TAX_CODE_MISMATCH')",
            name="ck_einvoice_provider_configs_suspended_reason"),
        # A provider account belongs to one store only (D-0002-21).
        Index("uq_einvoice_provider_configs_account", "provider_code", "provider_account_id", unique=True,
              postgresql_where=text("provider_account_id IS NOT NULL")),
        # One accepted registration per tax code: a store cannot take over the identity of another one.
        Index("uq_einvoice_provider_configs_tax_code", "registered_tax_code", unique=True,
              postgresql_where=text("registration_status = 'ACCEPTED' AND registered_tax_code IS NOT NULL")),
    )

    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), primary_key=True)
    provider_code: Mapped[str] = mapped_column(
        String(20), nullable=False, default="MOCK", server_default=text("'MOCK'"))
    config_json: Mapped[dict] = mapped_column(JSONB, nullable=False, default=dict, server_default=text("'{}'::jsonb"))
    registration_status: Mapped[str] = mapped_column(
        String(20), nullable=False, default="NONE", server_default=text("'NONE'"))
    registered_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
    registration_ref: Mapped[Optional[str]] = mapped_column(String(100), nullable=True)
    # Normalized tax code the provider accepted. Every e-invoice payload uses it, never `stores.tax_code`.
    registered_tax_code: Mapped[Optional[str]] = mapped_column(String(20), nullable=True)
    # ADR-M11-0002: moment the store was first ready to issue with the current provider/account (scanner lower bound
    # together with `registered_at`). Reset when the provider or account changes.
    issuing_since: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
    # SePay provider-account data picked by the store. No secret is stored here (secrets live in their own table, S10b).
    provider_account_id: Mapped[Optional[str]] = mapped_column(String(64), nullable=True)
    template_code: Mapped[Optional[str]] = mapped_column(String(4), nullable=True)
    invoice_series: Mapped[Optional[str]] = mapped_column(String(10), nullable=True)
    seller_store_xid: Mapped[Optional[str]] = mapped_column(String(64), nullable=True)
    # Account-level suspension (billing, quota, registration, credentials): the worker stops SENDING for the store.
    suspended_reason: Mapped[Optional[str]] = mapped_column(String(30), nullable=True)
    suspended_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)


class InvoiceEinvoice(Base, TimestampMixin):
    """Một hóa đơn điện tử: bản gốc (`ORIGINAL`), điều chỉnh theo phiếu trả (`ADJUSTMENT`) hoặc thay thế."""
    __tablename__ = "invoice_einvoices"
    __table_args__ = (
        CheckConstraint("kind IN ('ORIGINAL','ADJUSTMENT','REPLACEMENT','INFO_ADJUSTMENT')", name="ck_invoice_einvoices_kind"),
        CheckConstraint("(kind = 'ADJUSTMENT') = (return_order_id IS NOT NULL)",
                        name="ck_invoice_einvoices_return_order"),
        CheckConstraint("(kind = 'ORIGINAL') = (original_id IS NULL)", name="ck_invoice_einvoices_original"),
        CheckConstraint("status IN ('PENDING','ISSUED','FAILED','CANCELLED')", name="ck_invoice_einvoices_status"),
        CheckConstraint("provider_code IN ('MOCK','SEPAY')", name="ck_invoice_einvoices_provider"),
        # SePay does not return a tax-authority code (D-0002-16): only the mock must provide one.
        CheckConstraint(
            "status <> 'ISSUED' OR (issued_at IS NOT NULL AND provider_ref IS NOT NULL "
            "AND (provider_code <> 'MOCK' OR tax_authority_code IS NOT NULL))", name="ck_invoice_einvoices_issued"),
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
    kind: Mapped[str] = mapped_column(String(20), nullable=False)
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
    # ADR-M11-0002 4.1: which provider the document belongs to (mock data never mixes with real data), the provider's
    # tracking code (file download) and the total the provider reported when it confirmed the document.
    provider_code: Mapped[str] = mapped_column(
        String(10), nullable=False, default="MOCK", server_default=text("'MOCK'"))
    tracking_code: Mapped[Optional[str]] = mapped_column(String(100), nullable=True)
    provider_total_amount: Mapped[Optional[Decimal]] = mapped_column(Numeric(20, 0), nullable=True)


class EinvoiceOutbox(Base, TimestampMixin):
    """Hàng đợi gửi hóa đơn điện tử; `id` đồng thời là Idempotency-Key gửi nhà cung cấp."""
    __tablename__ = "einvoice_outbox"
    __table_args__ = (
        CheckConstraint("operation IN ('ISSUE','ADJUST','REPLACE','ERROR_NOTICE')",
                        name="ck_einvoice_outbox_operation"),
        CheckConstraint("state IN ('PENDING','SENDING','POLLING','DONE','DEAD','UNKNOWN')",
                        name="ck_einvoice_outbox_state"),
        CheckConstraint("state <> 'POLLING' OR (tracking_code IS NOT NULL AND submitted_at IS NOT NULL)",
                        name="ck_einvoice_outbox_polling"),
        Index("ix_einvoice_outbox_due", "next_attempt_at",
              postgresql_where=text("state IN ('PENDING','SENDING','POLLING')")),
        Index("uq_einvoice_outbox_live", "einvoice_id", unique=True,
              postgresql_where=text("state IN ('PENDING','SENDING','POLLING')")),
        Index("ix_einvoice_outbox_unknown", "updated_at", postgresql_where=text("state = 'UNKNOWN'")),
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
    # Set while POLLING: provider tracking code and the moment the provider accepted the document.
    tracking_code: Mapped[Optional[str]] = mapped_column(String(100), nullable=True)
    submitted_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
    # Path (and query) of the check URL the provider gave for the document: `check` keeps following it after a restart.
    tracking_path: Mapped[Optional[str]] = mapped_column(String(300), nullable=True)
    # Moment the row became UNKNOWN: `resolve_unknown_once` looks the document up for 72 h from here.
    unknown_since: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
