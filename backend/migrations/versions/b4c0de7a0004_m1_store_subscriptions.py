"""m1_store_subscriptions

Minimal subscription core (BR-SUB-01 / I-12): one row per store. Existing stores get a fresh TRIAL.

Revision ID: b4c0de7a0004
Revises: b3c0de7a0003
Create Date: 2026-10-05 18:00:00.000000
"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql as pg

revision: str = "b4c0de7a0004"
down_revision: Union[str, None] = "b3c0de7a0003"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None


def upgrade() -> None:
    op.create_table(
        "store_subscriptions",
        sa.Column("id", pg.UUID(as_uuid=True), primary_key=True),
        sa.Column("store_id", pg.UUID(as_uuid=True), sa.ForeignKey("stores.id", ondelete="CASCADE"),
                  nullable=False, unique=True),
        sa.Column("plan_code", sa.String(30), nullable=False),
        sa.Column("status", sa.String(20), nullable=False),
        sa.Column("source", sa.String(20), nullable=False, server_default="MANUAL"),
        sa.Column("external_ref", sa.String(255)),
        sa.Column("trial_ends_at", sa.DateTime(timezone=True)),
        sa.Column("current_period_start", sa.DateTime(timezone=True)),
        sa.Column("current_period_end", sa.DateTime(timezone=True)),
        sa.Column("grace_ends_at", sa.DateTime(timezone=True)),
        sa.Column("cancel_at_period_end", sa.Boolean, nullable=False, server_default=sa.text("false")),
        sa.Column("created_at", sa.DateTime(timezone=True), server_default=sa.func.now(), nullable=False),
        sa.Column("updated_at", sa.DateTime(timezone=True)),
    )
    # Backfill: every existing store starts a 14-day trial now (uuid via gen_random_uuid; ordering is not
    # time-sortable for these legacy rows, which is acceptable).
    op.execute(
        """
        INSERT INTO store_subscriptions
            (id, store_id, plan_code, status, source, trial_ends_at, current_period_start, current_period_end)
        SELECT gen_random_uuid(), s.id, 'TRIAL', 'TRIAL', 'MANUAL',
               now() + interval '14 days', now(), now() + interval '14 days'
        FROM stores s
        """
    )


def downgrade() -> None:
    op.drop_table("store_subscriptions")
