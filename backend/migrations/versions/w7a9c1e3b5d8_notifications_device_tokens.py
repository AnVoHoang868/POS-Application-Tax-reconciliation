"""notifications_device_tokens

Thông báo đẩy FCM và thông báo trong ứng dụng: bảng `device_tokens` (token FCM theo lần cài app) và `notifications`
(một dòng mỗi người nhận, giữ cả trạng thái đã đọc và trạng thái đẩy).

Bảng đã có sẵn (DB tạo bằng create_all) thì bỏ qua. Downgrade xóa hai bảng: thông báo và token mất theo.

Revision ID: w7a9c1e3b5d8
Revises: v6f8b0d2e4a6
Create Date: 2026-12-01 23:30:00.000000
"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql as pg


revision: str = "w7a9c1e3b5d8"
down_revision: Union[str, Sequence[str], None] = "v6f8b0d2e4a6"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None


def upgrade() -> None:
    tables = set(sa.inspect(op.get_bind()).get_table_names())
    if "device_tokens" not in tables:
        op.create_table(
            "device_tokens",
            sa.Column("id", pg.UUID(as_uuid=True), primary_key=True),
            sa.Column("store_id", pg.UUID(as_uuid=True), sa.ForeignKey("stores.id"), nullable=False),
            sa.Column("user_id", pg.UUID(as_uuid=True), sa.ForeignKey("users.id", ondelete="CASCADE"), nullable=False),
            sa.Column("token", sa.String(512), nullable=False, unique=True),
            sa.Column("device_id", sa.String(100), nullable=True),
            sa.Column("platform", sa.String(20), nullable=False, server_default="ANDROID"),
            sa.Column("app_version", sa.String(32), nullable=True),
            sa.Column("created_at", sa.DateTime(timezone=True), nullable=False, server_default=sa.func.now()),
            sa.Column("last_seen_at", sa.DateTime(timezone=True), nullable=False, server_default=sa.func.now()),
        )
        op.create_index("ix_device_tokens_user", "device_tokens", ["user_id"])
    if "notifications" not in tables:
        op.create_table(
            "notifications",
            sa.Column("id", pg.UUID(as_uuid=True), primary_key=True),
            sa.Column("store_id", pg.UUID(as_uuid=True), sa.ForeignKey("stores.id"), nullable=False),
            sa.Column("user_id", pg.UUID(as_uuid=True), sa.ForeignKey("users.id", ondelete="CASCADE"), nullable=False),
            sa.Column("event_type", sa.String(50), nullable=False),
            sa.Column("entity_type", sa.String(30), nullable=True),
            sa.Column("entity_id", pg.UUID(as_uuid=True), nullable=True),
            sa.Column("title", sa.String(150), nullable=False),
            sa.Column("body", sa.String(300), nullable=False),
            sa.Column("data", pg.JSONB, nullable=True),
            sa.Column("dedupe_key", sa.String(120), nullable=True),
            sa.Column("created_at", sa.DateTime(timezone=True), nullable=False, server_default=sa.func.now()),
            sa.Column("read_at", sa.DateTime(timezone=True), nullable=True),
            sa.Column("push_state", sa.String(10), nullable=False, server_default="PENDING"),
            sa.Column("push_attempts", sa.Integer, nullable=False, server_default="0"),
            sa.Column("next_attempt_at", sa.DateTime(timezone=True), nullable=True),
            sa.Column("pushed_at", sa.DateTime(timezone=True), nullable=True),
        )
        op.create_index("ix_notifications_user_created", "notifications", ["user_id", sa.text("created_at DESC")])
        op.create_index("ix_notifications_user_unread", "notifications", ["user_id"],
                        postgresql_where=sa.text("read_at IS NULL"))
        op.create_index("uq_notifications_user_dedupe", "notifications", ["user_id", "dedupe_key"], unique=True,
                        postgresql_where=sa.text("dedupe_key IS NOT NULL"))
        op.create_index("ix_notifications_push_due", "notifications", ["next_attempt_at"],
                        postgresql_where=sa.text("push_state = 'PENDING'"))


def downgrade() -> None:
    tables = set(sa.inspect(op.get_bind()).get_table_names())
    if "notifications" in tables:
        op.drop_table("notifications")
    if "device_tokens" in tables:
        op.drop_table("device_tokens")
