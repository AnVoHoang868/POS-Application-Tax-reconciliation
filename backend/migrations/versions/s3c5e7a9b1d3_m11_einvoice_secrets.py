"""m11_einvoice_secrets

ADR-M11-0002 slice S10b: table `einvoice_provider_secrets` (one row per store) holding the provider client id and the
AES-256-GCM encrypted client secret (nonce || ciphertext || tag) with the id of the master key that encrypted it.
Additive; nothing existing changes.

downgrade() refuses to run (and changes nothing) while the table holds credentials: they cannot be recreated from
anything else, so the operator has to decide (the stores must enter them again).

Revision ID: s3c5e7a9b1d3
Revises: r2b4d6f8a0c2
Create Date: 2026-11-20 14:00:00.000000
"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql


revision: str = "s3c5e7a9b1d3"
down_revision: Union[str, Sequence[str], None] = "r2b4d6f8a0c2"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None

TABLE = "einvoice_provider_secrets"


def upgrade() -> None:
    op.create_table(
        TABLE,
        sa.Column("store_id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("provider_code", sa.String(10), nullable=False),
        sa.Column("client_id", sa.String(200), nullable=False),
        sa.Column("client_secret_enc", sa.LargeBinary(), nullable=False),
        sa.Column("key_id", sa.String(20), nullable=False),
        sa.Column("updated_by", postgresql.UUID(as_uuid=True), nullable=True),
        sa.Column("created_at", sa.DateTime(timezone=True), server_default=sa.func.now(), nullable=False),
        sa.Column("updated_at", sa.DateTime(timezone=True), server_default=sa.func.now(), nullable=False),
        sa.ForeignKeyConstraint(["store_id"], ["einvoice_provider_configs.store_id"]),
        sa.ForeignKeyConstraint(["updated_by"], ["users.id"]),
        sa.PrimaryKeyConstraint("store_id"),
        sa.CheckConstraint("provider_code IN ('SEPAY')", name="ck_einvoice_provider_secrets_provider"),
        sa.CheckConstraint("octet_length(client_secret_enc) >= 28", name="ck_einvoice_provider_secrets_enc_length"),
    )


def downgrade() -> None:
    held = op.get_bind().execute(sa.text(f"SELECT count(*) FROM {TABLE}")).scalar()
    if held:
        raise RuntimeError(
            f"Không thể lùi migration {revision}: bảng {TABLE} còn {held} khóa nhà cung cấp đã mã hóa. "
            "Xóa chúng một cách có chủ đích (các cửa hàng phải nhập lại khóa) rồi chạy lại downgrade.")
    op.drop_table(TABLE)
