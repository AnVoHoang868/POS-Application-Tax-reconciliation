"""Schemas of the e-invoice endpoints (snake_case; money is an integer VND, negative for adjustments)."""
from __future__ import annotations

import uuid
from datetime import date, datetime
from typing import Optional

from pydantic import BaseModel, ConfigDict, Field

from app.db.enum import EinvoiceKind, EinvoiceStatus
from app.modules.tax.einvoice.codes import RetryAction, SetupStatus
from app.modules.tax.service.codes import EinvoiceObligation


class EinvoiceOut(BaseModel):
    id: uuid.UUID
    invoice_id: uuid.UUID
    invoice_code: Optional[str]
    kind: EinvoiceKind
    return_order_id: Optional[uuid.UUID]
    original_id: Optional[uuid.UUID]
    status: EinvoiceStatus
    amount_total: int
    vat_reduction_noted: bool
    series: Optional[str]
    number: Optional[int]
    tax_authority_code: Optional[str]
    provider_ref: Optional[str]
    issued_at: Optional[datetime]
    error_code: Optional[str]
    error_message: Optional[str]
    first_failed_at: Optional[datetime]
    created_at: datetime
    attempt: int
    next_attempt_at: Optional[datetime]
    outbox_state: Optional[str]
    last_error: Optional[str]
    needs_adjustment: bool
    warning: Optional[str]
    provider_code: str = "MOCK"
    is_simulated: bool = True        # provider_code == MOCK
    files_available: bool = False    # ISSUED at SePay: GET /{id}/files/{pdf|xml} can answer


class UsageOut(BaseModel):
    quota_remaining: int
    checked_at: datetime


class EinvoicePage(BaseModel):
    items: list[EinvoiceOut]
    next_cursor: Optional[str] = None


class OutboxOut(BaseModel):
    id: uuid.UUID
    operation: str
    state: str
    attempt: int
    next_attempt_at: datetime
    last_error: Optional[str]
    created_at: datetime


class EinvoiceDetailOut(EinvoiceOut):
    outbox: list[OutboxOut]


class RetryOut(BaseModel):
    id: uuid.UUID
    action: RetryAction


class ProviderTemplateOut(BaseModel):
    template_code: str
    invoice_series: str
    invoice_label: str


class ProviderAccountOut(BaseModel):
    id: str
    provider: str
    active: bool
    tax_authority_approved_date: Optional[date]
    templates: list[ProviderTemplateOut]


class ProviderAccountsOut(BaseModel):
    accounts: list[ProviderAccountOut]
    quota_remaining: Optional[int]


class RegistrationOut(BaseModel):
    provider_code: str
    registration_status: str  # NONE | PENDING | ACCEPTED | REJECTED
    registered_at: Optional[datetime]
    registration_ref: Optional[str]
    message: Optional[str]
    tax_code_present: bool
    einvoice_status: Optional[EinvoiceObligation]
    einvoice_deadline: Optional[date]
    overdue: bool
    # ADR-M11-0002 6.1. Never a secret: only the masked client id is returned.
    setup_status: SetupStatus = SetupStatus.NOT_CONNECTED
    suspended_reason: Optional[str] = None
    suspended_at: Optional[datetime] = None
    credentials_saved: bool = False
    client_id_masked: Optional[str] = None
    provider_account_id: Optional[str] = None
    template_code: Optional[str] = None
    invoice_series: Optional[str] = None
    seller_store_xid: Optional[str] = None
    tax_authority_approved_date: Optional[date] = None
    issuing_since: Optional[datetime] = None
    setup_url: Optional[str] = None
    accounts: list[ProviderAccountOut] = []  # filled by PUT credentials when setup_status is NEEDS_SELECTION


class CredentialsIn(BaseModel):
    """PUT credentials. `store_id` is never accepted (extra=forbid). The secret has no default and is never echoed."""
    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True)
    client_id: str = Field(min_length=1, max_length=200)
    client_secret: str = Field(min_length=1, max_length=500)


class RegistrationIn(BaseModel):
    """Optional body of POST /registration (SePay): the choice of account, template and series."""
    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True)
    provider_account_id: Optional[str] = Field(default=None, min_length=1, max_length=64)
    template_code: Optional[str] = Field(default=None, min_length=1, max_length=4)
    invoice_series: Optional[str] = Field(default=None, min_length=1, max_length=10)
    seller_store_xid: Optional[str] = Field(default=None, min_length=1, max_length=64)


class MissingItemOut(BaseModel):
    invoice_id: uuid.UUID
    invoice_code: str
    completed_at: datetime
    payment_amount: int
    einvoice_id: Optional[uuid.UUID]
    reason: str  # NO_EINVOICE | PENDING | FAILED | CANCELLED | OUTCOME_UNKNOWN
    error_message: Optional[str]
    attempt: int
    warning: str  # EINVOICE_MISSING


class MissingOut(BaseModel):
    einvoice_status: Optional[EinvoiceObligation]
    count: int
    truncated: bool
    items: list[MissingItemOut]


class MismatchItemOut(BaseModel):
    reason: str  # NOT_ISSUED | ADJUSTMENT_NOT_ISSUED | PROVIDER_ONLY | AMOUNT_MISMATCH | LATE_ISSUED
    invoice_id: Optional[uuid.UUID]
    invoice_code: Optional[str]
    provider_ref: Optional[str]
    pos_amount: Optional[int]
    provider_amount: Optional[int]


class ReconciliationOut(BaseModel):
    tax_year: int
    quarter: int
    period_start: datetime
    period_end: datetime
    pos_revenue: int
    einvoice_total: Optional[int]   # None when the provider list was cut: the total is unknown
    difference: Optional[int]       # None together with einvoice_total
    truncated: bool                 # provider list or item list was cut at its limit
    item_count: int
    items: list[MismatchItemOut]
