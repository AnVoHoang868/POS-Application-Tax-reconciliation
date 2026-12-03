"""Response schemas of the management reports (M11 `/reports/*`). snake_case, money as whole VND integers."""
from __future__ import annotations

import uuid
from datetime import date
from decimal import Decimal
from typing import Annotated, List, Literal, Optional

from pydantic import BaseModel, Field, PlainSerializer


def _qty3(value: Decimal) -> str:
    return f"{Decimal(value).quantize(Decimal('0.001'))}"


# Quantities follow the rest of the API: numeric(18,3) serialised as a 3-decimal string ("12.000")
Quantity = Annotated[Decimal, PlainSerializer(_qty3, return_type=str, when_used="json")]

GroupBy = Literal["day", "week", "month"]
TopBy = Literal["quantity", "revenue", "profit"]


class PrevPeriod(BaseModel):
    revenue_net: int
    gross_profit: int


class Overview(BaseModel):
    from_: date = Field(serialization_alias="from")
    to: date
    revenue_net: int = Field(description="Doanh thu thuần = bán hàng sau giảm - tiền hoàn trả")
    gross_profit: int
    expense_total: int = Field(description="Chi phí vận hành (phiếu chi loại EXPENSE chưa hủy) trong kỳ")
    net_received: int = Field(description="Dòng tiền thực nhận = thanh toán xác nhận - phí - tiền đã hoàn")
    order_count: int
    cash_received: int
    transfer_received: int
    inventory_value: int
    low_stock_count: int
    near_expiry_count: int
    pending_invoice_count: int
    supplier_debt_overdue_count: int
    supplier_debt_total: int
    prev_period: PrevPeriod
    unmatched_reconciliation_count: int
    failed_einvoice_count: int

    model_config = {"populate_by_name": True}


class RevenuePoint(BaseModel):
    bucket_start: date
    bucket_end: date
    label: str
    revenue: int
    order_count: int
    refund_amount: int
    net_revenue: int


class RevenueReport(BaseModel):
    from_: date = Field(serialization_alias="from")
    to: date
    group_by: GroupBy
    total_revenue: int = Field(description="Tổng doanh thu bán hàng (chưa trừ hoàn trả)")
    total_orders: int
    total_refund_amount: int
    total_net_revenue: int
    points: List[RevenuePoint]

    model_config = {"populate_by_name": True}


class TopProductItem(BaseModel):
    product_id: uuid.UUID
    name: str
    sku: Optional[str] = None
    quantity: Quantity
    revenue: int
    profit: Optional[int] = Field(None, description="Chỉ có khi người gọi được xem giá vốn")


class TopProducts(BaseModel):
    items: List[TopProductItem]


class ProfitLoss(BaseModel):
    from_: date = Field(serialization_alias="from")
    to: date
    sales_amount: int
    refund_amount: int
    net_revenue: int
    cost_of_goods: int
    gross_profit: int
    operating_expense: int
    payment_fees: int
    shrinkage: int = Field(description="Hao hụt: hàng WRITE_OFF và thiếu hụt kiểm kê tính theo giá vốn [CẦN DUYỆT]")
    net_profit: int

    model_config = {"populate_by_name": True}


class CashflowDay(BaseModel):
    date: date
    cash: int
    transfer: int
    fees: int
    refunded: int
    net: int


class Cashflow(BaseModel):
    from_: date = Field(serialization_alias="from")
    to: date
    total_received: int
    total_cash: int
    total_transfer: int
    total_fees: int
    total_refunded: int
    net: int
    by_day: List[CashflowDay]

    model_config = {"populate_by_name": True}


class InventoryItem(BaseModel):
    product_id: uuid.UUID
    name: str
    sku: Optional[str] = None
    quantity: Quantity
    average_cost: int
    value: int
    min_stock_alert: Quantity = Decimal("0")


class InventoryValuation(BaseModel):
    total_value: int
    total_quantity: Quantity
    product_count: int
    items: List[InventoryItem]
    next_cursor: Optional[str] = None
