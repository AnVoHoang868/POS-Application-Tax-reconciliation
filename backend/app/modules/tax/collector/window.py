"""Khoảng thời gian và bộ lọc dòng nguồn dùng chung của collector (spec 3.3, ADR 6).

Mọi so sánh thời gian dùng `[start_utc, end_utc)` tính từ ranh giới quý giờ VN (`engine.periods`), nên dùng được
index `ix_invoices_store_completed`, `ix_return_orders_store_time`, `ix_expenses_store_time`.
"""
from __future__ import annotations

import uuid
from datetime import datetime

from sqlalchemy import ColumnElement, case, extract, func

from app.db.enum import InvoiceLineType, InvoiceStatus, ReturnStatus
from app.db.models.invoice import Invoice, InvoiceDetail
from app.db.models.return_order import ReturnOrder, ReturnOrderDetail
from app.modules.tax.engine.periods import QUARTERS_PER_YEAR, check_quarter, quarter_range_utc

VN_ZONE = "Asia/Ho_Chi_Minh"
REVENUE_LINE_TYPES = (InvoiceLineType.NORMAL.value, InvoiceLineType.COMBO_CHILD.value)  # không cộng COMBO_PARENT (chỉ hiển thị, tránh tính hai lần)


def sum_if(condition: ColumnElement[bool], expression: ColumnElement) -> ColumnElement:
    """SUM of `expression` over the rows where `condition` holds; 0 (not NULL) when none do."""
    return func.coalesce(func.sum(case((condition, expression), else_=0)), 0)


def window_utc(year: int, through_quarter: int = QUARTERS_PER_YEAR) -> tuple[datetime, datetime]:
    """[đầu Q1, cuối quý `through_quarter`) của năm `year`, giờ VN, đổi sang UTC."""
    check_quarter(through_quarter)
    return quarter_range_utc(year, 1)[0], quarter_range_utc(year, through_quarter)[1]


def vn_quarter(moment: ColumnElement[datetime]) -> ColumnElement[int]:
    """Quý dương lịch theo giờ VN của một cột thời gian."""
    return extract("quarter", func.timezone(VN_ZONE, moment))


def sale_line_filters(store_id: uuid.UUID, start: datetime, end: datetime) -> list[ColumnElement[bool]]:
    """Dòng bán mang doanh thu của hóa đơn COMPLETED hoàn tất trong khoảng (PENDING_PAYMENT, CANCELLED bị loại)."""
    return [
        Invoice.store_id == store_id, Invoice.status == InvoiceStatus.COMPLETED.value,
        Invoice.completed_at >= start, Invoice.completed_at < end,
        InvoiceDetail.line_type.in_(REVENUE_LINE_TYPES),
    ]


def return_line_filters(store_id: uuid.UUID, start: datetime, end: datetime) -> list[ColumnElement[bool]]:
    """Dòng trả của phiếu COMPLETED có `return_time` trong khoảng. Phiếu chờ duyệt chỉ vào kỳ lúc được duyệt,
    vì `apply_return` đặt lại `return_time` khi duyệt."""
    return [
        ReturnOrder.store_id == store_id, ReturnOrder.status == ReturnStatus.COMPLETED.value,
        ReturnOrder.return_time >= start, ReturnOrder.return_time < end,
        ReturnOrderDetail.line_type.in_(REVENUE_LINE_TYPES),
    ]
