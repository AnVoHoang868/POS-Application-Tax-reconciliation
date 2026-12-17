"""einvoice_info_adjustment

New e-invoice kind INFO_ADJUSTMENT (buyer-information adjustment, amount 0, no return order). The kind column goes from
12 to 20 characters and its CHECK constraint accepts the new value. Downgrade fails when INFO_ADJUSTMENT rows exist:
they would have to be deleted first.

Revision ID: z2b4d6f8a0c1
Revises: y1a3c5e7b9d2
Create Date: 2026-12-17 14:00:00.000000
"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa

revision: str = "z2b4d6f8a0c1"
down_revision: Union[str, Sequence[str], None] = "y1a3c5e7b9d2"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None

_NAME = "ck_invoice_einvoices_kind"
_OLD = "kind IN ('ORIGINAL','ADJUSTMENT','REPLACEMENT')"
_NEW = "kind IN ('ORIGINAL','ADJUSTMENT','REPLACEMENT','INFO_ADJUSTMENT')"


def _recreate(condition: str) -> None:
    op.execute(f"ALTER TABLE invoice_einvoices DROP CONSTRAINT IF EXISTS {_NAME}")
    op.create_check_constraint(_NAME, "invoice_einvoices", condition)


def upgrade() -> None:
    op.alter_column("invoice_einvoices", "kind", existing_type=sa.String(12), type_=sa.String(20), existing_nullable=False)
    _recreate(_NEW)


def downgrade() -> None:
    _recreate(_OLD)
    op.alter_column("invoice_einvoices", "kind", existing_type=sa.String(20), type_=sa.String(12), existing_nullable=False)
