"""Schema M6 (m6-spec mục 6.5). Allow-list: chỉ các trường dưới đây được trả ra (BR-M6-17).

Không bao giờ có: giá nhập, giá vốn, tồn kho, thanh toán, số dư, điểm, email, địa chỉ, created_by, giá bán dòng.
`status`, `match_type`, `line_type` có miền giá trị trong OpenAPI nhưng JSON vẫn là chuỗi.
"""
from __future__ import annotations

import uuid
from decimal import Decimal
from typing import Annotated, Literal, Optional

from pydantic import BaseModel, PlainSerializer

from app.core.serializers import UtcDatetime
from app.modules.warranty.rules import MatchType, WarrantyStatus


def _decimal3(value: Decimal) -> str:
    return f"{value:.3f}"


Decimal3 = Annotated[Decimal, PlainSerializer(_decimal3, return_type=str, when_used="json")]


class CustomerRef(BaseModel):
    """`phone` là null khi khách đã xóa mềm (SEC-M6-02); `is_deleted` cho giao diện biết lý do."""
    id: uuid.UUID
    name: str
    phone: Optional[str] = None
    is_deleted: bool


class WarrantyItem(BaseModel):
    invoice_detail_id: uuid.UUID
    invoice_id: uuid.UUID
    invoice_code: str
    sold_at: UtcDatetime
    product_id: uuid.UUID
    product_name: str
    sku: Optional[str] = None
    serial: str
    line_type: Literal["NORMAL", "COMBO_CHILD"]
    combo_parent_product_name: Optional[str] = None
    quantity: Decimal3
    returned_quantity: Decimal3
    warranty_days: int
    warranty_start_date: Optional[UtcDatetime] = None
    warranty_end_date: Optional[UtcDatetime] = None
    status: WarrantyStatus
    days_remaining: Optional[int] = None
    customer: Optional[CustomerRef] = None


class WarrantySearchItem(WarrantyItem):
    match_type: MatchType


class WarrantyPage(BaseModel):
    items: list[WarrantyItem]
    next_cursor: Optional[str] = None
    total: int


class WarrantySearchPage(BaseModel):
    items: list[WarrantySearchItem]
    next_cursor: Optional[str] = None
    total: int
