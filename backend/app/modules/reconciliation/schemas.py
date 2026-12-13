"""Schema M10 Đối soát ngân hàng. JSON snake_case; tiền là số nguyên VNĐ; giờ trả về là UTC (...Z)."""
from __future__ import annotations

import uuid
from datetime import date
from typing import Annotated, Optional

from pydantic import AfterValidator, AwareDatetime, BaseModel, ConfigDict, Field, model_validator

from app.core.limits import MAX_MONEY_VND
from app.core.serializers import UtcDatetime
from app.core.text import clean_text
from app.db.enum import BankTxnType, NonRevenueReason, ResolutionAction

MAX_COLUMNS = 40  # columns read from a statement file; the rest is ignored


def _note(value: str) -> str:
    out = clean_text(value, allow_newline=True)
    if out is None or len(out) > 500:
        raise ValueError("note must be 1..500 characters")
    return out


def _description(value: Optional[str]) -> Optional[str]:
    out = clean_text(value, allow_newline=True)
    if out is not None and len(out) > 1000:
        raise ValueError("max 1000 characters")
    return out


Note = Annotated[str, AfterValidator(_note)]
Column = Annotated[int, Field(ge=0, lt=MAX_COLUMNS)]  # 0-based column index in the file


# ==========================================
# REQUEST
# ==========================================
class ColumnMapping(BaseModel):
    """Which column of the statement holds what (M10-R2). Money comes either as credit/debit columns
    or as one signed `amount` column."""
    model_config = ConfigDict(extra="forbid")

    header_row: int = Field(ge=1, le=200, description="Số dòng tiêu đề trong tệp (từ 1); dữ liệu bắt đầu ở dòng sau")
    date: Column
    description: Column
    credit: Optional[Column] = None
    debit: Optional[Column] = None
    amount: Optional[Column] = None
    balance: Optional[Column] = None
    reference: Optional[Column] = None

    @model_validator(mode="after")
    def _money_column(self) -> "ColumnMapping":
        if self.credit is None and self.amount is None:
            raise ValueError("credit or amount column is required")
        return self


class ImportMappingRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    account_id: uuid.UUID
    mapping: ColumnMapping


class ManualBankTransactionRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    id: uuid.UUID  # client-generated, makes a resend harmless
    account_id: uuid.UUID
    transaction_time: AwareDatetime
    amount: int = Field(ge=1, le=MAX_MONEY_VND)
    transaction_type: BankTxnType
    description: Annotated[Optional[str], AfterValidator(_description)] = None


class ResolveRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    action: ResolutionAction
    note: Note
    payment_id: Optional[uuid.UUID] = None  # MATCH_TO_PAYMENT
    category_id: Optional[uuid.UUID] = None  # RECORD_OTHER_INCOME
    non_revenue_reason: Optional[NonRevenueReason] = None  # CLASSIFY_NON_REVENUE


# ==========================================
# RESPONSE
# ==========================================
class InvalidRow(BaseModel):
    row: int
    reason: str


class MatchCounts(BaseModel):
    matched: int = 0
    manual_confirmed: int = 0
    underpaid: int = 0
    overpaid: int = 0
    unmatched: int = 0


class ImportSummary(BaseModel):
    import_batch_id: uuid.UUID
    dry_run: bool
    account_id: uuid.UUID
    mapping: ColumnMapping
    date_from: Optional[UtcDatetime] = None
    date_to: Optional[UtcDatetime] = None
    total_rows: int
    credit_rows: int
    debit_rows: int
    new_rows: int
    duplicate_rows: int
    invalid_count: int
    invalid_rows: list[InvalidRow]  # first 100 only
    results: MatchCounts
    statement_end_balance: Optional[int] = None


