"""Sinh mã hóa đơn và mã chuyển khoản (BR-POS-09, BR-PAY-01)."""
from __future__ import annotations

import secrets
import uuid
from datetime import datetime

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.db.models.invoice import InvoicePayment
from app.services.ledger import VN_TZ, next_document_code

INVOICE_CODE_PREFIX = "HD"
# Không dùng ký tự dễ nhầm (0/O, 1/I) vì khách có thể gõ tay nội dung chuyển khoản
TRANSFER_CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
TRANSFER_CODE_PREFIX = "PT"
TRANSFER_CODE_RANDOM_LENGTH = 8  # độ dài cố định 10 ký tự, chữ hoa và số, không gạch (BR-PAY-01)
TRANSFER_CODE_MAX_ATTEMPTS = 5


async def next_invoice_code(db: AsyncSession, store_id: uuid.UUID, at: datetime) -> str:
    """HD-YYYYMMDD-0001: số thứ tự tăng dần trong cửa hàng, bắt đầu lại mỗi ngày (giờ Việt Nam)."""
    day = at.astimezone(VN_TZ).strftime("%Y%m%d")
    return await next_document_code(
        db, store_id, f"INVOICE_{day}", f"{INVOICE_CODE_PREFIX}-{day}-", width=4
    )


def _random_transfer_code() -> str:
    suffix = "".join(secrets.choice(TRANSFER_CODE_ALPHABET) for _ in range(TRANSFER_CODE_RANDOM_LENGTH))
    return f"{TRANSFER_CODE_PREFIX}{suffix}"


async def new_transfer_code(db: AsyncSession, store_id: uuid.UUID) -> str:
    """Mã chuyển khoản duy nhất trong cửa hàng (I-11); trùng thì sinh lại."""
    for _ in range(TRANSFER_CODE_MAX_ATTEMPTS):
        code = _random_transfer_code()
        taken = (await db.execute(
            select(InvoicePayment.id).where(InvoicePayment.store_id == store_id, InvoicePayment.transfer_code == code)
        )).first()
        if taken is None:
            return code
    raise RuntimeError("Không sinh được mã chuyển khoản duy nhất")
