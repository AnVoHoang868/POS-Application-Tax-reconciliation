"""create_accounts_table

Revision ID: 1706da0fd42b
Revises: e4b2d187cf92
Create Date: 2026-09-30 16:45:49.862107

"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa


# revision identifiers, used by Alembic.
revision: str = '1706da0fd42b'
down_revision: Union[str, None] = 'e4b2d187cf92'
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None


def upgrade() -> None:
    conn = op.get_bind()
    inspector = sa.inspect(conn)
    tables = inspector.get_table_names()

    if 'accounts' not in tables:
        op.create_table(
            'accounts',
            sa.Column('id', sa.BigInteger(), autoincrement=True, nullable=False),
            sa.Column('store_id', sa.BigInteger(), nullable=False),
            sa.Column('name', sa.String(length=255), nullable=False),
            sa.Column('account_type', sa.String(length=50), server_default='CASH', nullable=False),
            sa.Column('account_number', sa.String(length=100), nullable=True),
            sa.Column('bank_name', sa.String(length=100), nullable=True),
            sa.Column('branch', sa.String(length=255), nullable=True),
            sa.Column('account_holder_name', sa.String(length=255), nullable=True),
            sa.Column('initial_balance', sa.BigInteger(), server_default='0', nullable=False),
            sa.Column('current_balance', sa.BigInteger(), server_default='0', nullable=False),
            sa.Column('currency', sa.String(length=10), server_default='VND', nullable=False),
            sa.Column('is_default', sa.Boolean(), server_default=sa.text('false'), nullable=False),
            sa.Column('status', sa.String(length=30), server_default='ACTIVE', nullable=False),
            sa.Column('description', sa.Text(), nullable=True),
            sa.Column('created_at', sa.DateTime(timezone=True), server_default=sa.text('now()'), nullable=False),
            sa.Column('updated_at', sa.DateTime(timezone=True), nullable=True),
            sa.ForeignKeyConstraint(['store_id'], ['stores.id'], ondelete='CASCADE'),
            sa.PrimaryKeyConstraint('id'),
            sa.UniqueConstraint('store_id', 'name', name='uq_accounts_store_name')
        )
        op.create_index(op.f('ix_accounts_store_id'), 'accounts', ['store_id'], unique=False)
        op.create_index(op.f('ix_accounts_account_type'), 'accounts', ['account_type'], unique=False)
        op.create_index(op.f('ix_accounts_status'), 'accounts', ['status'], unique=False)
    else:
        columns = [c['name'] for c in inspector.get_columns('accounts')]
        if 'branch' not in columns:
            op.add_column('accounts', sa.Column('branch', sa.String(length=255), nullable=True))
        if 'account_holder_name' not in columns:
            op.add_column('accounts', sa.Column('account_holder_name', sa.String(length=255), nullable=True))
        if 'initial_balance' not in columns:
            op.add_column('accounts', sa.Column('initial_balance', sa.BigInteger(), server_default='0', nullable=False))
        if 'currency' not in columns:
            op.add_column('accounts', sa.Column('currency', sa.String(length=10), server_default='VND', nullable=False))
        if 'is_default' not in columns:
            op.add_column('accounts', sa.Column('is_default', sa.Boolean(), server_default=sa.text('false'), nullable=False))
        if 'status' not in columns:
            op.add_column('accounts', sa.Column('status', sa.String(length=30), server_default='ACTIVE', nullable=False))
        if 'description' not in columns:
            op.add_column('accounts', sa.Column('description', sa.Text(), nullable=True))
        if 'is_active' in columns:
            op.alter_column('accounts', 'is_active', nullable=True, server_default=sa.text('true'))


def downgrade() -> None:
    op.drop_index(op.f('ix_accounts_status'), table_name='accounts')
    op.drop_index(op.f('ix_accounts_account_type'), table_name='accounts')
    op.drop_index(op.f('ix_accounts_store_id'), table_name='accounts')
    op.drop_table('accounts')
