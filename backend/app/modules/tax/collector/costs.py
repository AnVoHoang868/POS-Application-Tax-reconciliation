"""Giá vốn [10a] của quyết toán (spec 3.6.2, mục 16 điểm 13).

[10a] = Σ `cost_price × quantity` của dòng bán NORMAL, COMBO_CHILD (hóa đơn COMPLETED trong năm; `cost_price` là
đơn giá vốn bình quân lúc bán) trừ Σ `unit_cost × quantity` của dòng trả (phiếu COMPLETED trong năm, kể cả hàng
không nhập lại kho). Chỉ cộng Decimal, KHÔNG làm tròn: engine làm tròn một lần ở chỉ tiêu [10].
"""
from __future__ import annotations

import uuid
from datetime import datetime
from decimal import Decimal

from sqlalchemy import func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.db.models.invoice import Invoice, InvoiceDetail
from app.db.models.return_order import ReturnOrder, ReturnOrderDetail
from app.modules.tax.collector.window import return_line_filters, sale_line_filters, window_utc


async def collect_cogs(db: AsyncSession, store_id: uuid.UUID, year: int) -> Decimal:
    """Giá vốn ròng của năm (có thể âm khi trả nhiều hơn bán trong năm)."""
    start, end = window_utc(year)
    return await collect_cogs_between(db, store_id, start, end)


async def collect_cogs_between(db: AsyncSession, store_id: uuid.UUID, start: datetime, end: datetime) -> Decimal:
    """Same figure over any [start, end) window (the S2c book uses it for a custom period)."""
    sold = await db.scalar(
        select(func.coalesce(func.sum(InvoiceDetail.cost_price * InvoiceDetail.quantity), 0))
        .select_from(Invoice).join(InvoiceDetail, InvoiceDetail.invoice_id == Invoice.id)
        .where(*sale_line_filters(store_id, start, end)))
    returned = await db.scalar(
        select(func.coalesce(func.sum(ReturnOrderDetail.unit_cost * ReturnOrderDetail.quantity), 0))
        .select_from(ReturnOrder).join(ReturnOrderDetail, ReturnOrderDetail.return_order_id == ReturnOrder.id)
        .where(*return_line_filters(store_id, start, end)))
    return Decimal(sold) - Decimal(returned)
