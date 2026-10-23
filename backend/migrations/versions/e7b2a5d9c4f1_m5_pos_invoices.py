"""m5_pos_invoices

Module M5 (bán hàng & thanh toán): hóa đơn bán hàng mới.
- invoices: hóa đơn, khóa chính UUID do máy khách sinh (chống tạo trùng), mã HD-YYYYMMDD-NNNN duy nhất theo cửa hàng
- invoice_details: dòng hóa đơn (tách lô FEFO, combo cha/con, serial, bảo hành, ảnh chụp thuế và giá vốn)
- invoice_payments: các khoản thanh toán của hóa đơn (bảng `payments` cũ giữ nguyên tới khi dọn dẹp sau M8/M10/M11)

Bảng đã có sẵn (DB tạo bằng create_all) thì bỏ qua. Downgrade chỉ xóa khi bảng rỗng.

Revision ID: e7b2a5d9c4f1
Revises: d6a1f4c8e2b7
Create Date: 2026-10-23 10:00:00.000000
"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql as pg


revision: str = "e7b2a5d9c4f1"
down_revision: Union[str, Sequence[str], None] = "d6a1f4c8e2b7"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None

UUID = pg.UUID(as_uuid=True)
TZ = sa.DateTime(timezone=True)


def _bigint(name: str, **kw) -> sa.Column:
    return sa.Column(name, sa.BigInteger, nullable=False, server_default="0", **kw)


def _create_invoices() -> None:
    op.create_table(
        "invoices",
        sa.Column("id", UUID, primary_key=True),
        sa.Column("store_id", UUID, sa.ForeignKey("stores.id"), nullable=False),
        sa.Column("invoice_code", sa.String(100), nullable=False),
        sa.Column("device_id", sa.String(100)),
        sa.Column("created_by", UUID, sa.ForeignKey("users.id"), nullable=False),
        sa.Column("customer_id", UUID, sa.ForeignKey("customers.id")),
        sa.Column("voucher_id", UUID, sa.ForeignKey("vouchers.id")),
        sa.Column("voucher_code_snapshot", sa.String(100)),
        sa.Column("created_time", TZ, nullable=False),
        sa.Column("completed_at", TZ),
        sa.Column("pending_expires_at", TZ),
        sa.Column("cancelled_at", TZ),
        sa.Column("cancelled_by", UUID, sa.ForeignKey("users.id")),
        sa.Column("cancel_reason", sa.Text),
        _bigint("total_amount"),
        _bigint("voucher_discount_amount"),
        _bigint("manual_discount_amount"),
        _bigint("loyalty_discount_amount"),
        _bigint("discount_amount"),
        _bigint("payment_amount"),
        _bigint("paid_amount"),
        sa.Column("loyalty_points_earned", sa.Integer, nullable=False, server_default="0"),
        sa.Column("loyalty_points_redeemed", sa.Integer, nullable=False, server_default="0"),
        sa.Column("status", sa.String(30), nullable=False, server_default="PENDING_PAYMENT"),
        sa.Column("return_status", sa.String(20), nullable=False, server_default="NONE"),
        sa.Column("manual_discount_reason", sa.Text),
        sa.Column("note", sa.Text),
        sa.Column("request_hash", sa.String(64), nullable=False),
        sa.Column("updated_at", TZ, nullable=False, server_default=sa.func.now()),
        sa.UniqueConstraint("store_id", "invoice_code", name="uq_invoices_store_code"),
        sa.CheckConstraint(
            "total_amount >= 0 AND discount_amount >= 0 AND payment_amount >= 0 "
            "AND discount_amount = voucher_discount_amount + manual_discount_amount + loyalty_discount_amount "
            "AND payment_amount = total_amount - discount_amount",
            name="ck_invoices_amounts",
        ),
        sa.CheckConstraint("paid_amount >= 0 AND paid_amount <= payment_amount", name="ck_invoices_paid"),
    )
    op.create_index("ix_invoices_store_completed", "invoices", ["store_id", "completed_at"])
    op.create_index("ix_invoices_store_status", "invoices", ["store_id", "status"])
    op.create_index("ix_invoices_store_customer", "invoices", ["store_id", "customer_id"])
    op.create_index("ix_invoices_store_creator", "invoices", ["store_id", "created_by"])
    op.create_index("ix_invoices_pending_expiry", "invoices", ["pending_expires_at"],
                    postgresql_where=sa.text("status = 'PENDING_PAYMENT'"))


def _create_invoice_details() -> None:
    op.create_table(
        "invoice_details",
        sa.Column("id", UUID, primary_key=True),
        sa.Column("invoice_id", UUID, sa.ForeignKey("invoices.id", ondelete="CASCADE"), nullable=False),
        sa.Column("line_no", sa.Integer, nullable=False),
        sa.Column("line_type", sa.String(20), nullable=False, server_default="NORMAL"),
        sa.Column("parent_detail_id", UUID, sa.ForeignKey("invoice_details.id", ondelete="CASCADE")),
        sa.Column("product_id", UUID, sa.ForeignKey("products.id"), nullable=False),
        sa.Column("batch_id", UUID, sa.ForeignKey("inventory_batches.id")),
        sa.Column("quantity", sa.Numeric(18, 3), nullable=False),
        sa.Column("list_price", sa.BigInteger, nullable=False),
        sa.Column("selling_price", sa.BigInteger, nullable=False),
        sa.Column("price_override_reason", sa.Text),
        _bigint("cost_price"),
        _bigint("discount_amount"),
        sa.Column("amount", sa.BigInteger, nullable=False),
        sa.Column("tax_category_code", sa.String(50), sa.ForeignKey("tax_categories.id"), nullable=False),
        sa.Column("vat_rate_snapshot", sa.Numeric(6, 4), nullable=False),
        sa.Column("pit_rate_snapshot", sa.Numeric(6, 4), nullable=False),
        sa.Column("serial_number", sa.String(100)),
        sa.Column("warranty_days", sa.Integer, nullable=False, server_default="0"),
        sa.Column("warranty_start_date", TZ),
        sa.Column("warranty_end_date", TZ),
        sa.Column("returned_quantity", sa.Numeric(18, 3), nullable=False, server_default="0"),
        sa.CheckConstraint("quantity > 0 AND amount >= 0 AND discount_amount >= 0",
                           name="ck_invoice_details_amounts"),
        sa.CheckConstraint("returned_quantity >= 0 AND returned_quantity <= quantity",
                           name="ck_invoice_details_returned"),
    )
    op.create_index("ix_invoice_details_invoice", "invoice_details", ["invoice_id"])
    op.create_index("ix_invoice_details_product_serial", "invoice_details", ["product_id", "serial_number"])


def _create_invoice_payments() -> None:
    op.create_table(
        "invoice_payments",
        sa.Column("id", UUID, primary_key=True),
        sa.Column("store_id", UUID, sa.ForeignKey("stores.id"), nullable=False),
        sa.Column("invoice_id", UUID, sa.ForeignKey("invoices.id", ondelete="CASCADE"), nullable=False),
        sa.Column("account_id", UUID, sa.ForeignKey("accounts.id"), nullable=False),
        sa.Column("payment_method", sa.String(30), nullable=False),
        sa.Column("payment_amount", sa.BigInteger, nullable=False),
        sa.Column("tendered_amount", sa.BigInteger),
        sa.Column("change_amount", sa.BigInteger),
        sa.Column("transfer_code", sa.String(30)),
        sa.Column("status", sa.String(20), nullable=False, server_default="PENDING"),
        sa.Column("confirmation_source", sa.String(20)),
        sa.Column("confirmed_at", TZ),
        sa.Column("confirmed_by", UUID, sa.ForeignKey("users.id")),
        sa.Column("expires_at", TZ),
        _bigint("payment_fee"),
        sa.Column("note", sa.Text),
        sa.Column("created_at", TZ, nullable=False),
        sa.CheckConstraint("payment_amount > 0 AND payment_fee >= 0", name="ck_invoice_payments_amounts"),
    )
    op.create_index("ix_invoice_payments_invoice", "invoice_payments", ["invoice_id"])
    op.create_index("ix_invoice_payments_store_status", "invoice_payments", ["store_id", "status"])
    op.create_index("uq_invoice_payments_transfer_code", "invoice_payments", ["store_id", "transfer_code"],
                    unique=True, postgresql_where=sa.text("transfer_code IS NOT NULL"))


def upgrade() -> None:
    tables = set(sa.inspect(op.get_bind()).get_table_names())
    if "invoices" not in tables:
        _create_invoices()
    if "invoice_details" not in tables:
        _create_invoice_details()
    if "invoice_payments" not in tables:
        _create_invoice_payments()


def downgrade() -> None:
    conn = op.get_bind()
    tables = set(sa.inspect(conn).get_table_names())
    for name in ("invoice_payments", "invoice_details", "invoices"):
        if name in tables and conn.execute(sa.text(f'SELECT count(*) FROM "{name}"')).scalar():
            raise RuntimeError(f"Bảng {name} còn dữ liệu, không thể downgrade M5.")
    for name in ("invoice_payments", "invoice_details", "invoices"):
        if name in tables:
            op.drop_table(name)
