"""m11_einvoice_outbox_tracking_path

ADR-M11-0002 slice S10e: two nullable columns on `einvoice_outbox`.
- `tracking_path` VARCHAR(300): path (and query) of the check URL the provider returned with the document, so `check` of an
  adjustment or replacement still follows the provider's own path after the application restarted (the provider used to
  remember the URL in memory only).
- `unknown_since` TIMESTAMPTZ: when the row became UNKNOWN; `resolve_unknown_once` looks the document up for 72 h from here.
Additive; existing rows keep NULL. downgrade() drops both columns; the values only help the worker, so nothing a person
entered is lost.

Revision ID: t4d6f8a0c2e4
Revises: s3c5e7a9b1d3
Create Date: 2026-11-20 18:00:00.000000
"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa


revision: str = "t4d6f8a0c2e4"
down_revision: Union[str, Sequence[str], None] = "s3c5e7a9b1d3"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None

OUTBOX = "einvoice_outbox"


def upgrade() -> None:
    op.add_column(OUTBOX, sa.Column("tracking_path", sa.String(300), nullable=True))
    op.add_column(OUTBOX, sa.Column("unknown_since", sa.DateTime(timezone=True), nullable=True))
    # rows that are already UNKNOWN start their 72 h window now (updated_at is the last change of the row)
    op.execute(sa.text(f"UPDATE {OUTBOX} SET unknown_since = updated_at WHERE state = 'UNKNOWN'"))


def downgrade() -> None:
    op.drop_column(OUTBOX, "unknown_since")
    op.drop_column(OUTBOX, "tracking_path")
