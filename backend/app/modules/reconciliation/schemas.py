"""Request / response models of POST /reconciliation/imports (SPEC M10 7.1, 7.3). snake_case, extra fields forbidden."""
from __future__ import annotations

import uuid
from typing import Any, Literal, Mapping, Optional

from pydantic import (
    AwareDatetime, BaseModel, ConfigDict, Field, StrictInt, field_validator, model_serializer
)

from app.core.limits import MAX_MONEY_VND
from app.db.enum import ResolutionAction
from app.modules.reconciliation.statement import profiles as registry
from app.modules.reconciliation.statement.analysis import PreviewWarning
from app.modules.reconciliation.statement.engine import MappingOverride
from app.modules.reconciliation.statement.integrity import BalanceCheck
from app.modules.reconciliation.statement.issues import RowIssue
from app.modules.reconciliation.statement.profiles.base import AmountMode, Field as StdField
from app.modules.reconciliation.statement.values import DATE_FORMATS

MAX_MAPPING_JSON_BYTES = 8 * 1024
MAX_COLUMN_LABEL_CHARS = 100


class ImportMapping(BaseModel):
    """`mapping` form field (ADR D-02): profile and/or columns chosen by header label.

    `profile` is any code in the profile registry (`statement.profiles.ALL_PROFILES`): adding a bank adds one profile
    file and one line in `PROFILES`, nothing here changes. Every invalid part is reported with its own field name
    (`mapping.profile`, `mapping.columns`, `mapping.date_formats`)."""
    model_config = ConfigDict(extra="forbid")
    profile: Optional[str] = None
    columns: dict[str, str] = Field(default_factory=dict)
    date_formats: Optional[list[str]] = None
    amount_mode: Optional[AmountMode] = None
    thousand_separator: Optional[Literal[",", "."]] = None

    @field_validator("profile")
    @classmethod
    def _profile_is_registered(cls, value: Optional[str]) -> Optional[str]:
        if value is not None and registry.get(value) is None:
            raise ValueError("profile is not supported")
        return value

    @field_validator("columns")
    @classmethod
    def _columns_are_known(cls, value: dict[str, str]) -> dict[str, str]:
        for key, label in value.items():
            try:
                StdField(key)
            except ValueError:
                raise ValueError("unknown standard field") from None
            if not label.strip() or len(label) > MAX_COLUMN_LABEL_CHARS:
                raise ValueError("invalid column label")
        return value

    @field_validator("date_formats")
    @classmethod
    def _date_formats_are_whitelisted(cls, value: Optional[list[str]]) -> Optional[list[str]]:
        if value is not None and (not value or any(f not in DATE_FORMATS for f in value)):
            raise ValueError("unsupported date format")
        return value

    def to_override(self) -> MappingOverride:
        return MappingOverride(
            profile_code=self.profile,
            columns={StdField(key): label for key, label in self.columns.items()},
            date_formats=tuple(self.date_formats) if self.date_formats is not None else None,
            amount_mode=self.amount_mode, thousand_separator=self.thousand_separator,
        )


class DateRange(BaseModel):
    model_config = ConfigDict(populate_by_name=True)
    from_: Optional[str] = Field(default=None, alias="from")     # alias both ways: stored summaries are re-read
    to: Optional[str] = None


class InvalidRow(BaseModel):
    row: int
    reason: RowIssue       # stable code, e.g. DATE_INVALID; the app translates it


class ResultCounts(BaseModel):
    """Number of NEW credit rows per matching result. `expected_results` (dry run) and `results` (write) share it."""
    matched: int = 0
    manual_confirmed: int = 0
    underpaid: int = 0
    overpaid: int = 0
    unmatched: int = 0

    @classmethod
    def from_counter(cls, counter: Mapping[Any, int]) -> "ResultCounts":
        """Build from counts keyed by result (enum or its string value, any case); other keys are ignored."""
        by_name: dict[str, int] = {}
        for key, n in counter.items():
            name = str(getattr(key, "value", key)).lower()
            by_name[name] = by_name.get(name, 0) + int(n)
        return cls(**{name: by_name.get(name, 0) for name in cls.model_fields})


