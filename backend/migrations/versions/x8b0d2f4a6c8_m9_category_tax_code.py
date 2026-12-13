"""m9_category_tax_code

Nối M10/M9 với M11 (kế hoạch M10+M11 mục 5): thêm `expense_categories.tax_category_code` (FK `tax_categories.id`,
cho phép rỗng). Danh mục thu khác có nhóm thuế thì phiếu thu của nó được cộng vào doanh thu kê khai theo nhóm đó;
chưa gắn thì M11 liệt kê để rà soát. Danh mục chi luôn rỗng.

Bảng tạo bằng create_all đã có cột thì bỏ qua. Downgrade xóa cột (phiếu thu khác rời khỏi doanh thu kê khai).

Revision ID: x8b0d2f4a6c8
Revises: y9c1e3a5b7d0
Create Date: 2026-12-07 23:00:00.000000
"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa


revision: str = "x8b0d2f4a6c8"
down_revision: Union[str, Sequence[str], None] = "y9c1e3a5b7d0"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None

FK = "fk_expense_categories_tax_category"


def upgrade() -> None:
    columns = {c["name"] for c in sa.inspect(op.get_bind()).get_columns("expense_categories")}
    if "tax_category_code" in columns:
        return
    op.add_column("expense_categories", sa.Column("tax_category_code", sa.String(50), nullable=True))
    op.create_foreign_key(FK, "expense_categories", "tax_categories", ["tax_category_code"], ["id"])


def downgrade() -> None:
    columns = {c["name"] for c in sa.inspect(op.get_bind()).get_columns("expense_categories")}
    if "tax_category_code" not in columns:
        return
    op.drop_constraint(FK, "expense_categories", type_="foreignkey")
    op.drop_column("expense_categories", "tax_category_code")
