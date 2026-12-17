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
    EINVOICE_REPLACE_NOT_ALLOWED = "EINVOICE_REPLACE_NOT_ALLOWED"  # 409: the e-invoice cannot be replaced (state, adjusted, already replaced)
    EINVOICE_ADJUST_NOT_ALLOWED = "EINVOICE_ADJUST_NOT_ALLOWED"    # 409: the e-invoice cannot get a buyer-information adjustment
    EINVOICE_PROVIDER_UNAVAILABLE = "EINVOICE_PROVIDER_UNAVAILABLE"  # 503
    EINVOICE_OUTCOME_UNKNOWN = "EINVOICE_OUTCOME_UNKNOWN"          # 409: retry refused, the outcome is not known
    EINVOICE_OPERATION_UNSUPPORTED = "EINVOICE_OPERATION_UNSUPPORTED"  # 422: the provider cannot do it
    EINVOICE_PAYLOAD_INVALID = "EINVOICE_PAYLOAD_INVALID"          # 500: document invariant broken (internal)
    # Setup of the SePay account (ADR-M11-0002 6.2, slice S10d)
    EINVOICE_CREDENTIALS_REQUIRED = "EINVOICE_CREDENTIALS_REQUIRED"    # 422: the store has no saved SePay key
    EINVOICE_CREDENTIALS_INVALID = "EINVOICE_CREDENTIALS_INVALID"      # 422: SePay refused client_id/client_secret
    EINVOICE_PROVIDER_ACCOUNT_TAKEN = "EINVOICE_PROVIDER_ACCOUNT_TAKEN"  # 409: the account belongs to another store
    EINVOICE_TAX_CODE_MISMATCH = "EINVOICE_TAX_CODE_MISMATCH"          # audit action and suspension reason of the MST check (taxcode_check.py); never an HTTP answer
    EINVOICE_PROVIDER_NOT_SEPAY = "EINVOICE_PROVIDER_NOT_SEPAY"        # 422: the server does not run the SePay provider
    EINVOICE_HTTPS_REQUIRED = "EINVOICE_HTTPS_REQUIRED"                # 400: credentials are only accepted over HTTPS (production)
    EINVOICE_FILE_UNAVAILABLE = "EINVOICE_FILE_UNAVAILABLE"            # 409: not ISSUED yet, or a simulated (mock) document


class SetupStatus(StrEnum):
    """`setup_status` shown to the app (ADR 5.1), computed on read from the config row and the saved credentials."""
    NOT_CONNECTED = "NOT_CONNECTED"
    WAITING_TAX_APPROVAL = "WAITING_TAX_APPROVAL"
    NEEDS_SELECTION = "NEEDS_SELECTION"
    READY = "READY"
    SUSPENDED = "SUSPENDED"
    REJECTED = "REJECTED"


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
    LATE_ISSUED = "LATE_ISSUED"                  # issued on a later Vietnam day than the sale/return (SePay dates it the send day)


class RetryAction(StrEnum):
    """Result of POST /tax/einvoices/{id}/retry."""
    NONE = "NONE"          # nothing changed (backoff keeps going, or the hourly cap is reached)
    DUE_NOW = "DUE_NOW"    # live PENDING outbox row brought forward to now
    REQUEUED = "REQUEUED"  # FAILED e-invoice got a new outbox row
    RECOVERED = "RECOVERED"  # FAILED e-invoice was found ISSUED at the provider (lookup first): recorded, nothing queued
