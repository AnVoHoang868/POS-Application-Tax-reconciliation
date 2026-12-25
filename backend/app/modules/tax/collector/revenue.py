"""Doanh thu theo bộ ba (ngành, quý, giảm VAT 20%) cho engine (spec 3.3, ADR 6).

Doanh thu ròng của quý = Σ `invoice_details.amount` (dòng NORMAL, COMBO_CHILD của hóa đơn COMPLETED, theo
`completed_at`) trừ Σ `return_order_details.amount` (dòng trả của phiếu COMPLETED, theo `return_time`). Hàng trả trừ
vào kỳ trả, không sửa kỳ bán (chế độ RETURN_DATE). Ngành lấy từ `tax_categories.industry_code` của dòng; dòng thuộc
ngành khác DISTRIBUTION vẫn được thu thập để engine cảnh báo và chặn.

Thu khác (M9, kể cả phiếu M10 lập khi xử lý sai lệch) của danh mục có nhóm thuế được CỘNG vào doanh thu của nhóm đó
theo `expense_time` (kế hoạch M10+M11 6.2, NĐ 68 Điều 5.1); không bao giờ giảm VAT.

`is_vat_reduced_20` chỉ true khi dòng bán có `vat_reduction_eligible` VÀ hóa đơn gốc có bản ghi hóa đơn điện tử
`ORIGINAL` ở trạng thái ISSUED với `vat_reduction_noted` (ADR 6, LEFT JOIN `invoice_einvoices`): chưa có hóa đơn
điện tử, PENDING, FAILED hay không ghi chú giảm đều ra false. Dòng trả lấy theo cờ của hóa đơn gốc. Engine còn chỉ
áp giảm khi hồ sơ bật `vat_reduction_enabled`.
"""
from __future__ import annotations

import uuid
from collections import defaultdict
from datetime import datetime, time, timedelta
from decimal import Decimal

from sqlalchemy import ColumnElement, and_, func, or_, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.db.enum import EinvoiceKind, EinvoiceStatus
from app.db.models.einvoice import InvoiceEinvoice
from app.db.models.expense import Expense, ExpenseCategory
from app.db.models.invoice import Invoice, InvoiceDetail
from app.db.models.return_order import ReturnOrder, ReturnOrderDetail
from app.db.models.tax import TaxCategory
from app.modules.tax.collector.window import (
    other_income_filters, return_line_filters, sale_line_filters, vn_quarter, window_utc,
)
from app.modules.tax.engine.codes import VAT_REDUCTION_LAST_DAY
from app.modules.tax.engine.types import RevenueBucket
from app.modules.tax.engine.periods import VN_TZ

_Key = tuple[str, int, bool]


# Đổi kết quả truy vấn thành bảng (ngành, quý, cờ giảm) -> tổng tiền.
def _as_totals(rows) -> dict[_Key, Decimal]:
    return {(code, int(quarter), bool(flag)): Decimal(total) for code, quarter, flag, total in rows}


_REDUCTION_END_UTC = datetime.combine(VAT_REDUCTION_LAST_DAY + timedelta(days=1), time.min, VN_TZ)


# Điều kiện nối với hóa đơn điện tử gốc của hóa đơn bán.
def _original_einvoice_join(invoice_id: ColumnElement[uuid.UUID], store_id: uuid.UUID) -> ColumnElement[bool]:
    return and_(InvoiceEinvoice.invoice_id == invoice_id, InvoiceEinvoice.store_id == store_id,
                InvoiceEinvoice.kind == EinvoiceKind.ORIGINAL.value)


# Cờ giảm GTGT 20% của dòng: dòng đủ điều kiện, hóa đơn điện tử gốc đã phát hành, có ghi chú giảm và phát
# hành trước ngày hết hiệu lực. Chưa có hóa đơn điện tử thì cờ là false.
def _reduced_flag() -> ColumnElement[bool]:
    """Dòng đủ điều kiện giảm VÀ hóa đơn điện tử gốc đã ISSUED có ghi chú giảm; NULL (chưa có hóa đơn) thành false."""
    return and_(
        InvoiceDetail.vat_reduction_eligible,
        InvoiceEinvoice.status == EinvoiceStatus.ISSUED.value,
        InvoiceEinvoice.vat_reduction_noted,
        # an invoice issued after the reduction ended is not reduced, whatever its sale date (it is not printed with the note)
        or_(InvoiceEinvoice.issued_at.is_(None), InvoiceEinvoice.issued_at < _REDUCTION_END_UTC),
    ).is_(True)


# Doanh thu bán theo (ngành, quý, cờ giảm): tổng tiền dòng hàng của hóa đơn đã hoàn tất, quý tính theo ngày
# hoàn tất.
async def _sales_by_key(db: AsyncSession, store_id: uuid.UUID, start: datetime, end: datetime) -> dict[_Key, Decimal]:
    quarter = vn_quarter(Invoice.completed_at)
    flag = _reduced_flag()
    stmt = (
        select(TaxCategory.industry_code, quarter, flag, func.sum(InvoiceDetail.amount))
        .select_from(Invoice)
        .join(InvoiceDetail, InvoiceDetail.invoice_id == Invoice.id)
        .join(TaxCategory, TaxCategory.id == InvoiceDetail.tax_category_code)
        .outerjoin(InvoiceEinvoice, _original_einvoice_join(Invoice.id, store_id))
        .where(*sale_line_filters(store_id, start, end))
        .group_by(TaxCategory.industry_code, quarter, flag)
    )
    return _as_totals((await db.execute(stmt)).all())


