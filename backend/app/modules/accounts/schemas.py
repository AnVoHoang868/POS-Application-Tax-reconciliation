from __future__ import annotations

import uuid
from datetime import datetime
from decimal import Decimal
from typing import List, Optional

from pydantic import BaseModel, ConfigDict, Field

from app.db.enum import AccountType


class AccountCreateRequest(BaseModel):
    name: str = Field(..., min_length=1, max_length=255)
    account_type: AccountType = AccountType.CASH
    opening_balance: int = Field(default=0, ge=0)
    is_default: bool = False
    allow_negative: bool = False
    fee_rate: Decimal = Field(default=Decimal("0"), ge=0, le=1)
    bank_code: Optional[str] = Field(default=None, max_length=20)
    bank_name: Optional[str] = Field(default=None, max_length=100)
    account_number: Optional[str] = Field(default=None, max_length=100)
    account_holder: Optional[str] = Field(default=None, max_length=255)
    branch: Optional[str] = Field(default=None, max_length=255)


class AccountUpdateRequest(BaseModel):
    name: Optional[str] = Field(default=None, min_length=1, max_length=255)
    bank_code: Optional[str] = Field(default=None, max_length=20)
    bank_name: Optional[str] = Field(default=None, max_length=100)
    account_number: Optional[str] = Field(default=None, max_length=100)
    account_holder: Optional[str] = Field(default=None, max_length=255)
    branch: Optional[str] = Field(default=None, max_length=255)
    is_default: Optional[bool] = None
    allow_negative: Optional[bool] = None
    fee_rate: Optional[Decimal] = Field(default=None, ge=0, le=1)
    status: Optional[str] = Field(default=None, pattern="^(ACTIVE|INACTIVE)$")


class AccountAdjustRequest(BaseModel):
    id: uuid.UUID
    actual_balance: int = Field(..., ge=0)
    reason: str = Field(..., min_length=3, max_length=500)


class AccountTransferRequest(BaseModel):
    id: uuid.UUID
    from_account_id: uuid.UUID
    to_account_id: uuid.UUID
    amount: int = Field(..., gt=0)
    note: Optional[str] = Field(default=None, max_length=500)


class AccountResponse(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: uuid.UUID
    store_id: uuid.UUID
    name: str
    account_type: str
    bank_code: Optional[str] = None
    bank_name: Optional[str] = None
    account_number: Optional[str] = None
    account_holder: Optional[str] = None
    branch: Optional[str] = None
    opening_balance: int
    current_balance: int
    allow_negative: bool
    is_default: bool
    fee_rate: Decimal
    currency: str
    status: str
    created_at: datetime
    updated_at: Optional[datetime] = None
    closed_at: Optional[datetime] = None


class AccountSummaryResponse(BaseModel):
    total_balance: int
    cash_balance: int
    bank_balance: int
    e_wallet_balance: int
    total_accounts: int
    accounts: List[AccountResponse] = []


class TransactionResponse(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: uuid.UUID
    account_id: uuid.UUID
    txn_type: str
    signed_amount: int
    balance_after: int
    ref_type: Optional[str] = None
    ref_id: Optional[uuid.UUID] = None
    note: Optional[str] = None
    created_by: Optional[uuid.UUID] = None
    occurred_at: datetime


class TransferResponse(BaseModel):
    id: uuid.UUID
    transactions: List[TransactionResponse]  # [TRANSFER_OUT, TRANSFER_IN]
