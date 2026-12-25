"""Account-level suspension of a store (ADR-M11-0002 D-0002-08, 3.6, 10).

A provider answer such as "billing unpaid", "quota used up", "credentials invalid" concerns the whole store, not one
document: the worker stops sending (`PENDING` rows of the store are not claimed; `POLLING` rows are still asked,
because the provider already holds those documents) and no attempt is counted. Both functions run in their own short
transaction, after the transaction that settled the document, so the config lock is never taken while a document
lock is held (lock order of ADR 10).
"""
from __future__ import annotations

import logging
import uuid
from datetime import datetime
from typing import Optional

from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.db.models.einvoice import EinvoiceProviderConfig
from app.services.audit import audit

logger = logging.getLogger(__name__)
SUSPEND_ACTION = "EINVOICE_SUSPEND"
# Reasons the background refresh must NOT clear (an active account with quota says nothing about them): only a person does.
STICKY_REASONS = frozenset({"TAX_CODE_MISMATCH"})


"""tạm ngừng gửi hóa đơn của một cửa hàng"""
async def suspend_store(
    session_factory: async_sessionmaker[AsyncSession], store_id: uuid.UUID, reason: str, message: str, now: datetime,
) -> bool:
    """Set `suspended_reason/at` (and audit with no user: the worker). True when the state changed. Only the latest
    reason is kept; an identical reason is a no-op, so a flood of answers writes one audit row, not one per document."""
    async with session_factory() as db:
        cfg = await db.get(EinvoiceProviderConfig, store_id, with_for_update=True)
        if cfg is None or cfg.suspended_reason == reason or cfg.suspended_reason in STICKY_REASONS:
            await db.rollback()
            return False
        before = cfg.suspended_reason
        cfg.suspended_reason, cfg.suspended_at = reason, now
        audit(db, store_id=store_id, user_id=None, module="TAX", action=SUSPEND_ACTION,
              entity="einvoice_provider_configs", entity_id=store_id, summary=f"Tạm ngưng phát hành: {message}"[:500],
              before={"suspended_reason": before}, after={"suspended_reason": reason})
        await db.commit()
        logger.warning("Tạm ngưng hóa đơn điện tử cửa hàng %s: %s", store_id, reason)
        return True


"""mở lại việc gửi hóa đơn"""
async def resume_store(
    session_factory: async_sessionmaker[AsyncSession], store_id: uuid.UUID, now: Optional[datetime] = None,
) -> bool:
    """Clear the suspension (used by the account refresh of slice S10d). True when the store was suspended."""
    async with session_factory() as db:
        cfg = await db.get(EinvoiceProviderConfig, store_id, with_for_update=True)
        if cfg is None or cfg.suspended_reason is None or cfg.suspended_reason in STICKY_REASONS:
            await db.rollback()
            return False
        before = cfg.suspended_reason
        cfg.suspended_reason = cfg.suspended_at = None
        audit(db, store_id=store_id, user_id=None, module="TAX", action=SUSPEND_ACTION,
              entity="einvoice_provider_configs", entity_id=store_id, summary="Hết tạm ngưng phát hành",
              before={"suspended_reason": before}, after={"suspended_reason": None})
        await db.commit()
        return True
