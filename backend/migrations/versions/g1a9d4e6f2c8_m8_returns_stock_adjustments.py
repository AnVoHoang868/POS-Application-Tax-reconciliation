"""m8_returns_stock_adjustments

M8 (đổi trả hàng & kiểm kê kho):
- `return_orders`, `return_order_details`: làm lại theo hóa đơn M5 (`invoice_id`, `return_code`, duyệt, `restock`...).
  Bảng cũ gắn với `orders` (mô hình đã thay bằng `invoices`); dữ liệu cũ bị bỏ vì không còn hóa đơn gốc để đối chiếu.
- `stock_adjustments`, `stock_adjustment_details`: GIỮ dữ liệu cũ (phiếu cũ đã áp dụng thành `APPROVED`, loại `COUNT`),
  thêm mã phiếu, loại, trạng thái DRAFT/APPROVED/CANCELLED, người duyệt, `counted_at`, `unit_cost`.

Nếu DB tạo bằng create_all (đã đúng lược đồ mới) thì bỏ qua từng bước.

Revision ID: g1a9d4e6f2c8
Revises: f1a8c3d5e7b9
Create Date: 2026-10-26 14:00:00.000000
"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql as pg


revision: str = "g1a9d4e6f2c8"
down_revision: Union[str, None] = "f1a8c3d5e7b9"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None


def _columns(insp, table: str) -> set[str]:
    if table not in insp.get_table_names():
        return set()
    return {c["name"] for c in insp.get_columns(table)}


def _create_return_tables() -> None:
    op.create_table(
        "return_orders",
        sa.Column("id", pg.UUID(as_uuid=True), primary_key=True),
        sa.Column("store_id", pg.UUID(as_uuid=True), sa.ForeignKey("stores.id"), nullable=False),
        sa.Column("return_code", sa.String(50), nullable=False),
        sa.Column("invoice_id", pg.UUID(as_uuid=True), sa.ForeignKey("invoices.id"), nullable=False),
        sa.Column("customer_id", pg.UUID(as_uuid=True), sa.ForeignKey("customers.id"), nullable=True),
        sa.Column("created_by", pg.UUID(as_uuid=True), sa.ForeignKey("users.id"), nullable=False),
        sa.Column("account_id", pg.UUID(as_uuid=True), sa.ForeignKey("accounts.id"), nullable=False),
        sa.Column("return_time", sa.DateTime(timezone=True), nullable=False),
        sa.Column("total_refund_amount", sa.BigInteger, nullable=False, server_default="0"),
        sa.Column("refund_method", sa.String(30), nullable=False),
        sa.Column("reason", sa.Text, nullable=True),
        sa.Column("status", sa.String(30), nullable=False, server_default="COMPLETED"),
        sa.Column("request_hash", sa.String(64), nullable=False),
        sa.Column("approved_by", pg.UUID(as_uuid=True), sa.ForeignKey("users.id"), nullable=True),
        sa.Column("approved_at", sa.DateTime(timezone=True), nullable=True),
        sa.Column("rejected_by", pg.UUID(as_uuid=True), sa.ForeignKey("users.id"), nullable=True),
        sa.Column("rejected_at", sa.DateTime(timezone=True), nullable=True),
        sa.Column("reject_reason", sa.Text, nullable=True),
        sa.Column("loyalty_points_reversed", sa.Integer, nullable=False, server_default="0"),
        sa.Column("loyalty_points_restored", sa.Integer, nullable=False, server_default="0"),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False, server_default=sa.func.now()),
        sa.Column("updated_at", sa.DateTime(timezone=True), nullable=False, server_default=sa.func.now()),
        sa.UniqueConstraint("store_id", "return_code", name="uq_return_orders_store_code"),
        sa.CheckConstraint("total_refund_amount >= 0", name="ck_return_orders_amount"),
    )
    op.create_index("ix_return_orders_store_time", "return_orders", ["store_id", "return_time"])
    op.create_index("ix_return_orders_store_invoice", "return_orders", ["store_id", "invoice_id"])
    op.create_index("ix_return_orders_store_status", "return_orders", ["store_id", "status"])

    op.create_table(
        "return_order_details",
        sa.Column("id", pg.UUID(as_uuid=True), primary_key=True),
        sa.Column("return_order_id", pg.UUID(as_uuid=True),
                  sa.ForeignKey("return_orders.id", ondelete="CASCADE"), nullable=False),
        sa.Column("line_no", sa.Integer, nullable=False),
        sa.Column("line_type", sa.String(20), nullable=False, server_default="NORMAL"),
        sa.Column("invoice_detail_id", pg.UUID(as_uuid=True), sa.ForeignKey("invoice_details.id"), nullable=False),
        sa.Column("product_id", pg.UUID(as_uuid=True), sa.ForeignKey("products.id"), nullable=False),
        sa.Column("batch_id", pg.UUID(as_uuid=True), sa.ForeignKey("inventory_batches.id"), nullable=True),
        sa.Column("quantity", sa.Numeric(18, 3), nullable=False),
        sa.Column("refund_price", sa.BigInteger, nullable=False),
        sa.Column("amount", sa.BigInteger, nullable=False),
        sa.Column("unit_cost", sa.BigInteger, nullable=False, server_default="0"),
        sa.Column("restock", sa.Boolean, nullable=False, server_default="true"),
        sa.Column("serial_number", sa.String(100), nullable=True),
        sa.Column("reason", sa.Text, nullable=True),
        sa.UniqueConstraint("return_order_id", "line_no", name="uq_return_order_details_line"),
        sa.CheckConstraint("quantity > 0 AND refund_price >= 0 AND amount >= 0",
                           name="ck_return_order_details_values"),
    )
    op.create_index("ix_return_order_details_invoice_detail", "return_order_details", ["invoice_detail_id"])


def upgrade() -> None:
    bind = op.get_bind()
    insp = sa.inspect(bind)

    # ---- Trả hàng ----
    if "invoice_id" not in _columns(insp, "return_orders"):
        op.execute("DROP TABLE IF EXISTS return_order_details CASCADE")
        op.execute("DROP TABLE IF EXISTS return_orders CASCADE")
        _create_return_tables()

    # ---- Kiểm kê ----
    cols = _columns(insp, "stock_adjustments")
    if "adjustment_code" not in cols:
        op.add_column("stock_adjustments", sa.Column("adjustment_code", sa.String(50), nullable=True))
        op.add_column("stock_adjustments", sa.Column(
            "adjustment_type", sa.String(20), nullable=False, server_default="COUNT"))
        op.add_column("stock_adjustments", sa.Column(
            "request_hash", sa.String(64), nullable=False, server_default=""))
        for name in ("approved_by", "cancelled_by"):
            op.add_column("stock_adjustments", sa.Column(
                name, pg.UUID(as_uuid=True), sa.ForeignKey("users.id"), nullable=True))
        op.add_column("stock_adjustments", sa.Column("approved_at", sa.DateTime(timezone=True), nullable=True))
        op.add_column("stock_adjustments", sa.Column("cancelled_at", sa.DateTime(timezone=True), nullable=True))
        op.add_column("stock_adjustments", sa.Column("cancel_reason", sa.Text, nullable=True))
        op.add_column("stock_adjustments", sa.Column("updated_at", sa.DateTime(timezone=True), nullable=True))

        # Phiếu cũ đã ghi đè tồn khi tạo: coi là đã duyệt
        op.execute("""
            UPDATE stock_adjustments
               SET status = 'APPROVED', approved_by = created_by, approved_at = adjustment_time
             WHERE status = 'COMPLETED'
        """)
        op.execute("""
            WITH numbered AS (
                SELECT id, ROW_NUMBER() OVER (PARTITION BY store_id ORDER BY created_at, id) AS rn
                  FROM stock_adjustments
            )
            UPDATE stock_adjustments s
               SET adjustment_code = 'KK' || LPAD(n.rn::text, 6, '0')
              FROM numbered n WHERE n.id = s.id
        """)
        op.execute("""
            INSERT INTO document_sequences (store_id, doc_type, last_value)
            SELECT store_id, 'STOCK_ADJUSTMENT', COUNT(*) FROM stock_adjustments GROUP BY store_id
            ON CONFLICT (store_id, doc_type) DO UPDATE SET last_value = EXCLUDED.last_value
        """)
        op.alter_column("stock_adjustments", "adjustment_code", nullable=False)
        op.create_unique_constraint("uq_stock_adjustments_store_code", "stock_adjustments",
                                    ["store_id", "adjustment_code"])
        op.create_index("ix_stock_adjustments_store_status", "stock_adjustments", ["store_id", "status"])
        op.create_index("ix_stock_adjustments_store_time", "stock_adjustments", ["store_id", "adjustment_time"])

    dcols = _columns(insp, "stock_adjustment_details")
    if "counted_at" not in dcols:
        op.add_column("stock_adjustment_details", sa.Column(
            "line_no", sa.SmallInteger, nullable=False, server_default="1"))
        op.add_column("stock_adjustment_details", sa.Column("counted_at", sa.DateTime(timezone=True), nullable=True))
        op.add_column("stock_adjustment_details", sa.Column(
            "unit_cost", sa.BigInteger, nullable=False, server_default="0"))
        op.execute("""
            WITH numbered AS (
                SELECT id, ROW_NUMBER() OVER (PARTITION BY adjustment_id ORDER BY id) AS rn
                  FROM stock_adjustment_details
            )
            UPDATE stock_adjustment_details d SET line_no = n.rn FROM numbered n WHERE n.id = d.id
        """)
        op.execute("""
            UPDATE stock_adjustment_details d SET counted_at = s.adjustment_time
              FROM stock_adjustments s WHERE s.id = d.adjustment_id
        """)
        op.alter_column("stock_adjustment_details", "counted_at", nullable=False,
                        server_default=sa.func.now())
        op.create_unique_constraint("uq_stock_adjustment_details_line", "stock_adjustment_details",
                                    ["adjustment_id", "line_no"])
        op.create_check_constraint("ck_stock_adjustment_details_actual", "stock_adjustment_details",
                                   "actual_quantity >= 0")


def downgrade() -> None:
    op.drop_constraint("ck_stock_adjustment_details_actual", "stock_adjustment_details", type_="check")
    op.drop_constraint("uq_stock_adjustment_details_line", "stock_adjustment_details", type_="unique")
    for col in ("unit_cost", "counted_at", "line_no"):
        op.drop_column("stock_adjustment_details", col)

    op.drop_index("ix_stock_adjustments_store_time", table_name="stock_adjustments")
    op.drop_index("ix_stock_adjustments_store_status", table_name="stock_adjustments")
    op.drop_constraint("uq_stock_adjustments_store_code", "stock_adjustments", type_="unique")
    op.execute("UPDATE stock_adjustments SET status = 'COMPLETED' WHERE status = 'APPROVED'")
    for col in ("updated_at", "cancel_reason", "cancelled_at", "approved_at", "cancelled_by", "approved_by",
                "request_hash", "adjustment_type", "adjustment_code"):
        op.drop_column("stock_adjustments", col)

    # Bảng trả hàng cũ (gắn với `orders`), rỗng
    op.drop_table("return_order_details")
    op.drop_table("return_orders")
    op.create_table(
        "return_orders",
        sa.Column("id", pg.UUID(as_uuid=True), primary_key=True),
        sa.Column("store_id", pg.UUID(as_uuid=True), sa.ForeignKey("stores.id"), nullable=False),
        sa.Column("order_id", pg.UUID(as_uuid=True), sa.ForeignKey("orders.id"), nullable=False),
        sa.Column("customer_id", pg.UUID(as_uuid=True), sa.ForeignKey("customers.id"), nullable=True),
        sa.Column("created_by", pg.UUID(as_uuid=True), sa.ForeignKey("users.id"), nullable=False),
        sa.Column("account_id", pg.UUID(as_uuid=True), sa.ForeignKey("accounts.id"), nullable=False),
        sa.Column("return_time", sa.DateTime(timezone=True), nullable=False, server_default=sa.func.now()),
        sa.Column("total_refund_amount", sa.BigInteger, nullable=False, server_default="0"),
        sa.Column("refund_method", sa.String(50), nullable=False),
        sa.Column("reason", sa.Text, nullable=True),
        sa.Column("status", sa.String(30), nullable=False, server_default="COMPLETED"),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False, server_default=sa.func.now()),
    )
    op.create_table(
        "return_order_details",
        sa.Column("id", sa.BigInteger, primary_key=True, autoincrement=True),
        sa.Column("return_order_id", pg.UUID(as_uuid=True),
                  sa.ForeignKey("return_orders.id", ondelete="CASCADE"), nullable=False),
        sa.Column("product_id", pg.UUID(as_uuid=True), sa.ForeignKey("products.id"), nullable=False),
        sa.Column("quantity", sa.Numeric(18, 3), nullable=False),
        sa.Column("refund_price", sa.BigInteger, nullable=False),
        sa.Column("amount", sa.BigInteger, nullable=False),
    )
