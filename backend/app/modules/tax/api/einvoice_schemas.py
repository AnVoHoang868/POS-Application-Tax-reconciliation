"""Schemas of the e-invoice endpoints (snake_case; money is an integer VND, negative for adjustments)."""
from __future__ import annotations

import uuid
from datetime import date, datetime
from typing import Optional

from pydantic import BaseModel

from app.db.enum import EinvoiceKind, EinvoiceStatus
from app.modules.tax.einvoice.codes import RetryAction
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


class RegistrationOut(BaseModel):
    provider_code: str
    registration_status: str  # NONE | ACCEPTED | REJECTED
    registered_at: Optional[datetime]
    registration_ref: Optional[str]
    message: Optional[str]
    tax_code_present: bool
    einvoice_status: Optional[EinvoiceObligation]
    einvoice_deadline: Optional[date]
    overdue: bool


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
    reason: str  # NOT_ISSUED | ADJUSTMENT_NOT_ISSUED | PROVIDER_ONLY | AMOUNT_MISMATCH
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
