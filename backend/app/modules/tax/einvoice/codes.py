"""Codes and shared constants of the e-invoice slice (ADR 7.5). Kept here so shared M11 code files stay untouched."""
from datetime import timedelta
from enum import StrEnum

from app.db.enum import OutboxState

# Outbox states that still wait for a send or an outcome; at most one such row per e-invoice (partial unique index).
LIVE_STATES = (OutboxState.PENDING.value, OutboxState.SENDING.value, OutboxState.POLLING.value)
# States shown to the user: the live ones plus UNKNOWN (outcome not known, waits for a person, never resent).
VISIBLE_STATES = LIVE_STATES + (OutboxState.UNKNOWN.value,)
OUTCOME_UNKNOWN = "OUTCOME_UNKNOWN"    # invoice_einvoices.error_code of a document whose outbox row is UNKNOWN
PROVIDER_FAILED = "PROVIDER_FAILED"    # error_code of a document the provider reported as failed after accepting it
ALERT_ATTEMPTS = 10          # attempts after which EINVOICE_MISSING is raised (ADR 9.3)
ALERT_PENDING_HOURS = 24     # hours a PENDING e-invoice may wait before EINVOICE_MISSING is raised
ALERT_PENDING = timedelta(hours=ALERT_PENDING_HOURS)


class EinvoiceError(StrEnum):
    TAX_CODE_REQUIRED = "TAX_CODE_REQUIRED"                        # 422
    EINVOICE_NOT_REGISTERED = "EINVOICE_NOT_REGISTERED"            # 422
    EINVOICE_RETRY_NOT_ALLOWED = "EINVOICE_RETRY_NOT_ALLOWED"      # 409
    EINVOICE_PROVIDER_UNAVAILABLE = "EINVOICE_PROVIDER_UNAVAILABLE"  # 503
    EINVOICE_OUTCOME_UNKNOWN = "EINVOICE_OUTCOME_UNKNOWN"          # 409: retry refused, the outcome is not known
    EINVOICE_OPERATION_UNSUPPORTED = "EINVOICE_OPERATION_UNSUPPORTED"  # 422: the provider cannot do it
    EINVOICE_PAYLOAD_INVALID = "EINVOICE_PAYLOAD_INVALID"          # 500: document invariant broken (internal)


class EinvoiceWarning(StrEnum):
    EINVOICE_MISSING = "EINVOICE_MISSING"


class MissingReason(StrEnum):
    NO_EINVOICE = "NO_EINVOICE"      # no row: sold before registration, or the scanner has not run yet
    PENDING = "PENDING"
    FAILED = "FAILED"
    CANCELLED = "CANCELLED"
    OUTCOME_UNKNOWN = "OUTCOME_UNKNOWN"  # provider could not confirm the outcome: not resent, needs a person


class MismatchReason(StrEnum):
    """Why POS revenue and provider totals differ (spec 8 rule 5)."""
    NOT_ISSUED = "NOT_ISSUED"                    # sale without an ISSUED e-invoice
    ADJUSTMENT_NOT_ISSUED = "ADJUSTMENT_NOT_ISSUED"  # return without an ISSUED adjustment
    PROVIDER_ONLY = "PROVIDER_ONLY"              # provider document unknown to the POS
    AMOUNT_MISMATCH = "AMOUNT_MISMATCH"          # same provider_ref, different amount


class RetryAction(StrEnum):
    """Result of POST /tax/einvoices/{id}/retry."""
    NONE = "NONE"          # nothing changed (backoff keeps going, or the hourly cap is reached)
    DUE_NOW = "DUE_NOW"    # live PENDING outbox row brought forward to now
    REQUEUED = "REQUEUED"  # FAILED e-invoice got a new outbox row
