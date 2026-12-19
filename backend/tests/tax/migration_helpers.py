"""Dựng lại trạng thái TRƯỚC lát S4 cho test migration: không có 7 bảng mới, `tax_declarations` là bảng cũ.

Test migration dùng DB tạm bằng `create_all` (lược đồ hiện tại), rồi lùi về trạng thái cũ để chạy alembic thật.
"""
from __future__ import annotations

import uuid
from datetime import datetime, timezone

from sqlalchemy import text

# Thứ tự xóa: bảng con trước bảng cha.
S4_TABLES = (
    "einvoice_outbox", "invoice_einvoices", "einvoice_provider_configs", "tax_declaration_lines",
    "tax_declarations", "tax_opening_inventory_items", "tax_profiles",
)

LEGACY_DDL = (
    """
    CREATE TABLE tax_declarations (
        id UUID PRIMARY KEY,
        store_id UUID REFERENCES stores(id),
        created_by UUID REFERENCES users(id),
        period VARCHAR(20) NOT NULL,
        from_date DATE,
        to_date DATE,
        total_gross_revenue BIGINT NOT NULL DEFAULT 0,
        total_vat_due BIGINT NOT NULL DEFAULT 0,
        status VARCHAR(30) NOT NULL DEFAULT 'DRAFT',
        created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
        CONSTRAINT ck_legacy_tax_declarations_revenue CHECK (total_gross_revenue >= 0),
        CONSTRAINT uq_tax_declarations_store_period UNIQUE (store_id, period)
    )
    """,
    "CREATE INDEX ix_tax_declarations_period ON tax_declarations (period)",
    "CREATE INDEX ix_tax_declarations_status ON tax_declarations (status)",
    "CREATE INDEX ix_tax_declarations_store_id ON tax_declarations (store_id)",
    "CREATE INDEX ix_tax_declarations_created_by ON tax_declarations (created_by)",
)

LEGACY_ROWS = (("2026-Q1", 1_000_000, 10_000), ("2026-Q2", 2_500_000, 25_000))


async def to_pre_s4_state(conn) -> None:
    """Bỏ 7 bảng S4 và tạo bảng `tax_declarations` cũ (có ràng buộc và chỉ mục như môi trường thật)."""
    # `einvoice_provider_secrets` (migration s3c5e7a9b1d3, ADR-M11-0002 S10b) references the configs: drop it first.
    await conn.execute(text("DROP TABLE IF EXISTS einvoice_provider_secrets"))
    for table in S4_TABLES:
        await conn.execute(text(f"DROP TABLE {table}"))
    for statement in LEGACY_DDL:
        await conn.execute(text(statement))


async def insert_legacy_rows(conn, store_id: uuid.UUID, user_id: uuid.UUID) -> None:
    for period, revenue, vat in LEGACY_ROWS:
        await conn.execute(text(
            "INSERT INTO tax_declarations (id, store_id, created_by, period, total_gross_revenue, total_vat_due, "
            "created_at) VALUES (:i, :s, :u, :p, :r, :v, :t)"),
            {"i": uuid.uuid4(), "s": store_id, "u": user_id, "p": period, "r": revenue, "v": vat,
             "t": datetime(2026, 5, 5, tzinfo=timezone.utc)})


# Schema added or changed later by migration r2b4d6f8a0c2 (ADR-M11-0002). A test that rebuilds an OLDER revision (S4)
# from `create_all` must not compare these: the older migration cannot know them.
SEPAY_NEW_COLUMNS = {
    "einvoice_provider_configs": {"issuing_since", "provider_account_id", "template_code", "invoice_series",
                                  "seller_store_xid", "suspended_reason", "suspended_at", "registration_status"},
    # kind was widened from VARCHAR(12) to VARCHAR(20) by migration z2b4d6f8a0c1 (INFO_ADJUSTMENT)
    "invoice_einvoices": {"provider_code", "tracking_code", "provider_total_amount", "kind"},
    "einvoice_outbox": {"tracking_code", "submitted_at", "tracking_path", "unknown_since"},
}
SEPAY_CHANGED = {
    "einvoice_provider_configs": {"ck_einvoice_provider_configs_provider", "ck_einvoice_provider_configs_registration_status",
                                  "ck_einvoice_provider_configs_sepay_ready", "ck_einvoice_provider_configs_suspended",
                                  "ck_einvoice_provider_configs_suspended_reason",
                                  "uq_einvoice_provider_configs_account"},
    # ck_invoice_einvoices_kind gained INFO_ADJUSTMENT in migration z2b4d6f8a0c1, newer than S4
    "invoice_einvoices": {"ck_invoice_einvoices_provider", "ck_invoice_einvoices_issued", "ck_invoice_einvoices_kind"},
    "einvoice_outbox": {"ck_einvoice_outbox_state", "ck_einvoice_outbox_polling", "ix_einvoice_outbox_due",
                        "uq_einvoice_outbox_live", "ix_einvoice_outbox_unknown"},
}


def strip_sepay(signature: dict) -> dict:
    """Remove the columns, checks and indexes of ADR-M11-0002 from a table-signature dict (in place, returned)."""
    for table, columns in SEPAY_NEW_COLUMNS.items():
        if table in signature:
            for column in columns:
                signature[table]["columns"].pop(column, None)
            for section in ("checks", "indexes", "uniques"):
                for name in SEPAY_CHANGED[table]:
                    signature[table][section].pop(name, None)
    return signature
