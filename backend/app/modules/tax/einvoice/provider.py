"""Provider interface of the electronic invoice (ADR-M11-0001 9.1, ADR-M11-0002 3.2, spec 8).

The worker talks to `EinvoiceProvider` only. It takes a per-store `ProviderContext`, a NEUTRAL document (`einvoice.v2`,
see `documents.py`) and a `reference_code` (= `einvoice_outbox.id`, stable across resends). Providers can answer
asynchronously (`ProviderAccepted` then `check`), cannot-tell (`ProviderUnknown`: never resent) or account-level
(`ProviderAccountBlocked`: the whole store is suspended). `HttpEinvoiceProvider` (the einvoice-mock client) is NOT
changed: `mock_adapter.MockEinvoiceAdapter` presents it through this interface.

`register`, `status` and `list_issued` keep their mock-era signatures for now; they move to the context-based
`account_status` / `list_documents` in slices S10d / S10g.
"""
from __future__ import annotations

import uuid
from datetime import date, datetime
from typing import Any, Literal, NamedTuple, Optional, Protocol

ProviderCode = Literal["MOCK", "SEPAY"]
BlockReason = Literal["BILLING_UNPAID", "QUOTA_EXHAUSTED", "REGISTRATION_INCOMPLETE", "NOT_TAX_APPROVED",
                      "ACCOUNT_NOT_FOUND", "INVALID_CREDENTIALS"]


class ProviderContext(NamedTuple):
    """Built by the gateway for each store and call. `sent_at` is the moment of the call: providers that need an
    invoice date (SePay accepts today only) take it from here, never from the system clock."""
    store_id: uuid.UUID
    provider_code: ProviderCode
    registered_tax_code: str
    provider_account_id: Optional[str] = None
    template_code: Optional[str] = None
    invoice_series: Optional[str] = None
    seller_store_xid: Optional[str] = None
    sent_at: Optional[datetime] = None


class Capabilities(NamedTuple):
    async_issue: bool
    error_notice: bool
    replace: bool
    sync_registration: bool
    files: bool


class ProviderOk(NamedTuple):
    status: Literal["RECEIVED", "ISSUED"]
    provider_ref: str
    series: Optional[str] = None
    number: Optional[int] = None
    tax_authority_code: Optional[str] = None
    issued_at: Optional[datetime] = None
    total_amount: Optional[int] = None  # total the provider reports (SePay); None when it does not say


class ProviderRejected(NamedTuple):
    """Wrong data or store not registered: never retried by the worker."""
    code: str
    message: str


class ProviderTransient(NamedTuple):
    """Network, timeout, 408/429/5xx (and misconfigured credentials): retried with backoff, never DEAD."""
    message: str


class ProviderAccepted(NamedTuple):
    """Received; the outcome comes later (poll `check` with `tracking_code`). `tracking_path` is the check path the
    provider gave for this document (path and query only, same host); the worker stores it so `check` still follows the
    provider's own path after a restart."""
    reference_code: str
    tracking_code: str
    next_check_at: Optional[datetime] = None
    tracking_path: Optional[str] = None


class ProviderPending(NamedTuple):
    """`check`/`lookup`: still pending at the provider. Answering a SEND with it means "a resend found the document already
    there, still pending" (409 then lookup); `tracking_code` is filled when the provider knows it."""
    next_check_at: Optional[datetime] = None
    tracking_code: Optional[str] = None


class ProviderUnknown(NamedTuple):
    """The provider cannot confirm the outcome. The worker NEVER resends automatically."""
    message: str


class ProviderAccountBlocked(NamedTuple):
    """Account-level problem (billing, quota, registration, credentials): suspends the whole store, no attempt counted.
    `document_failed` is True when the provider said the DOCUMENT itself failed for that reason (a `Failed` check that
    names the quota): the document is then not at the provider any more and is resent with a new reference code."""
    reason: BlockReason
    message: str
    document_failed: bool = False


class FileOut(NamedTuple):
    """A downloaded invoice file (PDF or XML) held in memory (at most 5 MB)."""
    kind: Literal["pdf", "xml"]
    content: bytes
    content_type: str


class ProviderTemplate(NamedTuple):
    """An invoice template of a provider account (`template_code` "2" = sales invoice) and its series (e.g. C26TSE)."""
    template_code: str
    invoice_series: str
    invoice_label: str = ""


class ProviderAccount(NamedTuple):
    """One SePay provider account. `approved_date` is the day the tax authority approved it (None when unknown)."""
    id: str
    provider: str
    active: bool
    approved_date: Optional[date]
    templates: tuple[ProviderTemplate, ...] = ()


class AccountSnapshot(NamedTuple):
    """What the setup flow needs from the provider: the accounts, the remaining invoice quota (None: not reported)."""
    accounts: tuple[ProviderAccount, ...]
    quota_remaining: Optional[int] = None


