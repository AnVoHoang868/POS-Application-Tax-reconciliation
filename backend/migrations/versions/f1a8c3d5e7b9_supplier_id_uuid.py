"""supplier_id_uuid

Đổi khóa nhà cung cấp từ BIGINT sang UUID (khớp DATABASE_SPECIFICATION: supplierId uuid):
- suppliers.id
- import_receipts.supplier_id
- supplier_debts.supplier_id

Dữ liệu hiện có được GIỮ NGUYÊN: mỗi NCC cũ nhận một UUID mới, các phiếu nhập / khoản nợ
trỏ lại đúng NCC đó. Nếu suppliers.id đã là UUID (DB tạo bằng create_all) thì bỏ qua.

Revision ID: f1a8c3d5e7b9
Revises: e7b2a5d9c4f1
Create Date: 2026-10-26 09:00:00.000000
"""
import uuid
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql as pg


revision: str = "f1a8c3d5e7b9"
down_revision: Union[str, None] = "e7b2a5d9c4f1"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None

CHILD_TABLES = ("import_receipts", "supplier_debts")


def _referencing_fks(insp) -> list[tuple[str, str]]:
    """(bảng, tên FK) của mọi khóa ngoại trỏ tới suppliers."""
    result = []
    for table in insp.get_table_names():
        for fk in insp.get_foreign_keys(table):
            if fk["referred_table"] == "suppliers" and fk.get("name"):
                result.append((table, fk["name"]))
    return result


def upgrade() -> None:
    conn = op.get_bind()
    insp = sa.inspect(conn)
    id_col = next(c for c in insp.get_columns("suppliers") if c["name"] == "id")
    if isinstance(id_col["type"], pg.UUID):
        return

    # 1. UUID mới cho từng NCC
    op.add_column("suppliers", sa.Column("new_id", pg.UUID(as_uuid=True), nullable=True))
    for (old_id,) in conn.execute(sa.text("SELECT id FROM suppliers")).fetchall():
        conn.execute(sa.text("UPDATE suppliers SET new_id = :n WHERE id = :o"),
                     {"n": uuid.uuid4(), "o": old_id})
    op.alter_column("suppliers", "new_id", nullable=False)

    # 2. Cột supplier_id mới ở bảng con, ánh xạ qua NCC cũ
    for table in CHILD_TABLES:
        op.add_column(table, sa.Column("new_supplier_id", pg.UUID(as_uuid=True), nullable=True))
        op.execute(
            f"UPDATE {table} t SET new_supplier_id = s.new_id FROM suppliers s WHERE s.id = t.supplier_id"
        )
        op.alter_column(table, "new_supplier_id", nullable=False)

    # 3. Gỡ khóa ngoại cũ, bỏ cột cũ, đổi tên cột mới
    for table, fk_name in _referencing_fks(insp):
        op.drop_constraint(fk_name, table, type_="foreignkey")
    for table in CHILD_TABLES:
        op.execute(f"DROP INDEX IF EXISTS ix_{table}_store_supplier")
        op.execute(f"DROP INDEX IF EXISTS ix_{table}_supplier_id")
        op.drop_column(table, "supplier_id")
        op.alter_column(table, "new_supplier_id", new_column_name="supplier_id")

    pk = insp.get_pk_constraint("suppliers")["name"] or "suppliers_pkey"
    op.drop_constraint(pk, "suppliers", type_="primary")
    op.drop_column("suppliers", "id")
    op.alter_column("suppliers", "new_id", new_column_name="id")
    op.create_primary_key("suppliers_pkey", "suppliers", ["id"])

    # 4. Khóa ngoại và index mới
    for table in CHILD_TABLES:
        op.create_foreign_key(f"{table}_supplier_id_fkey", table, "suppliers", ["supplier_id"], ["id"])
    op.create_index("ix_import_receipts_store_supplier", "import_receipts", ["store_id", "supplier_id"])
    op.create_index("ix_supplier_debts_store_supplier_status", "supplier_debts",
                    ["store_id", "supplier_id", "status"])


def downgrade() -> None:
    raise RuntimeError(
        "Không hạ cấp được: khóa UUID của nhà cung cấp không đổi ngược về BIGINT mà không mất liên kết."
    )
