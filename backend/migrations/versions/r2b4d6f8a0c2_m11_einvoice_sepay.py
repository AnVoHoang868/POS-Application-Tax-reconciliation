"""m11_einvoice_sepay

ADR-M11-0002 slice S10a: schema for a real, asynchronous e-invoice provider (SePay). Everything is additive; existing
data stays valid and is not rewritten except the two backfills below.

einvoice_provider_configs
- `provider_code` may be 'SEPAY'; `registration_status` may be 'PENDING' (column widened to VARCHAR(20));
- new columns: issuing_since, provider_account_id, template_code, invoice_series, seller_store_xid, suspended_reason,
  suspended_at; ACCEPTED rows get issuing_since = registered_at;
- new checks: sepay_ready, suspended (pair), suspended_reason (values); unique partial index
  `uq_einvoice_provider_configs_account` (one provider account per store).
- NOT added (deviation from ADR 4.1): the CHECK "ACCEPTED requires issuing_since", because existing writers and tests
  insert ACCEPTED rows without it; readers use COALESCE(issuing_since, registered_at).
invoice_einvoices
- new columns provider_code (NOT NULL DEFAULT 'MOCK': every existing row becomes 'MOCK'), tracking_code,
  provider_total_amount; `ck_invoice_einvoices_issued` no longer needs tax_authority_code for non-MOCK providers.
einvoice_outbox
- states POLLING and UNKNOWN; new columns tracking_code, submitted_at; `ck_einvoice_outbox_polling`;
  `ix_einvoice_outbox_due` and `uq_einvoice_outbox_live` recreated to include POLLING; new `ix_einvoice_outbox_unknown`.

The secrets table `einvoice_provider_secrets` belongs to slice S10b and is not created here.

downgrade() refuses to run (and changes nothing) while data that only exists in the new schema is present: SEPAY
configs or documents, PENDING registrations, POLLING/UNKNOWN outbox rows, ISSUED documents without an authority code.
No real data is deleted.

Revision ID: r2b4d6f8a0c2
Revises: q1a3c5e7f9b1
Create Date: 2026-11-20 10:00:00.000000
"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa


revision: str = "r2b4d6f8a0c2"
down_revision: Union[str, Sequence[str], None] = "q1a3c5e7f9b1"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None

CONFIGS, EINVOICES, OUTBOX = "einvoice_provider_configs", "invoice_einvoices", "einvoice_outbox"

SUSPENDED_REASONS = ("'BILLING_UNPAID','QUOTA_EXHAUSTED','REGISTRATION_INCOMPLETE','NOT_TAX_APPROVED',"
                     "'ACCOUNT_NOT_FOUND','INVALID_CREDENTIALS','SERIES_EXPIRED'")

# Rows that exist only because of the new schema; downgrade stops when any of these counts is not zero.
DOWNGRADE_BLOCKERS = (
    ("cấu hình cửa hàng dùng SEPAY", f"SELECT count(*) FROM {CONFIGS} WHERE provider_code = 'SEPAY'"),
    ("cấu hình đăng ký ở trạng thái PENDING", f"SELECT count(*) FROM {CONFIGS} WHERE registration_status = 'PENDING'"),
    ("hóa đơn điện tử của SEPAY", f"SELECT count(*) FROM {EINVOICES} WHERE provider_code = 'SEPAY'"),
    ("hóa đơn ISSUED không có mã cơ quan thuế",
     f"SELECT count(*) FROM {EINVOICES} WHERE status = 'ISSUED' AND tax_authority_code IS NULL"),
    ("dòng hàng đợi POLLING/UNKNOWN", f"SELECT count(*) FROM {OUTBOX} WHERE state IN ('POLLING','UNKNOWN')"),
)


def upgrade() -> None:
    # --- einvoice_provider_configs
    op.drop_constraint("ck_einvoice_provider_configs_provider", CONFIGS, type_="check")
    op.drop_constraint("ck_einvoice_provider_configs_registration_status", CONFIGS, type_="check")
    op.alter_column(CONFIGS, "registration_status", existing_type=sa.String(10), type_=sa.String(20),
                    existing_nullable=False, existing_server_default=sa.text("'NONE'"))
    op.add_column(CONFIGS, sa.Column("issuing_since", sa.DateTime(timezone=True), nullable=True))
    op.add_column(CONFIGS, sa.Column("provider_account_id", sa.String(64), nullable=True))
    op.add_column(CONFIGS, sa.Column("template_code", sa.String(4), nullable=True))
    op.add_column(CONFIGS, sa.Column("invoice_series", sa.String(10), nullable=True))
    op.add_column(CONFIGS, sa.Column("seller_store_xid", sa.String(64), nullable=True))
    op.add_column(CONFIGS, sa.Column("suspended_reason", sa.String(30), nullable=True))
    op.add_column(CONFIGS, sa.Column("suspended_at", sa.DateTime(timezone=True), nullable=True))
    op.execute(f"UPDATE {CONFIGS} SET issuing_since = registered_at WHERE registration_status = 'ACCEPTED'")
    op.create_check_constraint("ck_einvoice_provider_configs_provider", CONFIGS, "provider_code IN ('MOCK','SEPAY')")
    op.create_check_constraint("ck_einvoice_provider_configs_registration_status", CONFIGS,
                               "registration_status IN ('NONE','PENDING','ACCEPTED','REJECTED')")
    op.create_check_constraint(
        "ck_einvoice_provider_configs_sepay_ready", CONFIGS,
        "provider_code <> 'SEPAY' OR registration_status <> 'ACCEPTED' OR "
        "(provider_account_id IS NOT NULL AND template_code IS NOT NULL AND invoice_series IS NOT NULL)")
    op.create_check_constraint("ck_einvoice_provider_configs_suspended", CONFIGS,
                               "(suspended_reason IS NULL) = (suspended_at IS NULL)")
    op.create_check_constraint("ck_einvoice_provider_configs_suspended_reason", CONFIGS,
                               f"suspended_reason IS NULL OR suspended_reason IN ({SUSPENDED_REASONS})")
    op.create_index("uq_einvoice_provider_configs_account", CONFIGS, ["provider_code", "provider_account_id"],
                    unique=True, postgresql_where=sa.text("provider_account_id IS NOT NULL"))

    # --- invoice_einvoices (existing rows get 'MOCK' from the server default)
    op.add_column(EINVOICES, sa.Column("provider_code", sa.String(10), nullable=False, server_default=sa.text("'MOCK'")))
    op.add_column(EINVOICES, sa.Column("tracking_code", sa.String(100), nullable=True))
    op.add_column(EINVOICES, sa.Column("provider_total_amount", sa.Numeric(20, 0), nullable=True))
    op.create_check_constraint("ck_invoice_einvoices_provider", EINVOICES, "provider_code IN ('MOCK','SEPAY')")
    op.drop_constraint("ck_invoice_einvoices_issued", EINVOICES, type_="check")
    op.create_check_constraint(
        "ck_invoice_einvoices_issued", EINVOICES,
        "status <> 'ISSUED' OR (issued_at IS NOT NULL AND provider_ref IS NOT NULL "
        "AND (provider_code <> 'MOCK' OR tax_authority_code IS NOT NULL))")

    # --- einvoice_outbox
    op.add_column(OUTBOX, sa.Column("tracking_code", sa.String(100), nullable=True))
    op.add_column(OUTBOX, sa.Column("submitted_at", sa.DateTime(timezone=True), nullable=True))
    op.drop_constraint("ck_einvoice_outbox_state", OUTBOX, type_="check")
    op.create_check_constraint("ck_einvoice_outbox_state", OUTBOX,
                               "state IN ('PENDING','SENDING','POLLING','DONE','DEAD','UNKNOWN')")
    op.create_check_constraint("ck_einvoice_outbox_polling", OUTBOX,
                               "state <> 'POLLING' OR (tracking_code IS NOT NULL AND submitted_at IS NOT NULL)")
    op.drop_index("ix_einvoice_outbox_due", table_name=OUTBOX)
    op.drop_index("uq_einvoice_outbox_live", table_name=OUTBOX)
    op.create_index("ix_einvoice_outbox_due", OUTBOX, ["next_attempt_at"],
                    postgresql_where=sa.text("state IN ('PENDING','SENDING','POLLING')"))
    op.create_index("uq_einvoice_outbox_live", OUTBOX, ["einvoice_id"], unique=True,
                    postgresql_where=sa.text("state IN ('PENDING','SENDING','POLLING')"))
    op.create_index("ix_einvoice_outbox_unknown", OUTBOX, ["updated_at"],
                    postgresql_where=sa.text("state = 'UNKNOWN'"))


def _refuse_if_new_data_exists() -> None:
    conn = op.get_bind()
    found = [f"{label}: {count}" for label, sql in DOWNGRADE_BLOCKERS if (count := conn.execute(sa.text(sql)).scalar())]
    if found:
        raise RuntimeError("Không hạ cấp được migration r2b4d6f8a0c2 vì còn dữ liệu chỉ có ở lược đồ mới ("
                           + "; ".join(found) + "). Xử lý hoặc chuyển dữ liệu trước, không xóa dữ liệu thật.")


def downgrade() -> None:
    _refuse_if_new_data_exists()
    # --- einvoice_outbox
    op.drop_index("ix_einvoice_outbox_unknown", table_name=OUTBOX)
    op.drop_index("uq_einvoice_outbox_live", table_name=OUTBOX)
    op.drop_index("ix_einvoice_outbox_due", table_name=OUTBOX)
    op.create_index("uq_einvoice_outbox_live", OUTBOX, ["einvoice_id"], unique=True,
                    postgresql_where=sa.text("state IN ('PENDING','SENDING')"))
    op.create_index("ix_einvoice_outbox_due", OUTBOX, ["next_attempt_at"],
                    postgresql_where=sa.text("state IN ('PENDING','SENDING')"))
    op.drop_constraint("ck_einvoice_outbox_polling", OUTBOX, type_="check")
    op.drop_constraint("ck_einvoice_outbox_state", OUTBOX, type_="check")
    op.create_check_constraint("ck_einvoice_outbox_state", OUTBOX, "state IN ('PENDING','SENDING','DONE','DEAD')")
    op.drop_column(OUTBOX, "submitted_at")
    op.drop_column(OUTBOX, "tracking_code")

    # --- invoice_einvoices
    op.drop_constraint("ck_invoice_einvoices_issued", EINVOICES, type_="check")
    op.create_check_constraint(
        "ck_invoice_einvoices_issued", EINVOICES,
        "status <> 'ISSUED' OR (issued_at IS NOT NULL AND provider_ref IS NOT NULL AND tax_authority_code IS NOT NULL)")
    op.drop_constraint("ck_invoice_einvoices_provider", EINVOICES, type_="check")
    op.drop_column(EINVOICES, "provider_total_amount")
    op.drop_column(EINVOICES, "tracking_code")
    op.drop_column(EINVOICES, "provider_code")

    # --- einvoice_provider_configs
    op.drop_index("uq_einvoice_provider_configs_account", table_name=CONFIGS)
    op.drop_constraint("ck_einvoice_provider_configs_suspended_reason", CONFIGS, type_="check")
    op.drop_constraint("ck_einvoice_provider_configs_suspended", CONFIGS, type_="check")
    op.drop_constraint("ck_einvoice_provider_configs_sepay_ready", CONFIGS, type_="check")
    op.drop_constraint("ck_einvoice_provider_configs_registration_status", CONFIGS, type_="check")
    op.drop_constraint("ck_einvoice_provider_configs_provider", CONFIGS, type_="check")
    for column in ("suspended_at", "suspended_reason", "seller_store_xid", "invoice_series", "template_code",
                   "provider_account_id", "issuing_since"):
        op.drop_column(CONFIGS, column)
    op.alter_column(CONFIGS, "registration_status", existing_type=sa.String(20), type_=sa.String(10),
                    existing_nullable=False, existing_server_default=sa.text("'NONE'"))
    op.create_check_constraint("ck_einvoice_provider_configs_provider", CONFIGS, "provider_code IN ('MOCK')")
    op.create_check_constraint("ck_einvoice_provider_configs_registration_status", CONFIGS,
                               "registration_status IN ('NONE','ACCEPTED','REJECTED')")
