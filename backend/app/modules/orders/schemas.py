from uuid import UUID
from datetime import datetime
from decimal import Decimal
from typing import List, Optional
from pydantic import BaseModel, ConfigDict, Field


class OrderItemCreate(BaseModel):
    product_id: UUID
    quantity: int = Field(1, ge=1)


class OrderCreate(BaseModel):
    source_platform: str = Field("POS", description="POS, SHOPEE, TIKTOK, LAZADA")
    discount_amount: int = Field(0, ge=0)
    items: List[OrderItemCreate]


class OrderItemResponse(BaseModel):
    id: UUID
    product_id: UUID
    quantity: int
    unit_price: int
    tax_category_id: str
    vat_rate_snapshot: Decimal
    pit_rate_snapshot: Decimal

    model_config = ConfigDict(from_attributes=True)


class OrderResponse(BaseModel):
    id: UUID
    order_code: str
    source_platform: str
    status: str
    gross_amount: int
    discount_amount: int
    net_payable: int
    created_at: datetime
    completed_at: Optional[datetime] = None
    items: List[OrderItemResponse] = []

    model_config = ConfigDict(from_attributes=True)


class VietQRResponse(BaseModel):
    order_id: UUID
    order_code: str
    amount: int
    bank_code: str
    account_number: str
    account_name: str
    transfer_content: str
    qr_url: str
