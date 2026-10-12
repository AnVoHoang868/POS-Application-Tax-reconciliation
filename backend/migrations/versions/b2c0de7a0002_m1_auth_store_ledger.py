"""m1_auth_store_ledger

Steps B0/B2/B3 (ROADMAP 3.3): permission flags, email login, token versioning,
lock-out columns, store profile/settings/webhook key, account fields and the
AccountTransaction ledger (existing balances are back-filled into the ledger so
that current_balance = opening_balance + SUM(signed_amount) holds, I-05).

Revision ID: b2c0de7a0002
Revises: b1c0de7a0001
Create Date: 2026-10-05 12:00:00.000000
"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql as pg

revision: str = "b2c0de7a0002"
down_revision: Union[str, None] = "b1c0de7a0001"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None

UUID7_FN = """
CREATE OR REPLACE FUNCTION pg_temp.uuid7_gen() RETURNS uuid AS $$
  SELECT encode(set_bit(set_bit(overlay(uuid_send(gen_random_uuid())
    placing substring(int8send(floor(extract(epoch FROM clock_timestamp()) * 1000)::bigint) FROM 3)
    FROM 1 FOR 6), 52, 1), 53, 1), 'hex')::uuid;
$$ LANGUAGE sql VOLATILE;
"""


def upgrade() -> None:
    op.execute(UUID7_FN)

    # ---------------- users ----------------
    op.alter_column("users", "phone_number", new_column_name="phone")
    op.execute("DROP INDEX IF EXISTS ix_users_phone_number")
    op.create_index("ix_users_phone", "users", ["phone"], unique=False)
    op.add_column("users", sa.Column("permissions", pg.JSONB, server_default=sa.text("'{}'::jsonb"), nullable=False))
    op.add_column("users", sa.Column("must_change_password", sa.Boolean, server_default=sa.text("false"), nullable=False))
    op.add_column("users", sa.Column("token_version", sa.Integer, server_default=sa.text("0"), nullable=False))
    op.add_column("users", sa.Column("failed_login_count", sa.Integer, server_default=sa.text("0"), nullable=False))
    op.add_column("users", sa.Column("locked_until", sa.DateTime(timezone=True), nullable=True))
    # email becomes the login identity: back-fill placeholders for legacy rows without one
    op.execute("""UPDATE users SET email = 'user-' || replace(id::text, '-', '') || '@migrated.invalid'
                  WHERE email IS NULL OR email = ''""")
    op.execute("UPDATE users SET email = lower(email)")
    op.alter_column("users", "email", existing_type=sa.String(255), nullable=False)
    op.execute("DROP INDEX IF EXISTS ix_users_email")
    op.execute("DROP INDEX IF EXISTS ix_users_username")
    op.execute("ALTER TABLE users DROP CONSTRAINT IF EXISTS users_email_key")
    op.execute("ALTER TABLE users DROP CONSTRAINT IF EXISTS users_username_key")
    op.execute("ALTER TABLE users DROP CONSTRAINT IF EXISTS users_phone_number_key")
    op.create_index("uq_users_store_username", "users", ["store_id", "username"], unique=True,
                    postgresql_where=sa.text("deleted_at IS NULL"))
    op.create_index("uq_users_email", "users", ["email"], unique=True,
                    postgresql_where=sa.text("deleted_at IS NULL"))
    op.execute("UPDATE users SET status = 'LOCKED' WHERE status IN ('INACTIVE', 'SUSPENDED')")

    # ---------------- stores ----------------
    op.add_column("stores", sa.Column("tax_code", sa.String(50), nullable=True))
    op.add_column("stores", sa.Column("business_type", sa.String(100), nullable=True))
    op.add_column("stores", sa.Column("default_tax_category_code", sa.String(50), nullable=True))
    op.add_column("stores", sa.Column("tax_filing_period", sa.String(20), server_default="QUARTER", nullable=False))
    op.add_column("stores", sa.Column("timezone", sa.String(50), server_default="Asia/Ho_Chi_Minh", nullable=False))
    op.add_column("stores", sa.Column("webhook_key", sa.String(100), nullable=True))
    op.add_column("stores", sa.Column("webhook_secret_hash", sa.String(255), nullable=True))
    op.add_column("stores", sa.Column("settings", pg.JSONB, server_default=sa.text("'{}'::jsonb"), nullable=False))
    op.execute("UPDATE stores SET webhook_key = md5(random()::text || id::text) || md5(id::text || random()::text)")
    op.alter_column("stores", "webhook_key", existing_type=sa.String(100), nullable=False)
    op.create_unique_constraint("stores_webhook_key_key", "stores", ["webhook_key"])

    # ---------------- accounts ----------------
    op.alter_column("accounts", "initial_balance", new_column_name="opening_balance")
    op.alter_column("accounts", "account_holder_name", new_column_name="account_holder")
    op.add_column("accounts", sa.Column("bank_code", sa.String(20), nullable=True))
    op.add_column("accounts", sa.Column("allow_negative", sa.Boolean, server_default=sa.text("false"), nullable=False))
    op.add_column("accounts", sa.Column("fee_rate", sa.Numeric(6, 4), server_default=sa.text("0"), nullable=False))
    op.add_column("accounts", sa.Column("closed_at", sa.DateTime(timezone=True), nullable=True))
    op.execute("UPDATE accounts SET closed_at = COALESCE(updated_at, now()) WHERE status = 'CLOSED'")
    op.create_index("uq_accounts_bank_number", "accounts", ["bank_code", "account_number"], unique=True,
                    postgresql_where=sa.text("account_type = 'BANK' AND status <> 'CLOSED'"))

    # ---------------- ledger ----------------
    op.create_table(
        "account_transactions",
        sa.Column("id", pg.UUID(as_uuid=True), primary_key=True),
        sa.Column("store_id", pg.UUID(as_uuid=True), sa.ForeignKey("stores.id"), nullable=False),
        sa.Column("account_id", pg.UUID(as_uuid=True), sa.ForeignKey("accounts.id"), nullable=False),
        sa.Column("txn_type", sa.String(30), nullable=False),
        sa.Column("signed_amount", sa.BigInteger, nullable=False),
        sa.Column("balance_after", sa.BigInteger, nullable=False),
        sa.Column("ref_type", sa.String(50), nullable=True),
        sa.Column("ref_id", pg.UUID(as_uuid=True), nullable=True),
        sa.Column("note", sa.Text, nullable=True),
        sa.Column("created_by", pg.UUID(as_uuid=True), sa.ForeignKey("users.id"), nullable=True),
        sa.Column("occurred_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("created_at", sa.DateTime(timezone=True), server_default=sa.func.now(), nullable=False),
    )
    op.create_index("ix_account_txn_account_time", "account_transactions", ["account_id", "occurred_at"])
    op.create_index("ix_account_txn_store_time", "account_transactions", ["store_id", "occurred_at"])
    op.create_index("ix_account_txn_ref", "account_transactions", ["ref_type", "ref_id"])

    # Back-fill so that opening_balance + SUM(signed_amount) = current_balance (I-05)
    op.execute("""
        INSERT INTO account_transactions
          (id, store_id, account_id, txn_type, signed_amount, balance_after, ref_type, ref_id, note, occurred_at)
        SELECT pg_temp.uuid7_gen(), store_id, id, 'OPENING', opening_balance, opening_balance,
               'ACCOUNT_OPENING', id, 'Số dư đầu kỳ (chuyển đổi)', created_at
        FROM accounts WHERE opening_balance <> 0
    """)
    op.execute("""
        INSERT INTO account_transactions
          (id, store_id, account_id, txn_type, signed_amount, balance_after, ref_type, ref_id, note, occurred_at)
        SELECT pg_temp.uuid7_gen(), store_id, id, 'ADJUSTMENT', current_balance - opening_balance,
               current_balance, 'ACCOUNT_ADJUST', id, 'Chuyển đổi: chênh lệch đã có trước khi có sổ cái', now()
        FROM accounts WHERE current_balance <> opening_balance
    """)


def downgrade() -> None:
    raise NotImplementedError("One-way migration; restore from backup to revert.")
