"""add_pos_retail_and_reconciliation_tables

Revision ID: e4b2d187cf92
Revises: 1a021ed7b109
Create Date: 2026-09-17 23:55:00.000000

"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql


# revision identifiers, used by Alembic.
revision: str = 'e4b2d187cf92'
down_revision: Union[str, None] = '1a021ed7b109'
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None


def upgrade() -> None:
    # 1. Create stores table (CuaHang)
    op.create_table(
        'stores',
        sa.Column('id', sa.BigInteger(), autoincrement=True, nullable=False),
        sa.Column('name', sa.String(length=255), nullable=False),
        sa.Column('phone', sa.String(length=20), nullable=True),
        sa.Column('email', sa.String(length=255), nullable=True),
        sa.Column('address', sa.String(length=500), nullable=True),
        sa.Column('status', sa.String(length=30), nullable=False, server_default='ACTIVE'),
        sa.Column('created_at', sa.DateTime(timezone=True), server_default=sa.text('now()'), nullable=False),
        sa.Column('updated_at', sa.DateTime(timezone=True), nullable=True),
        sa.PrimaryKeyConstraint('id')
    )
    op.create_index(op.f('ix_stores_status'), 'stores', ['status'], unique=False)

    # 2. Create categories table (TheLoai)
    op.create_table(
        'categories',
        sa.Column('id', sa.BigInteger(), autoincrement=True, nullable=False),
        sa.Column('store_id', sa.BigInteger(), nullable=False),
        sa.Column('name', sa.String(length=255), nullable=False),
        sa.Column('description', sa.Text(), nullable=True),
        sa.Column('status', sa.String(length=30), nullable=False, server_default='ACTIVE'),
        sa.Column('is_deleted', sa.Boolean(), nullable=False, server_default=sa.text('false')),
        sa.Column('created_at', sa.DateTime(timezone=True), server_default=sa.text('now()'), nullable=False),
        sa.Column('updated_at', sa.DateTime(timezone=True), nullable=True),
        sa.ForeignKeyConstraint(['store_id'], ['stores.id']),
        sa.PrimaryKeyConstraint('id')
    )
    op.create_index(op.f('ix_categories_is_deleted'), 'categories', ['is_deleted'], unique=False)
    op.create_index(op.f('ix_categories_status'), 'categories', ['status'], unique=False)
    op.create_index(op.f('ix_categories_store_id'), 'categories', ['store_id'], unique=False)

    # 3. Create customers table (KhachHang)
    op.create_table(
        'customers',
        sa.Column('id', sa.BigInteger(), autoincrement=True, nullable=False),
        sa.Column('store_id', sa.BigInteger(), nullable=False),
        sa.Column('name', sa.String(length=255), nullable=False),
        sa.Column('phone', sa.String(length=20), nullable=True),
        sa.Column('email', sa.String(length=255), nullable=True),
        sa.Column('address', sa.String(length=500), nullable=True),
        sa.Column('note', sa.Text(), nullable=True),
        sa.Column('status', sa.String(length=30), nullable=False, server_default='ACTIVE'),
        sa.Column('is_deleted', sa.Boolean(), nullable=False, server_default=sa.text('false')),
        sa.Column('created_at', sa.DateTime(timezone=True), server_default=sa.text('now()'), nullable=False),
        sa.Column('updated_at', sa.DateTime(timezone=True), nullable=True),
        sa.ForeignKeyConstraint(['store_id'], ['stores.id']),
        sa.PrimaryKeyConstraint('id')
    )
    op.create_index(op.f('ix_customers_is_deleted'), 'customers', ['is_deleted'], unique=False)
    op.create_index(op.f('ix_customers_phone'), 'customers', ['phone'], unique=False)
    op.create_index(op.f('ix_customers_status'), 'customers', ['status'], unique=False)
    op.create_index(op.f('ix_customers_store_id'), 'customers', ['store_id'], unique=False)

    # 4. Create vouchers table (Voucher)
    op.create_table(
        'vouchers',
        sa.Column('id', sa.BigInteger(), autoincrement=True, nullable=False),
        sa.Column('store_id', sa.BigInteger(), nullable=False),
        sa.Column('code', sa.String(length=100), nullable=False),
        sa.Column('name', sa.String(length=255), nullable=True),
        sa.Column('discount_type', sa.String(length=30), nullable=False),
        sa.Column('discount_value', sa.BigInteger(), nullable=False),
        sa.Column('start_date', sa.DateTime(timezone=True), nullable=True),
        sa.Column('end_date', sa.DateTime(timezone=True), nullable=True),
        sa.Column('status', sa.String(length=30), nullable=False, server_default='ACTIVE'),
        sa.Column('is_deleted', sa.Boolean(), nullable=False, server_default=sa.text('false')),
        sa.Column('created_at', sa.DateTime(timezone=True), server_default=sa.text('now()'), nullable=False),
        sa.Column('updated_at', sa.DateTime(timezone=True), nullable=True),
        sa.ForeignKeyConstraint(['store_id'], ['stores.id']),
        sa.PrimaryKeyConstraint('id'),
        sa.UniqueConstraint('store_id', 'code', name='uq_vouchers_store_code')
    )
    op.create_index(op.f('ix_vouchers_code'), 'vouchers', ['code'], unique=False)
    op.create_index(op.f('ix_vouchers_status'), 'vouchers', ['status'], unique=False)
    op.create_index(op.f('ix_vouchers_store_id'), 'vouchers', ['store_id'], unique=False)

    # 5. Create suppliers table (NhaCungCap)
    op.create_table(
        'suppliers',
        sa.Column('id', sa.BigInteger(), autoincrement=True, nullable=False),
        sa.Column('store_id', sa.BigInteger(), nullable=False),
        sa.Column('name', sa.String(length=255), nullable=False),
        sa.Column('phone', sa.String(length=20), nullable=True),
        sa.Column('email', sa.String(length=255), nullable=True),
        sa.Column('address', sa.String(length=500), nullable=True),
        sa.Column('note', sa.Text(), nullable=True),
        sa.Column('status', sa.String(length=30), nullable=False, server_default='ACTIVE'),
        sa.Column('is_deleted', sa.Boolean(), nullable=False, server_default=sa.text('false')),
        sa.Column('created_at', sa.DateTime(timezone=True), server_default=sa.text('now()'), nullable=False),
        sa.Column('updated_at', sa.DateTime(timezone=True), nullable=True),
        sa.ForeignKeyConstraint(['store_id'], ['stores.id']),
        sa.PrimaryKeyConstraint('id')
    )
    op.create_index(op.f('ix_suppliers_is_deleted'), 'suppliers', ['is_deleted'], unique=False)
    op.create_index(op.f('ix_suppliers_status'), 'suppliers', ['status'], unique=False)
    op.create_index(op.f('ix_suppliers_store_id'), 'suppliers', ['store_id'], unique=False)

    # 6. Create purchase_orders table (PhieuNhap)
    op.create_table(
        'purchase_orders',
        sa.Column('id', sa.BigInteger(), autoincrement=True, nullable=False),
        sa.Column('store_id', sa.BigInteger(), nullable=False),
        sa.Column('supplier_id', sa.BigInteger(), nullable=False),
        sa.Column('creator_id', sa.BigInteger(), nullable=False),
        sa.Column('received_at', sa.DateTime(timezone=True), nullable=False),
        sa.Column('total_amount', sa.BigInteger(), nullable=False, server_default='0'),
        sa.Column('status', sa.String(length=30), nullable=False, server_default='COMPLETED'),
        sa.Column('note', sa.Text(), nullable=True),
        sa.Column('created_at', sa.DateTime(timezone=True), server_default=sa.text('now()'), nullable=False),
        sa.Column('updated_at', sa.DateTime(timezone=True), nullable=True),
        sa.ForeignKeyConstraint(['creator_id'], ['users.id']),
        sa.ForeignKeyConstraint(['store_id'], ['stores.id']),
        sa.ForeignKeyConstraint(['supplier_id'], ['suppliers.id']),
        sa.PrimaryKeyConstraint('id')
    )
    op.create_index(op.f('ix_purchase_orders_creator_id'), 'purchase_orders', ['creator_id'], unique=False)
    op.create_index(op.f('ix_purchase_orders_status'), 'purchase_orders', ['status'], unique=False)
    op.create_index(op.f('ix_purchase_orders_store_id'), 'purchase_orders', ['store_id'], unique=False)
    op.create_index(op.f('ix_purchase_orders_supplier_id'), 'purchase_orders', ['supplier_id'], unique=False)

    # 7. Update products table (MatHang)
    op.add_column('products', sa.Column('store_id', sa.BigInteger(), nullable=True))
    op.add_column('products', sa.Column('category_id', sa.BigInteger(), nullable=True))
    op.add_column('products', sa.Column('barcode', sa.String(length=100), nullable=True))
    op.add_column('products', sa.Column('unit', sa.String(length=50), nullable=True, server_default='cái'))
    op.add_column('products', sa.Column('cost_price', sa.BigInteger(), nullable=False, server_default='0'))
    op.add_column('products', sa.Column('stock_quantity', sa.Numeric(precision=18, scale=3), nullable=False, server_default='0.000'))
    op.add_column('products', sa.Column('status', sa.String(length=30), nullable=False, server_default='ACTIVE'))
    op.add_column('products', sa.Column('is_deleted', sa.Boolean(), nullable=False, server_default=sa.text('false')))
    op.add_column('products', sa.Column('created_at', sa.DateTime(timezone=True), server_default=sa.text('now()'), nullable=False))
    op.add_column('products', sa.Column('updated_at', sa.DateTime(timezone=True), nullable=True))
    op.create_foreign_key('fk_products_stores', 'products', 'stores', ['store_id'], ['id'])
    op.create_foreign_key('fk_products_categories', 'products', 'categories', ['category_id'], ['id'])
    op.create_index(op.f('ix_products_barcode'), 'products', ['barcode'], unique=False)
    op.create_index(op.f('ix_products_category_id'), 'products', ['category_id'], unique=False)
    op.create_index(op.f('ix_products_is_deleted'), 'products', ['is_deleted'], unique=False)
    op.create_index(op.f('ix_products_status'), 'products', ['status'], unique=False)
    op.create_index(op.f('ix_products_store_id'), 'products', ['store_id'], unique=False)

    # 8. Create purchase_order_items table (PhieuNhapChiTiet)
    op.create_table(
        'purchase_order_items',
        sa.Column('id', sa.BigInteger(), autoincrement=True, nullable=False),
        sa.Column('purchase_order_id', sa.BigInteger(), nullable=False),
        sa.Column('product_id', postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column('quantity', sa.Numeric(precision=18, scale=3), nullable=False),
        sa.Column('unit_cost', sa.BigInteger(), nullable=False),
        sa.Column('total_cost', sa.BigInteger(), nullable=False),
        sa.ForeignKeyConstraint(['product_id'], ['products.id']),
        sa.ForeignKeyConstraint(['purchase_order_id'], ['purchase_orders.id'], ondelete='CASCADE'),
        sa.PrimaryKeyConstraint('id')
    )
    op.create_index(op.f('ix_purchase_order_items_product_id'), 'purchase_order_items', ['product_id'], unique=False)
    op.create_index(op.f('ix_purchase_order_items_purchase_order_id'), 'purchase_order_items', ['purchase_order_id'], unique=False)

    # 9. Update orders table (HoaDon)
    op.add_column('orders', sa.Column('store_id', sa.BigInteger(), nullable=True))
    op.add_column('orders', sa.Column('creator_id', sa.BigInteger(), nullable=True))
    op.add_column('orders', sa.Column('customer_id', sa.BigInteger(), nullable=True))
    op.add_column('orders', sa.Column('voucher_id', sa.BigInteger(), nullable=True))
    op.add_column('orders', sa.Column('note', sa.Text(), nullable=True))
    op.add_column('orders', sa.Column('updated_at', sa.DateTime(timezone=True), nullable=True))
    op.create_foreign_key('fk_orders_stores', 'orders', 'stores', ['store_id'], ['id'])
    op.create_foreign_key('fk_orders_creators', 'orders', 'users', ['creator_id'], ['id'])
    op.create_foreign_key('fk_orders_customers', 'orders', 'customers', ['customer_id'], ['id'])
    op.create_foreign_key('fk_orders_vouchers', 'orders', 'vouchers', ['voucher_id'], ['id'])
    op.create_index(op.f('ix_orders_creator_id'), 'orders', ['creator_id'], unique=False)
    op.create_index(op.f('ix_orders_customer_id'), 'orders', ['customer_id'], unique=False)
    op.create_index(op.f('ix_orders_store_id'), 'orders', ['store_id'], unique=False)
    op.create_index(op.f('ix_orders_voucher_id'), 'orders', ['voucher_id'], unique=False)

    # 10. Update order_items table (HoaDonChiTiet)
    op.add_column('order_items', sa.Column('cost_price', sa.BigInteger(), nullable=False, server_default='0'))
    op.add_column('order_items', sa.Column('total_price', sa.BigInteger(), nullable=False, server_default='0'))

    # 11. Create payments table (ThanhToan)
    op.create_table(
        'payments',
        sa.Column('id', sa.BigInteger(), autoincrement=True, nullable=False),
        sa.Column('order_id', postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column('payment_method', sa.String(length=50), nullable=False),
        sa.Column('amount', sa.BigInteger(), nullable=False),
        sa.Column('payment_time', sa.DateTime(timezone=True), server_default=sa.text('now()'), nullable=False),
        sa.Column('fee', sa.BigInteger(), nullable=False, server_default='0'),
        sa.Column('status', sa.String(length=30), nullable=False, server_default='SUCCESS'),
        sa.Column('note', sa.Text(), nullable=True),
        sa.ForeignKeyConstraint(['order_id'], ['orders.id'], ondelete='CASCADE'),
        sa.PrimaryKeyConstraint('id')
    )
    op.create_index(op.f('ix_payments_order_id'), 'payments', ['order_id'], unique=False)
    op.create_index(op.f('ix_payments_status'), 'payments', ['status'], unique=False)

    # 12. Update bank_transactions table (GiaoDichNganHang)
    op.add_column('bank_transactions', sa.Column('store_id', sa.BigInteger(), nullable=True))
    op.add_column('bank_transactions', sa.Column('transaction_type', sa.String(length=30), nullable=False, server_default='IN'))
    op.add_column('bank_transactions', sa.Column('data_source', sa.String(length=100), nullable=True, server_default='SEPAY_WEBHOOK'))
    op.create_foreign_key('fk_bank_transactions_stores', 'bank_transactions', 'stores', ['store_id'], ['id'])
    op.create_index(op.f('ix_bank_transactions_store_id'), 'bank_transactions', ['store_id'], unique=False)

    # 13. Create reconciliations table (DoiSoat)
    op.create_table(
        'reconciliations',
        sa.Column('id', sa.BigInteger(), autoincrement=True, nullable=False),
        sa.Column('store_id', sa.BigInteger(), nullable=True),
        sa.Column('order_id', postgresql.UUID(as_uuid=True), nullable=True),
        sa.Column('bank_transaction_id', postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column('reconciled_at', sa.DateTime(timezone=True), server_default=sa.text('now()'), nullable=False),
        sa.Column('expected_amount', sa.BigInteger(), nullable=False, server_default='0'),
        sa.Column('actual_amount', sa.BigInteger(), nullable=False, server_default='0'),
        sa.Column('discrepancy_amount', sa.BigInteger(), nullable=False, server_default='0'),
        sa.Column('result', sa.String(length=50), nullable=False),
        sa.Column('discrepancy_reason', sa.Text(), nullable=True),
        sa.Column('handled_by', sa.BigInteger(), nullable=True),
        sa.Column('handled_at', sa.DateTime(timezone=True), nullable=True),
        sa.Column('handling_status', sa.String(length=30), nullable=False, server_default='UNHANDLED'),
        sa.Column('note', sa.Text(), nullable=True),
        sa.Column('created_at', sa.DateTime(timezone=True), server_default=sa.text('now()'), nullable=False),
        sa.Column('updated_at', sa.DateTime(timezone=True), nullable=True),
        sa.ForeignKeyConstraint(['bank_transaction_id'], ['bank_transactions.id']),
        sa.ForeignKeyConstraint(['handled_by'], ['users.id']),
        sa.ForeignKeyConstraint(['order_id'], ['orders.id']),
        sa.ForeignKeyConstraint(['store_id'], ['stores.id']),
        sa.PrimaryKeyConstraint('id')
    )
    op.create_index(op.f('ix_reconciliations_bank_transaction_id'), 'reconciliations', ['bank_transaction_id'], unique=False)
    op.create_index(op.f('ix_reconciliations_handling_status'), 'reconciliations', ['handling_status'], unique=False)
    op.create_index(op.f('ix_reconciliations_order_id'), 'reconciliations', ['order_id'], unique=False)
    op.create_index(op.f('ix_reconciliations_store_id'), 'reconciliations', ['store_id'], unique=False)

    # 14. Update tax_declarations table (DuLieuThue)
    op.add_column('tax_declarations', sa.Column('store_id', sa.BigInteger(), nullable=True))
    op.add_column('tax_declarations', sa.Column('created_by', sa.BigInteger(), nullable=True))
    op.add_column('tax_declarations', sa.Column('from_date', sa.Date(), nullable=True))
    op.add_column('tax_declarations', sa.Column('to_date', sa.Date(), nullable=True))
    op.add_column('tax_declarations', sa.Column('total_purchase_cost', sa.BigInteger(), nullable=False, server_default='0'))
    op.add_column('tax_declarations', sa.Column('total_refund_amount', sa.BigInteger(), nullable=False, server_default='0'))
    op.add_column('tax_declarations', sa.Column('total_net_received', sa.BigInteger(), nullable=False, server_default='0'))
    op.add_column('tax_declarations', sa.Column('total_orders', sa.Integer(), nullable=False, server_default='0'))
    op.add_column('tax_declarations', sa.Column('total_transactions', sa.Integer(), nullable=False, server_default='0'))
    op.add_column('tax_declarations', sa.Column('unreconciled_amount', sa.BigInteger(), nullable=False, server_default='0'))
    op.add_column('tax_declarations', sa.Column('discrepancy_amount', sa.BigInteger(), nullable=False, server_default='0'))
    op.add_column('tax_declarations', sa.Column('data_to_verify', sa.Text(), nullable=True))
    op.add_column('tax_declarations', sa.Column('status', sa.String(length=30), nullable=False, server_default='DRAFT'))
    op.create_foreign_key('fk_tax_declarations_stores', 'tax_declarations', 'stores', ['store_id'], ['id'])
    op.create_foreign_key('fk_tax_declarations_creators', 'tax_declarations', 'users', ['created_by'], ['id'])
    op.create_index(op.f('ix_tax_declarations_status'), 'tax_declarations', ['status'], unique=False)
    op.create_index(op.f('ix_tax_declarations_store_id'), 'tax_declarations', ['store_id'], unique=False)

    # 15. Create audit_logs table (LichSuThaoTac)
    op.create_table(
        'audit_logs',
        sa.Column('id', sa.BigInteger(), autoincrement=True, nullable=False),
        sa.Column('store_id', sa.BigInteger(), nullable=True),
        sa.Column('user_id', sa.BigInteger(), nullable=True),
        sa.Column('function_module', sa.String(length=100), nullable=False),
        sa.Column('action_type', sa.String(length=50), nullable=False),
        sa.Column('target_entity', sa.String(length=100), nullable=True),
        sa.Column('target_id', sa.String(length=100), nullable=True),
        sa.Column('executed_at', sa.DateTime(timezone=True), server_default=sa.text('now()'), nullable=False),
        sa.Column('changes_summary', sa.Text(), nullable=True),
        sa.ForeignKeyConstraint(['store_id'], ['stores.id']),
        sa.ForeignKeyConstraint(['user_id'], ['users.id']),
        sa.PrimaryKeyConstraint('id')
    )
    op.create_index(op.f('ix_audit_logs_action_type'), 'audit_logs', ['action_type'], unique=False)
    op.create_index(op.f('ix_audit_logs_function_module'), 'audit_logs', ['function_module'], unique=False)
    op.create_index(op.f('ix_audit_logs_store_id'), 'audit_logs', ['store_id'], unique=False)
    op.create_index(op.f('ix_audit_logs_user_id'), 'audit_logs', ['user_id'], unique=False)


def downgrade() -> None:
    op.drop_table('audit_logs')
    op.drop_table('reconciliations')
    op.drop_table('payments')
    op.drop_table('purchase_order_items')
    op.drop_table('purchase_orders')
    op.drop_table('suppliers')
    op.drop_table('vouchers')
    op.drop_table('customers')
    op.drop_table('categories')
    op.drop_table('stores')
