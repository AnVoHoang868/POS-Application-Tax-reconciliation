"""m6_warranty_search_indexes

M6 Bảo hành và tra cứu serial chỉ ĐỌC dữ liệu bán hàng. Migration này chỉ thêm CHỈ MỤC tìm kiếm (không đổi,
không xóa, không thêm cột hay dữ liệu):

- ix_invoice_details_serial_lower: lower(serial_number) (một phần, serial không null) để tìm serial không phân biệt
  hoa thường mà không cần biết product_id (chỉ mục (product_id, serial_number) cũ không dùng được).
- ix_invoices_store_code_lower: (store_id, lower(invoice_code)) để tìm mã hóa đơn không phân biệt hoa thường.

Tra cứu theo SĐT dùng lại uq_customers_store_phone (khách đã xóa mềm không khớp theo SĐT, SEC-M6-02) nên KHÔNG cần
chỉ mục khách. Bản nháp đầu của revision này có thêm ix_customers_store_phone_any; upgrade xóa chỉ mục đó nếu còn.

Khóa: `invoices` và `invoice_details` là bảng dùng chung cho mọi cửa hàng và lớn nhanh; CREATE INDEX thường chặn
ghi trong lúc xây nên migration dùng CREATE INDEX CONCURRENTLY (ghi vẫn chạy). CONCURRENTLY không chạy được trong
giao dịch, nên các lệnh nằm trong `autocommit_block()` (alembic commit giao dịch hiện tại, chạy ngoài giao dịch,
rồi mở giao dịch mới). Hệ quả: nếu lệnh bị ngắt giữa chừng, PostgreSQL để lại chỉ mục INVALID; lần upgrade sau
phát hiện (`indisvalid = false`), xóa chỉ mục hỏng rồi tạo lại. Lỗi ở revision này không làm hỏng bảng.

Idempotent: chỉ mục cùng tên, cùng định nghĩa, hợp lệ thì bỏ qua (DB dựng bằng create_all đã có sẵn). `IF NOT
EXISTS` chỉ so tên nên migration so thêm ĐỊNH NGHĨA: cùng tên nhưng khác định nghĩa thì dừng và báo rõ, không đổi
gì (cần người vận hành xem lại). Downgrade chỉ xóa hai chỉ mục (DROP INDEX CONCURRENTLY).

Revision ID: k5a7c9e1f3b5
Revises: j4f6b8d0e2a4
Create Date: 2026-10-30 10:00:00.000000
"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa


revision: str = "k5a7c9e1f3b5"
down_revision: Union[str, None] = "j4f6b8d0e2a4"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None

# (tên chỉ mục, bảng, câu lệnh tạo, phần định nghĩa sau "ON public.<bảng>" mà pg_get_indexdef trả về)
INDEXES = (
    ("ix_invoice_details_serial_lower", "invoice_details",
     "CREATE INDEX CONCURRENTLY IF NOT EXISTS ix_invoice_details_serial_lower ON invoice_details "
     "(lower(serial_number)) WHERE serial_number IS NOT NULL",
     "USING btree (lower((serial_number)::text)) WHERE (serial_number IS NOT NULL)"),
    ("ix_invoices_store_code_lower", "invoices",
     "CREATE INDEX CONCURRENTLY IF NOT EXISTS ix_invoices_store_code_lower ON invoices "
     "(store_id, lower(invoice_code))",
     "USING btree (store_id, lower((invoice_code)::text))"),
)
DRAFT_INDEX = "ix_customers_store_phone_any"  # chỉ có ở bản nháp đầu của revision này

_STATE = """
SELECT pg_get_indexdef(c.oid) AS definition, x.indisvalid AS valid
FROM pg_class c JOIN pg_index x ON x.indexrelid = c.oid JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE c.relname = :name AND n.nspname = current_schema()
"""


def _plan() -> list[tuple[str, str, str]]:
    """Đọc trạng thái hiện có (trong giao dịch), trả về [(hành động, tên, lệnh tạo)] với hành động create/recreate."""
    bind = op.get_bind()
    tables = set(sa.inspect(bind).get_table_names())
    actions = []
    for name, table, ddl, tail in INDEXES:
        if table not in tables:
            continue
        row = bind.execute(sa.text(_STATE), {"name": name}).first()
        if row is None:
            actions.append(("create", name, ddl))
            continue
        expected_prefix = f"CREATE INDEX {name} ON public.{table} "
        if not (row.definition.startswith(expected_prefix) and row.definition[len(expected_prefix):] == tail):
            raise RuntimeError(
                f"Đã có chỉ mục tên {name} nhưng định nghĩa khác dự kiến:\n  hiện có: {row.definition}\n"
                f"  dự kiến: {expected_prefix}{tail}\nCần người vận hành đổi tên hoặc xóa chỉ mục đó rồi chạy lại. "
                "Chưa có thay đổi nào được áp dụng.")
        if not row.valid:
            actions.append(("recreate", name, ddl))  # còn sót từ một lần CONCURRENTLY bị ngắt
    return actions


def upgrade() -> None:
    actions = _plan()
    with op.get_context().autocommit_block():
        op.execute(f"DROP INDEX CONCURRENTLY IF EXISTS {DRAFT_INDEX}")
        for action, name, ddl in actions:
            if action == "recreate":
                op.execute(f"DROP INDEX CONCURRENTLY IF EXISTS {name}")
            op.execute(ddl)


def downgrade() -> None:
    with op.get_context().autocommit_block():
        for name, _table, _ddl, _tail in INDEXES:
            op.execute(f"DROP INDEX CONCURRENTLY IF EXISTS {name}")
        op.execute(f"DROP INDEX CONCURRENTLY IF EXISTS {DRAFT_INDEX}")
