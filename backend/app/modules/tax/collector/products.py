"""Sản phẩm đã bán thuộc các ngành chưa hỗ trợ, để báo người dùng đổi nhóm hàng (ADR Q-A, spec 16 điểm 11)."""
from __future__ import annotations

import uuid
from collections.abc import Collection

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.db.models.invoice import Invoice, InvoiceDetail
from app.db.models.product import Product
from app.db.models.tax import TaxCategory
from app.modules.tax.collector.types import ProductRef
from app.modules.tax.collector.window import sale_line_filters, window_utc

PRODUCT_LIMIT = 20


async def collect_products_in_industries(
    db: AsyncSession, store_id: uuid.UUID, year: int, through_quarter: int, industries: Collection[str],
) -> tuple[ProductRef, ...]:
    """Tối đa `PRODUCT_LIMIT` sản phẩm có dòng bán trong kỳ thuộc `industries`, sắp theo tên rồi id."""
    if not industries:
        return ()
    start, end = window_utc(year, through_quarter)
    stmt = (
        select(Product.id, Product.name, TaxCategory.industry_code)
        .select_from(Invoice)
        .join(InvoiceDetail, InvoiceDetail.invoice_id == Invoice.id)
        .join(TaxCategory, TaxCategory.id == InvoiceDetail.tax_category_code)
        .join(Product, (Product.id == InvoiceDetail.product_id) & (Product.store_id == store_id))
        .where(*sale_line_filters(store_id, start, end), TaxCategory.industry_code.in_(sorted(industries)))
        .distinct().order_by(Product.name, Product.id).limit(PRODUCT_LIMIT)
    )
    return tuple(ProductRef(*row) for row in (await db.execute(stmt)).all())
