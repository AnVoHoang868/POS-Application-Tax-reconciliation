"""m11_einvoice_tax_code_mismatch

ADR-M11-0002 5.5: `einvoice_provider_configs.suspended_reason` accepts 'TAX_CODE_MISMATCH' (the tax code on the first issued
invoice differs from the registered one). Only the CHECK constraint changes; no column, no data.
downgrade() refuses to run while any row still has the new reason (a person must resolve those stores first; nothing is
guessed), then restores the old CHECK.

Revision ID: u5e7a9b1d3f5
Revises: t4d6f8a0c2e4
Create Date: 2026-11-23 12:00:00.000000
"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa


revision: str = "u5e7a9b1d3f5"
down_revision: Union[str, Sequence[str], None] = "t4d6f8a0c2e4"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None

CONFIGS = "einvoice_provider_configs"
NAME = "ck_einvoice_provider_configs_suspended_reason"
OLD = ("'BILLING_UNPAID','QUOTA_EXHAUSTED','REGISTRATION_INCOMPLETE','NOT_TAX_APPROVED',"
       "'ACCOUNT_NOT_FOUND','INVALID_CREDENTIALS','SERIES_EXPIRED'")
NEW = OLD + ",'TAX_CODE_MISMATCH'"


def upgrade() -> None:
    op.drop_constraint(NAME, CONFIGS, type_="check")
    op.create_check_constraint(NAME, CONFIGS, f"suspended_reason IS NULL OR suspended_reason IN ({NEW})")


def downgrade() -> None:
    held = op.get_bind().execute(sa.text(f"SELECT count(*) FROM {CONFIGS} WHERE suspended_reason = 'TAX_CODE_MISMATCH'")).scalar()
    if held:
        raise RuntimeError(f"{held} cửa hàng đang tạm ngưng TAX_CODE_MISMATCH: xử lý (runbook) trước khi hạ cấp")
    op.drop_constraint(NAME, CONFIGS, type_="check")
    op.create_check_constraint(NAME, CONFIGS, f"suspended_reason IS NULL OR suspended_reason IN ({OLD})")
