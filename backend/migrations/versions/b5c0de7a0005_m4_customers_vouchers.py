"""m4_customers_vouchers

Module M4 (ROADMAP 6.4): customers and vouchers move to UUIDv7 keys, customers get
`loyalty_points` and a per-store unique phone, vouchers get structured conditions
(`max_discount_amount`, `min_order_amount`, `usage_limit`, `per_customer_limit`, `used_count`).

Existing rows are kept: old bigint ids are mapped to fresh UUIDv7 values and the columns that
reference them (`orders.customer_id`, `orders.voucher_id`, `return_orders.customer_id`) follow.
Voucher codes are upper-cased (codes are case-insensitive); the free-text `condition` column is dropped.

Revision ID: b5c0de7a0005
Revises: b4c0de7a0004
Create Date: 2026-10-13 09:00:00.000000

"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa


revision: str = "b5c0de7a0005"
down_revision: Union[str, None] = "b4c0de7a0004"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None

TARGETS = ["customers", "vouchers"]

UUID7_FN = """
CREATE OR REPLACE FUNCTION pg_temp.uuid7_gen() RETURNS uuid AS $$
  SELECT encode(
    set_bit(
      set_bit(
        overlay(uuid_send(gen_random_uuid())
                placing substring(int8send(floor(extract(epoch FROM clock_timestamp()) * 1000)::bigint) FROM 3)
                FROM 1 FOR 6),
        52, 1),
      53, 1),
    'hex')::uuid;
