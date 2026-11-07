"""m13_ai_documents_chunks

M13 RAG: pgvector extension plus the shared tax document store `ai_documents` / `ai_chunks`
(M13_AGENTIC_AI_PLAN section 3.3). No `store_id`: the documents are public law, the same for every store.

Needs the pgvector build of Postgres (docker/postgres/Dockerfile). Tables that already exist (DB built by
create_all) are skipped. Downgrade drops both tables and the extension: ingested chunks are lost, re-ingest.

Revision ID: a8d4c2e6f0b3
Revises: l6b8d0f2a4c6
Create Date: 2026-11-03 10:00:00.000000
"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa
from pgvector.sqlalchemy import Vector
from sqlalchemy.dialects import postgresql as pg


revision: str = "a8d4c2e6f0b3"
down_revision: Union[str, Sequence[str], None] = "l6b8d0f2a4c6"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None


def upgrade() -> None:
    op.execute("CREATE EXTENSION IF NOT EXISTS vector")
    tables = sa.inspect(op.get_bind()).get_table_names()
    if "ai_documents" not in tables:
        op.create_table(
            "ai_documents",
            sa.Column("id", pg.UUID(as_uuid=True), primary_key=True),
            sa.Column("doc_number", sa.String(50), nullable=False, unique=True),
            sa.Column("title", sa.Text, nullable=False),
            sa.Column("effective_from", sa.Date, nullable=False),
            sa.Column("effective_to", sa.Date, nullable=True),
            sa.Column("source_url", sa.Text, nullable=True),
            sa.Column("created_at", sa.DateTime(timezone=True), nullable=False, server_default=sa.func.now()),
        )
    if "ai_chunks" not in tables:
        op.create_table(
            "ai_chunks",
            sa.Column("id", pg.UUID(as_uuid=True), primary_key=True),
            sa.Column("document_id", pg.UUID(as_uuid=True),
                      sa.ForeignKey("ai_documents.id", ondelete="CASCADE"), nullable=False),
            sa.Column("ordinal", sa.Integer, nullable=False),
            sa.Column("article", sa.String(30), nullable=False),
            sa.Column("clause", sa.String(30), nullable=True),
            sa.Column("text", sa.Text, nullable=False),
            sa.Column("embedding", Vector(1024), nullable=False),
            sa.Column("search_tsv", pg.TSVECTOR, sa.Computed("to_tsvector('simple', text)", persisted=True)),
            sa.UniqueConstraint("document_id", "ordinal", name="uq_ai_chunks_document_ordinal"),
        )
        op.create_index("ix_ai_chunks_document_id", "ai_chunks", ["document_id"])


def downgrade() -> None:
    tables = sa.inspect(op.get_bind()).get_table_names()
    if "ai_chunks" in tables:
        op.drop_table("ai_chunks")
    if "ai_documents" in tables:
        op.drop_table("ai_documents")
    op.execute("DROP EXTENSION IF EXISTS vector")
