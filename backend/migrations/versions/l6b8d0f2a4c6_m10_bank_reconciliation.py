"""m10_bank_reconciliation

M10 (đối soát ngân hàng bằng nhập sao kê), theo ADR-M10-0001 mục 6 và 9.2:
- TẠO `bank_statement_imports` (P-01), `bank_transactions` và `reconciliations` theo lược đồ mục 6.1-6.3
  (khóa UUID, CHECK, chỉ mục tên theo ADR).
- XÓA ba bảng cũ của thời webhook: `reconciliation_exceptions`, `reconciliations`, `bank_transactions`
  (không chuyển đổi: dữ liệu webhook không tin được nguồn, nối `orders` cũ chứ không nối khoản thanh toán M5,
  có `raw_payload` chứa dữ liệu cá nhân trái quyết định "không lưu").
- KHÔNG đụng `settlement_ledgers`, `orders`.

Điều kiện DỪNG của upgrade (không đổi gì; DDL PostgreSQL chạy trong transaction):
- ba bảng cũ còn dòng. Hướng dẫn: đổ riêng ba bảng trước khi xóa, ví dụ
      pg_dump -U <user> -d <db> -t bank_transactions -t reconciliations -t reconciliation_exceptions > legacy_recon.sql
  rồi chạy lại với cờ xác nhận (ADR D-12):
      alembic -x m10_drop_legacy=yes upgrade head
  Không có cờ thì migration dừng và báo số dòng của từng bảng.

Cảnh báo (không dừng): số người dùng còn cờ `reconciliation.manage` trong `users.permissions.grant`. Cờ này đã thuộc
ADMIN_ONLY nên `effective_permissions` vô hiệu nó với người không phải ADMIN; migration không sửa dữ liệu.

Nếu DB tạo bằng create_all (đã đủ `bank_statement_imports` và `bank_transactions.source_transaction_id`) thì bỏ qua.

downgrade(): DỪNG nếu một trong ba bảng mới còn dòng (xóa sẽ làm khoản `PAYMENT_IN` có `BANK_MATCH` mất chứng từ đối
soát). Bảng rỗng: xóa ba bảng mới, tạo lại ba bảng cũ RỖNG đúng hình dạng ở `k5a7c9e1f3b5`. Dữ liệu cũ đã xóa chỉ khôi
phục được từ bản đổ ở bước trên.

Revision ID: l6b8d0f2a4c6
Revises: k5a7c9e1f3b5
Create Date: 2026-11-03 09:00:00.000000
"""
import logging
from typing import Sequence, Union

from alembic import context, op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql as pg


revision: str = "l6b8d0f2a4c6"
down_revision: Union[str, None] = "k5a7c9e1f3b5"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None

MAX_MONEY_VND = 10_000_000_000_000  # app/core/limits.py; đổi hằng số thì phải có migration đổi CHECK
LEGACY_TABLES = ("bank_transactions", "reconciliations", "reconciliation_exceptions")
NEW_TABLES = ("bank_statement_imports", "bank_transactions", "reconciliations")
DROP_FLAG = "m10_drop_legacy"

log = logging.getLogger("alembic.runtime.migration")


# ------------------------------------------------------------------ helpers
def _count(bind, table: str) -> int:
    return int(bind.execute(sa.text(f"SELECT count(*) FROM {table}")).scalar() or 0)


def _existing(insp, tables) -> list[str]:
    return [t for t in tables if insp.has_table(t)]


def _is_new_shape(insp) -> bool:
    if not insp.has_table("bank_statement_imports") or not insp.has_table("bank_transactions"):
        return False
    return "source_transaction_id" in {c["name"] for c in insp.get_columns("bank_transactions")}


def _legacy_counts(bind, insp) -> dict[str, int]:
    return {t: _count(bind, t) for t in _existing(insp, LEGACY_TABLES)}


def _guard_legacy_data(bind, insp) -> None:
    counts = _legacy_counts(bind, insp)
    if not any(counts.values()):
        return
    summary = ", ".join(f"{t}={n}" for t, n in counts.items())
    if context.get_x_argument(as_dictionary=True).get(DROP_FLAG) == "yes":
        log.warning("m10: dropping legacy tables with data (%s) because -x %s=yes was given", summary, DROP_FLAG)
        return
    raise RuntimeError(
        f"M10 migration STOPPED: legacy reconciliation tables still hold rows ({summary}). Dump them first: "
        "pg_dump -t bank_transactions -t reconciliations -t reconciliation_exceptions <db> > legacy_recon.sql ; "
        f"then rerun with: alembic -x {DROP_FLAG}=yes upgrade head (ADR-M10-0001 D-12)."
    )


