"""m2_products_combo_types

Step B5 (ROADMAP 3.3): product_type + is_inventory_tracked, combo_components,
price/tax column renames (D18), average_cost, removal of the legacy status column,
partial unique indexes for SKU and barcode (BR-PRD-04).

Existing data is preserved:
  * price -> selling_price, cost_price -> purchase_price, average_cost starts at purchase_price
  * tax_category_id -> tax_category_code
  * duplicate SKUs (among non-deleted rows) get a "-<n>" suffix, duplicate barcodes beyond the
    first are cleared, so the unique indexes can be created
  * products whose cached stock_quantity differs from SUM(stock_movements) get a
    migration movement so that I-01 holds (ref_type = 'MIGRATION')

Revision ID: b3c0de7a0003
Revises: b2c0de7a0002
Create Date: 2026-10-05 15:00:00.000000
"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql as pg

revision: str = "b3c0de7a0003"
down_revision: Union[str, None] = "b2c0de7a0002"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None

UUID7_FN = """
CREATE OR REPLACE FUNCTION pg_temp.uuid7_gen() RETURNS uuid AS $$
  SELECT encode(set_bit(set_bit(overlay(uuid_send(gen_random_uuid())
    placing substring(int8send(floor(extract(epoch FROM clock_timestamp()) * 1000)::bigint) FROM 3)
    FROM 1 FOR 6), 52, 1), 53, 1), 'hex')::uuid;
$$ LANGUAGE sql VOLATILE;
"""


def upgrade() -> None:
    op.execute(UUID7_FN)

    # ---- columns ----
    op.add_column("products", sa.Column("product_type", sa.String(20), server_default="GOODS", nullable=False))
    op.add_column("products", sa.Column("is_inventory_tracked", sa.Boolean, server_default=sa.text("true"), nullable=False))
    op.add_column("products", sa.Column("average_cost", sa.BigInteger, server_default="0", nullable=False))

    op.alter_column("products", "price", new_column_name="selling_price")
    op.alter_column("products", "cost_price", new_column_name="purchase_price")
    op.execute("UPDATE products SET average_cost = purchase_price")
    op.alter_column("products", "tax_category_id", new_column_name="tax_category_code")

    op.execute("DROP INDEX IF EXISTS ix_products_status")
    op.drop_column("products", "status")

    # ---- SKU / barcode uniqueness among non-deleted rows ----
    op.execute("""
        UPDATE products p SET sku = p.sku || '-' || d.rn
        FROM (SELECT id, row_number() OVER (PARTITION BY store_id, sku ORDER BY created_at, id) AS rn
              FROM products WHERE is_deleted = false) d
        WHERE p.id = d.id AND d.rn > 1
    """)
    op.execute("""
        UPDATE products p SET barcode = NULL
        FROM (SELECT id, row_number() OVER (PARTITION BY store_id, barcode ORDER BY created_at, id) AS rn
              FROM products WHERE is_deleted = false AND barcode IS NOT NULL) d
        WHERE p.id = d.id AND d.rn > 1
    """)
    op.execute("DROP INDEX IF EXISTS ix_products_sku")
    op.execute("DROP INDEX IF EXISTS ix_products_barcode")
    op.create_index("uq_products_store_sku", "products", ["store_id", "sku"], unique=True,
                    postgresql_where=sa.text("is_deleted = false"))
    op.create_index("uq_products_store_barcode", "products", ["store_id", "barcode"], unique=True,
                    postgresql_where=sa.text("is_deleted = false AND barcode IS NOT NULL"))
    op.create_index("ix_products_store_business_status", "products", ["store_id", "business_status"])

    # ---- combo ----
    op.create_table(
        "combo_components",
        sa.Column("id", pg.UUID(as_uuid=True), primary_key=True),
        sa.Column("parent_product_id", pg.UUID(as_uuid=True),
                  sa.ForeignKey("products.id", ondelete="CASCADE"), nullable=False),
        sa.Column("component_product_id", pg.UUID(as_uuid=True),
                  sa.ForeignKey("products.id"), nullable=False),
        sa.Column("quantity", sa.Numeric(18, 3), server_default="1", nullable=False),
        sa.UniqueConstraint("parent_product_id", "component_product_id", name="uq_combo_parent_component"),
    )
    op.create_index("ix_combo_components_parent_product_id", "combo_components", ["parent_product_id"])
    op.create_index("ix_combo_components_component_product_id", "combo_components", ["component_product_id"])

    # ---- I-01 back-fill: cached stock vs ledger ----
    op.execute("""
        INSERT INTO stock_movements
            (id, store_id, product_id, movement_type, quantity, balance_after, unit_cost,
             ref_type, occurred_at, created_at)
        SELECT pg_temp.uuid7_gen(), p.store_id, p.id,
               CASE WHEN p.stock_quantity - COALESCE(m.s, 0) > 0 THEN 'ADJUST_IN' ELSE 'ADJUST_OUT' END,
               p.stock_quantity - COALESCE(m.s, 0), p.stock_quantity, p.average_cost,
               'MIGRATION', now(), now()
        FROM products p
        LEFT JOIN (SELECT product_id, SUM(quantity) AS s FROM stock_movements GROUP BY product_id) m
               ON m.product_id = p.id
        WHERE p.stock_quantity <> COALESCE(m.s, 0)
    """)


def downgrade() -> None:
    raise NotImplementedError("B5 renames columns and back-fills the stock ledger; restore from backup to revert.")