class ImportPreviewResponse(BaseModel):
    """Counters (one definition, see `importer._build_preview`):

    * `total_rows`   = every data row found in the file;
    * `credit_rows`, `debit_rows` = VALID rows only (no row issue), by direction; an in-file repeat of a valid row is
      still a valid row. So `total_rows = credit_rows + debit_rows + len(invalid_rows)`;
    * `new_rows`     = valid rows that will be inserted (valid - duplicate_rows);
    * `duplicate_rows` = valid rows repeated inside the file plus valid rows already stored for the account.
    """
    import_batch_id: uuid.UUID
    dry_run: bool
    replayed: bool = False         # True: the stored result of an earlier write with the same id and content (ADR 7)
    account_id: uuid.UUID
    profile_code: str
    date_range: DateRange
    total_rows: int
    credit_rows: int
    debit_rows: int
    new_rows: int
    duplicate_rows: int
    invalid_rows: list[InvalidRow]
    balance_check: BalanceCheck
    opening_balance: Optional[int] = None
    closing_balance: Optional[int] = None
    statement_end_balance: Optional[int] = None
    warnings: list[PreviewWarning]
    # Exactly one of the two is present: `expected_results` for dry_run=true, `results` once written (spec 7.3).
    expected_results: Optional[ResultCounts] = None
    results: Optional[ResultCounts] = None

    @model_serializer(mode="wrap")
    def _drop_absent_counts(self, handler):
        data = handler(self)
        for key in ("expected_results", "results"):
            if data.get(key) is None:
                data.pop(key, None)
        return data


# ---------------------------------------------------------------------------------------------------------------------
# Round B2a: resolve and read APIs (SPEC M10 7.6.3 - 7.6.9). Times are ISO-8601 strings with the +07:00 offset.
# ---------------------------------------------------------------------------------------------------------------------
NOTE_MIN, NOTE_MAX = 5, 500


class ResolveRequest(BaseModel):
    """POST /reconciliation/{id}/resolve. `payment_id` only for MATCH_TO_PAYMENT, `category_id` only for
    RECORD_OTHER_INCOME (cross-field rules are checked by `resolution`, naming the offending field)."""
    model_config = ConfigDict(extra="forbid")
    action: ResolutionAction
    payment_id: Optional[uuid.UUID] = None
    category_id: Optional[uuid.UUID] = None
    note: str

    @field_validator("note")
    @classmethod
    def _note_length(cls, value: str) -> str:
        value = value.strip()
        if not NOTE_MIN <= len(value) <= NOTE_MAX:
            raise ValueError(f"note must be {NOTE_MIN}..{NOTE_MAX} characters")
        return value


class PageBase(BaseModel):
    next_cursor: Optional[str] = None
    total: Optional[int] = None          # always null: counts come from the dashboard (Q-M10-28)


class BankTxnBrief(BaseModel):
    id: uuid.UUID
    account_id: uuid.UUID
    account_name: str
    transaction_time: str
    amount: int
    description: Optional[str] = None
    counterparty_name: Optional[str] = None
    counterparty_account: Optional[str] = None       # masked: ******1234


class BankTxnFull(BankTxnBrief):
    provider: str
    imported_at: str
    balance_after_txn: Optional[int] = None
    transaction_type: str
    data_source: str


class ReconItem(BaseModel):
    id: uuid.UUID
    result: str
    discrepancy_reason: Optional[str] = None
    processing_status: str
    resolution_action: Optional[str] = None
    payment_id: Optional[uuid.UUID] = None
    expected_amount: int
    actual_amount: int
    difference_amount: int
    bank_transaction: BankTxnBrief


class ReconPage(PageBase):
    items: list[ReconItem]


class RelatedPayment(BaseModel):
    payment_id: uuid.UUID
    invoice_id: uuid.UUID
    invoice_code: str
    invoice_status: str
    transfer_code: Optional[str] = None
    payment_amount: int
    payment_status: str
    confirmation_source: Optional[str] = None
    confirmed_at: Optional[str] = None
    account_id: uuid.UUID
    pending_expires_at: Optional[str] = None


class SuggestionOut(BaseModel):
    payment_id: uuid.UUID
    invoice_id: uuid.UUID
    invoice_code: str
    transfer_code: Optional[str] = None
    payment_amount: int
    created_at: str
    same_amount: bool
    difference_bp: int


class UserRef(BaseModel):
    id: uuid.UUID
    display_name: str


class ResolutionOut(BaseModel):
    action: str
    note: str
    processed_at: str
    processed_by: UserRef


class ReconDetail(BaseModel):
    id: uuid.UUID
    result: str
    discrepancy_reason: Optional[str] = None
    processing_status: str
    reconciliation_time: str
    expected_amount: int
    actual_amount: int
    difference_amount: int
    bank_transaction: BankTxnFull
    related_payment: Optional[RelatedPayment] = None
    suggestions: list[SuggestionOut]
    allowed_actions: list[str]
    resolution: Optional[ResolutionOut] = None


class ReconBrief(BaseModel):
    id: uuid.UUID
    result: str
    discrepancy_reason: Optional[str] = None
    processing_status: str


class BankTxnItem(BankTxnFull):
    source_transaction_id: str
    import_batch_id: Optional[uuid.UUID] = None
    reconciliation: Optional[ReconBrief] = None      # null for DEBIT


