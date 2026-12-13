"""Schema M9 Thu chi và sổ quỹ (ADR-M9-0001 mục 6). JSON snake_case; tiền là số nguyên; giờ trả về là UTC (...Z)."""
from __future__ import annotations

import re
import uuid
from datetime import date, datetime, timezone
from typing import Annotated, Any, Optional

from pydantic import (
    AfterValidator, AwareDatetime, BaseModel, ConfigDict, Field, PlainSerializer, StrictBool, StrictInt,
    field_validator, model_validator,
)

from app.core.serializers import UtcDatetime
from app.core.text import clean_text
from app.db.enum import DocumentType, ExpenseCategoryStatus, ExpenseType, PitExpenseGroup
from app.modules.expenses.tax_document import check_document_fields


def normalize_text(value: Optional[str], *, allow_newline: bool = False) -> Optional[str]:
    """NFC, cắt khoảng trắng, rỗng -> None; từ chối ký tự điều khiển / bidi (SEC-M9-04). Dùng chung cho lưu và băm."""
    return clean_text(value, allow_newline=allow_newline)




def _required_name(value: str) -> str:
    out = normalize_text(value)
    if out is None or len(out) > 255:
        raise ValueError("name must be 1..255 characters")
    return out


def _optional_text(max_len: int, allow_newline: bool = False):
    def check(value: Optional[str]) -> Optional[str]:
        out = normalize_text(value, allow_newline=allow_newline)
        if out is not None and len(out) > max_len:
            raise ValueError(f"max {max_len} characters")
        return out
    return check


def _reason(value: str) -> str:
    out = normalize_text(value)
    if out is None or len(out) > 500:
        raise ValueError("reason must be 1..500 characters")
    return out


_ISO_START = re.compile(r"^\d{4}-\d{2}-\d{2}[Tt ]\d{2}:\d{2}")
CategoryName = Annotated[str, AfterValidator(_required_name)]
Recipient = Annotated[Optional[str], AfterValidator(_optional_text(255))]
Description = Annotated[Optional[str], AfterValidator(_optional_text(1000, allow_newline=True))]
Reason = Annotated[str, AfterValidator(_reason)]
DocumentRef = Annotated[Optional[str], AfterValidator(_optional_text(100))]


# ==========================================
# REQUEST
# ==========================================
# Tax group (`tax_categories.id`, e.g. DISTRIBUTION_GOODS) of an OTHER_INCOME category: its vouchers are declared as
# revenue of that group (M11). Not allowed on EXPENSE categories.
TaxCategoryCode = Annotated[str, Field(min_length=1, max_length=50, pattern=r"^[A-Z0-9_]+$")]


class CategoryCreateRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    name: CategoryName
    type: ExpenseType
    is_tax_deductible: StrictBool
    tax_category_code: Optional[TaxCategoryCode] = None

    @model_validator(mode="after")
    def tax_group_only_for_other_income(self):
        if self.tax_category_code is not None and self.type != ExpenseType.OTHER_INCOME:
            raise ValueError("tax_category_code is only for OTHER_INCOME categories")
        return self


class CategoryUpdateRequest(BaseModel):
    """PATCH: ít nhất một trong name, is_tax_deductible, status, tax_category_code. `type` bị từ chối (extra=forbid)."""
    model_config = ConfigDict(extra="forbid")

    name: Optional[CategoryName] = None
    is_tax_deductible: Optional[StrictBool] = None
    status: Optional[ExpenseCategoryStatus] = None
    tax_category_code: Optional[TaxCategoryCode] = None

    @model_validator(mode="after")
    def at_least_one(self):
        provided = {k for k in self.model_fields_set if getattr(self, k) is not None}
        if not provided or self.model_fields_set - provided:
            raise ValueError("send at least one non-null field of name, is_tax_deductible, status, tax_category_code")
        return self


class ExpenseCreateRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    id: uuid.UUID
    category_id: uuid.UUID
    account_id: uuid.UUID
    # StrictInt: chuỗi, số thực (kể cả 1500000.0), null, boolean bị từ chối. Miền 1..MAX do service kiểm
    # để trả EXPENSE_AMOUNT_INVALID (không ném AppError trong validator Pydantic).
    amount: StrictInt
    expense_time: Optional[AwareDatetime] = None
    recipient_name: Recipient = None
    description: Description = None
    document_type: DocumentType = DocumentType.NONE  # M11: mặc định NONE giữ nguyên request_hash cũ
    document_ref: DocumentRef = None
    pit_expense_group: PitExpenseGroup = PitExpenseGroup.NONE

    @model_validator(mode="after")
    def _document_rules(self):
        check_document_fields(self.document_type, self.document_ref)
        return self

    @field_validator("expense_time", mode="before")
    @classmethod
    def _iso_string_only(cls, value):
        """Chỉ nhận chuỗi ISO-8601 (M9-OBS-01): số nguyên / số thực / boolean / chuỗi toàn số không bị hiểu là epoch."""
        if value is None:
            return value
        if not isinstance(value, str) or not _ISO_START.match(value):
            raise ValueError("expense_time must be an ISO-8601 datetime string with a time zone")
        return value


class ExpenseTaxDocumentRequest(BaseModel):
    """PUT /tax/expenses/{id}/document: thay toàn bộ ba trường chứng từ (phiếu không sửa được ở trường khác)."""
    model_config = ConfigDict(extra="forbid")

    document_type: DocumentType
    document_ref: DocumentRef = None
    pit_expense_group: PitExpenseGroup

    @model_validator(mode="after")
    def _document_rules(self):
        check_document_fields(self.document_type, self.document_ref)
        return self


class ExpenseVoidRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    reason: Reason


# ==========================================
# RESPONSE
# ==========================================
class CategoryOut(BaseModel):
    id: uuid.UUID
    name: str
    type: str
    is_tax_deductible: StrictBool
    status: str
    tax_category_code: Optional[str] = None  # OTHER_INCOME only: tax group its vouchers are declared under (M11)
    created_at: UtcDatetime


class CategoryRef(BaseModel):
    id: uuid.UUID
    name: str
    is_tax_deductible: bool  # cờ HIỆN HÀNH của danh mục (cờ của phiếu nằm ở ExpenseItem.is_tax_deductible)


class AccountRef(BaseModel):
    id: uuid.UUID
    name: str
    account_type: str


class UserRef(BaseModel):
    id: uuid.UUID
    full_name: str


class LedgerEntryOut(BaseModel):
    """Không có balance_after (ADR D-10)."""
    id: uuid.UUID
    txn_type: str
    signed_amount: int
    ref_type: Optional[str] = None
    occurred_at: UtcDatetime


class ExpenseItem(BaseModel):
    id: uuid.UUID
    expense_code: str
    type: str
    status: str
    category: CategoryRef
    account: AccountRef
    is_tax_deductible: bool  # cờ tại thời điểm lập phiếu (D-14)
    amount: int
    expense_time: UtcDatetime
    recipient_name: Optional[str] = None
    created_by: UserRef
    created_at: UtcDatetime
    voided_at: Optional[UtcDatetime] = None
    voided_by: Optional[UserRef] = None
    void_reason: Optional[str] = None
    document_type: DocumentType = DocumentType.NONE
    document_ref: Optional[str] = None
    pit_expense_group: PitExpenseGroup = PitExpenseGroup.NONE


class ExpenseDetail(ExpenseItem):
    description: Optional[str] = None
    ledger_entries: list[LedgerEntryOut] = []


class ExpenseSummary(BaseModel):
    total_expense: int
    total_other_income: int
    count: int


class ExpensePage(BaseModel):
    items: list[ExpenseItem]
    summary: ExpenseSummary
    next_cursor: Optional[str] = None
    total: int


class CategoryPage(BaseModel):
    items: list[CategoryOut]
    next_cursor: Optional[str] = None
    total: int


class BreakdownOut(BaseModel):
    txn_type: str
    total_in: int
    total_out: int
    count: int


class ReportEntry(BaseModel):
    id: uuid.UUID
    account_id: uuid.UUID
    account_name: str
    txn_type: str
    signed_amount: int
    balance_after: int  # số dư của tài khoản của dòng đó
    ref_type: Optional[str] = None
    ref_id: Optional[uuid.UUID] = None
    expense_code: Optional[str] = None
    note: Optional[str] = None
    created_by: Optional[uuid.UUID] = None
    occurred_at: UtcDatetime


class CashbookReport(BaseModel):
    account_id: Optional[uuid.UUID] = None
    from_: date = Field(serialization_alias="from")
    to: date
    as_of: UtcDatetime
    opening_balance: int
    total_in: int
    total_out: int
    closing_balance: int
    breakdown: list[BreakdownOut]
    items: list[ReportEntry]
    next_cursor: Optional[str] = None
    total: int

    model_config = ConfigDict(populate_by_name=True)


