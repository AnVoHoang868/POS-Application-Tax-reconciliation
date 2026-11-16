"""m11_source_columns

M11 lát S3 (ADR-M11-0001 mục 3.5, 4.1, migration 2): cột nguồn cho tính thuế ở bảng của module khác.
- `expenses.document_type` (HOA_DON, BANG_KE, NONE), `document_ref`, `pit_expense_group` (A,B,C,D,DD,E,NONE);
  phiếu cũ nhận `NONE` nên KHÔNG được trừ cho tới khi bổ sung chứng từ (spec 3.6.2);
- `products.vat_reduction_status` (ELIGIBLE, EXCLUDED, UNREVIEWED), sản phẩm cũ là `UNREVIEWED`;
- `invoice_details.vat_reduction_eligible` (bản chụp lúc bán), dòng cũ là `false` (đúng lịch sử).

ADD COLUMN ... NOT NULL DEFAULT (PostgreSQL 11 trở lên) không viết lại bảng; dữ liệu cũ nhận giá trị mặc định, không cần UPDATE.
Tuy nhiên CHECK constraint quét toàn bộ bảng khi giữ khóa ACCESS EXCLUSIVE; với bảng nhỏ chấp nhận được. Nếu bảng
lớn thì tạo constraint bằng NOT VALID rồi VALIDATE CONSTRAINT riêng (khóa nhẹ hơn). Không đụng trường tiền (I-14)
và `request_hash` của phiếu chi.

downgrade(): xóa các constraint và cột đã thêm. Chứng từ, nhóm chi phí và cờ giảm VAT đã nhập sau khi nâng cấp
sẽ mất; cần sao lưu trước khi hạ cấp nếu đã có dữ liệu.

Revision ID: n8d0f2b4c6e8
Revises: m7c9e1a3b5d7
Create Date: 2026-11-16 14:00:00.000000
"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa


revision: str = "n8d0f2b4c6e8"
down_revision: Union[str, Sequence[str], None] = "m7c9e1a3b5d7"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None

EXPENSE_CHECKS = {
    "ck_expenses_document_type": "document_type IN ('HOA_DON','BANG_KE','NONE')",
    "ck_expenses_document_ref": "document_type <> 'HOA_DON' OR document_ref IS NOT NULL",
    "ck_expenses_pit_expense_group": "pit_expense_group IN ('A','B','C','D','DD','E','NONE')",
}
PRODUCT_CHECK = "vat_reduction_status IN ('ELIGIBLE','EXCLUDED','UNREVIEWED')"


def upgrade() -> None:
    op.add_column("expenses", sa.Column("document_type", sa.String(10), nullable=False, server_default="NONE"))
    op.add_column("expenses", sa.Column("document_ref", sa.String(100), nullable=True))
    op.add_column("expenses", sa.Column("pit_expense_group", sa.String(4), nullable=False, server_default="NONE"))
    for name, condition in EXPENSE_CHECKS.items():
        op.create_check_constraint(name, "expenses", condition)
    op.add_column("products", sa.Column("vat_reduction_status", sa.String(12), nullable=False,
                                        server_default="UNREVIEWED"))
    op.create_check_constraint("ck_products_vat_reduction_status", "products", PRODUCT_CHECK)
    op.add_column("invoice_details", sa.Column("vat_reduction_eligible", sa.Boolean(), nullable=False,
                                               server_default=sa.text("false")))


def downgrade() -> None:
    op.drop_column("invoice_details", "vat_reduction_eligible")
    op.drop_constraint("ck_products_vat_reduction_status", "products", type_="check")
    op.drop_column("products", "vat_reduction_status")
    for name in EXPENSE_CHECKS:
        op.drop_constraint(name, "expenses", type_="check")
    op.drop_column("expenses", "pit_expense_group")
    op.drop_column("expenses", "document_ref")
    op.drop_column("expenses", "document_type")
