"""add_paid_amount_to_orders

Revision ID: ccfd1969b614
Revises: 1706da0fd42b
Create Date: 2026-10-01 17:14:44.554407

"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa


# revision identifiers, used by Alembic.
revision: str = 'ccfd1969b614'
down_revision: Union[str, None] = '1706da0fd42b'
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None


def upgrade() -> None:
    conn = op.get_bind()
    inspector = sa.inspect(conn)

    def col_exists(tbl: str, col: str) -> bool:
        return col in [c['name'] for c in inspector.get_columns(tbl)]

    def idx_exists(tbl: str, idx: str) -> bool:
        return idx in [i['name'] for i in inspector.get_indexes(tbl)]

    def fk_exists(tbl: str, fk: str) -> bool:
        return fk in [f['name'] for f in inspector.get_foreign_keys(tbl)]

    # 1. Bank transactions account_id
    if not col_exists('bank_transactions', 'account_id'):
        op.add_column('bank_transactions', sa.Column('account_id', sa.BigInteger(), nullable=True))
    if not idx_exists('bank_transactions', 'ix_bank_transactions_account_id'):
        op.create_index(op.f('ix_bank_transactions_account_id'), 'bank_transactions', ['account_id'], unique=False)
    if not fk_exists('bank_transactions', 'fk_bank_transactions_account_id') and not fk_exists('bank_transactions', 'bank_transactions_account_id_fkey'):
        op.create_foreign_key('fk_bank_transactions_account_id', 'bank_transactions', 'accounts', ['account_id'], ['id'])

    # 2. Order items fields
    if not col_exists('order_items', 'discount'):
        op.add_column('order_items', sa.Column('discount', sa.BigInteger(), server_default='0', nullable=False))
    if not col_exists('order_items', 'serial_number'):
        op.add_column('order_items', sa.Column('serial_number', sa.String(length=100), nullable=True))
    if not col_exists('order_items', 'warranty_months'):
        op.add_column('order_items', sa.Column('warranty_months', sa.Integer(), server_default='0', nullable=False))
    if not col_exists('order_items', 'warranty_start_date'):
        op.add_column('order_items', sa.Column('warranty_start_date', sa.DateTime(timezone=True), nullable=True))
    if not col_exists('order_items', 'warranty_end_date'):
        op.add_column('order_items', sa.Column('warranty_end_date', sa.DateTime(timezone=True), nullable=True))
    if not idx_exists('order_items', 'ix_order_items_product_id'):
        op.create_index(op.f('ix_order_items_product_id'), 'order_items', ['product_id'], unique=False)
    if not idx_exists('order_items', 'ix_order_items_serial_number'):
        op.create_index(op.f('ix_order_items_serial_number'), 'order_items', ['serial_number'], unique=False)

    # 3. Orders paid_amount
    if not col_exists('orders', 'paid_amount'):
        op.add_column('orders', sa.Column('paid_amount', sa.BigInteger(), server_default='0', nullable=False))

    # 4. Payments account_id
    if not col_exists('payments', 'account_id'):
        op.add_column('payments', sa.Column('account_id', sa.BigInteger(), nullable=True))
    if not idx_exists('payments', 'ix_payments_account_id'):
        op.create_index(op.f('ix_payments_account_id'), 'payments', ['account_id'], unique=False)
    if not fk_exists('payments', 'fk_payments_account_id') and not fk_exists('payments', 'payments_account_id_fkey'):
        op.create_foreign_key('fk_payments_account_id', 'payments', 'accounts', ['account_id'], ['id'])

    # 5. Products fields
    if not col_exists('products', 'min_stock_alert'):
        op.add_column('products', sa.Column('min_stock_alert', sa.Numeric(precision=18, scale=3), server_default='0', nullable=False))
    if not col_exists('products', 'track_warranty'):
        op.add_column('products', sa.Column('track_warranty', sa.Boolean(), server_default='false', nullable=False))
    if not col_exists('products', 'warranty_days'):
        op.add_column('products', sa.Column('warranty_days', sa.Integer(), server_default='0', nullable=False))
    if not col_exists('products', 'track_expiry'):
        op.add_column('products', sa.Column('track_expiry', sa.Boolean(), server_default='false', nullable=False))
    if not col_exists('products', 'business_status'):
        op.add_column('products', sa.Column('business_status', sa.String(length=30), server_default='ACTIVE', nullable=False))
    
    product_indexes = {i['name']: i for i in inspector.get_indexes('products')}
    if 'ix_products_sku' in product_indexes:
        if product_indexes['ix_products_sku'].get('unique'):
            op.drop_index(op.f('ix_products_sku'), table_name='products')
            op.create_index(op.f('ix_products_sku'), 'products', ['sku'], unique=False)
    else:
        op.create_index(op.f('ix_products_sku'), 'products', ['sku'], unique=False)

    # 6. Purchase orders & items
    if not col_exists('purchase_order_items', 'batch_code'):
        op.add_column('purchase_order_items', sa.Column('batch_code', sa.String(length=100), nullable=True))
    if not col_exists('purchase_order_items', 'expiry_date'):
        op.add_column('purchase_order_items', sa.Column('expiry_date', sa.Date(), nullable=True))
    if not col_exists('purchase_order_items', 'purchase_price'):
        op.add_column('purchase_order_items', sa.Column('purchase_price', sa.BigInteger(), server_default='0', nullable=False))
    if not col_exists('purchase_order_items', 'amount'):
        op.add_column('purchase_order_items', sa.Column('amount', sa.BigInteger(), server_default='0', nullable=False))
    if not col_exists('purchase_orders', 'paid_amount'):
        op.add_column('purchase_orders', sa.Column('paid_amount', sa.BigInteger(), server_default='0', nullable=False))
    if not col_exists('purchase_orders', 'debt_amount'):
        op.add_column('purchase_orders', sa.Column('debt_amount', sa.BigInteger(), server_default='0', nullable=False))

    # 7. Suppliers current_debt
    if not col_exists('suppliers', 'current_debt'):
        op.add_column('suppliers', sa.Column('current_debt', sa.BigInteger(), server_default='0', nullable=False))

    # 8. Tax declarations & Vouchers
    if not idx_exists('tax_declarations', 'ix_tax_declarations_created_by'):
        op.create_index(op.f('ix_tax_declarations_created_by'), 'tax_declarations', ['created_by'], unique=False)
    if not col_exists('vouchers', 'condition'):
        op.add_column('vouchers', sa.Column('condition', sa.Text(), nullable=True))


def downgrade() -> None:
    conn = op.get_bind()
    inspector = sa.inspect(conn)

    def col_exists(tbl: str, col: str) -> bool:
        return col in [c['name'] for c in inspector.get_columns(tbl)]

    def idx_exists(tbl: str, idx: str) -> bool:
        return idx in [i['name'] for i in inspector.get_indexes(tbl)]

    def fk_exists(tbl: str, fk: str) -> bool:
        return fk in [f['name'] for f in inspector.get_foreign_keys(tbl)]

    if col_exists('vouchers', 'condition'):
        op.drop_column('vouchers', 'condition')
    if idx_exists('tax_declarations', 'ix_tax_declarations_created_by'):
        op.drop_index(op.f('ix_tax_declarations_created_by'), table_name='tax_declarations')
    if col_exists('suppliers', 'current_debt'):
        op.drop_column('suppliers', 'current_debt')
    if col_exists('purchase_orders', 'debt_amount'):
        op.drop_column('purchase_orders', 'debt_amount')
    if col_exists('purchase_orders', 'paid_amount'):
        op.drop_column('purchase_orders', 'paid_amount')
    if col_exists('purchase_order_items', 'amount'):
        op.drop_column('purchase_order_items', 'amount')
    if col_exists('purchase_order_items', 'purchase_price'):
        op.drop_column('purchase_order_items', 'purchase_price')
    if col_exists('purchase_order_items', 'expiry_date'):
        op.drop_column('purchase_order_items', 'expiry_date')
    if col_exists('purchase_order_items', 'batch_code'):
        op.drop_column('purchase_order_items', 'batch_code')
    if idx_exists('products', 'ix_products_sku'):
        op.drop_index(op.f('ix_products_sku'), table_name='products')
        op.create_index(op.f('ix_products_sku'), 'products', ['sku'], unique=True)
    if col_exists('products', 'business_status'):
        op.drop_column('products', 'business_status')
    if col_exists('products', 'track_expiry'):
        op.drop_column('products', 'track_expiry')
    if col_exists('products', 'warranty_days'):
        op.drop_column('products', 'warranty_days')
    if col_exists('products', 'track_warranty'):
        op.drop_column('products', 'track_warranty')
    if col_exists('products', 'min_stock_alert'):
        op.drop_column('products', 'min_stock_alert')
    if fk_exists('payments', 'fk_payments_account_id'):
        op.drop_constraint('fk_payments_account_id', 'payments', type_='foreignkey')
    if idx_exists('payments', 'ix_payments_account_id'):
        op.drop_index(op.f('ix_payments_account_id'), table_name='payments')
    if col_exists('payments', 'account_id'):
        op.drop_column('payments', 'account_id')
    if col_exists('orders', 'paid_amount'):
        op.drop_column('orders', 'paid_amount')
    if idx_exists('order_items', 'ix_order_items_serial_number'):
        op.drop_index(op.f('ix_order_items_serial_number'), table_name='order_items')
    if idx_exists('order_items', 'ix_order_items_product_id'):
        op.drop_index(op.f('ix_order_items_product_id'), table_name='order_items')
    if col_exists('order_items', 'warranty_end_date'):
        op.drop_column('order_items', 'warranty_end_date')
    if col_exists('order_items', 'warranty_start_date'):
        op.drop_column('order_items', 'warranty_start_date')
    if col_exists('order_items', 'warranty_months'):
        op.drop_column('order_items', 'warranty_months')
    if col_exists('order_items', 'serial_number'):
        op.drop_column('order_items', 'serial_number')
    if col_exists('order_items', 'discount'):
        op.drop_column('order_items', 'discount')
    if fk_exists('bank_transactions', 'fk_bank_transactions_account_id'):
        op.drop_constraint('fk_bank_transactions_account_id', 'bank_transactions', type_='foreignkey')
    if idx_exists('bank_transactions', 'ix_bank_transactions_account_id'):
        op.drop_index(op.f('ix_bank_transactions_account_id'), table_name='bank_transactions')
    if col_exists('bank_transactions', 'account_id'):
        op.drop_column('bank_transactions', 'account_id')
