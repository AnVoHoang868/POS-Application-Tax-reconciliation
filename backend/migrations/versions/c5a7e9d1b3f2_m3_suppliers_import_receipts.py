"""m3_suppliers_import_receipts

Module M3 (nhà cung cấp & nhập kho):
- document_sequences: bộ đếm mã chứng từ theo cửa hàng (PN000001...)
- inventory_batches: mã lô duy nhất theo (store_id, product_id, batch_code)
- suppliers: is_deleted -> deleted_at, CHECK current_debt >= 0
- Thay purchase_orders / purchase_order_items bằng import_receipts / import_receipt_details
- Tạo lại supplier_debts / supplier_debt_payments với khóa UUID, liên kết phiếu nhập
- stock_movements: cột seq (thứ tự ghi sổ do DB cấp) và index (product_id, seq), (ref_type, ref_id)

Sổ cái tiền, users.permissions, products.average_cost / purchase_price / product_type và đối soát
I-01 đã có ở b2c0de7a0002 / b3c0de7a0003 nên không làm lại ở đây.

An toàn dữ liệu: chỉ xóa bảng cũ khi bảng rỗng; có dữ liệu thì dừng migration.
Bảng hoặc cột đã có sẵn thì bỏ qua (DB tạo bằng create_all).

Revision ID: c5a7e9d1b3f2
Revises: b4c0de7a0004
Create Date: 2026-10-12 21:00:00.000000
"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql as pg


revision: str = "c5a7e9d1b3f2"
down_revision: Union[str, None] = "b4c0de7a0004"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None


def _inspector():
    return sa.inspect(op.get_bind())


def _cols(tbl: str) -> set[str]:
    return {c["name"] for c in _inspector().get_columns(tbl)}


def upgrade() -> None:
    conn = op.get_bind()
    insp = _inspector()
    tables = set(insp.get_table_names())

    # 1. document_sequences
    if "document_sequences" not in tables:
        op.create_table(
            "document_sequences",
            sa.Column("store_id", pg.UUID(as_uuid=True), sa.ForeignKey("stores.id"), primary_key=True),
            sa.Column("doc_type", sa.String(30), primary_key=True),
            sa.Column("last_value", sa.BigInteger, server_default="0", nullable=False),
        )

    # 2. inventory_batches: mỗi mã lô duy nhất theo sản phẩm trong cửa hàng
    uniques = {u["name"] for u in insp.get_unique_constraints("inventory_batches")}
    if "uq_inventory_batches_store_product_code" not in uniques:
        duplicates = conn.execute(sa.text("""
            SELECT count(*) FROM (
                SELECT 1 FROM inventory_batches
                GROUP BY store_id, product_id, batch_code HAVING count(*) > 1
            ) d
        """)).scalar()
        if duplicates:
            raise RuntimeError(
                f"inventory_batches có {duplicates} nhóm trùng (store_id, product_id, batch_code). "
                "Hãy gộp lô thủ công trước khi chạy migration."
            )
        op.create_unique_constraint(
            "uq_inventory_batches_store_product_code", "inventory_batches",
            ["store_id", "product_id", "batch_code"],
        )

    # 3. Bảng cấu trúc cũ của nhập kho / nợ NCC (chỉ xóa khi rỗng), theo thứ tự khóa ngoại
    old_tables = []
    if "supplier_debt_payments" in tables and "store_id" not in _cols("supplier_debt_payments"):
        old_tables.append("supplier_debt_payments")
    if "supplier_debts" in tables and "purchase_order_id" in _cols("supplier_debts"):
        old_tables.append("supplier_debts")
    old_tables += [t for t in ("purchase_order_items", "purchase_orders") if t in tables]
    for name in old_tables:
        rows = conn.execute(sa.text(f'SELECT count(*) FROM "{name}"')).scalar()
        if rows:
            raise RuntimeError(
                f"Bảng {name} còn {rows} dòng dữ liệu. Migration M3 chỉ thay bảng cũ khi rỗng; "
                "hãy chuyển dữ liệu sang import_receipts thủ công trước."
            )
    for name in old_tables:
        op.drop_table(name)
    tables = set(_inspector().get_table_names())

    # 4. suppliers: xóa mềm bằng deleted_at
    supplier_cols = _cols("suppliers")
    if "deleted_at" not in supplier_cols:
        op.add_column("suppliers", sa.Column("deleted_at", sa.DateTime(timezone=True), nullable=True))
    if "is_deleted" in supplier_cols:
        op.execute("UPDATE suppliers SET deleted_at = now() WHERE is_deleted AND deleted_at IS NULL")
        op.execute("DROP INDEX IF EXISTS ix_suppliers_is_deleted")
        op.drop_column("suppliers", "is_deleted")
    checks = {c["name"] for c in _inspector().get_check_constraints("suppliers")}
    if "ck_suppliers_current_debt" not in checks:
        op.create_check_constraint("ck_suppliers_current_debt", "suppliers", "current_debt >= 0")
    indexes = {i["name"] for i in _inspector().get_indexes("suppliers")}
    if "ix_suppliers_store_status" not in indexes:
        op.create_index("ix_suppliers_store_status", "suppliers", ["store_id", "status"],
                        postgresql_where=sa.text("deleted_at IS NULL"))

    # 5. import_receipts (khóa chính UUID do máy khách sinh để chống gửi trùng)
    if "import_receipts" not in tables:
        op.create_table(
            "import_receipts",
            sa.Column("id", pg.UUID(as_uuid=True), primary_key=True),
            sa.Column("store_id", pg.UUID(as_uuid=True), sa.ForeignKey("stores.id"), nullable=False),
            sa.Column("receipt_code", sa.String(50), nullable=False),
            sa.Column("supplier_id", sa.BigInteger, sa.ForeignKey("suppliers.id"), nullable=False),
            sa.Column("created_by", pg.UUID(as_uuid=True), sa.ForeignKey("users.id"), nullable=False),
            sa.Column("account_id", pg.UUID(as_uuid=True), sa.ForeignKey("accounts.id"), nullable=True),
            sa.Column("import_time", sa.DateTime(timezone=True), nullable=False),
            sa.Column("total_amount", sa.BigInteger, nullable=False),
            sa.Column("paid_amount", sa.BigInteger, nullable=False),
            sa.Column("debt_amount", sa.BigInteger, nullable=False),
            sa.Column("status", sa.String(20), server_default="COMPLETED", nullable=False),
            sa.Column("request_hash", sa.String(64), nullable=False),
            sa.Column("note", sa.Text, nullable=True),
            sa.Column("cancelled_at", sa.DateTime(timezone=True), nullable=True),
            sa.Column("cancelled_by", pg.UUID(as_uuid=True), sa.ForeignKey("users.id"), nullable=True),
            sa.Column("cancel_reason", sa.Text, nullable=True),
            sa.Column("created_at", sa.DateTime(timezone=True), server_default=sa.func.now(), nullable=False),
            sa.Column("updated_at", sa.DateTime(timezone=True), nullable=True),
            sa.UniqueConstraint("store_id", "receipt_code", name="uq_import_receipts_store_code"),
            sa.CheckConstraint(
                "total_amount >= 0 AND paid_amount >= 0 AND paid_amount <= total_amount "
                "AND debt_amount = total_amount - paid_amount",
                name="ck_import_receipts_amounts",
            ),
            sa.CheckConstraint("paid_amount = 0 OR account_id IS NOT NULL", name="ck_import_receipts_account"),
        )
        op.create_index("ix_import_receipts_store_time", "import_receipts", ["store_id", "import_time"])
        op.create_index("ix_import_receipts_store_supplier", "import_receipts", ["store_id", "supplier_id"])
        op.create_index("ix_import_receipts_store_status", "import_receipts", ["store_id", "status"])

    # 6. import_receipt_details
    if "import_receipt_details" not in tables:
        op.create_table(
            "import_receipt_details",
            sa.Column("id", pg.UUID(as_uuid=True), primary_key=True),
            sa.Column("import_receipt_id", pg.UUID(as_uuid=True), sa.ForeignKey("import_receipts.id"),
                      nullable=False),
            sa.Column("line_no", sa.SmallInteger, nullable=False),
            sa.Column("product_id", pg.UUID(as_uuid=True), sa.ForeignKey("products.id"), nullable=False),
            sa.Column("batch_id", pg.UUID(as_uuid=True), sa.ForeignKey("inventory_batches.id"), nullable=True),
            sa.Column("batch_code", sa.String(100), nullable=True),
            sa.Column("expiry_date", sa.Date, nullable=True),
            sa.Column("quantity", sa.Numeric(18, 3), nullable=False),
            sa.Column("unit_price", sa.BigInteger, nullable=False),
            sa.Column("amount", sa.BigInteger, nullable=False),
            sa.Column("prev_average_cost", sa.BigInteger, nullable=False),
            sa.Column("prev_purchase_price", sa.BigInteger, nullable=False),
            sa.UniqueConstraint("import_receipt_id", "line_no", name="uq_import_detail_line"),
            sa.CheckConstraint("quantity > 0 AND unit_price >= 0 AND amount >= 0", name="ck_import_detail_values"),
        )
        op.create_index("ix_import_receipt_details_product_id", "import_receipt_details", ["product_id"])

    # 7. supplier_debts (tối đa một khoản nợ cho mỗi phiếu nhập)
    if "supplier_debts" not in tables:
        op.create_table(
            "supplier_debts",
            sa.Column("id", pg.UUID(as_uuid=True), primary_key=True),
            sa.Column("store_id", pg.UUID(as_uuid=True), sa.ForeignKey("stores.id"), nullable=False),
            sa.Column("supplier_id", sa.BigInteger, sa.ForeignKey("suppliers.id"), nullable=False),
            sa.Column("import_receipt_id", pg.UUID(as_uuid=True), sa.ForeignKey("import_receipts.id"),
                      nullable=False, unique=True),
            sa.Column("total_amount", sa.BigInteger, nullable=False),
            sa.Column("paid_amount", sa.BigInteger, nullable=False),
            sa.Column("remain_amount", sa.BigInteger, nullable=False),
            sa.Column("due_date", sa.Date, nullable=True),
            sa.Column("status", sa.String(20), nullable=False),
            sa.Column("note", sa.Text, nullable=True),
            sa.Column("created_at", sa.DateTime(timezone=True), server_default=sa.func.now(), nullable=False),
            sa.Column("updated_at", sa.DateTime(timezone=True), nullable=True),
            sa.CheckConstraint(
                "total_amount > 0 AND paid_amount >= 0 AND paid_amount <= total_amount "
                "AND remain_amount = total_amount - paid_amount",
                name="ck_supplier_debts_amounts",
            ),
        )
        op.create_index("ix_supplier_debts_store_supplier_status", "supplier_debts",
                        ["store_id", "supplier_id", "status"])

    # 8. supplier_debt_payments (M7 dùng)
    if "supplier_debt_payments" not in tables:
        op.create_table(
            "supplier_debt_payments",
            sa.Column("id", pg.UUID(as_uuid=True), primary_key=True),
            sa.Column("store_id", pg.UUID(as_uuid=True), sa.ForeignKey("stores.id"), nullable=False),
            sa.Column("debt_id", pg.UUID(as_uuid=True), sa.ForeignKey("supplier_debts.id"), nullable=False),
            sa.Column("account_id", pg.UUID(as_uuid=True), sa.ForeignKey("accounts.id"), nullable=False),
            sa.Column("paid_amount", sa.BigInteger, nullable=False),
            sa.Column("payment_method", sa.String(50), nullable=False),
            sa.Column("payment_time", sa.DateTime(timezone=True), server_default=sa.func.now(), nullable=False),
            sa.Column("created_by", pg.UUID(as_uuid=True), sa.ForeignKey("users.id"), nullable=False),
            sa.Column("note", sa.Text, nullable=True),
        )
        op.create_index("ix_supplier_debt_payments_store_id", "supplier_debt_payments", ["store_id"])
        op.create_index("ix_supplier_debt_payments_debt_id", "supplier_debt_payments", ["debt_id"])
        op.create_index("ix_supplier_debt_payments_account_id", "supplier_debt_payments", ["account_id"])

    # 9. stock_movements: thứ tự ghi sổ thật (occurred_at do ứng dụng tự đặt nên không đủ tin cậy)
    if "seq" not in _cols("stock_movements"):
        op.add_column("stock_movements", sa.Column("seq", sa.BigInteger, nullable=True))
        op.execute("""
            UPDATE stock_movements m SET seq = o.rn
            FROM (SELECT id, row_number() OVER (ORDER BY occurred_at, created_at, id) AS rn
                  FROM stock_movements) o
            WHERE m.id = o.id
        """)
        op.execute("ALTER TABLE stock_movements ALTER COLUMN seq SET NOT NULL")
        op.execute("ALTER TABLE stock_movements ALTER COLUMN seq ADD GENERATED BY DEFAULT AS IDENTITY")
        op.execute("""
            SELECT setval(pg_get_serial_sequence('stock_movements', 'seq'), COALESCE(MAX(seq), 0) + 1, false)
            FROM stock_movements
        """)
    movement_indexes = {i["name"] for i in _inspector().get_indexes("stock_movements")}
    if "ix_stock_movements_product_seq" not in movement_indexes:
        op.create_index("ix_stock_movements_product_seq", "stock_movements", ["product_id", "seq"])
    if "ix_stock_movements_ref" not in movement_indexes:
        op.create_index("ix_stock_movements_ref", "stock_movements", ["ref_type", "ref_id"])


def downgrade() -> None:
    conn = op.get_bind()
    for name in ("supplier_debt_payments", "supplier_debts", "import_receipt_details", "import_receipts"):
        rows = conn.execute(sa.text(f'SELECT count(*) FROM "{name}"')).scalar()
        if rows:
            raise RuntimeError(f"Bảng {name} còn {rows} dòng dữ liệu; không hạ cấp được mà không mất dữ liệu.")
    for name in ("supplier_debt_payments", "supplier_debts", "import_receipt_details", "import_receipts"):
        op.drop_table(name)

    op.drop_index("ix_stock_movements_ref", table_name="stock_movements")
    op.drop_index("ix_stock_movements_product_seq", table_name="stock_movements")
    op.drop_column("stock_movements", "seq")

    # suppliers: trở lại cờ is_deleted
    op.add_column("suppliers", sa.Column("is_deleted", sa.Boolean, server_default=sa.text("false"), nullable=False))
    op.execute("UPDATE suppliers SET is_deleted = TRUE WHERE deleted_at IS NOT NULL")
    op.create_index("ix_suppliers_is_deleted", "suppliers", ["is_deleted"])
    op.drop_index("ix_suppliers_store_status", table_name="suppliers")
    op.drop_constraint("ck_suppliers_current_debt", "suppliers", type_="check")
    op.drop_column("suppliers", "deleted_at")

    # Cấu trúc cũ (rỗng) của nhập kho / nợ NCC, khóa ngoại UUID như sau b1c0de7a0001
    op.create_table(
        "purchase_orders",
        sa.Column("id", sa.BigInteger, primary_key=True, autoincrement=True),
        sa.Column("store_id", pg.UUID(as_uuid=True), sa.ForeignKey("stores.id"), nullable=False, index=True),
        sa.Column("supplier_id", sa.BigInteger, sa.ForeignKey("suppliers.id"), nullable=False, index=True),
        sa.Column("creator_id", pg.UUID(as_uuid=True), sa.ForeignKey("users.id"), nullable=False, index=True),
        sa.Column("received_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("total_amount", sa.BigInteger, server_default="0", nullable=False),
        sa.Column("paid_amount", sa.BigInteger, server_default="0", nullable=False),
        sa.Column("debt_amount", sa.BigInteger, server_default="0", nullable=False),
        sa.Column("status", sa.String(30), server_default="COMPLETED", nullable=False, index=True),
        sa.Column("note", sa.Text, nullable=True),
        sa.Column("created_at", sa.DateTime(timezone=True), server_default=sa.func.now(), nullable=False),
        sa.Column("updated_at", sa.DateTime(timezone=True), nullable=True),
    )
    op.create_table(
        "purchase_order_items",
        sa.Column("id", sa.BigInteger, primary_key=True, autoincrement=True),
        sa.Column("purchase_order_id", sa.BigInteger, sa.ForeignKey("purchase_orders.id", ondelete="CASCADE"),
                  nullable=False, index=True),
        sa.Column("product_id", pg.UUID(as_uuid=True), sa.ForeignKey("products.id"), nullable=False, index=True),
        sa.Column("batch_code", sa.String(100), nullable=True),
        sa.Column("expiry_date", sa.Date, nullable=True),
        sa.Column("quantity", sa.Numeric(18, 3), nullable=False),
        sa.Column("purchase_price", sa.BigInteger, server_default="0", nullable=False),
        sa.Column("amount", sa.BigInteger, server_default="0", nullable=False),
    )
    op.create_table(
        "supplier_debts",
        sa.Column("id", sa.BigInteger, primary_key=True, autoincrement=True),
        sa.Column("store_id", pg.UUID(as_uuid=True), sa.ForeignKey("stores.id"), nullable=False, index=True),
        sa.Column("supplier_id", sa.BigInteger, sa.ForeignKey("suppliers.id"), nullable=False, index=True),
        sa.Column("purchase_order_id", sa.BigInteger, sa.ForeignKey("purchase_orders.id"), nullable=False,
                  index=True),
        sa.Column("total_amount", sa.BigInteger, nullable=False),
        sa.Column("paid_amount", sa.BigInteger, server_default="0", nullable=False),
        sa.Column("remain_amount", sa.BigInteger, nullable=False),
        sa.Column("due_date", sa.DateTime(timezone=True), nullable=True),
        sa.Column("status", sa.String(30), server_default="UNPAID", nullable=False, index=True),
        sa.Column("note", sa.Text, nullable=True),
        sa.Column("created_at", sa.DateTime(timezone=True), server_default=sa.func.now(), nullable=False),
        sa.Column("updated_at", sa.DateTime(timezone=True), nullable=True),
    )
    op.create_table(
        "supplier_debt_payments",
        sa.Column("id", sa.BigInteger, primary_key=True, autoincrement=True),
        sa.Column("debt_id", sa.BigInteger, sa.ForeignKey("supplier_debts.id", ondelete="CASCADE"),
                  nullable=False, index=True),
        sa.Column("account_id", pg.UUID(as_uuid=True), sa.ForeignKey("accounts.id"), nullable=False, index=True),
        sa.Column("paid_amount", sa.BigInteger, nullable=False),
        sa.Column("payment_method", sa.String(50), nullable=False),
        sa.Column("payment_time", sa.DateTime(timezone=True), server_default=sa.func.now(), nullable=False),
        sa.Column("note", sa.Text, nullable=True),
    )

    op.drop_constraint("uq_inventory_batches_store_product_code", "inventory_batches", type_="unique")
    op.drop_table("document_sequences")
