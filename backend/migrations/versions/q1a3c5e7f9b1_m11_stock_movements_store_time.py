"""m11_stock_movements_store_time

M11 S7 review: the S2d stock book scans `stock_movements` by store and time window (opening = everything before the
window, receipts and issues inside it). The existing indexes are (product_id, seq), (ref_type, ref_id) and the single
column store_id, none of which serves `store_id = ? AND occurred_at < ?` ordered or bounded by time. Adds
`ix_stock_movements_store_time (store_id, occurred_at)`.

No data change. downgrade() drops the index (nothing else depends on it).

Revision ID: q1a3c5e7f9b1
Revises: p0f2b4d6e8a0
Create Date: 2026-11-17 14:00:00.000000
"""
from typing import Sequence, Union

from alembic import op

revision: str = "q1a3c5e7f9b1"
down_revision: Union[str, Sequence[str], None] = "p0f2b4d6e8a0"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None

INDEX = "ix_stock_movements_store_time"


def upgrade() -> None:
    op.create_index(INDEX, "stock_movements", ["store_id", "occurred_at"])


def downgrade() -> None:
    op.drop_index(INDEX, table_name="stock_movements")
