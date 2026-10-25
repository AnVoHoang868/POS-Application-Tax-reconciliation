"""Tác vụ nền: mỗi phút hủy hóa đơn chờ thanh toán đã quá hạn và hoàn tồn (M5-R7).

Chạy ngay trong ứng dụng (khởi động cùng `lifespan`). Chạy nhiều bản server cùng lúc vẫn an toàn:
mỗi hóa đơn được khóa `FOR UPDATE SKIP LOCKED` nên chỉ một bản xử lý.
"""
from __future__ import annotations

import asyncio
import logging
from datetime import datetime
from typing import Optional

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.db.enum import InvoiceStatus
from app.db.models.invoice import Invoice
from app.modules.pos import lifecycle
from app.services.ledger import utcnow

logger = logging.getLogger(__name__)

SWEEP_BATCH_SIZE = 100


async def expire_due_invoices(
    session_factory: async_sessionmaker[AsyncSession], *, now: Optional[datetime] = None,
    batch_size: int = SWEEP_BATCH_SIZE,
) -> int:
    """Hủy một lượt các hóa đơn quá hạn; mỗi hóa đơn một giao dịch riêng. Trả về số hóa đơn đã hủy."""
    now = now or utcnow()
    async with session_factory() as db:
        due = (await db.execute(
            select(Invoice.store_id, Invoice.id)
            .where(Invoice.status == InvoiceStatus.PENDING_PAYMENT.value, Invoice.pending_expires_at <= now)
            .order_by(Invoice.pending_expires_at).limit(batch_size)
        )).all()

    expired = 0
    for store_id, invoice_id in due:
        async with session_factory() as db:
            try:
                expired += await lifecycle.expire_invoice_by_id(db, store_id, invoice_id)
            except Exception:  # một hóa đơn lỗi không được chặn các hóa đơn còn lại
                logger.exception("Không hủy được hóa đơn quá hạn %s", invoice_id)
                await db.rollback()
    return expired


async def run_expiry_loop(session_factory: async_sessionmaker[AsyncSession], interval_seconds: int) -> None:
    """Vòng lặp vô hạn của tác vụ nền; dừng bằng cách hủy task."""
    while True:
        try:
            await expire_due_invoices(session_factory)
        except Exception:
            logger.exception("Lượt quét hóa đơn quá hạn thất bại")
        await asyncio.sleep(interval_seconds)
