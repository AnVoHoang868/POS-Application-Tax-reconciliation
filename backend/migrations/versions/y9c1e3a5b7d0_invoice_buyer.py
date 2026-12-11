"""invoice_buyer

Buyer block of a sale (company invoice request): type, name, tax code, address, email. All columns are nullable,
so old sales and retail sales ("Khách lẻ") stay untouched. Columns that already exist (DB built by create_all) are
skipped. Downgrade drops the columns: the buyer data of existing sales is lost.

Revision ID: y9c1e3a5b7d0
Revises: x8b0d2f4a6c9
Create Date: 2026-12-11 10:00:00.000000
"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa


revision: str = "y9c1e3a5b7d0"
down_revision: Union[str, Sequence[str], None] = "x8b0d2f4a6c9"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None

_COLUMNS = (
    ("buyer_type", sa.String(20)),
    ("buyer_name", sa.String(255)),
    ("buyer_tax_code", sa.String(20)),
    ("buyer_address", sa.String(500)),
    ("buyer_email", sa.String(255)),
)


def upgrade() -> None:
    existing = {c["name"] for c in sa.inspect(op.get_bind()).get_columns("invoices")}
    for name, column_type in _COLUMNS:
        if name not in existing:
            op.add_column("invoices", sa.Column(name, column_type, nullable=True))


def downgrade() -> None:
    existing = {c["name"] for c in sa.inspect(op.get_bind()).get_columns("invoices")}
    for name, _ in reversed(_COLUMNS):
        if name in existing:
            op.drop_column("invoices", name)
