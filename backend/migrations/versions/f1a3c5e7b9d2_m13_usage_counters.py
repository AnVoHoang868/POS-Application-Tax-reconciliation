"""m13_usage_counters

Module M13 (trợ lý AI): bảng `usage_counters` đếm mức dùng theo kỳ (BR-AI-05, M13-R4), ví dụ
lượt hỏi AI trong tháng. Khóa chính (store_id, metric, period_key) theo DATABASE_SPEC mục 11.

Bảng đã có sẵn (DB tạo bằng create_all) thì bỏ qua. Downgrade xóa bảng: số lượt đã dùng trong tháng mất theo.

Revision ID: f1a3c5e7b9d2
Revises: e7b2a5d9c4f1
Create Date: 2026-10-28 10:00:00.000000
"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql as pg


revision: str = "f1a3c5e7b9d2"
down_revision: Union[str, Sequence[str], None] = "e7b2a5d9c4f1"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None


def upgrade() -> None:
    if "usage_counters" in sa.inspect(op.get_bind()).get_table_names():
        return
    op.create_table(
        "usage_counters",
        sa.Column("store_id", pg.UUID(as_uuid=True), sa.ForeignKey("stores.id", ondelete="CASCADE"),
                  primary_key=True),
        sa.Column("metric", sa.String(50), primary_key=True),
        sa.Column("period_key", sa.String(20), primary_key=True),
        sa.Column("value", sa.BigInteger, nullable=False, server_default="0"),
    )


def downgrade() -> None:
    if "usage_counters" in sa.inspect(op.get_bind()).get_table_names():
        op.drop_table("usage_counters")
