"""`GET /tax/einvoices/usage`: invoices the store's SePay account may still issue (ADR-M11-0002 6.2, slice S10g).

Households pay SePay directly; PosTax only reads the remaining quota to warn them. The answer is cached per store for 60 seconds
(per process), so the screen can be opened often without calling SePay each time; only a good answer is cached. The key is never
returned and never logged. Needs a SePay store with a saved key (422 `EINVOICE_CREDENTIALS_REQUIRED`).
"""
from __future__ import annotations

import uuid
from datetime import datetime, timedelta
from typing import Any

from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError
from app.db.models.einvoice import EinvoiceProviderConfig
from app.modules.tax.einvoice import secrets
from app.modules.tax.einvoice.codes import EinvoiceError
from app.modules.tax.einvoice.gateway import build_context
from app.modules.tax.einvoice.provider import ProviderAccountBlocked, ProviderTransient

CACHE_TTL = timedelta(seconds=60)
SWEEP_THRESHOLD = 256
_cache: dict[uuid.UUID, tuple[int, datetime]] = {}


"""xóa hạn ngạch đang nhớ của cửa hàng"""
def forget(store_id: uuid.UUID) -> None:
    _cache.pop(store_id, None)


"""đọc số hóa đơn còn lại, có nhớ tạm"""
async def read_usage(db: AsyncSession, store_id: uuid.UUID, provider: Any, now: datetime) -> dict[str, Any]:
    """`{quota_remaining, checked_at}`. `checked_at` is when SePay was asked (it stays the same while the cache answers)."""
    reader = getattr(provider, "quota_remaining", None)
    if reader is None:
        raise AppError(EinvoiceError.EINVOICE_PROVIDER_NOT_SEPAY, "Máy chủ không chạy nhà cung cấp SePay", 422)
    cfg = await db.get(EinvoiceProviderConfig, store_id)
    if cfg is None or cfg.provider_code != "SEPAY" or not await secrets.has_credentials(db, store_id):
        raise AppError(EinvoiceError.EINVOICE_CREDENTIALS_REQUIRED, "Chưa nhập khóa SePay cho cửa hàng", 422)
    cached = _cache.get(store_id)
    if cached is not None and now - cached[1] < CACHE_TTL:
        return {"quota_remaining": cached[0], "checked_at": cached[1]}
    ctx = build_context(store_id, cfg, now)
    await db.rollback()                                    # no transaction is held while SePay answers
    result = await reader(ctx)
    if isinstance(result, (ProviderTransient, ProviderAccountBlocked)):
        raise AppError(EinvoiceError.EINVOICE_PROVIDER_UNAVAILABLE, result.message, 503)
    if len(_cache) > SWEEP_THRESHOLD:
        for key in [k for k, (_quota, at) in _cache.items() if now - at >= CACHE_TTL]:
            del _cache[key]
    _cache[store_id] = (result, now)
    return {"quota_remaining": result, "checked_at": now}