class RegistrationOk(NamedTuple):
    registration_ref: str
    registered_at: datetime


SubmitResult = (ProviderOk | ProviderAccepted | ProviderPending | ProviderRejected | ProviderTransient | ProviderUnknown
                | ProviderAccountBlocked)
CheckResult = (ProviderOk | ProviderPending | ProviderRejected | ProviderTransient | ProviderUnknown
               | ProviderAccountBlocked)
LookupResult = ProviderOk | ProviderPending | ProviderRejected | ProviderTransient | None  # None: 404, safe to resend
ProviderResult = ProviderOk | ProviderRejected | ProviderTransient  # mock-era result of the legacy client
RegistrationResult = RegistrationOk | ProviderRejected | ProviderTransient


class ProviderUnavailable(Exception):
    """A read call (reconciliation) could not reach the provider."""


class EinvoiceProvider(Protocol):
    capabilities: Capabilities

    """giao diện: đóng kết nối"""
    async def aclose(self) -> None: ...

    """giao diện: phát hành hóa đơn gốc"""
    async def issue(self, ctx: ProviderContext, doc: dict[str, Any], reference_code: str) -> SubmitResult: ...

    """giao diện: điều chỉnh hóa đơn"""
    async def adjust(
        self, ctx: ProviderContext, original_ref: str, doc: dict[str, Any], reference_code: str) -> SubmitResult: ...

    """giao diện: thay thế hóa đơn"""
    async def replace(
        self, ctx: ProviderContext, original_ref: str, doc: dict[str, Any], reference_code: str) -> SubmitResult: ...

    """giao diện: thông báo sai sót"""
    async def notify_error(
        self, ctx: ProviderContext, original_ref: str, doc: dict[str, Any], reference_code: str) -> SubmitResult: ...

    """giao diện: hỏi kết quả bằng mã theo dõi"""
    async def check(
        self, ctx: ProviderContext, operation: str, tracking_code: str, tracking_path: Optional[str] = None,
    ) -> CheckResult:
        """Outcome of an accepted document (`tracking_code`); `tracking_path` is the stored `ProviderAccepted.tracking_path`."""
        ...

    """giao diện: tra hóa đơn bằng mã tham chiếu"""
    async def lookup(self, ctx: ProviderContext, reference_code: str) -> LookupResult:
        """Find a document by `reference_code`; None means the provider has none (safe to send)."""
        ...

    # mock-era calls, still context-free (see module docstring)
    """giao diện: đăng ký cửa hàng"""
    async def register(self, store_tax_code: str, payload: dict[str, Any]) -> RegistrationResult: ...

    """giao diện: hỏi trạng thái hóa đơn"""
    async def status(self, provider_ref: str) -> ProviderResult: ...

    """giao diện: lấy danh sách hóa đơn đã phát hành"""
    async def list_issued(
        self, store_tax_code: str, start: datetime, end: datetime, limit: int = 5000,
    ) -> list[dict[str, Any]]:
        """Documents with a tax-authority code (ISSUED, ADJUSTED, adjustments, replacements) sold in [start, end),
        at most `limit`; an answer of exactly `limit` items means the list may be cut."""
        ...


class LegacyMockClient(Protocol):
    """Shape of `HttpEinvoiceProvider` (the einvoice-mock client, frozen): idempotency key is a UUID, payload `v1`."""

    """client cũ: đóng kết nối"""
    async def aclose(self) -> None: ...

    """client cũ: đăng ký cửa hàng"""
    async def register(self, store_tax_code: str, payload: dict[str, Any]) -> RegistrationResult: ...

    """client cũ: phát hành hóa đơn"""
    async def issue(self, payload: dict[str, Any], idempotency_key: uuid.UUID) -> ProviderResult: ...

    """client cũ: điều chỉnh hóa đơn"""
    async def adjust(self, original_ref: str, payload: dict[str, Any], idempotency_key: uuid.UUID) -> ProviderResult: ...

    """client cũ: thay thế hóa đơn"""
    async def replace(self, original_ref: str, payload: dict[str, Any], idempotency_key: uuid.UUID) -> ProviderResult: ...

    """client cũ: thông báo sai sót"""
    async def notify_error(
        self, original_ref: str, payload: dict[str, Any], idempotency_key: uuid.UUID) -> ProviderResult: ...

    """client cũ: hỏi trạng thái"""
    async def status(self, provider_ref: str) -> ProviderResult: ...

    """client cũ: lấy danh sách hóa đơn"""
    async def list_issued(
        self, store_tax_code: str, start: datetime, end: datetime, limit: int = 5000,
    ) -> list[dict[str, Any]]: ...
