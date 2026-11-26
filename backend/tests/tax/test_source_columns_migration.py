"""Migration n8d0f2b4c6e8 (cột nguồn M11): upgrade và downgrade trên DB tạm có dữ liệu cũ, khớp lược đồ create_all.

Cùng cách dựng với test_tax_rules_migration.py: DB tạm bằng create_all, thêm dữ liệu mẫu qua ORM, rồi đưa về trạng
thái trước S3 (bỏ 5 cột mới cùng check constraint), đóng dấu m7c9e1a3b5d7 và chạy alembic thật lên/xuống.
"""
import uuid
from datetime import datetime, timezone
from decimal import Decimal

import pytest
from alembic import command
from sqlalchemy import inspect, text
from sqlalchemy.ext.asyncio import AsyncSession, create_async_engine
from sqlalchemy.pool import NullPool

from app.db.models.account import Account
from app.db.models.expense import Expense, ExpenseCategory
from app.db.models.invoice import Invoice, InvoiceDetail
from app.db.models.product import Product
from app.db.models.store import Store
from app.db.models.user import User
from app.db.session import Base
from tests.tax.test_tax_rules_migration import _alembic_config, _read, _run, temp_database  # noqa: F401

PREVIOUS_REVISION = "m7c9e1a3b5d7"
S3_REVISION = "n8d0f2b4c6e8"
NEW_COLUMNS = {
    "expenses": ("document_type", "document_ref", "pit_expense_group"),
    "products": ("vat_reduction_status",),
    "invoice_details": ("vat_reduction_eligible",),
}
NEW_CHECKS = {
    "expenses": {"ck_expenses_document_type", "ck_expenses_document_ref", "ck_expenses_pit_expense_group"},
    "products": {"ck_products_vat_reduction_status"},
    "invoice_details": set(),
}


def _signature(sync_conn) -> dict:
    insp = inspect(sync_conn)
    out = {}
    for table, names in NEW_COLUMNS.items():
        columns = {c["name"]: c for c in insp.get_columns(table)}
        out[table] = {
            "columns": {n: (str(columns[n]["type"]), columns[n]["nullable"], columns[n]["default"])
                        for n in names if n in columns},
            "checks": {c["name"]: c["sqltext"] for c in insp.get_check_constraints(table)
                       if c["name"] in NEW_CHECKS[table]},
        }
    return out


async def _insert_sample_rows(url) -> None:
    engine = create_async_engine(url, poolclass=NullPool)
    now = datetime(2026, 5, 5, tzinfo=timezone.utc)
    try:
        async with AsyncSession(engine) as db:
            await db.execute(text(
                "INSERT INTO tax_categories (id, name, vat_rate, pit_rate, rule_version, industry_code) "
                "VALUES ('DISTRIBUTION_GOODS', 'Phân phối', 0.01, 0.005, 'HKD_2026_V1', 'DISTRIBUTION')"))
            store = Store(name="Cửa hàng mẫu")
            db.add(store)
            await db.flush()
            user = User(store_id=store.id, full_name="Chủ", username="chu", email="chu@example.test",
                        hashed_password="x")
            account = Account(store_id=store.id, name="Quỹ")
            category = ExpenseCategory(store_id=store.id, name="Điện", type="EXPENSE")
            product = Product(store_id=store.id, sku="SKU1", name="Hàng")
            db.add_all([user, account, category, product])
            await db.flush()
            expense = Expense(id=uuid.uuid4(), store_id=store.id, expense_code="PC000001", category_id=category.id,
                              account_id=account.id, created_by=user.id, amount=1000, expense_time=now,
                              is_tax_deductible=True, request_hash="h" * 64)
            invoice = Invoice(id=uuid.uuid4(), store_id=store.id, invoice_code="HD-1", created_by=user.id,
                              status="COMPLETED", completed_at=now, request_hash="h" * 64)
            db.add_all([expense, invoice])
            await db.flush()
            db.add(InvoiceDetail(invoice_id=invoice.id, line_no=1, product_id=product.id, quantity=Decimal(1),
                                 list_price=10, selling_price=10, amount=10, tax_category_code="DISTRIBUTION_GOODS",
                                 vat_rate_snapshot=Decimal("0.01"), pit_rate_snapshot=Decimal("0.005")))
            await db.commit()
    finally:
        await engine.dispose()


