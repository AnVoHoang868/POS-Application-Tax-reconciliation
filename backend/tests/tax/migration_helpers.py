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
