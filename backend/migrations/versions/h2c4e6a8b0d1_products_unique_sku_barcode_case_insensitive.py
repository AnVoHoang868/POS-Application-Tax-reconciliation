"""products_unique_sku_barcode_case_insensitive

BR-PRD-04: SKU và barcode duy nhất theo cửa hàng, KHÔNG phân biệt hoa thường (`ABC-1` == `abc-1`).
Trước đây chỉ mục unique so khớp chính xác và việc kiểm trùng không phân biệt hoa thường nằm ở tầng ứng dụng
(kiểm rồi mới ghi), nên hai yêu cầu song song khác hoa thường vẫn tạo được hai sản phẩm trùng (QA-M2-RR-01).

Bước này:
1. KIỂM TRA dữ liệu cũ: nếu còn sản phẩm chưa xóa trùng `lower(sku)` hoặc `lower(barcode)` trong cùng cửa hàng thì
   DỪNG với thông báo liệt kê nhóm trùng, không đổi gì (DDL của PostgreSQL chạy trong transaction). Người vận hành xử lý
   dữ liệu (đổi mã hoặc xóa mềm bản thừa) rồi chạy lại. Có thể kiểm tra trước, chỉ đọc, bằng
   `python check_product_code_duplicates.py`.
2. Tạo `uq_products_store_sku_ci` và `uq_products_store_barcode_ci` (unique từng phần, chỉ sản phẩm chưa xóa).
3. Bỏ hai chỉ mục unique cũ so khớp chính xác (đã bị hai chỉ mục mới bao trùm).

Nếu DB tạo bằng create_all (đã có chỉ mục mới) thì bỏ qua bước tạo, chỉ dọn chỉ mục cũ.
Lưu ý khóa: CREATE UNIQUE INDEX (không CONCURRENTLY) khóa ghi bảng `products` trong lúc xây chỉ mục.

Revision ID: h2c4e6a8b0d1
Revises: g1a9d4e6f2c8
Create Date: 2026-10-27 15:00:00.000000
"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa


revision: str = "h2c4e6a8b0d1"
down_revision: Union[str, None] = "g1a9d4e6f2c8"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None

NEW_SKU = "uq_products_store_sku_ci"
NEW_BARCODE = "uq_products_store_barcode_ci"
OLD_SKU = "uq_products_store_sku"
OLD_BARCODE = "uq_products_store_barcode"

_DUP_SKU = """
SELECT store_id::text AS store_id, lower(sku) AS code, count(*) AS n,
       array_agg(id::text ORDER BY created_at, id) AS ids
FROM products WHERE is_deleted = false
GROUP BY store_id, lower(sku) HAVING count(*) > 1
ORDER BY n DESC, store_id, code
"""
_DUP_BARCODE = """
SELECT store_id::text AS store_id, lower(barcode) AS code, count(*) AS n,
       array_agg(id::text ORDER BY created_at, id) AS ids
FROM products WHERE is_deleted = false AND barcode IS NOT NULL
GROUP BY store_id, lower(barcode) HAVING count(*) > 1
ORDER BY n DESC, store_id, code
"""
_SAMPLE_LIMIT = 10


def _existing_indexes(bind) -> set[str]:
    # Reflection skips expression indexes, so read the catalog directly.
    rows = bind.execute(sa.text(
        "SELECT indexname FROM pg_indexes WHERE schemaname = current_schema() AND tablename = 'products'"))
    return {r[0] for r in rows}


def _describe(kind: str, rows) -> str:
    lines = [f"- {kind}: {len(rows)} nhóm trùng"]
    for r in rows[:_SAMPLE_LIMIT]:
        lines.append(f"    cửa hàng {r.store_id}, mã (chữ thường) '{r.code}', {r.n} sản phẩm: {', '.join(r.ids)}")
    if len(rows) > _SAMPLE_LIMIT:
        lines.append(f"    ... và {len(rows) - _SAMPLE_LIMIT} nhóm khác")
    return "\n".join(lines)


def _assert_no_duplicates(bind) -> None:
    sku_rows = bind.execute(sa.text(_DUP_SKU)).fetchall()
    barcode_rows = bind.execute(sa.text(_DUP_BARCODE)).fetchall()
    if not sku_rows and not barcode_rows:
        return
    parts = []
    if sku_rows:
        parts.append(_describe("SKU", sku_rows))
    if barcode_rows:
        parts.append(_describe("Barcode", barcode_rows))
    raise RuntimeError(
        "Không thể thêm chỉ mục unique không phân biệt hoa thường cho products: còn dữ liệu trùng khác hoa/thường "
        "(sản phẩm chưa xóa, cùng cửa hàng).\n" + "\n".join(parts) +
        "\nXử lý (đổi mã hoặc xóa mềm bản thừa) rồi chạy lại. Kiểm tra chỉ đọc: python check_product_code_duplicates.py. "
        "Chưa có thay đổi nào được áp dụng.")


def upgrade() -> None:
    bind = op.get_bind()
    if "products" not in sa.inspect(bind).get_table_names():
        return
    existing = _existing_indexes(bind)
    if not {NEW_SKU, NEW_BARCODE} <= existing:
        _assert_no_duplicates(bind)
        if NEW_SKU not in existing:
            op.execute(f"CREATE UNIQUE INDEX {NEW_SKU} ON products (store_id, lower(sku)) WHERE is_deleted = false")
        if NEW_BARCODE not in existing:
            op.execute(f"CREATE UNIQUE INDEX {NEW_BARCODE} ON products (store_id, lower(barcode)) "
                       "WHERE is_deleted = false AND barcode IS NOT NULL")
    op.execute(f"DROP INDEX IF EXISTS {OLD_SKU}")
    op.execute(f"DROP INDEX IF EXISTS {OLD_BARCODE}")


def downgrade() -> None:
    bind = op.get_bind()
    if "products" not in sa.inspect(bind).get_table_names():
        return
    op.execute(f"CREATE UNIQUE INDEX IF NOT EXISTS {OLD_SKU} ON products (store_id, sku) WHERE is_deleted = false")
    op.execute(f"CREATE UNIQUE INDEX IF NOT EXISTS {OLD_BARCODE} ON products (store_id, barcode) "
               "WHERE is_deleted = false AND barcode IS NOT NULL")
    op.execute(f"DROP INDEX IF EXISTS {NEW_SKU}")
    op.execute(f"DROP INDEX IF EXISTS {NEW_BARCODE}")