async def _build_pre_s3_database(url) -> dict:
    engine = create_async_engine(url, poolclass=NullPool)
    try:
        async with engine.begin() as conn:
            await conn.execute(text("CREATE EXTENSION IF NOT EXISTS vector"))
            await conn.run_sync(Base.metadata.create_all)
            expected = await conn.run_sync(_signature)
    finally:
        await engine.dispose()
    await _insert_sample_rows(url)
    engine = create_async_engine(url, poolclass=NullPool)
    try:
        async with engine.begin() as conn:
            for table, names in NEW_COLUMNS.items():
                for name in names:
                    await conn.execute(text(f"ALTER TABLE {table} DROP COLUMN {name}"))  # kéo theo check constraint
    finally:
        await engine.dispose()
    return expected


def _old_rows(sync_conn) -> dict:
    return {"expense": sync_conn.execute(text("SELECT expense_code, amount, request_hash FROM expenses")).all(),
            "product": sync_conn.execute(text("SELECT sku FROM products")).all(),
            "detail": sync_conn.execute(text("SELECT amount FROM invoice_details")).all()}


def _new_values(sync_conn) -> dict:
    return {
        "expense": sync_conn.execute(text(
            "SELECT document_type, document_ref, pit_expense_group FROM expenses")).all(),
        "product": sync_conn.execute(text("SELECT vat_reduction_status FROM products")).all(),
        "detail": sync_conn.execute(text("SELECT vat_reduction_eligible FROM invoice_details")).all(),
    }


def _columns_of(sync_conn) -> dict:
    insp = inspect(sync_conn)
    return {t: {c["name"] for c in insp.get_columns(t)} for t in NEW_COLUMNS}


def _check_names(sync_conn) -> dict:
    insp = inspect(sync_conn)
    return {t: {c["name"] for c in insp.get_check_constraints(t)} for t in NEW_COLUMNS}


@pytest.mark.asyncio
async def test_upgrade_and_downgrade_on_sample_data(temp_database):  # noqa: F811
    url = temp_database
    cfg = _alembic_config()
    expected_schema = await _build_pre_s3_database(url)
    old_rows = await _read(url, _old_rows)
    await _run(command.stamp, cfg, PREVIOUS_REVISION)
    for table, names in NEW_COLUMNS.items():
        assert not set(names) & (await _read(url, _columns_of))[table]

    await _run(command.upgrade, cfg, S3_REVISION)

    assert await _read(url, _signature) == expected_schema                      # khớp create_all (kiểu, null, mặc định, check)
    assert await _read(url, _new_values) == {
        "expense": [("NONE", None, "NONE")],          # phiếu cũ: không chứng từ, không được trừ
        "product": [("UNREVIEWED",)],                  # sản phẩm cũ chưa rà soát
        "detail": [(False,)],                          # dòng hóa đơn cũ: chưa có bản chụp giảm VAT
    }
    assert await _read(url, _old_rows) == old_rows                              # dữ liệu cũ nguyên vẹn, request_hash không đổi
    await _run(command.downgrade, cfg, PREVIOUS_REVISION)

    for table, names in NEW_COLUMNS.items():
        assert not set(names) & (await _read(url, _columns_of))[table]
        assert not NEW_CHECKS[table] & (await _read(url, _check_names))[table]
    assert await _read(url, _old_rows) == old_rows

    await _run(command.upgrade, cfg, S3_REVISION)                               # đối xứng: nâng lại được
    assert await _read(url, _signature) == expected_schema
    assert await _read(url, _old_rows) == old_rows


@pytest.mark.asyncio
async def test_check_constraints_reject_invalid_values(temp_database):  # noqa: F811
    url = temp_database
    cfg = _alembic_config()
    await _build_pre_s3_database(url)
    await _run(command.stamp, cfg, PREVIOUS_REVISION)
    await _run(command.upgrade, cfg, S3_REVISION)
    engine = create_async_engine(url, poolclass=NullPool)
    bad_updates = [
        "UPDATE expenses SET document_type = 'PHIEU'",
        "UPDATE expenses SET pit_expense_group = 'Đ'",
        "UPDATE expenses SET document_type = 'HOA_DON', document_ref = NULL",
        "UPDATE products SET vat_reduction_status = 'MAYBE'",
    ]
    try:
        for sql in bad_updates:
            async with engine.connect() as conn:
                with pytest.raises(Exception, match="violates check constraint"):
                    await conn.execute(text(sql))
    finally:
        await engine.dispose()
