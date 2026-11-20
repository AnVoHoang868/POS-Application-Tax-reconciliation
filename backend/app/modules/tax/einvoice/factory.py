"""Builds the configured provider (`EINVOICE_PROVIDER`). NONE gives no provider: no worker, registration answers 503."""
from __future__ import annotations

from typing import Optional

from app.core.config import settings
from app.modules.tax.einvoice.http_provider import HttpEinvoiceProvider
from app.modules.tax.einvoice.mock_adapter import MockEinvoiceAdapter
from app.modules.tax.einvoice.provider import EinvoiceProvider

# Development key of the einvoice-mock service. Never accepted in production (BR-SEC-04).
DEV_MOCK_API_KEY = "dev-einvoice-mock-key"
_cached: Optional[EinvoiceProvider] = None
_built = False


def build_provider() -> Optional[EinvoiceProvider]:
    kind = settings.EINVOICE_PROVIDER.upper()
    if kind == "NONE":
        return None
    if kind != "MOCK":
        raise RuntimeError(f"EINVOICE_PROVIDER không hợp lệ: {settings.EINVOICE_PROVIDER}")
    key = settings.EINVOICE_MOCK_API_KEY
    if settings.ENVIRONMENT.lower() == "production" and (not key or key == DEV_MOCK_API_KEY):
        raise RuntimeError("EINVOICE_MOCK_API_KEY riêng bắt buộc khi ENVIRONMENT=production")
    key = key or DEV_MOCK_API_KEY
    # The mock client stays frozen; the adapter presents it through the context-based interface (ADR-M11-0002 D-0002-05).
    return MockEinvoiceAdapter(HttpEinvoiceProvider(
        settings.EINVOICE_MOCK_BASE_URL, key, connect_timeout=settings.EINVOICE_CONNECT_TIMEOUT_SECONDS,
        read_timeout=settings.EINVOICE_READ_TIMEOUT_SECONDS))


def get_provider() -> Optional[EinvoiceProvider]:
    """FastAPI dependency (tests override it). One shared client per process."""
    global _cached, _built
    if not _built:
        _cached, _built = build_provider(), True
    return _cached
