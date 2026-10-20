"""merge_m3_m4_heads

M3 (c5a7e9d1b3f2) và M4 (b5c0de7a0005) được làm song song nên cùng nối sau b4c0de7a0004,
khiến Alembic có hai head (`alembic upgrade head` / bootstrap_db.py báo "Multiple heads").

Revision gộp này đưa về một head mà không sửa hai migration đã phát hành: DB đã chạy một trong
hai (dev DB theo nhánh M3 ở c5a7e9d1b3f2, theo nhánh M4 ở b5c0de7a0005) sẽ chạy nốt cái còn lại.
Hai migration đụng các bảng khác nhau nên thứ tự chạy không đổi kết quả. Không có thay đổi schema.

Revision ID: d6a1f4c8e2b7
Revises: b5c0de7a0005, c5a7e9d1b3f2
Create Date: 2026-10-20 23:00:00.000000
"""
from typing import Sequence, Union


revision: str = "d6a1f4c8e2b7"
down_revision: Union[str, Sequence[str], None] = ("b5c0de7a0005", "c5a7e9d1b3f2")
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None


def upgrade() -> None:
    pass


def downgrade() -> None:
    pass
