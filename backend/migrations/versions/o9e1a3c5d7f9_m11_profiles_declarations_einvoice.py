"""m11_profiles_declarations_einvoice

M11 lát S4 (ADR-M11-0001 mục 3.2-3.4, 4.1, 4.3, migration 3):
- đổi tên bảng `tax_declarations` CŨ (module `tax_compliance` đã gỡ) thành `legacy_tax_declarations`, kèm đổi tên mọi
  constraint và index (tiền tố `legacy_`) bằng khối DO duyệt catalog, để tên `tax_declarations_pkey`... dành cho bảng
  mới. KHÔNG xóa dữ liệu; bảng legacy không còn model và sẽ được dọn cùng bảng `orders` cũ;
- tạo `tax_profiles`, `tax_opening_inventory_items`, `tax_declarations` (mới), `tax_declaration_lines`,
  `einvoice_provider_configs`, `invoice_einvoices`, `einvoice_outbox`.

Bảng hóa đơn điện tử tạo sớm ở đây vì `collector.revenue` cần LEFT JOIN `invoice_einvoices` (giảm VAT 20%).
DB dựng bằng `bootstrap_db.py` (create_all rồi stamp head) không chạy file này.

downgrade(): xóa 7 bảng mới (dữ liệu hồ sơ, tờ khai, hóa đơn điện tử đã nhập sẽ mất, cần sao lưu trước), rồi đổi tên
`legacy_tax_declarations` và các constraint, index về tên cũ.

Revision ID: o9e1a3c5d7f9
Revises: n8d0f2b4c6e8
Create Date: 2026-11-16 18:00:00.000000
"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql as pg


revision: str = "o9e1a3c5d7f9"
down_revision: Union[str, Sequence[str], None] = "n8d0f2b4c6e8"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None

MONEY = sa.Numeric(20, 0)

# Chỉ đổi tên khi `tax_declarations` hiện có đúng là bảng CŨ (có cột `period`, không có `period_type`). Mọi trường
# hợp khác (bảng mới đã có, `legacy_tax_declarations` đã tồn tại, tên quá dài để thêm tiền tố) dừng với lỗi rõ nghĩa.
# Tên đã có tiền tố `legacy_` bị bỏ qua ở cả hai vòng (constraint và index).
RENAME_LEGACY_SQL = """
DO $$
DECLARE r record;
BEGIN
  IF to_regclass('tax_declarations') IS NULL THEN RETURN; END IF;
  IF to_regclass('legacy_tax_declarations') IS NOT NULL THEN
    RAISE EXCEPTION 'm11 S4: legacy_tax_declarations đã tồn tại, không thể đổi tên tax_declarations cũ';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = current_schema()
                 AND table_name = 'tax_declarations' AND column_name = 'period')
     OR EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = current_schema()
                AND table_name = 'tax_declarations' AND column_name = 'period_type') THEN
    RAISE EXCEPTION 'm11 S4: tax_declarations hiện có không phải bảng cũ (cần cột period, không có period_type)';
  END IF;
  FOR r IN SELECT conname AS name FROM pg_constraint WHERE conrelid = 'tax_declarations'::regclass
           UNION SELECT indexname FROM pg_indexes
                 WHERE schemaname = current_schema() AND tablename = 'tax_declarations' LOOP
    IF length(r.name) > 56 THEN
      RAISE EXCEPTION 'm11 S4: tên % dài quá 56 ký tự, không thể thêm tiền tố legacy_', r.name;
    END IF;
  END LOOP;
  ALTER TABLE tax_declarations RENAME TO legacy_tax_declarations;
  FOR r IN SELECT conname FROM pg_constraint
           WHERE conrelid = 'legacy_tax_declarations'::regclass AND contype IN ('p','f','u','c','x')
             AND conname NOT LIKE 'legacy\_%' LOOP
    EXECUTE format('ALTER TABLE legacy_tax_declarations RENAME CONSTRAINT %I TO %I', r.conname, 'legacy_' || r.conname);
  END LOOP;
  FOR r IN SELECT indexname FROM pg_indexes
           WHERE schemaname = current_schema() AND tablename = 'legacy_tax_declarations'
             AND indexname NOT LIKE 'legacy\_%' LOOP
    EXECUTE format('ALTER INDEX %I RENAME TO %I', r.indexname, 'legacy_' || r.indexname);
  END LOOP;
