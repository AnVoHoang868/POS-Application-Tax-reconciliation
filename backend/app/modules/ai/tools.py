"""Công cụ số liệu của trợ lý AI (M13-R1): danh sách cho phép, lược đồ tham số cố định, chỉ đọc (BR-AI-02).

`store_id`/`user_id` không bao giờ là tham số công cụ: công cụ đọc chúng từ `ToolContext`, dựng từ JWT
(trusted slot). Lược đồ tham số đặt `extra="forbid"`, nên kế hoạch nào cố truyền thêm trường sẽ bị loại.

P1: mọi công cụ chạy trên dữ liệu giả (`fakes.FAKE_TOOL_RUNNERS`). P2 viết bản thật cho từng tên trong
`TOOL_SPECS` rồi đưa vào `ToolRegistry`; tên, lược đồ tham số và node graph giữ nguyên.
Công cụ bảo hành (`get_expiring_warranties`) hoãn sau V1 (chưa có module sở hữu dữ liệu bảo hành).
"""
from __future__ import annotations

import uuid
from dataclasses import dataclass
from datetime import date, timedelta
from typing import Any, Awaitable, Callable, Literal, Mapping, Optional

from pydantic import BaseModel, ConfigDict, Field, model_validator
from sqlalchemy.ext.asyncio import AsyncSession

Period = Literal[
    "today", "yesterday", "this_week", "last_week",
    "this_month", "last_month", "this_year", "last_year", "month",
]


# ==========================================
# LƯỢC ĐỒ THAM SỐ
# ==========================================
class NoParams(BaseModel):
    model_config = ConfigDict(extra="forbid")


class PeriodParams(BaseModel):
    """Kỳ là mã cố định để LLM không phải tự tính ngày; `month` (YYYY-MM) chỉ đi cùng `period = month`."""
    model_config = ConfigDict(extra="forbid")

    period: Period
    month: Optional[str] = Field(None, pattern=r"^\d{4}-(0[1-9]|1[0-2])$")

    @model_validator(mode="after")
    def _month_matches_period(self) -> "PeriodParams":
        if (self.period == "month") != (self.month is not None):
            raise ValueError("month chỉ dùng và bắt buộc khi period = month")
        return self


class TopProductsParams(PeriodParams):
    limit: int = Field(5, ge=1, le=10)


# ==========================================
# NGỮ CẢNH VÀ KẾT QUẢ
# ==========================================
@dataclass(frozen=True)
class ToolContext:
    """Dữ liệu tin cậy cho công cụ: lấy từ token và máy chủ, không bao giờ từ câu hỏi hay từ LLM."""
    store_id: uuid.UUID
    user_id: uuid.UUID
    today: date
    db: Optional[AsyncSession] = None


ToolResult = Optional[dict[str, Any]]  # None hoặc {} = không có dữ liệu → node answer trả câu cố định
ToolRunner = Callable[[ToolContext, BaseModel], Awaitable[ToolResult]]


@dataclass(frozen=True)
class ToolSpec:
    """Hợp đồng của một công cụ. `description` và `use_when` đi vào prompt của node `plan` [NHÁP: tuần 2 hoàn thiện]."""
    name: str
    description: str
    use_when: str
    params: type[BaseModel]


