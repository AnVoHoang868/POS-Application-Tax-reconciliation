from uuid import UUID
from datetime import datetime
from typing import Optional, Any
from pydantic import BaseModel, ConfigDict, Field


class BankTransactionResponse(BaseModel):
    id: UUID
    bank_ref: str
    gateway: str
    account_number: str
    amount: int
    description: str
    transaction_time: datetime
    status: str
    raw_payload: dict[str, Any]
    created_at: datetime

    model_config = ConfigDict(from_attributes=True)


class SettlementLedgerResponse(BaseModel):
    id: UUID
    order_id: UUID
    gross_revenue: int
    platform_fee: int
    tax_withheld_vat: int
    tax_withheld_pit: int
    actual_received: int
    discrepancy_amount: int
    is_reconciled: bool
    reconciled_at: Optional[datetime] = None

    model_config = ConfigDict(from_attributes=True)


class ReconciliationExceptionResponse(BaseModel):
    id: UUID
    bank_transaction_id: UUID
    order_id: Optional[UUID] = None
    exception_type: str
    expected_amount: int
    actual_amount: int
    amount_difference: int
    status: str
    note: Optional[str] = None
    created_at: datetime

    model_config = ConfigDict(from_attributes=True)


class ExceptionResolveRequest(BaseModel):
    status: str = Field(..., pattern="^(RESOLVED|IGNORED)$")
    note: str = Field(..., min_length=1, max_length=500)