# Tiền hàng trả theo (ngành, quý, cờ giảm): quý tính theo ngày trả hàng, sẽ trừ khỏi doanh thu của quý đó.
async def _returns_by_key(
    db: AsyncSession, store_id: uuid.UUID, start: datetime, end: datetime,
) -> dict[_Key, Decimal]:
    quarter = vn_quarter(ReturnOrder.return_time)
    flag = _reduced_flag()
    stmt = (
        select(TaxCategory.industry_code, quarter, flag, func.sum(ReturnOrderDetail.amount))
        .select_from(ReturnOrder)
        .join(ReturnOrderDetail, ReturnOrderDetail.return_order_id == ReturnOrder.id)
        .join(InvoiceDetail, InvoiceDetail.id == ReturnOrderDetail.invoice_detail_id)
        .join(TaxCategory, TaxCategory.id == InvoiceDetail.tax_category_code)
        .outerjoin(InvoiceEinvoice, _original_einvoice_join(ReturnOrder.invoice_id, store_id))
        .where(*return_line_filters(store_id, start, end))
        .group_by(TaxCategory.industry_code, quarter, flag)
    )
    return _as_totals((await db.execute(stmt)).all())


# Câu truy vấn khoản thu khác có nhóm thuế; được cộng vào doanh thu của nhóm đó.
def _other_income_stmt(store_id: uuid.UUID, start: datetime, end: datetime, *columns):
    return (
        select(TaxCategory.industry_code, *columns, func.sum(Expense.amount))
        .select_from(Expense)
        .join(ExpenseCategory, and_(ExpenseCategory.id == Expense.category_id, ExpenseCategory.store_id == store_id))
        .join(TaxCategory, TaxCategory.id == ExpenseCategory.tax_category_code)
        .where(*other_income_filters(store_id, start, end))
        .group_by(TaxCategory.industry_code, *columns)
    )


# Thu khác theo (ngành, quý, cờ giảm); cộng vào doanh thu, không bao giờ được giảm GTGT.
async def _other_income_by_key(
    db: AsyncSession, store_id: uuid.UUID, start: datetime, end: datetime,
) -> dict[_Key, Decimal]:
    rows = (await db.execute(_other_income_stmt(store_id, start, end, vn_quarter(Expense.expense_time)))).all()
    return {(code, int(quarter), False): Decimal(total) for code, quarter, total in rows}


# Doanh thu ròng theo bucket trong một khoảng thời gian = bán - trả hàng + thu khác. Quý tính theo ngày của
# từng chứng từ; kết quả có thể âm.
async def collect_revenue_buckets_between(
    db: AsyncSession, store_id: uuid.UUID, start: datetime, end: datetime,
) -> tuple[RevenueBucket, ...]:
    """Net revenue buckets of any [start, end) window, grouped by the VN quarter of each document (can be negative).

    The books use it to price a period: the window runs from 1 January to a day inside the year, so the buckets keep
    the quarter of every sale (the 20% VAT reduction is decided per quarter)."""
    net: dict[_Key, Decimal] = defaultdict(Decimal)
    for key, amount in (await _sales_by_key(db, store_id, start, end)).items():
        net[key] += amount
    for key, amount in (await _returns_by_key(db, store_id, start, end)).items():
        net[key] -= amount
    for key, amount in (await _other_income_by_key(db, store_id, start, end)).items():
        net[key] += amount
    ordered = sorted(net.items(), key=lambda item: (item[0][1], item[0][0], item[0][2]))
    return tuple(
        RevenueBucket(industry_code=code, quarter=quarter, is_vat_reduced_20=flag, revenue=amount)
        for (code, quarter, flag), amount in ordered
    )


# Bucket doanh thu ròng từ quý 1 đến quý cuối của năm; đầu vào chính của engine.
async def collect_revenue_buckets(
    db: AsyncSession, store_id: uuid.UUID, year: int, through_quarter: int,
) -> tuple[RevenueBucket, ...]:
    """Bucket doanh thu ròng từng quý từ Q1 đến `through_quarter` (có thể âm), sắp theo (quý, ngành, cờ)."""
    start, end = window_utc(year, through_quarter)
    return await collect_revenue_buckets_between(db, store_id, start, end)


async def collect_net_revenue_by_industry(
    db: AsyncSession, store_id: uuid.UUID, start: datetime, end: datetime,
) -> dict[str, int]:
    """Net revenue (sales minus returns plus other income, VND) per industry over any [start, end) window, sorted by
    industry code.

    Same filters as the quarter buckets above; the books use it for their closing totals so a limited row list never
    changes a total."""
    sales = (select(TaxCategory.industry_code, func.sum(InvoiceDetail.amount))
             .select_from(Invoice).join(InvoiceDetail, InvoiceDetail.invoice_id == Invoice.id)
             .join(TaxCategory, TaxCategory.id == InvoiceDetail.tax_category_code)
             .where(*sale_line_filters(store_id, start, end)).group_by(TaxCategory.industry_code))
    returns = (select(TaxCategory.industry_code, func.sum(ReturnOrderDetail.amount))
               .select_from(ReturnOrder).join(ReturnOrderDetail, ReturnOrderDetail.return_order_id == ReturnOrder.id)
               .join(InvoiceDetail, InvoiceDetail.id == ReturnOrderDetail.invoice_detail_id)
               .join(TaxCategory, TaxCategory.id == InvoiceDetail.tax_category_code)
               .where(*return_line_filters(store_id, start, end)).group_by(TaxCategory.industry_code))
    net: dict[str, int] = defaultdict(int)
    for industry, total in (await db.execute(sales)).all():
        net[industry] += int(total)
    for industry, total in (await db.execute(returns)).all():
        net[industry] -= int(total)
    for industry, total in (await db.execute(_other_income_stmt(store_id, start, end))).all():
        net[industry] += int(total)
    return dict(sorted(net.items()))