TOOL_SPECS: tuple[ToolSpec, ...] = (
    ToolSpec("get_today_overview",
             "Tổng quan bán hàng hôm nay: doanh thu, số hóa đơn, lợi nhuận gộp.",
             "Hỏi hôm nay bán được bao nhiêu, tình hình hôm nay; câu hỏi doanh thu không nêu kỳ.",
             NoParams),
    ToolSpec("get_revenue_by_period",
             "Doanh thu và số hóa đơn của một kỳ.",
             "Hỏi doanh thu, doanh số của hôm qua, tuần, tháng, năm hoặc một tháng cụ thể.",
             PeriodParams),
    ToolSpec("get_top_products",
             "Sản phẩm bán chạy nhất trong kỳ: tên, số lượng, doanh thu.",
             "Hỏi mặt hàng bán chạy, bán nhiều nhất, bán được nhiều tiền nhất.",
             TopProductsParams),
    ToolSpec("get_low_stock_and_near_expiry",
             "Hàng sắp hết (tồn dưới mức tối thiểu) và lô hàng sắp hết hạn dùng.",
             "Hỏi hàng sắp hết, cần nhập thêm, tồn kho thấp, hàng cận hạn.",
             NoParams),
    ToolSpec("get_supplier_debt",
             "Tổng nợ nhà cung cấp, nợ quá hạn và các nhà cung cấp nợ nhiều nhất.",
             "Hỏi còn nợ nhà cung cấp bao nhiêu, nợ ai, nợ quá hạn.",
             NoParams),
    ToolSpec("get_account_balances",
             "Số dư từng tài khoản tiền của cửa hàng (tiền mặt, ngân hàng, ví).",
             "Hỏi còn bao nhiêu tiền, số dư quỹ, số dư tài khoản.",
             NoParams),
    ToolSpec("get_pending_invoices",
             "Hóa đơn đang chờ thanh toán: số lượng và tổng tiền.",
             "Hỏi hóa đơn chưa thanh toán, đơn đang chờ trả tiền.",
             NoParams),
    ToolSpec("get_current_tax_preview",
             "Bản xem trước thuế của kỳ hiện tại: doanh thu tính thuế và số thuế tạm tính theo nhóm ngành.",
             "Hỏi kỳ này phải nộp bao nhiêu thuế, thuế tạm tính của cửa hàng.",
             NoParams),
)
TOOL_NAMES: tuple[str, ...] = tuple(s.name for s in TOOL_SPECS)


class ToolRegistry:
    """Whitelist công cụ: chỉ tên trong `TOOL_SPECS`, mỗi tên đúng một hàm chạy."""

    def __init__(self, runners: Mapping[str, ToolRunner]):
        missing = set(TOOL_NAMES) - set(runners)
        unknown = set(runners) - set(TOOL_NAMES)
        if missing or unknown:
            raise ValueError(f"ToolRegistry lệch TOOL_SPECS: thiếu {sorted(missing)}, thừa {sorted(unknown)}")
        self._specs = {s.name: s for s in TOOL_SPECS}
        self._runners = dict(runners)

    def get(self, name: Any) -> Optional[ToolSpec]:
        return self._specs.get(name) if isinstance(name, str) else None

    def specs(self) -> tuple[ToolSpec, ...]:
        return TOOL_SPECS

    async def run(self, name: str, params: BaseModel, ctx: ToolContext) -> ToolResult:
        return await self._runners[name](ctx, params)


# ==========================================
# KỲ BÁO CÁO
# ==========================================
PERIOD_LABELS = {
    "today": "hôm nay", "yesterday": "hôm qua", "this_week": "tuần này", "last_week": "tuần trước",
    "this_month": "tháng này", "last_month": "tháng trước", "this_year": "năm nay", "last_year": "năm ngoái",
}


def period_label(params: PeriodParams) -> str:
    if params.period == "month":
        year, month = params.month.split("-")
        return f"tháng {int(month)}/{year}"
    return PERIOD_LABELS[params.period]


def _month_bounds(year: int, month: int) -> tuple[date, date]:
    start = date(year, month, 1)
    nxt = date(year + 1, 1, 1) if month == 12 else date(year, month + 1, 1)
    return start, nxt - timedelta(days=1)


def resolve_period(params: PeriodParams, today: date) -> tuple[date, date]:
    """Khoảng ngày [từ, đến] (giờ Việt Nam, gồm cả hai đầu) của kỳ; tuần bắt đầu từ thứ Hai."""
    p = params.period
    if p == "today":
        return today, today
    if p == "yesterday":
        d = today - timedelta(days=1)
        return d, d
    if p in ("this_week", "last_week"):
        monday = today - timedelta(days=today.weekday())
        if p == "last_week":
            monday -= timedelta(days=7)
        return monday, monday + timedelta(days=6)
    if p == "this_month":
        return _month_bounds(today.year, today.month)
    if p == "last_month":
        return _month_bounds(today.year - 1, 12) if today.month == 1 else _month_bounds(today.year, today.month - 1)
    if p == "this_year":
        return date(today.year, 1, 1), date(today.year, 12, 31)
    if p == "last_year":
        return date(today.year - 1, 1, 1), date(today.year - 1, 12, 31)
    year, month = params.month.split("-")
    return _month_bounds(int(year), int(month))
