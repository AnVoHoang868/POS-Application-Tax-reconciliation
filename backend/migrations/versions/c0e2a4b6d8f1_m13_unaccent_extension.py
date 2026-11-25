"""m13_unaccent_extension

M13: the `unaccent` extension, so name lookups match text typed without Vietnamese diacritics
("sua tuoi" finds "Sữa tươi"); used by `app.core.search.unaccent_contains`. It is a contrib module shipped with
the Postgres image, nothing to build. No table changes.

Revision ID: c0e2a4b6d8f1
Revises: b9d1f3a5c7e2
Create Date: 2026-11-15 10:00:00.000000
"""
from typing import Sequence, Union

from alembic import op


revision: str = "c0e2a4b6d8f1"
down_revision: Union[str, Sequence[str], None] = "b9d1f3a5c7e2"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None


def upgrade() -> None:
    op.execute("CREATE EXTENSION IF NOT EXISTS unaccent")


def downgrade() -> None:
    op.execute("DROP EXTENSION IF EXISTS unaccent")
