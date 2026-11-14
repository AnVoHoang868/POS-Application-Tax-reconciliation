"""m13_ai_chunks_amended_by

M13 RAG: `ai_chunks.amended_by` names the amending provision already applied to the chunk text
(e.g. NĐ 141/2026 raising the NĐ 68/2026 threshold to 01 tỷ). Re-ingest to fill it; until then it stays null.

Revision ID: b9d1f3a5c7e2
Revises: a8d4c2e6f0b3
Create Date: 2026-11-12 10:00:00.000000
"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa


revision: str = "b9d1f3a5c7e2"
down_revision: Union[str, Sequence[str], None] = "a8d4c2e6f0b3"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None


def _columns() -> set[str]:
    return {c["name"] for c in sa.inspect(op.get_bind()).get_columns("ai_chunks")}


def upgrade() -> None:
    if "amended_by" not in _columns():  # DB built by create_all already has it
        op.add_column("ai_chunks", sa.Column("amended_by", sa.String(200), nullable=True))


def downgrade() -> None:
    if "amended_by" in _columns():
        op.drop_column("ai_chunks", "amended_by")
