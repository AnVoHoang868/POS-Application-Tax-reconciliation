"""m10_bank_reconciliation

M10 (đối soát ngân hàng bằng nhập sao kê): làm lại `bank_transactions` và `reconciliations` theo
DATABASE_SPECIFICATION 3.9 (khóa UUID, liên kết tới `invoice_payments` thay vì tổng đơn hàng), và xóa
`reconciliation_exceptions` (thiết kế cũ, kết quả lệch nay nằm ngay trong `reconciliations`).

Dữ liệu cũ: ba bảng này chỉ từng được ghi bởi webhook SePay cũ (không xác thực, không gắn cửa hàng), nên dòng
có `store_id IS NULL` là dữ liệu thử, không thuộc cửa hàng nào và bị xóa cùng bảng. Điều kiện DỪNG (không đổi gì):
`bank_transactions` hoặc `reconciliations` cũ có dòng mang `store_id` (dữ liệu thật của một cửa hàng, cần kế
hoạch chuyển đổi riêng).

Nếu DB tạo bằng create_all (đã đúng lược đồ mới) thì bỏ qua.

downgrade(): DỪNG nếu bảng mới còn dòng (xóa sẽ làm mất chứng từ đối soát); ngược lại dựng lại ba bảng theo
hình dạng cũ.

Revision ID: m10a1b2c3d4e5
Revises: c0e2a4b6d8f1
Create Date: 2026-11-17 10:00:00.000000
"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql as pg


revision: str = "m10a1b2c3d4e5"
down_revision: Union[str, None] = "c0e2a4b6d8f1"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None

OLD_TABLES = ("reconciliation_exceptions", "reconciliations", "bank_transactions")  # thứ tự xóa theo khóa ngoại


def _uuid(name: str, fk: str | None = None, **kw) -> sa.Column:
    args = [sa.ForeignKey(fk)] if fk else []
    return sa.Column(name, pg.UUID(as_uuid=True), *args, **kw)


def _ts(name: str, **kw) -> sa.Column:
    return sa.Column(name, sa.DateTime(timezone=True), **kw)


def _count(bind, sql: str) -> int:
    return int(bind.execute(sa.text(sql)).scalar() or 0)


def _create_new_tables() -> None:
    op.create_table(
        "bank_transactions",
        _uuid("id", primary_key=True),
        _uuid("store_id", "stores.id", nullable=False),
        _uuid("account_id", "accounts.id", nullable=False),
        sa.Column("source_transaction_id", sa.String(255), nullable=False),
        _ts("transaction_time", nullable=False),
        _ts("imported_at", nullable=False),
        sa.Column("amount", sa.BigInteger, nullable=False),
        sa.Column("balance_after_txn", sa.BigInteger, nullable=True),
        sa.Column("description", sa.Text, nullable=True),
        sa.Column("transaction_type", sa.String(10), nullable=False),
        sa.Column("data_source", sa.String(20), nullable=False),
        _uuid("import_batch_id", nullable=True),
        sa.Column("batch_seq", sa.Integer, nullable=False, server_default="0"),
        sa.Column("raw_payload", pg.JSONB, nullable=True),
        sa.UniqueConstraint("account_id", "source_transaction_id", name="uq_bank_transactions_account_source"),
        sa.CheckConstraint("amount > 0", name="ck_bank_transactions_amount"),
        sa.CheckConstraint("transaction_type IN ('CREDIT','DEBIT')", name="ck_bank_transactions_type"),
    )
    op.create_index("ix_bank_transactions_store_time", "bank_transactions", ["store_id", "transaction_time"])
    op.create_index("ix_bank_transactions_batch", "bank_transactions", ["import_batch_id"])

    op.create_table(
        "reconciliations",
        _uuid("id", primary_key=True),
        _uuid("store_id", "stores.id", nullable=False),
        _uuid("bank_transaction_id", "bank_transactions.id", nullable=False, unique=True),
        _uuid("payment_id", "invoice_payments.id", nullable=True),
        _uuid("invoice_id", "invoices.id", nullable=True),
        _ts("reconciliation_time", nullable=False),
        sa.Column("result", sa.String(20), nullable=False),
        sa.Column("expected_amount", sa.BigInteger, nullable=False, server_default="0"),
        sa.Column("actual_amount", sa.BigInteger, nullable=False, server_default="0"),
        sa.Column("difference_amount", sa.BigInteger, nullable=False, server_default="0"),
        sa.Column("discrepancy_reason", sa.String(50), nullable=True),
        sa.Column("processing_status", sa.String(20), nullable=False),
        sa.Column("resolution_action", sa.String(30), nullable=True),
        sa.Column("non_revenue_reason", sa.String(30), nullable=True),
        sa.Column("resolution_note", sa.Text, nullable=True),
        _uuid("expense_id", "expenses.id", nullable=True),
        _uuid("processed_by", "users.id", nullable=True),
        _ts("processed_at", nullable=True),
    )
    op.create_index("ix_reconciliations_store_result", "reconciliations",
                    ["store_id", "result", "processing_status"])
    op.create_index("ix_reconciliations_payment", "reconciliations", ["payment_id"])


def _create_old_tables() -> None:
    """Hình dạng trước M10, để downgrade về đúng lược đồ mà mã cũ cần."""
    op.create_table(
        "bank_transactions",
        _uuid("id", primary_key=True),
        _uuid("store_id", "stores.id", nullable=True),
        _uuid("account_id", "accounts.id", nullable=True),
        sa.Column("bank_ref", sa.String(100), nullable=False),
        sa.Column("gateway", sa.String(50), nullable=False),
        sa.Column("account_number", sa.String(50), nullable=False),
        sa.Column("amount", sa.BigInteger, nullable=False),
        sa.Column("description", sa.String(500), nullable=False),
        _ts("transaction_time", nullable=False),
        sa.Column("transaction_type", sa.String(30), nullable=False),
        sa.Column("data_source", sa.String(100), nullable=True),
        sa.Column("status", sa.String(50), nullable=False),
        sa.Column("raw_payload", pg.JSONB, nullable=False),
        _ts("created_at", nullable=False, server_default=sa.func.now()),
    )
    op.create_index("ix_bank_transactions_bank_ref", "bank_transactions", ["bank_ref"], unique=True)
    for col in ("store_id", "account_id", "status"):
        op.create_index(f"ix_bank_transactions_{col}", "bank_transactions", [col])

    op.create_table(
        "reconciliations",
        sa.Column("id", sa.BigInteger, primary_key=True, autoincrement=True),
        _uuid("store_id", "stores.id", nullable=True),
        _uuid("order_id", "orders.id", nullable=True),
        _uuid("bank_transaction_id", "bank_transactions.id", nullable=False),
        _ts("reconciled_at", nullable=False, server_default=sa.func.now()),
        sa.Column("expected_amount", sa.BigInteger, nullable=False),
        sa.Column("actual_amount", sa.BigInteger, nullable=False),
        sa.Column("discrepancy_amount", sa.BigInteger, nullable=False),
        sa.Column("result", sa.String(50), nullable=False),
        sa.Column("discrepancy_reason", sa.Text, nullable=True),
        _uuid("handled_by", "users.id", nullable=True),
        _ts("handled_at", nullable=True),
        sa.Column("handling_status", sa.String(30), nullable=False),
        sa.Column("note", sa.Text, nullable=True),
        _ts("created_at", nullable=False, server_default=sa.func.now()),
        _ts("updated_at", nullable=True),
    )
    for col in ("store_id", "order_id", "bank_transaction_id", "handling_status"):
        op.create_index(f"ix_reconciliations_{col}", "reconciliations", [col])

    op.create_table(
        "reconciliation_exceptions",
        _uuid("id", primary_key=True),
        _uuid("bank_transaction_id", "bank_transactions.id", nullable=False),
        _uuid("order_id", "orders.id", nullable=True),
        sa.Column("exception_type", sa.String(50), nullable=False),
        sa.Column("expected_amount", sa.BigInteger, nullable=False),
        sa.Column("actual_amount", sa.BigInteger, nullable=False),
        sa.Column("amount_difference", sa.BigInteger, nullable=False),
        sa.Column("status", sa.String(50), nullable=False),
        sa.Column("note", sa.String(500), nullable=True),
        _ts("created_at", nullable=False),
    )
    op.create_index("ix_reconciliation_exceptions_status", "reconciliation_exceptions", ["status"])


def upgrade() -> None:
    bind = op.get_bind()
    insp = sa.inspect(bind)
    tables = set(insp.get_table_names())
    if "bank_transactions" in tables and "source_transaction_id" in {
            c["name"] for c in insp.get_columns("bank_transactions")}:
        return  # dựng bằng create_all: đã đúng lược đồ mới

    owned = {t: _count(bind, f"SELECT count(*) FROM {t} WHERE store_id IS NOT NULL")
             for t in ("bank_transactions", "reconciliations") if t in tables}
    if any(owned.values()):
        raise RuntimeError(
            "Không thể nâng cấp lược đồ đối soát M10: bảng cũ còn dữ liệu gắn với cửa hàng "
            f"({', '.join(f'{t}={n} dòng' for t, n in owned.items())}). Cần kế hoạch chuyển đổi riêng "
            "(gán tài khoản ngân hàng, mã giao dịch nguồn); không tự đoán.")
    for table in OLD_TABLES:
        if table in tables:
            op.drop_table(table)
    _create_new_tables()


def downgrade() -> None:
    bind = op.get_bind()
    rows = {t: _count(bind, f"SELECT count(*) FROM {t}") for t in ("reconciliations", "bank_transactions")}
    if any(rows.values()):
        raise RuntimeError(
            "Không thể hạ cấp M10: bảng đối soát còn dữ liệu "
            f"({', '.join(f'{t}={n} dòng' for t, n in rows.items())}). Khôi phục bản sao lưu trước khi nâng cấp.")
    op.drop_table("reconciliations")
    op.drop_table("bank_transactions")
    _create_old_tables()
