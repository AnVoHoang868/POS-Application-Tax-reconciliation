"""m9_expenses_cashbook

M9 (thu chi và sổ quỹ nội bộ), theo ADR-M9-0001 mục 5:
- `expense_categories`, `expenses`: làm lại với khóa UUID (bảng cũ khóa bigint, chưa có module nào ghi nên rỗng):
  danh mục có `is_tax_deductible`, `status`, chỉ mục duy nhất `(store_id, type, lower(name))`;
  phiếu có `expense_code` (PC/PT), `is_tax_deductible` chụp lúc lập (D-14), `request_hash`, các cột hủy
  (`voided_*`), CHECK số tiền 1..10.000.000.000.000 (= MAX_MONEY_VND) và CHECK trạng thái hủy.
- `audit_logs`: thêm `before_data`, `after_data` (jsonb), `device_id` (varchar 100), đều NULL được.

Điều kiện DỪNG (không đổi gì, DDL của PostgreSQL chạy trong transaction):
- bảng cũ `expenses` hoặc `expense_categories` còn dòng: dữ liệu thu chi trước M9 không có dòng sổ cái gốc,
  cần kế hoạch chuyển đổi riêng (liên hệ Architect), không tự đoán;
- `lower('Đ') <> 'đ'` (collation không hỗ trợ tiếng Việt: chỉ mục duy nhất sẽ không chặn trùng tên "ĐIỆN"/"điện").

Nếu DB tạo bằng create_all (đã đúng lược đồ mới) thì bỏ qua từng bước.
Lưu ý khóa: `audit_logs` chỉ bị khóa ACCESS EXCLUSIVE trong thời gian thêm cột NULL (rất ngắn).

downgrade(): DỪNG nếu `expenses` / `expense_categories` còn dòng (xóa sẽ làm dòng sổ cái `EXPENSE`/`EXPENSE_VOID` mất
chứng từ gốc) hoặc nếu `audit_logs` có dòng mang `before_data`/`after_data`/`device_id` (mất nhật ký). Muốn quay lại khi
đã có dữ liệu: khôi phục bản sao lưu trước khi nâng cấp.

Revision ID: i3e5a7c9d1f3
Revises: h2c4e6a8b0d1
Create Date: 2026-10-28 16:00:00.000000
"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql as pg


revision: str = "i3e5a7c9d1f3"
down_revision: Union[str, None] = "h2c4e6a8b0d1"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None

MAX_MONEY_VND = 10_000_000_000_000  # app/core/limits.py; đổi hằng số thì phải có migration đổi CHECK


def _columns(insp, table: str) -> set[str]:
    if table not in insp.get_table_names():
        return set()
    return {c["name"] for c in insp.get_columns(table)}


def _count(bind, table: str) -> int:
    return int(bind.execute(sa.text(f"SELECT count(*) FROM {table}")).scalar() or 0)


def _create_new_tables() -> None:
    op.create_table(
        "expense_categories",
        sa.Column("id", pg.UUID(as_uuid=True), primary_key=True),
        sa.Column("store_id", pg.UUID(as_uuid=True), sa.ForeignKey("stores.id"), nullable=False),
        sa.Column("name", sa.String(255), nullable=False),
        sa.Column("type", sa.String(20), nullable=False),
        sa.Column("is_tax_deductible", sa.Boolean, nullable=False, server_default=sa.text("true")),
        sa.Column("status", sa.String(20), nullable=False, server_default=sa.text("'ACTIVE'")),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False, server_default=sa.func.now()),
        sa.CheckConstraint("char_length(btrim(name)) BETWEEN 1 AND 255", name="ck_expense_categories_name"),
        sa.CheckConstraint("type IN ('EXPENSE','OTHER_INCOME')", name="ck_expense_categories_type"),
        sa.CheckConstraint("status IN ('ACTIVE','INACTIVE')", name="ck_expense_categories_status"),
    )
    op.execute("CREATE UNIQUE INDEX uq_expense_categories_store_type_name_ci "
               "ON expense_categories (store_id, type, lower(name))")

    op.create_table(
        "expenses",
        sa.Column("id", pg.UUID(as_uuid=True), primary_key=True),
        sa.Column("store_id", pg.UUID(as_uuid=True), sa.ForeignKey("stores.id"), nullable=False),
        sa.Column("expense_code", sa.String(20), nullable=False),
        sa.Column("category_id", pg.UUID(as_uuid=True), sa.ForeignKey("expense_categories.id"), nullable=False),
        sa.Column("account_id", pg.UUID(as_uuid=True), sa.ForeignKey("accounts.id"), nullable=False),
        sa.Column("created_by", pg.UUID(as_uuid=True), sa.ForeignKey("users.id"), nullable=False),
        sa.Column("amount", sa.BigInteger, nullable=False),
        sa.Column("expense_time", sa.DateTime(timezone=True), nullable=False),
        sa.Column("is_tax_deductible", sa.Boolean, nullable=False),
        sa.Column("recipient_name", sa.String(255), nullable=True),
        sa.Column("description", sa.Text, nullable=True),
        sa.Column("status", sa.String(20), nullable=False, server_default=sa.text("'ACTIVE'")),
        sa.Column("voided_at", sa.DateTime(timezone=True), nullable=True),
        sa.Column("voided_by", pg.UUID(as_uuid=True), sa.ForeignKey("users.id"), nullable=True),
        sa.Column("void_reason", sa.Text, nullable=True),
        sa.Column("request_hash", sa.String(64), nullable=False),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False, server_default=sa.func.now()),
        sa.UniqueConstraint("store_id", "expense_code", name="uq_expenses_store_code"),
        sa.CheckConstraint(f"amount BETWEEN 1 AND {MAX_MONEY_VND}", name="ck_expenses_amount"),
        sa.CheckConstraint("status IN ('ACTIVE','VOIDED')", name="ck_expenses_status"),
        sa.CheckConstraint(
            "(status = 'VOIDED') = (voided_at IS NOT NULL AND voided_by IS NOT NULL AND void_reason IS NOT NULL)",
            name="ck_expenses_void_fields"),
    )
    op.execute("CREATE INDEX ix_expenses_store_time ON expenses (store_id, expense_time DESC, id DESC)")


def _create_old_tables() -> None:
    """Hình dạng trước M9 (bigint id, payment_method), để downgrade về đúng lược đồ cũ."""
    op.create_table(
        "expense_categories",
        sa.Column("id", sa.BigInteger, primary_key=True, autoincrement=True),
        sa.Column("store_id", pg.UUID(as_uuid=True), sa.ForeignKey("stores.id"), nullable=False),
        sa.Column("name", sa.String(255), nullable=False),
        sa.Column("type", sa.String(30), nullable=False),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False, server_default=sa.func.now()),
    )
    op.create_index("ix_expense_categories_store_id", "expense_categories", ["store_id"])
    op.create_table(
        "expenses",
        sa.Column("id", sa.BigInteger, primary_key=True, autoincrement=True),
        sa.Column("store_id", pg.UUID(as_uuid=True), sa.ForeignKey("stores.id"), nullable=False),
        sa.Column("category_id", sa.BigInteger, sa.ForeignKey("expense_categories.id"), nullable=False),
        sa.Column("account_id", pg.UUID(as_uuid=True), sa.ForeignKey("accounts.id"), nullable=False),
        sa.Column("created_by", pg.UUID(as_uuid=True), sa.ForeignKey("users.id"), nullable=False),
        sa.Column("amount", sa.BigInteger, nullable=False),
        sa.Column("payment_method", sa.String(50), nullable=False),
        sa.Column("expense_time", sa.DateTime(timezone=True), nullable=False, server_default=sa.func.now()),
        sa.Column("recipient_name", sa.String(255), nullable=True),
        sa.Column("description", sa.Text, nullable=True),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False, server_default=sa.func.now()),
    )
    for col in ("store_id", "category_id", "account_id", "created_by"):
        op.create_index(f"ix_expenses_{col}", "expenses", [col])


def upgrade() -> None:
    bind = op.get_bind()
    insp = sa.inspect(bind)

    already_new = ("request_hash" in _columns(insp, "expenses")
                   and "is_tax_deductible" in _columns(insp, "expense_categories"))
    if not already_new:
        # 1. dữ liệu cũ: DỪNG, không tự đoán (ADR 5.2 bước 2)
        old = {t: _count(bind, t) for t in ("expenses", "expense_categories") if t in insp.get_table_names()}
        if any(old.values()):
            raise RuntimeError(
                "Không thể nâng cấp lược đồ thu chi M9: bảng cũ còn dữ liệu "
                f"({', '.join(f'{t}={n} dòng' for t, n in old.items())}). Dữ liệu thu chi trước M9 không có dòng sổ "
                "cái gốc; cần kế hoạch chuyển đổi riêng (gán UUIDv7, cấp mã PC/PT theo created_at, "
                "request_hash = 'legacy', không hủy được vì thiếu dòng gốc). Liên hệ Architect. "
                "Chưa có thay đổi nào được áp dụng.")
        # 2. lower() tiếng Việt: nếu collation sai thì chỉ mục duy nhất không chặn "ĐIỆN" / "điện"
        if not bind.execute(sa.text("SELECT lower('Đ') = 'đ' AND lower('ĐIỆN Ưu Ý') = 'điện ưu ý'")).scalar():
            raise RuntimeError("Collation của DB không hỗ trợ lower() tiếng Việt: chỉ mục duy nhất tên danh mục sẽ "
                               "không chặn trùng khác hoa thường. Chưa có thay đổi nào được áp dụng.")
        op.execute("DROP TABLE IF EXISTS expenses")
        op.execute("DROP TABLE IF EXISTS expense_categories")
        _create_new_tables()

    audit_cols = _columns(insp, "audit_logs")
    if "audit_logs" in insp.get_table_names():
        if "before_data" not in audit_cols:
            op.add_column("audit_logs", sa.Column("before_data", pg.JSONB, nullable=True))
        if "after_data" not in audit_cols:
            op.add_column("audit_logs", sa.Column("after_data", pg.JSONB, nullable=True))
        if "device_id" not in audit_cols:
            op.add_column("audit_logs", sa.Column("device_id", sa.String(100), nullable=True))


def downgrade() -> None:
    bind = op.get_bind()
    insp = sa.inspect(bind)

    is_new = "request_hash" in _columns(insp, "expenses")
    if is_new:
        rows = {t: _count(bind, t) for t in ("expenses", "expense_categories")}
        if any(rows.values()):
            raise RuntimeError(
                "Không thể hạ cấp M9: còn phiếu thu chi hoặc danh mục "
                f"({', '.join(f'{t}={n} dòng' for t, n in rows.items())}). Xóa sẽ làm các dòng sổ cái "
                "EXPENSE / EXPENSE_VOID mất chứng từ gốc (mất truy vết). Muốn quay lại: khôi phục bản sao lưu "
                "trước khi nâng cấp. Chưa có thay đổi nào được áp dụng.")

    audit_cols = _columns(insp, "audit_logs")
    present = [c for c in ("before_data", "after_data", "device_id") if c in audit_cols]
    if present:
        cond = " OR ".join(f"{c} IS NOT NULL" for c in present)
        n = int(bind.execute(sa.text(f"SELECT count(*) FROM audit_logs WHERE {cond}")).scalar() or 0)
        if n:
            raise RuntimeError(f"Không thể hạ cấp M9: {n} dòng nhật ký có before_data/after_data/device_id sẽ bị mất "
                               "(I-13). Chưa có thay đổi nào được áp dụng.")

    if is_new:
        op.execute("DROP TABLE expenses")
        op.execute("DROP TABLE expense_categories")
        _create_old_tables()
    for c in present:
        op.drop_column("audit_logs", c)
