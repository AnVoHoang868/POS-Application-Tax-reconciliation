"""ids_to_uuidv7_for_store_user_account_category

Step B1 (PROJECT_MODULES_ROADMAP 3.3, decision D1): the primary keys of
stores, users, accounts and categories change from BIGINT identity to UUIDv7,
and every foreign key that references them follows.

Existing rows are preserved: each old id is mapped to a fresh time-ordered
UUIDv7 and all referencing columns are rewritten through that mapping.
Indexes (including unique ones) and foreign keys on the affected columns are
captured before the change and recreated afterwards.

Revision ID: b1c0de7a0001
Revises: ccfd1969b614
Create Date: 2026-10-05 10:00:00.000000

"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa


revision: str = "b1c0de7a0001"
down_revision: Union[str, None] = "ccfd1969b614"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None

TARGETS = ["stores", "users", "accounts", "categories"]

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


def _scalar_rows(conn, sql, **params):
    return conn.execute(sa.text(sql), params).fetchall()


def upgrade() -> None:
    conn = op.get_bind()
    conn.execute(sa.text(UUID7_FN))

    # 1. Foreign keys that reference the four tables.
    fks = _scalar_rows(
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

    # 2. Non-PK indexes touching any column we are about to rewrite.
    cols_by_table = {}
    for fk in fks:
        cols_by_table.setdefault(fk.tbl, set()).add(fk.col)
    index_defs = []
    for tbl, cols in cols_by_table.items():
        rows = _scalar_rows(
            conn,
            """
            SELECT i.indexname, i.indexdef
            FROM pg_indexes i
            WHERE i.schemaname = current_schema() AND i.tablename = :t
              AND i.indexname NOT IN (
                SELECT conname FROM pg_constraint WHERE contype IN ('p', 'u') AND conrelid = CAST(:t AS regclass))
            """,
            t=tbl,
        )
        for r in rows:
            if any(f"({c})" in r.indexdef or f"{c}," in r.indexdef or f", {c}" in r.indexdef
                   or f"({c}," in r.indexdef or f" {c})" in r.indexdef or f"({c} " in r.indexdef
                   for c in cols):
                index_defs.append((r.indexname, r.indexdef))
    uniq_defs = []
    for tbl, cols in cols_by_table.items():
        for r in _scalar_rows(
            conn,
            """SELECT conname, pg_get_constraintdef(oid) AS d FROM pg_constraint
               WHERE contype = 'u' AND conrelid = CAST(:t AS regclass)""",
            t=tbl,
        ):
            if any(c in r.d for c in cols):
                uniq_defs.append((tbl, r.conname, r.d))
    # Indexes on the PK tables themselves (e.g. unique username/store) that include FK cols
    # are already covered above because those tables hold FK columns too.

    # 3. Drop the foreign keys.
    for fk in fks:
        op.execute(sa.text(f'ALTER TABLE "{fk.tbl}" DROP CONSTRAINT "{fk.conname}"'))

    for tbl, name, _ in uniq_defs:
        op.execute(sa.text(f'ALTER TABLE "{tbl}" DROP CONSTRAINT "{name}"'))

    # 4. Drop captured indexes (they would be dropped with the columns anyway).
    for name, _ in index_defs:
        op.execute(sa.text(f'DROP INDEX IF EXISTS "{name}"'))

    # 5. New uuid keys for the four tables, keeping the old id for the mapping.
    for t in TARGETS:
        op.execute(sa.text(f'ALTER TABLE "{t}" ADD COLUMN new_id uuid'))
        op.execute(sa.text(f'UPDATE "{t}" SET new_id = pg_temp.uuid7_gen()'))

    # 6. Rewrite every referencing column through the mapping.
    for fk in fks:
        op.execute(sa.text(f'ALTER TABLE "{fk.tbl}" ADD COLUMN "{fk.col}__n" uuid'))
        op.execute(sa.text(
            f'UPDATE "{fk.tbl}" c SET "{fk.col}__n" = p.new_id '
            f'FROM "{fk.ref_tbl}" p WHERE c."{fk.col}" = p.id'))
        op.execute(sa.text(f'ALTER TABLE "{fk.tbl}" DROP COLUMN "{fk.col}"'))
        op.execute(sa.text(f'ALTER TABLE "{fk.tbl}" RENAME COLUMN "{fk.col}__n" TO "{fk.col}"'))
        if fk.notnull:
            op.execute(sa.text(f'ALTER TABLE "{fk.tbl}" ALTER COLUMN "{fk.col}" SET NOT NULL'))

    # 7. Swap primary keys.
    for t in TARGETS:
        pk = _scalar_rows(
            conn,
            "SELECT conname FROM pg_constraint WHERE contype='p' AND conrelid = CAST(:t AS regclass)",
            t=t,
        )[0].conname
        op.execute(sa.text(f'ALTER TABLE "{t}" DROP CONSTRAINT "{pk}"'))
        op.execute(sa.text(f'ALTER TABLE "{t}" DROP COLUMN id'))
        op.execute(sa.text(f'ALTER TABLE "{t}" RENAME COLUMN new_id TO id'))
        op.execute(sa.text(f'ALTER TABLE "{t}" ALTER COLUMN id SET NOT NULL'))
        op.execute(sa.text(f'ALTER TABLE "{t}" ADD CONSTRAINT "{t}_pkey" PRIMARY KEY (id)'))

    # 8. Restore foreign keys and indexes.
    for fk in fks:
        op.execute(sa.text(f'ALTER TABLE "{fk.tbl}" ADD CONSTRAINT "{fk.conname}" {fk[4]}'))
    for tbl, name, d in uniq_defs:
        op.execute(sa.text(f'ALTER TABLE "{tbl}" ADD CONSTRAINT "{name}" {d}'))
    for _, indexdef in index_defs:
        op.execute(sa.text(indexdef))


def downgrade() -> None:
    raise NotImplementedError(
        "B1 is a one-way key migration (bigint -> UUIDv7). Restore from backup to revert."
    )
