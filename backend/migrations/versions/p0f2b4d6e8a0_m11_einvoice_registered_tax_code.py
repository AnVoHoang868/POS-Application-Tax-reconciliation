"""m11_einvoice_registered_tax_code

M11 S5/S6 security round: the e-invoice identity of a store is the tax code the provider accepted, not the
free-text `stores.tax_code` (which any store admin can edit).
- adds `einvoice_provider_configs.registered_tax_code` (normalized, nullable);
- backfills it for ACCEPTED rows from `stores.tax_code` (trimmed, well-formed, at most 20 characters); when several
  ACCEPTED stores share one code, only the earliest registration keeps it;
- ACCEPTED rows that get no code (duplicate, blank, malformed, too long) are reset to registration_status NONE
  (registered_at and registration_ref cleared) so the store can register again;
- creates the partial unique index `uq_einvoice_provider_configs_tax_code` (one ACCEPTED registration per tax code).

downgrade(): drops the index and the column (the stored value is lost; it can be rebuilt from `stores.tax_code`).

Revision ID: p0f2b4d6e8a0
Revises: o9e1a3c5d7f9
Create Date: 2026-11-17 09:00:00.000000
"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa


revision: str = "p0f2b4d6e8a0"
down_revision: Union[str, Sequence[str], None] = "o9e1a3c5d7f9"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None

# Normalized like `str.strip()` in the app (leading/trailing whitespace only), then the same format as
# `is_valid_tax_code` (ASCII digits: 10, 10-3 or 12) and the column length. When several ACCEPTED stores share one valid
# code, only the earliest registration keeps it.
BACKFILL_SQL = r"""
WITH norm AS (
    SELECT c.store_id, c.registered_at, regexp_replace(coalesce(s.tax_code, ''), '^\s+|\s+$', '', 'g') AS code
    FROM einvoice_provider_configs c JOIN stores s ON s.id = c.store_id
    WHERE c.registration_status = 'ACCEPTED'
), winner AS (
    SELECT DISTINCT ON (code) store_id, code FROM norm
    WHERE length(code) <= 20 AND code ~ '^([0-9]{10}(-[0-9]{3})?|[0-9]{12})$'
    ORDER BY code, registered_at, store_id
)
UPDATE einvoice_provider_configs c SET registered_tax_code = w.code FROM winner w WHERE w.store_id = c.store_id
"""

# ACCEPTED rows that got no code (duplicate, blank, malformed, too long) go back to NONE so the store can register
# again; registered_at must be cleared with it (ck_einvoice_provider_configs_registered_at).
RESET_SQL = """
UPDATE einvoice_provider_configs
SET registration_status = 'NONE', registered_at = NULL, registration_ref = NULL
WHERE registration_status = 'ACCEPTED' AND registered_tax_code IS NULL
"""


def upgrade() -> None:
    op.add_column("einvoice_provider_configs", sa.Column("registered_tax_code", sa.String(20), nullable=True))
    op.execute(BACKFILL_SQL)
    op.execute(RESET_SQL)
    op.create_index(
        "uq_einvoice_provider_configs_tax_code", "einvoice_provider_configs", ["registered_tax_code"], unique=True,
        postgresql_where=sa.text("registration_status = 'ACCEPTED' AND registered_tax_code IS NOT NULL"))


def downgrade() -> None:
    op.drop_index("uq_einvoice_provider_configs_tax_code", table_name="einvoice_provider_configs")
    op.drop_column("einvoice_provider_configs", "registered_tax_code")