class BankTxnPage(PageBase):
    items: list[BankTxnItem]


class UnverifiedItem(BaseModel):
    payment_id: uuid.UUID
    invoice_id: uuid.UUID
    invoice_code: str
    transfer_code: Optional[str] = None
    payment_amount: int
    account_id: uuid.UUID
    account_name: str
    confirmed_at: str
    confirmed_by: Optional[UserRef] = None
    overdue_hours: int


class UnverifiedPage(PageBase):
    grace_hours: int
    items: list[UnverifiedItem]


class DashboardCountsByStatus(BaseModel):
    unhandled: int = 0
    resolved: int = 0
    ignored: int = 0


class DashboardPending(BaseModel):
    count: int
    amount: int


class DashboardUnverified(BaseModel):
    count: int
    grace_hours: int


class DashboardAccount(BaseModel):
    account_id: uuid.UUID
    account_name: str
    account_status: str
    last_import_at: Optional[str] = None
    import_overdue: bool
    book_balance: int
    statement_balance: Optional[int] = None
    statement_balance_at: Optional[str] = None
    difference: Optional[int] = None


class Dashboard(BaseModel):
    period: DateRange
    counts_by_result: ResultCounts
    counts_by_status: DashboardCountsByStatus
    pending: DashboardPending
    unverified_payments: DashboardUnverified
    import_warning_days: int
    accounts: list[DashboardAccount]


# ---------------------------------------------------------------------------------------------------------------------
# Round B2b: import-mapping, manual entry, rematch (SPEC M10 7.6.2, 7.6.6, 7.6.7).
# ---------------------------------------------------------------------------------------------------------------------
class SavedMapping(BaseModel):
    """The configuration saved for one account (GET and PUT answer). A part that was not saved is null."""
    account_id: uuid.UUID
    profile: Optional[str] = None
    columns: Optional[dict[str, str]] = None
    date_formats: Optional[list[str]] = None
    amount_mode: Optional[str] = None
    thousand_separator: Optional[str] = None
    confirmed_at: Optional[str] = None
    confirmed_by: Optional[str] = None


MANUAL_DESCRIPTION_MAX = 1000
MANUAL_SOURCE_ID_MAX = 255
MANUAL_NAME_MAX = 255


class ManualTxnRequest(BaseModel):
    """POST /bank-transactions (SPEC 7.6.2, Q-M10-22). `amount` is a whole number (no float, no string). The time window
    needs the clock, so `manual.py` checks it; everything else is checked here. `store_id` is never taken from the body."""
    model_config = ConfigDict(extra="forbid")
    id: uuid.UUID
    account_id: uuid.UUID
    transaction_time: AwareDatetime
    amount: StrictInt = Field(ge=1, le=MAX_MONEY_VND)
    transaction_type: Literal["CREDIT", "DEBIT"]
    description: Optional[str] = None
    source_transaction_id: Optional[str] = None
    counterparty_name: Optional[str] = None
    counterparty_account: Optional[str] = None

    @field_validator("description", "source_transaction_id", "counterparty_name", "counterparty_account")
    @classmethod
    def _trim(cls, value: Optional[str]) -> Optional[str]:
        return value.strip() if value is not None else None

    @field_validator("description")
    @classmethod
    def _description_length(cls, value: Optional[str]) -> Optional[str]:
        if value is not None and len(value) > MANUAL_DESCRIPTION_MAX:
            raise ValueError("description is too long")
        return value

    @field_validator("source_transaction_id")
    @classmethod
    def _source_length(cls, value: Optional[str]) -> Optional[str]:
        if value is not None and len(value.replace(" ", "")) > MANUAL_SOURCE_ID_MAX:
            raise ValueError("source_transaction_id is too long")
        return value

    @field_validator("counterparty_name")
    @classmethod
    def _name_length(cls, value: Optional[str]) -> Optional[str]:
        if value is not None and len(value) > MANUAL_NAME_MAX:
            raise ValueError("counterparty_name is too long")
        return value

    @field_validator("counterparty_account")
    @classmethod
    def _account_digits(cls, value: Optional[str]) -> Optional[str]:
        if value and not (value.isascii() and value.isdigit() and len(value) <= 30):
            raise ValueError("counterparty_account must be digits")
        return value


class ManualTxnResponse(BankTxnItem):
    replayed: bool = False


class RematchRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")
    account_id: Optional[uuid.UUID] = None


class RematchResponse(BaseModel):
    """`checked`: unhandled UNMATCHED results examined; `changed`: results whose `result` or `payment_id` changed;
    `results`: counts by the NEW result of the changed rows; `skipped_accounts`: accounts busy with another writer."""
    checked: int
    changed: int
    results: ResultCounts
    skipped_accounts: list[uuid.UUID]
