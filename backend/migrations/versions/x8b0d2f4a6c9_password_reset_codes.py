"""password_reset_codes

Bảng mã xác nhận (OTP) đặt lại mật khẩu của chủ cửa hàng. Bảng đã có sẵn (DB tạo bằng create_all) thì bỏ qua.
Downgrade xóa bảng: mã đang chờ mất theo, người dùng chỉ cần xin mã mới.

Revision ID: x8b0d2f4a6c9
Revises: w7a9c1e3b5d8
Create Date: 2026-12-04 10:00:00.000000
"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql as pg


revision: str = "x8b0d2f4a6c9"
down_revision: Union[str, Sequence[str], None] = "w7a9c1e3b5d8"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None


def upgrade() -> None:
    if "password_reset_codes" in set(sa.inspect(op.get_bind()).get_table_names()):
        return
    op.create_table(
        "password_reset_codes",
        sa.Column("id", pg.UUID(as_uuid=True), primary_key=True),
        sa.Column("user_id", pg.UUID(as_uuid=True), sa.ForeignKey("users.id", ondelete="CASCADE"), nullable=False),
        sa.Column("code_hash", sa.String(64), nullable=False),
        sa.Column("expires_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("attempts", sa.Integer(), nullable=False, server_default="0"),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False, server_default=sa.func.now()),
    )
    op.create_index("ix_password_reset_codes_user_id", "password_reset_codes", ["user_id"])


def downgrade() -> None:
    op.drop_index("ix_password_reset_codes_user_id", table_name="password_reset_codes")
    op.drop_table("password_reset_codes")
