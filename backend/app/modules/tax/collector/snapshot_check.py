"""Kiểm snapshot thuế suất (ADR 6, mã cảnh báo `SNAPSHOT_RATE_MISMATCH`).

Thuế tính từ bảng luật, không từ snapshot trên dòng hóa đơn (mục 12.1 dòng 17). Hàm đếm dòng bán trong kỳ có
`vat_rate_snapshot` hoặc `pit_rate_snapshot` khác thuế suất của ngành trong bộ luật, để service báo cho người dùng.
"""
from __future__ import annotations

import uuid

from sqlalchemy import func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.db.models.invoice import Invoice, InvoiceDetail
from app.db.models.tax import TaxCategory
from app.modules.tax.collector.window import sale_line_filters, window_utc
from app.modules.tax.engine.types import RuleSetIn


async def count_snapshot_mismatches(
    db: AsyncSession, store_id: uuid.UUID, year: int, through_quarter: int, rules: RuleSetIn,
) -> int:
    start, end = window_utc(year, through_quarter)
    stmt = (
        select(TaxCategory.industry_code, InvoiceDetail.vat_rate_snapshot, InvoiceDetail.pit_rate_snapshot,
               func.count())
        .select_from(Invoice)
        .join(InvoiceDetail, InvoiceDetail.invoice_id == Invoice.id)
        .join(TaxCategory, TaxCategory.id == InvoiceDetail.tax_category_code)
        .where(*sale_line_filters(store_id, start, end))
        .group_by(TaxCategory.industry_code, InvoiceDetail.vat_rate_snapshot, InvoiceDetail.pit_rate_snapshot)
    )
    mismatched = 0
    for industry, vat_snapshot, pit_snapshot, lines in (await db.execute(stmt)).all():
        rate = rules.rates.get(industry)
        if rate is None or rate.vat_rate != vat_snapshot or rate.pit_rate != pit_snapshot:
            mismatched += lines
    return mismatched