def _warn_manage_overrides(bind, insp) -> None:
    if not insp.has_table("users"):
        return
    n = int(bind.execute(sa.text(
        "SELECT count(*) FROM users WHERE permissions->'grant' @> '\"reconciliation.manage\"'::jsonb"
    )).scalar() or 0)
    if n:
        log.warning("m10: %d user(s) still carry the grant 'reconciliation.manage' (now ADMIN-only, ignored by "
                    "effective_permissions); remove the flag the next time their permissions are edited", n)


# ------------------------------------------------------------------ upgrade steps
def _drop_legacy_tables() -> None:
    # FK order: exceptions and reconciliations reference bank_transactions
    op.execute("DROP TABLE IF EXISTS reconciliation_exceptions")
    op.execute("DROP TABLE IF EXISTS reconciliations")
    op.execute("DROP TABLE IF EXISTS bank_transactions")


def _create_bank_statement_imports() -> None:
    op.create_table(
        "bank_statement_imports",
        sa.Column("id", pg.UUID(as_uuid=True), primary_key=True),
        sa.Column("store_id", pg.UUID(as_uuid=True), sa.ForeignKey("stores.id"), nullable=False),
        sa.Column("account_id", pg.UUID(as_uuid=True), sa.ForeignKey("accounts.id"), nullable=False),
        sa.Column("profile_code", sa.String(30), nullable=False),
        sa.Column("request_hash", sa.String(64), nullable=False),
        sa.Column("result_summary", pg.JSONB, nullable=False),
        sa.Column("imported_by", pg.UUID(as_uuid=True), sa.ForeignKey("users.id"), nullable=False),
        sa.Column("imported_at", sa.DateTime(timezone=True), nullable=False),
    )
    op.create_index("ix_bank_imports_account_time", "bank_statement_imports",
                    ["account_id", sa.text("imported_at DESC")])


