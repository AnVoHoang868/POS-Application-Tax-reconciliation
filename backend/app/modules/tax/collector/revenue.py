"""Doanh thu theo bộ ba (ngành, quý, giảm VAT 20%) cho engine (spec 3.3, ADR 6).

Doanh thu ròng của quý = Σ `invoice_details.amount` (dòng NORMAL, COMBO_CHILD của hóa đơn COMPLETED, theo
`completed_at`) trừ Σ `return_order_details.amount` (dòng trả của phiếu COMPLETED, theo `return_time`). Hàng trả trừ
vào kỳ trả, không sửa kỳ bán (chế độ RETURN_DATE). Ngành lấy từ `tax_categories.industry_code` của dòng; dòng thuộc
ngành khác DISTRIBUTION vẫn được thu thập để engine cảnh báo và chặn.

`is_vat_reduced_20` hiện lấy từ bản chụp `invoice_details.vat_reduction_eligible`. Điều kiện hóa đơn điện tử đã
ISSUED có ghi chú giảm (ADR 6) chưa kiểm vì bảng `invoice_einvoices` thuộc migration 3 (S4); khi có bảng này chỉ
cần thêm LEFT JOIN và điều kiện vào cờ ở cả hai truy vấn. Engine chỉ áp giảm khi hồ sơ bật `vat_reduction_enabled`.
"""
from __future__ import annotations

import uuid
from collections import defaultdict
from datetime import datetime
from decimal import Decimal

from sqlalchemy import func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.db.models.invoice import Invoice, InvoiceDetail
from app.db.models.return_order import ReturnOrder, ReturnOrderDetail
from app.db.models.tax import TaxCategory
from app.modules.tax.collector.window import return_line_filters, sale_line_filters, vn_quarter, window_utc
from app.modules.tax.engine.types import RevenueBucket

_Key = tuple[str, int, bool]


def _as_totals(rows) -> dict[_Key, Decimal]:
    return {(code, int(quarter), bool(flag)): Decimal(total) for code, quarter, flag, total in rows}


async def _sales_by_key(db: AsyncSession, store_id: uuid.UUID, start: datetime, end: datetime) -> dict[_Key, Decimal]:
    quarter = vn_quarter(Invoice.completed_at)
    flag = InvoiceDetail.vat_reduction_eligible
    stmt = (
        select(TaxCategory.industry_code, quarter, flag, func.sum(InvoiceDetail.amount))
        .select_from(Invoice)
        .join(InvoiceDetail, InvoiceDetail.invoice_id == Invoice.id)
        .join(TaxCategory, TaxCategory.id == InvoiceDetail.tax_category_code)
        .where(*sale_line_filters(store_id, start, end))
        .group_by(TaxCategory.industry_code, quarter, flag)
    )
    return _as_totals((await db.execute(stmt)).all())


async def _returns_by_key(
    db: AsyncSession, store_id: uuid.UUID, start: datetime, end: datetime,
) -> dict[_Key, Decimal]:
    quarter = vn_quarter(ReturnOrder.return_time)
    flag = InvoiceDetail.vat_reduction_eligible
    stmt = (
        select(TaxCategory.industry_code, quarter, flag, func.sum(ReturnOrderDetail.amount))
        .select_from(ReturnOrder)
        .join(ReturnOrderDetail, ReturnOrderDetail.return_order_id == ReturnOrder.id)
        .join(InvoiceDetail, InvoiceDetail.id == ReturnOrderDetail.invoice_detail_id)
        .join(TaxCategory, TaxCategory.id == InvoiceDetail.tax_category_code)
        .where(*return_line_filters(store_id, start, end))
        .group_by(TaxCategory.industry_code, quarter, flag)
    )
    return _as_totals((await db.execute(stmt)).all())


async def collect_revenue_buckets(
    db: AsyncSession, store_id: uuid.UUID, year: int, through_quarter: int,
) -> tuple[RevenueBucket, ...]:
    """Bucket doanh thu ròng từng quý từ Q1 đến `through_quarter` (có thể âm), sắp theo (quý, ngành, cờ)."""
    start, end = window_utc(year, through_quarter)
    net: dict[_Key, Decimal] = defaultdict(Decimal)
    for key, amount in (await _sales_by_key(db, store_id, start, end)).items():
        net[key] += amount
    for key, amount in (await _returns_by_key(db, store_id, start, end)).items():
        net[key] -= amount
    ordered = sorted(net.items(), key=lambda item: (item[0][1], item[0][0], item[0][2]))
    return tuple(
        RevenueBucket(industry_code=code, quarter=quarter, is_vat_reduced_20=flag, revenue=amount)
        for (code, quarter, flag), amount in ordered
    )
