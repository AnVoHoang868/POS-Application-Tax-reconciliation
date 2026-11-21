"""m10_bank_webhooks

M10 bổ sung nguồn dữ liệu thứ ba cho đối soát: webhook biến động số dư của SePay (BR-REC-07). Bảng
`bank_webhooks` giữ khóa định tuyến (`store_key`, nằm trong URL) và băm SHA-256 của bí mật dùng chung cho mỗi
(cửa hàng, nhà cung cấp). Giao dịch nhận qua webhook ghi vào `bank_transactions` với `data_source = 'WEBHOOK'`
(cột chuỗi, không có ràng buộc CHECK, nên không cần đổi bảng đó).

Revision ID: m10b2c3d4e5f6
Revises: m10a1b2c3d4e5
Create Date: 2026-11-20 10:00:00.000000
"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql as pg


revision: str = "m10b2c3d4e5f6"
down_revision: Union[str, None] = "m10a1b2c3d4e5"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None


def upgrade() -> None:
    if sa.inspect(op.get_bind()).has_table("bank_webhooks"):
        return  # DB built by create_all already has it
    op.create_table(
        "bank_webhooks",
        sa.Column("id", pg.UUID(as_uuid=True), primary_key=True),
        sa.Column("store_id", pg.UUID(as_uuid=True), sa.ForeignKey("stores.id"), nullable=False),
        sa.Column("provider", sa.String(20), nullable=False),
        sa.Column("store_key", sa.String(64), nullable=False),
        sa.Column("secret_hash", sa.String(64), nullable=False),
        sa.Column("secret_hint", sa.String(8), nullable=False),
        sa.Column("created_by", pg.UUID(as_uuid=True), sa.ForeignKey("users.id"), nullable=True),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("secret_rotated_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("last_received_at", sa.DateTime(timezone=True), nullable=True),
        sa.UniqueConstraint("store_id", "provider", name="uq_bank_webhooks_store_provider"),
        sa.UniqueConstraint("store_key", name="uq_bank_webhooks_store_key"),
    )


def downgrade() -> None:
    op.drop_table("bank_webhooks")