def _create_bank_transactions() -> None:
    op.create_table(
        "bank_transactions",
        sa.Column("id", pg.UUID(as_uuid=True), primary_key=True),
        sa.Column("store_id", pg.UUID(as_uuid=True), sa.ForeignKey("stores.id"), nullable=False),
        sa.Column("account_id", pg.UUID(as_uuid=True), sa.ForeignKey("accounts.id"), nullable=False),
        sa.Column("source_transaction_id", sa.String(255), nullable=False),
        sa.Column("provider", sa.String(30), nullable=False),
        sa.Column("transaction_time", sa.DateTime(timezone=True), nullable=False),
        sa.Column("imported_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("amount", sa.BigInteger, nullable=False),
        sa.Column("balance_after_txn", sa.BigInteger, nullable=True),
        sa.Column("description", sa.Text, nullable=True),
        sa.Column("counterparty_name", sa.String(255), nullable=True),
        sa.Column("counterparty_account", sa.String(50), nullable=True),
        sa.Column("transaction_type", sa.String(10), nullable=False),
        sa.Column("data_source", sa.String(20), nullable=False),
        sa.Column("import_batch_id", pg.UUID(as_uuid=True),
                  sa.ForeignKey("bank_statement_imports.id"), nullable=True),
        sa.UniqueConstraint("account_id", "source_transaction_id", name="uq_bank_txn_account_source"),
        sa.CheckConstraint(f"amount BETWEEN 1 AND {MAX_MONEY_VND}", name="ck_bank_txn_amount"),
        sa.CheckConstraint(
            "counterparty_account IS NULL OR counterparty_account ~ '^\\*{4,}[0-9]{0,4}$'",
            name="ck_bank_txn_counterparty_masked"),
        sa.CheckConstraint("transaction_type IN ('CREDIT','DEBIT')", name="ck_bank_txn_type"),
        sa.CheckConstraint("data_source IN ('STATEMENT_IMPORT','MANUAL')", name="ck_bank_txn_data_source"),
        sa.CheckConstraint(
            "(data_source = 'STATEMENT_IMPORT') = (import_batch_id IS NOT NULL)", name="ck_bank_txn_import_batch"),
    )
    op.create_index("ix_bank_txn_store_time", "bank_transactions",
                    ["store_id", sa.text("transaction_time DESC"), sa.text("id DESC")])
    op.create_index("ix_bank_txn_account_time", "bank_transactions",
                    ["account_id", sa.text("transaction_time DESC")])
    op.create_index("ix_bank_txn_import_batch", "bank_transactions", ["import_batch_id"])


def _create_reconciliations() -> None:
    op.create_table(
        "reconciliations",
        sa.Column("id", pg.UUID(as_uuid=True), primary_key=True),
        sa.Column("store_id", pg.UUID(as_uuid=True), sa.ForeignKey("stores.id"), nullable=False),
        sa.Column("bank_transaction_id", pg.UUID(as_uuid=True),
                  sa.ForeignKey("bank_transactions.id"), nullable=False),
        sa.Column("payment_id", pg.UUID(as_uuid=True), sa.ForeignKey("invoice_payments.id"), nullable=True),
        sa.Column("reconciliation_time", sa.DateTime(timezone=True), nullable=False),
        sa.Column("result", sa.String(20), nullable=False),
        sa.Column("discrepancy_reason", sa.String(30), nullable=True),
        sa.Column("expected_amount", sa.BigInteger, nullable=False, server_default=sa.text("0")),
        sa.Column("actual_amount", sa.BigInteger, nullable=False),
        sa.Column("processing_status", sa.String(20), nullable=False),
        sa.Column("resolution_action", sa.String(30), nullable=True),
        sa.Column("resolution_note", sa.Text, nullable=True),
        sa.Column("processed_by", pg.UUID(as_uuid=True), sa.ForeignKey("users.id"), nullable=True),
        sa.Column("processed_at", sa.DateTime(timezone=True), nullable=True),
        sa.Column("updated_at", sa.DateTime(timezone=True), nullable=True),
        sa.CheckConstraint(
            "result IN ('MATCHED','UNDERPAID','OVERPAID','UNMATCHED','DUPLICATE','MANUAL_CONFIRMED')",
            name="ck_recon_result"),
        sa.CheckConstraint(
            "discrepancy_reason IS NULL OR discrepancy_reason IN ('NO_CODE','AMBIGUOUS_CODE','MULTIPLE_CODES',"
            "'EXPIRED_PAYMENT','NOT_PENDING','ACCOUNT_MISMATCH','ALREADY_SETTLED')",
            name="ck_recon_discrepancy_reason"),
        sa.CheckConstraint("processing_status IN ('UNHANDLED','RESOLVED','IGNORED')",
                           name="ck_recon_processing_status"),
        sa.CheckConstraint(
            "resolution_action IS NULL OR resolution_action IN ('MATCH_TO_PAYMENT','REFUND_CUSTOMER',"
            "'RECORD_OTHER_INCOME','COLLECT_REMAINDER','IGNORE')",
            name="ck_recon_resolution_action"),
        sa.CheckConstraint(
            "(resolution_action IS NULL) = (processed_at IS NULL) AND (processed_at IS NULL) = (processed_by IS NULL)"
            " AND (processed_at IS NULL) = (resolution_note IS NULL)",
            name="ck_recon_resolution"),
        sa.CheckConstraint(
            "resolution_note IS NULL OR char_length(btrim(resolution_note)) >= 5", name="ck_recon_note_len"),
    )
    op.create_index("uq_recon_bank_txn", "reconciliations", ["bank_transaction_id"], unique=True)
    op.create_index("ix_recon_store_status", "reconciliations", ["store_id", "processing_status", "result"])
    op.create_index("uq_recon_payment_settled", "reconciliations", ["payment_id"], unique=True,
                    postgresql_where=sa.text("result IN ('MATCHED','OVERPAID','MANUAL_CONFIRMED')"))


def upgrade() -> None:
    bind = op.get_bind()
    insp = sa.inspect(bind)
    if _is_new_shape(insp):
        return  # DB built by create_all
    _guard_legacy_data(bind, insp)
    _warn_manage_overrides(bind, insp)
    _drop_legacy_tables()
    _create_bank_statement_imports()
    _create_bank_transactions()
    _create_reconciliations()


# ------------------------------------------------------------------ downgrade steps
def _guard_new_data(bind, insp) -> None:
    counts = {t: _count(bind, t) for t in _existing(insp, NEW_TABLES)}
    if any(counts.values()):
        summary = ", ".join(f"{t}={n}" for t, n in counts.items())
        raise RuntimeError(
            f"M10 downgrade STOPPED: the new reconciliation tables hold rows ({summary}). Dropping them would "
            "orphan PAYMENT_IN ledger rows confirmed by BANK_MATCH. Restore a backup taken before the upgrade instead."
        )


def _create_legacy_tables() -> None:
    """Empty tables in the shape of revision k5a7c9e1f3b5 (taken from pg_dump --schema-only)."""
    op.create_table(
        "bank_transactions",
        sa.Column("id", pg.UUID(as_uuid=True), primary_key=True),
        sa.Column("store_id", pg.UUID(as_uuid=True), sa.ForeignKey("stores.id"), nullable=True),
        sa.Column("account_id", pg.UUID(as_uuid=True), sa.ForeignKey("accounts.id"), nullable=True),
        sa.Column("bank_ref", sa.String(100), nullable=False),
        sa.Column("gateway", sa.String(50), nullable=False),
        sa.Column("account_number", sa.String(50), nullable=False),
        sa.Column("amount", sa.BigInteger, nullable=False),
        sa.Column("description", sa.String(500), nullable=False),
        sa.Column("transaction_time", sa.DateTime(timezone=True), nullable=False),
        sa.Column("transaction_type", sa.String(30), nullable=False),
        sa.Column("data_source", sa.String(100), nullable=True),
        sa.Column("status", sa.String(50), nullable=False),
        sa.Column("raw_payload", pg.JSONB, nullable=False),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False, server_default=sa.func.now()),
    )
    op.create_index("ix_bank_transactions_account_id", "bank_transactions", ["account_id"])
    op.create_index("ix_bank_transactions_bank_ref", "bank_transactions", ["bank_ref"], unique=True)
    op.create_index("ix_bank_transactions_status", "bank_transactions", ["status"])
    op.create_index("ix_bank_transactions_store_id", "bank_transactions", ["store_id"])

    op.create_table(
        "reconciliations",
        sa.Column("id", sa.BigInteger, primary_key=True, autoincrement=True),
        sa.Column("store_id", pg.UUID(as_uuid=True), sa.ForeignKey("stores.id"), nullable=True),
        sa.Column("order_id", pg.UUID(as_uuid=True), sa.ForeignKey("orders.id"), nullable=True),
        sa.Column("bank_transaction_id", pg.UUID(as_uuid=True),
                  sa.ForeignKey("bank_transactions.id"), nullable=False),
        sa.Column("reconciled_at", sa.DateTime(timezone=True), nullable=False, server_default=sa.func.now()),
        sa.Column("expected_amount", sa.BigInteger, nullable=False),
        sa.Column("actual_amount", sa.BigInteger, nullable=False),
        sa.Column("discrepancy_amount", sa.BigInteger, nullable=False),
        sa.Column("result", sa.String(50), nullable=False),
        sa.Column("discrepancy_reason", sa.Text, nullable=True),
        sa.Column("handled_by", pg.UUID(as_uuid=True), sa.ForeignKey("users.id"), nullable=True),
        sa.Column("handled_at", sa.DateTime(timezone=True), nullable=True),
        sa.Column("handling_status", sa.String(30), nullable=False),
        sa.Column("note", sa.Text, nullable=True),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False, server_default=sa.func.now()),
        sa.Column("updated_at", sa.DateTime(timezone=True), nullable=True),
    )
    op.create_index("ix_reconciliations_bank_transaction_id", "reconciliations", ["bank_transaction_id"])
    op.create_index("ix_reconciliations_handling_status", "reconciliations", ["handling_status"])
    op.create_index("ix_reconciliations_order_id", "reconciliations", ["order_id"])
    op.create_index("ix_reconciliations_store_id", "reconciliations", ["store_id"])

    op.create_table(
        "reconciliation_exceptions",
        sa.Column("id", pg.UUID(as_uuid=True), primary_key=True),
        sa.Column("bank_transaction_id", pg.UUID(as_uuid=True),
                  sa.ForeignKey("bank_transactions.id"), nullable=False),
        sa.Column("order_id", pg.UUID(as_uuid=True), sa.ForeignKey("orders.id"), nullable=True),
        sa.Column("exception_type", sa.String(50), nullable=False),
        sa.Column("expected_amount", sa.BigInteger, nullable=False),
        sa.Column("actual_amount", sa.BigInteger, nullable=False),
        sa.Column("amount_difference", sa.BigInteger, nullable=False),
        sa.Column("status", sa.String(50), nullable=False),
        sa.Column("note", sa.String(500), nullable=True),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
    )
    op.create_index("ix_reconciliation_exceptions_status", "reconciliation_exceptions", ["status"])


def downgrade() -> None:
    bind = op.get_bind()
    insp = sa.inspect(bind)
    _guard_new_data(bind, insp)
    op.execute("DROP TABLE IF EXISTS reconciliations")
    op.execute("DROP TABLE IF EXISTS bank_transactions")
    op.execute("DROP TABLE IF EXISTS bank_statement_imports")
    _create_legacy_tables()