END $$;
"""

RESTORE_LEGACY_SQL = """
DO $$
DECLARE r record;
BEGIN
  IF to_regclass('legacy_tax_declarations') IS NULL THEN RETURN; END IF;
  IF to_regclass('tax_declarations') IS NOT NULL THEN
    RAISE EXCEPTION 'm11 S4 downgrade: tax_declarations vẫn tồn tại, không thể khôi phục bảng cũ';
  END IF;
  FOR r IN SELECT conname FROM pg_constraint
           WHERE conrelid = 'legacy_tax_declarations'::regclass AND contype IN ('p','f','u','c','x')
             AND conname LIKE 'legacy\_%' LOOP
    EXECUTE format('ALTER TABLE legacy_tax_declarations RENAME CONSTRAINT %I TO %I', r.conname, substr(r.conname, 8));
  END LOOP;
  FOR r IN SELECT indexname FROM pg_indexes
           WHERE schemaname = current_schema() AND tablename = 'legacy_tax_declarations'
             AND indexname LIKE 'legacy\_%' LOOP
    EXECUTE format('ALTER INDEX %I RENAME TO %I', r.indexname, substr(r.indexname, 8));
  END LOOP;
  ALTER TABLE legacy_tax_declarations RENAME TO tax_declarations;
END $$;
"""


def _stamps() -> list[sa.Column]:
    return [
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False, server_default=sa.func.now()),
        sa.Column("updated_at", sa.DateTime(timezone=True), nullable=False, server_default=sa.func.now()),
    ]


def _uuid_pk() -> sa.Column:
    return sa.Column("id", pg.UUID(as_uuid=True), primary_key=True)


def _fk(name: str, target: str, *, nullable: bool = False, **kwargs) -> sa.Column:
    return sa.Column(name, pg.UUID(as_uuid=True), sa.ForeignKey(target, **kwargs), nullable=nullable)


def _create_profiles() -> None:
    op.create_table(
        "tax_profiles",
        _uuid_pk(),
        _fk("store_id", "stores.id"),
        sa.Column("tax_year", sa.SmallInteger, nullable=False),
        sa.Column("pit_method", sa.String(20), nullable=False, server_default=sa.text("'REVENUE_PERCENT'")),
        sa.Column("method_locked_until_year", sa.SmallInteger, nullable=True),
        sa.Column("method_source", sa.String(20), nullable=False, server_default=sa.text("'CHOSEN'")),
        sa.Column("prior_year_revenue", MONEY, nullable=True),
        sa.Column("business_start_date", sa.Date, nullable=True),
        sa.Column("location_code", sa.String(20), nullable=True),
        sa.Column("provisional_mode", sa.String(30), nullable=False,
                  server_default=sa.text("'INDUSTRY_RATE_ON_REVENUE'")),
        sa.Column("vat_reduction_enabled", sa.Boolean, nullable=False, server_default=sa.text("false")),
        sa.Column("pit_reduction_enabled", sa.Boolean, nullable=False, server_default=sa.text("true")),
        _fk("updated_by", "users.id", nullable=True),
        *_stamps(),
        sa.UniqueConstraint("store_id", "tax_year", name="uq_tax_profiles_store_year"),
        sa.CheckConstraint("tax_year BETWEEN 2026 AND 2100", name="ck_tax_profiles_year"),
        sa.CheckConstraint("pit_method IN ('REVENUE_PERCENT','PROFIT_BASED')", name="ck_tax_profiles_pit_method"),
        sa.CheckConstraint("pit_method <> 'PROFIT_BASED' OR method_locked_until_year IS NOT NULL",
                           name="ck_tax_profiles_method_lock"),
        sa.CheckConstraint("method_source IN ('CHOSEN','FORCED_OVER_3B')", name="ck_tax_profiles_method_source"),
        sa.CheckConstraint("prior_year_revenue IS NULL OR prior_year_revenue >= 0",
                           name="ck_tax_profiles_prior_revenue"),
        sa.CheckConstraint(
            "provisional_mode IN ('INDUSTRY_RATE_ON_REVENUE','PROFIT_RATE_ON_REVENUE','NONE')",
            name="ck_tax_profiles_provisional_mode"),
    )


def _create_opening_inventory() -> None:
    op.create_table(
        "tax_opening_inventory_items",
        _uuid_pk(),
        _fk("store_id", "stores.id"),
        sa.Column("as_of_date", sa.Date, nullable=False),
        sa.Column("item_name", sa.String(255), nullable=False),
        sa.Column("unit", sa.String(50), nullable=True),
        sa.Column("quantity", sa.Numeric(18, 3), nullable=False),
        sa.Column("unit_value", MONEY, nullable=False),
        sa.Column("type", sa.String(10), nullable=False),
        *_stamps(),
        sa.CheckConstraint("quantity > 0", name="ck_tax_opening_inventory_quantity"),
        sa.CheckConstraint("unit_value >= 0", name="ck_tax_opening_inventory_unit_value"),
        sa.CheckConstraint("type IN ('INVENTORY','MACHINE')", name="ck_tax_opening_inventory_type"),
    )
    op.create_index("ix_tax_opening_inventory_store_date", "tax_opening_inventory_items", ["store_id", "as_of_date"])


def _money_columns(*names: str) -> list[sa.Column]:
    return [sa.Column(name, MONEY, nullable=True) for name in names]


def _create_declarations() -> None:
    op.create_table(
        "tax_declarations",
        _uuid_pk(),
        _fk("store_id", "stores.id"),
        sa.Column("tax_year", sa.SmallInteger, nullable=False),
        sa.Column("period_type", sa.String(20), nullable=False),
        sa.Column("period_no", sa.SmallInteger, nullable=False),
        sa.Column("form_code", sa.String(30), nullable=False),
        sa.Column("amendment_no", sa.SmallInteger, nullable=False, server_default=sa.text("0")),
        _fk("supersedes_id", "tax_declarations.id", nullable=True),
        sa.Column("status", sa.String(12), nullable=False, server_default=sa.text("'DRAFT'")),
        sa.Column("due_date", sa.Date, nullable=False),
        sa.Column("finalized_at", sa.DateTime(timezone=True), nullable=True),
        sa.Column("submitted_at", sa.DateTime(timezone=True), nullable=True),
        sa.Column("submission_ref", sa.String(100), nullable=True),
        _fk("rule_set_id", "tax_rule_sets.id"),
        sa.Column("engine_version", sa.String(30), nullable=False),
        sa.Column("inputs_hash", sa.CHAR(64), nullable=False),
        sa.Column("result_json", pg.JSONB, nullable=False),
        sa.Column("revenue_total", MONEY, nullable=False, server_default=sa.text("0")),
        sa.Column("vat_payable", MONEY, nullable=False, server_default=sa.text("0")),
        sa.Column("pit_payable", MONEY, nullable=False, server_default=sa.text("0")),
        sa.Column("pit_reduction_amount", MONEY, nullable=False, server_default=sa.text("0")),
        *_money_columns("deductible_total", "pit_provisional_suggested", "pit_provisional_paid", "pit_overpaid"),
        _fk("created_by", "users.id"),
        *_stamps(),
        sa.UniqueConstraint("store_id", "tax_year", "period_type", "period_no", "amendment_no",
                            name="uq_tax_declarations_period_amendment"),
        *_declaration_checks(),
    )
    op.create_index("uq_tax_declarations_one_draft", "tax_declarations",
                    ["store_id", "tax_year", "period_type", "period_no"], unique=True,
                    postgresql_where=sa.text("status = 'DRAFT'"))


def _declaration_checks() -> list[sa.CheckConstraint]:
    return [
        sa.CheckConstraint("period_type IN ('QUARTER','ANNUAL_NOTICE','ANNUAL_SETTLEMENT')",
                           name="ck_tax_declarations_period_type"),
        sa.CheckConstraint(
            "(period_type = 'QUARTER' AND period_no BETWEEN 1 AND 4) OR (period_type <> 'QUARTER' AND period_no = 0)",
            name="ck_tax_declarations_period"),
        sa.CheckConstraint("amendment_no >= 0", name="ck_tax_declarations_amendment_no"),
        sa.CheckConstraint("(amendment_no = 0) = (supersedes_id IS NULL)", name="ck_tax_declarations_supersedes"),
        sa.CheckConstraint("status IN ('DRAFT','FINALIZED','SUBMITTED')", name="ck_tax_declarations_status"),
        sa.CheckConstraint("(status = 'DRAFT') = (finalized_at IS NULL)", name="ck_tax_declarations_finalized_at"),
        sa.CheckConstraint("(status = 'SUBMITTED') = (submitted_at IS NOT NULL)",
                           name="ck_tax_declarations_submitted_at"),
    ]


def _create_declaration_lines() -> None:
    op.create_table(
        "tax_declaration_lines",
        _uuid_pk(),
        _fk("declaration_id", "tax_declarations.id", ondelete="CASCADE"),
        sa.Column("line_kind", sa.String(15), nullable=False),
        sa.Column("industry_code", sa.String(30), nullable=True),
        sa.Column("is_vat_reduced_20", sa.Boolean, nullable=False, server_default=sa.text("false")),
        *_money_columns("revenue_cum", "revenue_period", "vat_cum", "vat_period", "pit_taxable_revenue", "pit_cum",
                        "pit_period"),
        sa.Column("expense_group", sa.String(4), nullable=True),
        sa.Column("expense_amount", MONEY, nullable=True),
        *_stamps(),
        sa.CheckConstraint("line_kind IN ('INDUSTRY','EXPENSE_GROUP')", name="ck_tax_declaration_lines_line_kind"),
        sa.CheckConstraint("expense_group IS NULL OR expense_group IN ('A','B','C','D','DD','E')",
                           name="ck_tax_declaration_lines_expense_group"),
        sa.CheckConstraint(
            "(line_kind = 'INDUSTRY' AND industry_code IS NOT NULL AND expense_group IS NULL) OR "
            "(line_kind = 'EXPENSE_GROUP' AND expense_group IS NOT NULL AND expense_amount IS NOT NULL "
            "AND industry_code IS NULL)",
            name="ck_tax_declaration_lines_kind"),
    )
    op.create_index("uq_tax_declaration_lines_industry", "tax_declaration_lines",
                    ["declaration_id", "industry_code", "is_vat_reduced_20"], unique=True,
                    postgresql_where=sa.text("line_kind = 'INDUSTRY'"))
    op.create_index("uq_tax_declaration_lines_expense_group", "tax_declaration_lines",
                    ["declaration_id", "expense_group"], unique=True,
                    postgresql_where=sa.text("line_kind = 'EXPENSE_GROUP'"))


def _create_provider_configs() -> None:
    op.create_table(
        "einvoice_provider_configs",
        sa.Column("store_id", pg.UUID(as_uuid=True), sa.ForeignKey("stores.id"), primary_key=True),
        sa.Column("provider_code", sa.String(20), nullable=False, server_default=sa.text("'MOCK'")),
        sa.Column("config_json", pg.JSONB, nullable=False, server_default=sa.text("'{}'::jsonb")),
        sa.Column("registration_status", sa.String(10), nullable=False, server_default=sa.text("'NONE'")),
        sa.Column("registered_at", sa.DateTime(timezone=True), nullable=True),
        sa.Column("registration_ref", sa.String(100), nullable=True),
        *_stamps(),
        sa.CheckConstraint("provider_code IN ('MOCK')", name="ck_einvoice_provider_configs_provider"),
        sa.CheckConstraint("registration_status IN ('NONE','ACCEPTED','REJECTED')",
                           name="ck_einvoice_provider_configs_registration_status"),
        sa.CheckConstraint("(registration_status = 'ACCEPTED') = (registered_at IS NOT NULL)",
                           name="ck_einvoice_provider_configs_registered_at"),
    )


def _create_invoice_einvoices() -> None:
    op.create_table(
        "invoice_einvoices",
        _uuid_pk(),
        _fk("store_id", "stores.id"),
        _fk("invoice_id", "invoices.id"),
        sa.Column("kind", sa.String(12), nullable=False),
        _fk("return_order_id", "return_orders.id", nullable=True),
        _fk("original_id", "invoice_einvoices.id", nullable=True),
        sa.Column("status", sa.String(12), nullable=False, server_default=sa.text("'PENDING'")),
        sa.Column("amount_total", MONEY, nullable=False),
        sa.Column("vat_reduction_noted", sa.Boolean, nullable=False, server_default=sa.text("false")),
        sa.Column("series", sa.String(20), nullable=True),
        sa.Column("number", sa.Integer, nullable=True),
        sa.Column("tax_authority_code", sa.String(100), nullable=True),
        sa.Column("provider_ref", sa.String(100), nullable=True),
        sa.Column("issued_at", sa.DateTime(timezone=True), nullable=True),
        sa.Column("error_code", sa.String(50), nullable=True),
        sa.Column("error_message", sa.Text, nullable=True),
        sa.Column("first_failed_at", sa.DateTime(timezone=True), nullable=True),
        *_stamps(),
        sa.CheckConstraint("kind IN ('ORIGINAL','ADJUSTMENT','REPLACEMENT')", name="ck_invoice_einvoices_kind"),
        sa.CheckConstraint("(kind = 'ADJUSTMENT') = (return_order_id IS NOT NULL)",
                           name="ck_invoice_einvoices_return_order"),
        sa.CheckConstraint("(kind = 'ORIGINAL') = (original_id IS NULL)", name="ck_invoice_einvoices_original"),
        sa.CheckConstraint("status IN ('PENDING','ISSUED','FAILED','CANCELLED')", name="ck_invoice_einvoices_status"),
        sa.CheckConstraint(
            "status <> 'ISSUED' OR (issued_at IS NOT NULL AND provider_ref IS NOT NULL "
            "AND tax_authority_code IS NOT NULL)", name="ck_invoice_einvoices_issued"),
    )
    op.create_index("uq_invoice_einvoices_original", "invoice_einvoices", ["invoice_id"], unique=True,
                    postgresql_where=sa.text("kind = 'ORIGINAL'"))
    op.create_index("uq_invoice_einvoices_adjustment", "invoice_einvoices", ["return_order_id"], unique=True,
                    postgresql_where=sa.text("kind = 'ADJUSTMENT'"))
    op.create_index("uq_invoice_einvoices_provider_ref", "invoice_einvoices", ["provider_ref"], unique=True,
                    postgresql_where=sa.text("provider_ref IS NOT NULL"))
    op.create_index("ix_invoice_einvoices_store_status", "invoice_einvoices", ["store_id", "status", "created_at"])


def _create_outbox() -> None:
    op.create_table(
        "einvoice_outbox",
        _uuid_pk(),
        _fk("store_id", "stores.id"),
        _fk("einvoice_id", "invoice_einvoices.id"),
        sa.Column("operation", sa.String(15), nullable=False),
        sa.Column("payload", pg.JSONB, nullable=False),
        sa.Column("state", sa.String(10), nullable=False, server_default=sa.text("'PENDING'")),
        sa.Column("attempt", sa.Integer, nullable=False, server_default=sa.text("0")),
        sa.Column("next_attempt_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("locked_until", sa.DateTime(timezone=True), nullable=True),
        sa.Column("last_error", sa.Text, nullable=True),
        *_stamps(),
        sa.CheckConstraint("operation IN ('ISSUE','ADJUST','REPLACE','ERROR_NOTICE')",
                           name="ck_einvoice_outbox_operation"),
        sa.CheckConstraint("state IN ('PENDING','SENDING','DONE','DEAD')", name="ck_einvoice_outbox_state"),
    )
    live = sa.text("state IN ('PENDING','SENDING')")
    op.create_index("ix_einvoice_outbox_due", "einvoice_outbox", ["next_attempt_at"], postgresql_where=live)
    op.create_index("uq_einvoice_outbox_live", "einvoice_outbox", ["einvoice_id"], unique=True,
                    postgresql_where=live)


def upgrade() -> None:
    op.execute(RENAME_LEGACY_SQL)
    _create_profiles()
    _create_opening_inventory()
    _create_declarations()
    _create_declaration_lines()
    _create_provider_configs()
    _create_invoice_einvoices()
    _create_outbox()


def downgrade() -> None:
    for table in ("einvoice_outbox", "invoice_einvoices", "einvoice_provider_configs", "tax_declaration_lines",
                  "tax_declarations", "tax_opening_inventory_items", "tax_profiles"):
        op.drop_table(table)
    op.execute(RESTORE_LEGACY_SQL)
