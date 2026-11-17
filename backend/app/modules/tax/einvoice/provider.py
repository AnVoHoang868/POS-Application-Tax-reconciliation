"""Provider interface of the electronic invoice (ADR-M11-0001 9.1, spec 8). Only `HttpEinvoiceProvider` talks HTTP."""
from __future__ import annotations

import uuid
from datetime import datetime
from typing import Any, Literal, NamedTuple, Optional, Protocol


class ProviderOk(NamedTuple):
    status: Literal["RECEIVED", "ISSUED"]
    provider_ref: str
    series: Optional[str] = None
    number: Optional[int] = None
    tax_authority_code: Optional[str] = None
    issued_at: Optional[datetime] = None


class ProviderRejected(NamedTuple):
    """Wrong data or store not registered: never retried by the worker."""
    code: str
    message: str


class ProviderTransient(NamedTuple):
    """Network, timeout, 408/429/5xx (and misconfigured credentials): retried with backoff, never DEAD."""
    message: str


class RegistrationOk(NamedTuple):
    registration_ref: str
    registered_at: datetime


ProviderResult = ProviderOk | ProviderRejected | ProviderTransient
RegistrationResult = RegistrationOk | ProviderRejected | ProviderTransient


class ProviderUnavailable(Exception):
    """A read call (reconciliation) could not reach the provider."""


class EinvoiceProvider(Protocol):
    async def aclose(self) -> None: ...

    async def register(self, store_tax_code: str, payload: dict[str, Any]) -> RegistrationResult: ...

    async def issue(self, payload: dict[str, Any], idempotency_key: uuid.UUID) -> ProviderResult: ...

    async def adjust(self, original_ref: str, payload: dict[str, Any], idempotency_key: uuid.UUID) -> ProviderResult: ...

    async def replace(self, original_ref: str, payload: dict[str, Any], idempotency_key: uuid.UUID) -> ProviderResult: ...

    async def notify_error(
        self, original_ref: str, payload: dict[str, Any], idempotency_key: uuid.UUID) -> ProviderResult: ...

    async def status(self, provider_ref: str) -> ProviderResult: ...

    async def list_issued(
        self, store_tax_code: str, start: datetime, end: datetime, limit: int = 5000,
    ) -> list[dict[str, Any]]:
        """Documents with a tax-authority code (ISSUED, ADJUSTED, adjustments, replacements) sold in [start, end),
        at most `limit`; an answer of exactly `limit` items means the list may be cut."""
        ...
