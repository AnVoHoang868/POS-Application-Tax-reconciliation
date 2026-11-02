"""merge_m13_and_main_heads

M13 (f1a3c5e7b9d2, bảng usage_counters) được làm trên nhánh feature/m13-agentic-ai, còn main nối tiếp
chuỗi M8/M9/M6 (f1a8c3d5e7b9 → … → k5a7c9e1f3b5). Cả hai cùng nối sau e7b2a5d9c4f1 nên Alembic có hai head.

Revision gộp này đưa về một head mà không sửa migration nào: DB đã chạy M13 (dev DB theo nhánh M13)
sẽ chạy nốt chuỗi của main và ngược lại. M13 chỉ tạo bảng usage_counters, không đụng bảng của chuỗi main,
nên thứ tự chạy không đổi kết quả. Không có thay đổi schema.

Revision ID: l6b8d0f2a4c6
Revises: f1a3c5e7b9d2, k5a7c9e1f3b5
Create Date: 2026-11-02 10:00:00.000000
"""
from typing import Sequence, Union


revision: str = "l6b8d0f2a4c6"
down_revision: Union[str, Sequence[str], None] = ("f1a3c5e7b9d2", "k5a7c9e1f3b5")
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None


def upgrade() -> None:
    pass


def downgrade() -> None:
    pass
