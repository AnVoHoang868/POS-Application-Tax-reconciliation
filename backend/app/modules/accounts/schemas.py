from __future__ import annotations

import uuid
from datetime import datetime
from decimal import Decimal
from typing import Annotated, List, Optional

from pydantic import AfterValidator, BaseModel, ConfigDict, Field, StrictBool, StrictInt

from app.core.limits import MAX_MONEY_VND
from app.core.text import clean_text
from app.db.enum import AccountType


def _text(max_len: int, min_len: int = 1, allow_newline: bool = False):
    def check(value: str) -> str:
        out = clean_text(value, allow_newline=allow_newline)
        if out is None or not (min_len <= len(out) <= max_len):
            raise ValueError(f"must be {min_len}..{max_len} characters")
        return out
    return check


def _opt_text(max_len: int, allow_newline: bool = False):
    def check(value: Optional[str]) -> Optional[str]:
        out = clean_text(value, allow_newline=allow_newline)
        if out is not None and len(out) > max_len:
            raise ValueError(f"max {max_len} characters")
        return out
    return check


# Tiền VNĐ: số nguyên JSON strict (từ chối chuỗi, số thực, boolean), trong miền cột bigint an toàn (SEC-M9-03)
NonNegativeMoney = Annotated[StrictInt, Field(ge=0, le=MAX_MONEY_VND)]
PositiveMoney = Annotated[StrictInt, Field(ge=1, le=MAX_MONEY_VND)]
Name = Annotated[str, AfterValidator(_text(255))]
Short = Annotated[Optional[str], AfterValidator(_opt_text(255))]


class AccountCreateRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    name: Name
    account_type: AccountType = AccountType.CASH
    opening_balance: NonNegativeMoney = 0
    is_default: StrictBool = False
    allow_negative: StrictBool = False
    fee_rate: Decimal = Field(default=Decimal("0"), ge=0, le=1)
    bank_code: Optional[str] = Field(default=None, max_length=20)
    bank_name: Optional[str] = Field(default=None, max_length=100)
    account_number: Optional[str] = Field(default=None, max_length=100)
    account_holder: Short = None
    branch: Short = None


class AccountUpdateRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    name: Optional[Name] = None
    bank_code: Optional[str] = Field(default=None, max_length=20)
    bank_name: Optional[str] = Field(default=None, max_length=100)
    account_number: Optional[str] = Field(default=None, max_length=100)
    account_holder: Short = None
    branch: Short = None
    is_default: Optional[StrictBool] = None
    allow_negative: Optional[StrictBool] = None
    fee_rate: Optional[Decimal] = Field(default=None, ge=0, le=1)
    status: Optional[str] = Field(default=None, pattern="^(ACTIVE|INACTIVE)$")


class AccountAdjustRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    id: uuid.UUID
    actual_balance: NonNegativeMoney
    reason: Annotated[str, AfterValidator(_text(500, min_len=3))]


class AccountTransferRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    id: uuid.UUID
    from_account_id: uuid.UUID
    to_account_id: uuid.UUID
    amount: PositiveMoney
    note: Annotated[Optional[str], AfterValidator(_opt_text(500, allow_newline=True))] = None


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


class AccountOption(BaseModel):
    """Account picker entry without any balance (ADR-M9-0001 D-09)."""
    model_config = ConfigDict(from_attributes=True)

    id: uuid.UUID
    name: str
    account_type: str
    bank_name: Optional[str] = None
    is_default: bool
    status: str