$$ LANGUAGE sql VOLATILE;
"""


def _rows(conn, sql, **params):
    return conn.execute(sa.text(sql), params).fetchall()


def _convert_ids(conn) -> None:
    """Same technique as b1c0de7a0001, limited to customers / vouchers."""
    conn.execute(sa.text(UUID7_FN))
    fks = _rows(
        conn,
        """
        SELECT c.conname, cl.relname AS tbl, a.attname AS col, rt.relname AS ref_tbl,
               pg_get_constraintdef(c.oid) AS def, a.attnotnull AS notnull
        FROM pg_constraint c
        JOIN pg_class cl ON cl.oid = c.conrelid
        JOIN pg_class rt ON rt.oid = c.confrelid
        JOIN pg_namespace n ON n.oid = cl.relnamespace
        JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = c.conkey[1]
        WHERE c.contype = 'f' AND n.nspname = current_schema()
          AND rt.relname = ANY(:targets) AND array_length(c.conkey, 1) = 1
        """,
        targets=TARGETS,
    )
    # Indexes on the referencing columns are dropped with the column and recreated afterwards.
    index_defs = []
    for tbl, col in {(fk.tbl, fk.col) for fk in fks}:
        for r in _rows(
            conn,
            """
            SELECT i.indexname, i.indexdef FROM pg_indexes i
            WHERE i.schemaname = current_schema() AND i.tablename = :t
              AND i.indexname NOT IN (
                SELECT conname FROM pg_constraint WHERE contype IN ('p', 'u') AND conrelid = CAST(:t AS regclass))
            """,
            t=tbl,
        ):
            if f"({col})" in r.indexdef:
                index_defs.append((r.indexname, r.indexdef))

    for fk in fks:
        op.execute(sa.text(f'ALTER TABLE "{fk.tbl}" DROP CONSTRAINT "{fk.conname}"'))
    for name, _ in index_defs:
        op.execute(sa.text(f'DROP INDEX IF EXISTS "{name}"'))

    for t in TARGETS:
        op.execute(sa.text(f'ALTER TABLE "{t}" ADD COLUMN new_id uuid'))
        op.execute(sa.text(f'UPDATE "{t}" SET new_id = pg_temp.uuid7_gen()'))

    for fk in fks:
        op.execute(sa.text(f'ALTER TABLE "{fk.tbl}" ADD COLUMN "{fk.col}__n" uuid'))
        op.execute(sa.text(
            f'UPDATE "{fk.tbl}" c SET "{fk.col}__n" = p.new_id '
            f'FROM "{fk.ref_tbl}" p WHERE c."{fk.col}" = p.id'))
        op.execute(sa.text(f'ALTER TABLE "{fk.tbl}" DROP COLUMN "{fk.col}"'))
        op.execute(sa.text(f'ALTER TABLE "{fk.tbl}" RENAME COLUMN "{fk.col}__n" TO "{fk.col}"'))
        if fk.notnull:
            op.execute(sa.text(f'ALTER TABLE "{fk.tbl}" ALTER COLUMN "{fk.col}" SET NOT NULL'))

    for t in TARGETS:
        pk = _rows(conn, "SELECT conname FROM pg_constraint WHERE contype='p' AND conrelid = CAST(:t AS regclass)",
                   t=t)[0].conname
        op.execute(sa.text(f'ALTER TABLE "{t}" DROP CONSTRAINT "{pk}"'))
        op.execute(sa.text(f'ALTER TABLE "{t}" DROP COLUMN id'))
        op.execute(sa.text(f'ALTER TABLE "{t}" RENAME COLUMN new_id TO id'))
        op.execute(sa.text(f'ALTER TABLE "{t}" ALTER COLUMN id SET NOT NULL'))
        op.execute(sa.text(f'ALTER TABLE "{t}" ADD CONSTRAINT "{t}_pkey" PRIMARY KEY (id)'))

    for fk in fks:
        op.execute(sa.text(f'ALTER TABLE "{fk.tbl}" ADD CONSTRAINT "{fk.conname}" {fk[4]}'))
    for _, indexdef in index_defs:
        op.execute(sa.text(indexdef))


def upgrade() -> None:
    conn = op.get_bind()
    _convert_ids(conn)

    # --- customers
    op.add_column("customers", sa.Column("loyalty_points", sa.Integer(), server_default="0", nullable=False))
    op.create_check_constraint("ck_customers_points_non_negative", "customers", "loyalty_points >= 0")
    op.execute(sa.text("DROP INDEX IF EXISTS ix_customers_phone"))
    # Existing duplicates among live customers would block the unique index: keep the oldest, clear the rest.
    op.execute(sa.text("""
        UPDATE customers c SET phone = NULL
        WHERE c.phone IS NOT NULL AND c.is_deleted = false AND EXISTS (
            SELECT 1 FROM customers o
            WHERE o.store_id = c.store_id AND o.phone = c.phone AND o.is_deleted = false
              AND (o.created_at, o.id) < (c.created_at, c.id))
    """))
    op.create_index("uq_customers_store_phone", "customers", ["store_id", "phone"], unique=True,
                    postgresql_where=sa.text("is_deleted = false AND phone IS NOT NULL"))

    # --- vouchers
    op.add_column("vouchers", sa.Column("max_discount_amount", sa.BigInteger(), nullable=True))
    op.add_column("vouchers", sa.Column("min_order_amount", sa.BigInteger(), server_default="0", nullable=False))
    op.add_column("vouchers", sa.Column("usage_limit", sa.Integer(), nullable=True))
    op.add_column("vouchers", sa.Column("per_customer_limit", sa.Integer(), nullable=True))
    op.add_column("vouchers", sa.Column("used_count", sa.Integer(), server_default="0", nullable=False))
    op.create_check_constraint("ck_vouchers_used_non_negative", "vouchers", "used_count >= 0")
    op.execute(sa.text("UPDATE vouchers SET code = upper(code)"))
    op.execute(sa.text("ALTER TABLE vouchers DROP CONSTRAINT IF EXISTS uq_vouchers_store_code"))
    op.execute(sa.text("DROP INDEX IF EXISTS ix_vouchers_code"))
    op.create_index("uq_vouchers_store_code", "vouchers", ["store_id", "code"], unique=True)
    op.drop_column("vouchers", "condition")
    op.drop_column("vouchers", "is_deleted")


def downgrade() -> None:
    raise NotImplementedError(
        "M4 is a one-way key migration (bigint -> UUIDv7). Restore from backup to revert."
    )
