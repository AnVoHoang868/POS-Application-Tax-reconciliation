"""Gateway between the worker and a provider: per-store `ProviderContext` and adaptation of the mock client.

`adapt` lets the worker accept the frozen mock client (`HttpEinvoiceProvider`) as well as any object that already
implements `EinvoiceProvider` (has `capabilities`). Account-level suspension of a store lives in `suspension.py`.
"""
from __future__ import annotations

import uuid
from datetime import datetime
from typing import Any, Optional

from app.db.models.einvoice import EinvoiceProviderConfig
from app.modules.tax.einvoice.mock_adapter import MockEinvoiceAdapter
from app.modules.tax.einvoice.provider import EinvoiceProvider, ProviderContext


"""bọc nhà cung cấp kiểu cũ về chung một giao diện"""
def adapt(provider: Any) -> EinvoiceProvider:
    """The provider itself when it implements the context-based interface, else wrapped in the mock adapter."""
    return provider if hasattr(provider, "capabilities") else MockEinvoiceAdapter(provider)


"""gom cấu hình cửa hàng thành thông tin để gọi nhà cung cấp"""
def build_context(
    store_id: uuid.UUID, cfg: Optional[EinvoiceProviderConfig], sent_at: Optional[datetime] = None,
) -> ProviderContext:
    """Context of a call for one store. A store without a config row (legacy queue rows) is treated as the mock."""
    if cfg is None:
        return ProviderContext(store_id=store_id, provider_code="MOCK", registered_tax_code="", sent_at=sent_at)
    return ProviderContext(
        store_id=store_id, provider_code=cfg.provider_code, registered_tax_code=cfg.registered_tax_code or "",
        provider_account_id=cfg.provider_account_id, template_code=cfg.template_code,
        invoice_series=cfg.invoice_series, seller_store_xid=cfg.seller_store_xid, sent_at=sent_at)
