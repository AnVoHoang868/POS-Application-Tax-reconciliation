"""Schema của M5 (bán hàng & thanh toán). JSON dùng snake_case (D18)."""
from __future__ import annotations

import uuid
from datetime import datetime
from decimal import Decimal
from typing import Annotated, Optional

from pydantic import AfterValidator, BaseModel, ConfigDict, Field, field_validator, model_validator

from app.core.limits import MAX_MONEY_VND, MAX_QUANTITY, MAX_UNIT_PRICE_VND
from app.db.enum import PaymentMethod
from app.modules.pos.pricing import QUANTITY_SCALE


def _require_uuid7(value: uuid.UUID) -> uuid.UUID:
    if value.version != 7:
        raise ValueError("id phải là UUIDv7")
    return value


def _strip_required(value: str) -> str:
    cleaned = value.strip()
    if not cleaned:
        raise ValueError("Không được để trống.")
    return cleaned


Uuid7 = Annotated[uuid.UUID, AfterValidator(_require_uuid7)]
RequiredText = Annotated[str, Field(min_length=1, max_length=500), AfterValidator(_strip_required)]


# ==========================================
# REQUEST
# ==========================================
class ManualDiscountInput(BaseModel):
    model_config = ConfigDict(extra="forbid")

    amount: int = Field(..., ge=1, le=MAX_MONEY_VND, description="Số tiền giảm thủ công (VNĐ)")
    reason: RequiredText


class BuyerInput(BaseModel):
    """Buyer of the e-invoice. A company needs a tax code (10 digits, or 13 digits for a branch)."""
    model_config = ConfigDict(extra="forbid")

    type: str = Field("company", pattern="^(personal|company)$")
    name: RequiredText
    tax_code: Optional[str] = Field(None, max_length=20)
    address: Optional[str] = Field(None, max_length=500)
    email: Optional[str] = Field(None, max_length=255)

    @field_validator("tax_code", "address", "email")
    @classmethod
    def blank_to_none(cls, value: Optional[str]) -> Optional[str]:
        return (value.strip() or None) if value is not None else None

    @field_validator("tax_code")
    @classmethod
    def check_tax_code(cls, value: Optional[str]) -> Optional[str]:
        if value is None:
            return None
        digits = value.replace("-", "")
        if not digits.isdigit() or len(digits) not in (10, 13):
            raise ValueError("Mã số thuế phải gồm 10 hoặc 13 chữ số.")
        return digits

    @field_validator("email")
    @classmethod
    def check_email(cls, value: Optional[str]) -> Optional[str]:
        if value is not None and ("@" not in value or " " in value):
            raise ValueError("Email không hợp lệ.")
        return value

    @model_validator(mode="after")
    def company_needs_tax_code(self) -> "BuyerInput":
        if self.type == "company" and self.tax_code is None:
            raise ValueError("Hóa đơn cho công ty cần mã số thuế.")
        return self


class PriceOverrideInput(BaseModel):
    model_config = ConfigDict(extra="forbid")

    price: int = Field(..., ge=0, le=MAX_UNIT_PRICE_VND, description="Đơn giá bán mới (VNĐ)")
    reason: RequiredText


class CheckoutItem(BaseModel):
    model_config = ConfigDict(extra="forbid")

    product_id: uuid.UUID
    quantity: Decimal = Field(
        ..., gt=0, le=MAX_QUANTITY, max_digits=18, decimal_places=3, description='Số lượng, ví dụ "1.000"'
    )
    serial: Optional[str] = Field(None, max_length=100, description="Serial/IMEI (bắt buộc với hàng có bảo hành)")
    price_override: Optional[PriceOverrideInput] = None

    @field_validator("quantity")
    @classmethod
    def normalize_quantity(cls, value: Decimal) -> Decimal:
        return value.quantize(QUANTITY_SCALE)

    @field_validator("serial")
    @classmethod
    def strip_serial(cls, value: Optional[str]) -> Optional[str]:
        return (value.strip() or None) if value is not None else None


class PaymentInput(BaseModel):
    """Một khoản thanh toán. `id` do máy khách sinh để chống tạo trùng."""
    model_config = ConfigDict(extra="forbid")

    id: Uuid7
    method: PaymentMethod
    account_id: uuid.UUID
    amount: int = Field(..., ge=1, le=MAX_MONEY_VND, description="Số tiền tính vào hóa đơn (VNĐ)")
    tendered_amount: Optional[int] = Field(
        None, ge=0, le=MAX_MONEY_VND, description="Tiền mặt khách đưa (chỉ với CASH)"
    )

    @model_validator(mode="after")
    def check_tendered(self) -> "PaymentInput":
        if self.tendered_amount is None:
            return self
        if self.method != PaymentMethod.CASH:
            raise ValueError("tendered_amount chỉ dùng cho tiền mặt.")
        if self.tendered_amount < self.amount:
            raise ValueError("Tiền khách đưa không được nhỏ hơn số tiền thanh toán.")
        return self


class CheckoutRequest(BaseModel):
    """
    Chốt đơn. `id` (UUIDv7, do máy khách sinh) là mã hóa đơn để chống tạo trùng:
    gửi lại cùng `id` và cùng nội dung → trả hóa đơn cũ (HTTP 200); khác nội dung → 409 DUPLICATE_REQUEST.
    """
    model_config = ConfigDict(extra="forbid")

    id: Uuid7
    device_id: Optional[str] = Field(None, max_length=100)
    customer_id: Optional[uuid.UUID] = None
    voucher_code: Optional[str] = Field(None, max_length=100)
    manual_discount: Optional[ManualDiscountInput] = None
    loyalty_points_to_redeem: int = Field(0, ge=0, le=2_000_000_000)
    items: list[CheckoutItem] = Field(..., min_length=1, max_length=200)
    payments: list[PaymentInput] = Field(default_factory=list, max_length=10)
    note: Optional[str] = Field(None, max_length=1000)
    buyer: Optional[BuyerInput] = None

    @field_validator("voucher_code")
    @classmethod
    def strip_voucher_code(cls, value: Optional[str]) -> Optional[str]:
        return (value.strip() or None) if value is not None else None

    @model_validator(mode="after")
    def check_payment_ids(self) -> "CheckoutRequest":
        if len({p.id for p in self.payments}) != len(self.payments):
            raise ValueError("Mã khoản thanh toán bị trùng trong cùng hóa đơn.")
        return self


class ConfirmPaymentRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    note: Optional[str] = Field(None, max_length=500)


class CancelPendingRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    reason: RequiredText


# ==========================================
# RESPONSE
# ==========================================
class PaymentResponse(BaseModel):
    id: uuid.UUID
    method: str
    account_id: uuid.UUID
    account_name: str
    payment_amount: int
    tendered_amount: Optional[int] = None
    change_amount: Optional[int] = None
    payment_fee: int
    status: str
    confirmation_source: Optional[str] = None
    confirmed_at: Optional[datetime] = None
    confirmed_by: Optional[uuid.UUID] = None
    expires_at: Optional[datetime] = None
    transfer_code: Optional[str] = None
    # M10: tiền ngân hàng báo về vượt số cần thu của khoản này (0: không thừa); cách chủ cửa hàng đã xử lý phần thừa
    overpaid_amount: int = 0
    overpaid_resolution: Optional[str] = None
    # Chỉ có với khoản chuyển khoản đang chờ
    qr_payload: Optional[str] = None
    bank_code: Optional[str] = None
    account_number: Optional[str] = None
    account_holder: Optional[str] = None
    transfer_content: Optional[str] = None


class InvoiceLineResponse(BaseModel):
    id: uuid.UUID
    line_no: int
    line_type: str
    parent_id: Optional[uuid.UUID] = None
    product_id: uuid.UUID
    product_name: str
    sku: str
    unit: Optional[str] = None
    batch_id: Optional[uuid.UUID] = None
    quantity: Decimal
    list_price: int
    selling_price: int
    price_override_reason: Optional[str] = None
    discount_amount: int
    amount: int
    serial: Optional[str] = None
    warranty_days: int
    warranty_start_date: Optional[datetime] = None
    warranty_end_date: Optional[datetime] = None
    returned_quantity: Decimal


class InvoiceSummaryResponse(BaseModel):
    id: uuid.UUID
    invoice_code: str
    status: str
    return_status: str
    created_by: uuid.UUID
    created_by_name: Optional[str] = None
    customer_id: Optional[uuid.UUID] = None
    customer_name: Optional[str] = None
    total_amount: int
    discount_amount: int
    payment_amount: int
    paid_amount: int
    created_time: datetime
    completed_at: Optional[datetime] = None
    pending_expires_at: Optional[datetime] = None
    # M10: khách chuyển khoản thừa. Trạng thái null khi không thừa; UNHANDLED khi chủ cửa hàng chưa xử lý; RESOLVED
    overpaid_amount: int = 0
    overpaid_status: Optional[str] = None


class InvoiceResponse(InvoiceSummaryResponse):
    device_id: Optional[str] = None
    voucher_id: Optional[uuid.UUID] = None
    voucher_code: Optional[str] = None
    voucher_discount_amount: int
    manual_discount_amount: int
    loyalty_discount_amount: int
    manual_discount_reason: Optional[str] = None
    remaining_amount: int
    loyalty_points_earned: int
    loyalty_points_redeemed: int
    cancelled_at: Optional[datetime] = None
    cancelled_by: Optional[uuid.UUID] = None
    cancel_reason: Optional[str] = None
    buyer: Optional[BuyerInput] = None
    note: Optional[str] = None
    lines: list[InvoiceLineResponse]
    payments: list[PaymentResponse]


class StockLevelResponse(BaseModel):
    product_id: uuid.UUID
    sellable_quantity: Optional[Decimal] = None  # null: không giới hạn tồn (dịch vụ, combo chỉ gồm dịch vụ)


class PaymentOptionResponse(BaseModel):
    """Tài khoản nhận tiền cho STAFF: tên và loại, không có số dư."""
    id: uuid.UUID
    name: str
    account_type: str
    bank_name: Optional[str] = None
    supports_qr: bool
    methods: list[str]


class ReceiptStore(BaseModel):
    name: str
    phone: Optional[str] = None
    address: Optional[str] = None
    tax_code: Optional[str] = None


class ReceiptLine(BaseModel):
    line_no: int
    line_type: str
    product_name: str
    sku: str
    unit: Optional[str] = None
    quantity: Decimal
    selling_price: int
    discount_amount: int
    amount: int
    serial: Optional[str] = None
    warranty_end_date: Optional[datetime] = None


class ReceiptPayment(BaseModel):
    method: str
    account_name: str
    amount: int
    tendered_amount: Optional[int] = None
    change_amount: Optional[int] = None
    status: str


class ReceiptResponse(BaseModel):
    """Dữ liệu biên lai có cấu trúc; ứng dụng tự vẽ thành ảnh/PDF (M5-R13)."""
    store: ReceiptStore
    invoice_code: str
    status: str
    created_time: datetime
    completed_at: Optional[datetime] = None
    cashier_name: Optional[str] = None
    customer_name: Optional[str] = None
    lines: list[ReceiptLine]
    total_amount: int
    voucher_discount_amount: int
    manual_discount_amount: int
    loyalty_discount_amount: int
    discount_amount: int
    payment_amount: int
    paid_amount: int
    payments: list[ReceiptPayment]
    footer: Optional[str] = None