class ReconciliationOut(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: uuid.UUID
    result: str
    processing_status: str
    expected_amount: int
    actual_amount: int
    difference_amount: int
    discrepancy_reason: Optional[str] = None
    payment_id: Optional[uuid.UUID] = None
    invoice_id: Optional[uuid.UUID] = None
    reconciliation_time: UtcDatetime
    resolution_action: Optional[str] = None
    non_revenue_reason: Optional[str] = None
    resolution_note: Optional[str] = None
    expense_id: Optional[uuid.UUID] = None
    processed_by: Optional[uuid.UUID] = None
    processed_at: Optional[UtcDatetime] = None


class BankTransactionOut(BaseModel):
    id: uuid.UUID
    account_id: uuid.UUID
    transaction_time: UtcDatetime
    imported_at: UtcDatetime
    amount: int
    transaction_type: str
    description: Optional[str] = None
    balance_after_txn: Optional[int] = None
    data_source: str
    import_batch_id: Optional[uuid.UUID] = None
    reconciliation: Optional[ReconciliationOut] = None  # null for money-out lines


class BankTransactionPage(BaseModel):
    items: list[BankTransactionOut]
    next_cursor: Optional[str] = None


class PaymentBrief(BaseModel):
    id: uuid.UUID
    invoice_id: uuid.UUID
    invoice_code: str
    invoice_status: str
    payment_amount: int
    status: str
    confirmation_source: Optional[str] = None
    transfer_code: Optional[str] = None
    created_at: UtcDatetime
    confirmed_at: Optional[UtcDatetime] = None


class ReconciliationDetail(BankTransactionOut):
    payment: Optional[PaymentBrief] = None
    suggestions: list[PaymentBrief] = []  # same amount, nearest in time; never matched automatically
    allowed_actions: list[str] = []


class UnverifiedPayment(BaseModel):
    payment_id: uuid.UUID
    invoice_id: uuid.UUID
    invoice_code: str
    account_id: uuid.UUID
    account_name: str
    payment_amount: int
    transfer_code: Optional[str] = None
    confirmed_at: UtcDatetime
    confirmed_by: Optional[uuid.UUID] = None
    confirmed_by_name: Optional[str] = None
    hours_waiting: int


class UnverifiedPaymentPage(BaseModel):
    items: list[UnverifiedPayment]
    next_cursor: Optional[str] = None
    total: int
    total_amount: int


class ResultCount(BaseModel):
    result: str
    processing_status: str
    count: int
    amount: int  # sum of the bank amounts


class AccountBalanceCheck(BaseModel):
    account_id: uuid.UUID
    account_name: str
    book_balance: int
    statement_balance: Optional[int] = None  # balance printed on the latest imported statement line
    statement_time: Optional[UtcDatetime] = None
    difference: Optional[int] = None  # statement - book
    last_imported_at: Optional[UtcDatetime] = None


class Dashboard(BaseModel):
    counts: list[ResultCount]
    pending_count: int
    pending_amount: int  # money on statements still waiting for a decision
    unverified_payment_count: int
    accounts: list[AccountBalanceCheck]


# ---------------------------------------------------------------------------- period bridge (plan M10+M11 6.3)
class BridgeStatement(BaseModel):
    """Money-in lines of the period by how they were explained. Sum of applied + other_income + non_revenue + refunds
    + unresolved_amount == credit_amount (every credit line has exactly one outcome)."""
    credit_count: int = 0
    credit_amount: int = 0
    debit_amount: int = 0  # money out: stored for reference only (BR-REC-04)
    applied_to_invoices: int = 0  # MATCHED, MANUAL_CONFIRMED, OVERPAID: the part that settled a transfer payment
    other_income: int = 0  # RECORD_OTHER_INCOME: posted as an M9 other-income voucher
    non_revenue: int = 0  # CLASSIFY_NON_REVENUE
    non_revenue_by_reason: dict[str, int] = {}
    refunds: int = 0  # REFUND_CUSTOMER: paid back outside the books
    unresolved_count: int = 0
    unresolved_amount: int = 0


class BridgeTransfers(BaseModel):
    """Confirmed transfer payments of invoices completed in the period: proven by a statement line or not yet."""
    seen_count: int = 0
    seen_amount: int = 0
    unseen_count: int = 0  # confirmed by hand, no bank line yet (the overdue ones are in `unverified-payments`)
    unseen_amount: int = 0


class BridgeCoverage(BaseModel):
    days_in_period: int  # Vietnam days from the first day of the period to its last day or today
    days_with_lines: int
    missing_days: list[date]  # first 31 days without any bank line; a hint, never a block
    last_imported_at: Optional[UtcDatetime] = None


class AccountBridge(BaseModel):
    account_id: uuid.UUID
    account_name: str
    statement: BridgeStatement
    transfers: BridgeTransfers
    coverage: BridgeCoverage


class ReviewFigure(BaseModel):
    count: int
    amount: int


class PeriodBridge(BaseModel):
    period: str  # `2026` or `2026-Q3`
    date_from: date
    date_to: date
    accounts: list[AccountBridge]
    statement: BridgeStatement  # totals over the bank accounts
    transfers: BridgeTransfers
    declared_revenue: int  # M11 net revenue of the period (invoices minus returns plus classified other income)
    unclassified_other_income: ReviewFigure  # other-income vouchers whose category has no tax group (not declared)
    unverified_manual_payments: ReviewFigure  # confirmed by hand in the period, past the grace time, still unproven
