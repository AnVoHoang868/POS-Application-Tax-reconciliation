"""merge_m10_and_m11

Joins the two migration branches that grew in parallel: M10 (bank reconciliation, `m10a1b2c3d4e5`, from main) and M11
(tax profiles, e-invoice and SePay provider, `u5e7a9b1d3f5`). The branches touch different tables (M10 rebuilds
`bank_transactions` and `reconciliations`; M11 adds the tax and e-invoice tables), so this revision changes nothing.

Revision ID: v6f8b0d2e4a6
Revises: m10a1b2c3d4e5, u5e7a9b1d3f5
Create Date: 2026-11-25 15:00:00.000000
"""
from typing import Sequence, Union

revision: str = "v6f8b0d2e4a6"
down_revision: Union[str, Sequence[str], None] = ("m10a1b2c3d4e5", "u5e7a9b1d3f5")
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None


def upgrade() -> None:
    pass


def downgrade() -> None:
    pass
