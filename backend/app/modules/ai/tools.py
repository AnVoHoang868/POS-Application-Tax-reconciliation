"""AI assistant data tools (M13-R1): allowlisted, fixed parameter schemas, read-only (BR-AI-02).

`store_id`/`user_id` are never tool params: tools read them from `ToolContext`, built from the JWT
(trusted slot). Param schemas set `extra="forbid"`, so any plan that passes extra fields is rejected.

P1: every tool runs on fake data (`fakes.FAKE_TOOL_RUNNERS`). P2 writes the real one for each name in
`TOOL_SPECS` and registers it in `ToolRegistry`; names, param schemas and graph nodes stay the same.
The warranty tool (`get_expiring_warranties`) is deferred past V1 (no module owns warranty data yet).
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
# PARAMETER SCHEMAS
# ==========================================
class NoParams(BaseModel):
    model_config = ConfigDict(extra="forbid")


class PeriodParams(BaseModel):
    """Periods are fixed codes so the LLM never computes dates; `month` (YYYY-MM) only goes with `period = month`."""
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
# CONTEXT AND RESULTS
# ==========================================
@dataclass(frozen=True)
class ToolContext:
    """Trusted data for tools: taken from the token and server, never from the question or the LLM."""
    store_id: uuid.UUID
    user_id: uuid.UUID
    today: date
    db: Optional[AsyncSession] = None


ToolResult = Optional[dict[str, Any]]  # None or {} = no data → the answer node returns the fixed sentence
ToolRunner = Callable[[ToolContext, BaseModel], Awaitable[ToolResult]]


@dataclass(frozen=True)
class ToolSpec:
    """Contract of one tool; every descriptive field goes into the `plan` node prompt (kinden's SKILL.md format).

    `do_not_use_when` points to the right tool or route for easily confused questions. `examples` are sample
    questions that must not match any eval question (`evals/ai/*.jsonl`), or eval scores get inflated.
    """
    name: str
    description: str
    use_when: str
    do_not_use_when: str
    examples: tuple[str, ...]
    params: type[BaseModel]


TOOL_SPECS: tuple[ToolSpec, ...] = (
    ToolSpec(
        "get_today_overview",
        "Tổng quan bán hàng hôm nay: doanh thu, số hóa đơn, lợi nhuận gộp.",
        "Hỏi hôm nay bán được bao nhiêu, có bao nhiêu đơn, lời bao nhiêu; hỏi doanh thu mà không nêu kỳ.",
        "Hỏi một kỳ khác hôm nay (hôm qua, tuần, tháng, năm) → get_revenue_by_period. "
        "Hỏi tiền đang có trong két hay tài khoản → get_account_balances.",
        ("Nay bán được nhiêu rồi?", "Từ sáng tới giờ có mấy đơn?", "Hôm nay lời được bao nhiêu?"),
        NoParams,
    ),
    ToolSpec(
        "get_revenue_by_period",
        "Doanh thu và số hóa đơn của một kỳ: hôm qua, tuần, tháng, năm hoặc một tháng cụ thể.",
        "Hỏi doanh thu, doanh số, số đơn của một kỳ không phải hôm nay. So sánh hai kỳ thì gọi một lần cho mỗi kỳ "
        "(hôm nay so với kỳ khác: get_today_overview cho hôm nay).",
        "Hỏi mặt hàng nào bán chạy → get_top_products. Hỏi thuế phải nộp → get_current_tax_preview.",
        ("Tuần rồi bán được bao nhiêu?", "Doanh số tháng 3 năm nay thế nào?",
         "Tháng này so với tháng trước bán hơn hay kém?"),
        PeriodParams,
    ),
    ToolSpec(
        "get_top_products",
        "Các mặt hàng bán chạy nhất trong kỳ: tên, số lượng bán, doanh thu từng món.",
        "Hỏi món nào bán chạy, bán nhiều nhất, đem lại nhiều tiền nhất; muốn xem top N mặt hàng.",
        "Hỏi tổng doanh thu, không theo từng món → get_revenue_by_period. "
        "Hỏi hàng sắp hết, cần nhập thêm → get_low_stock_and_near_expiry. "
        "Hỏi một khách cụ thể mua gì → route personal.",
        ("Tuần này món nào bán đắt nhất?", "Cho xem 3 món bán chạy tháng trước",
         "Năm nay hàng nào đem lại nhiều doanh thu nhất?"),
        TopProductsParams,
    ),
    ToolSpec(
        "get_low_stock_and_near_expiry",
        "Hàng tồn dưới mức tối thiểu và lô hàng sắp hết hạn sử dụng.",
        "Hỏi hàng sắp hết, cần nhập thêm gì, tồn kho thấp, hàng cận date hoặc gần hết hạn.",
        "Hỏi mặt hàng bán chạy → get_top_products. Hỏi tiền còn nợ nơi nhập hàng → get_supplier_debt.",
        ("Có món nào sắp cạn hàng không?", "Mai cần nhập thêm những gì?", "Hàng nào gần hết hạn sử dụng?"),
        NoParams,
    ),
    ToolSpec(
        "get_supplier_debt",
        "Số tiền cửa hàng còn nợ nhà cung cấp: tổng nợ, nợ quá hạn, các nhà cung cấp đang nợ nhiều nhất.",
        "Hỏi cửa hàng còn nợ nhà cung cấp, đại lý, mối lấy hàng bao nhiêu; khoản nợ nào quá hạn; nợ ai nhiều nhất.",
        "Hỏi hóa đơn khách chưa thanh toán cho cửa hàng → get_pending_invoices. "
        "Hỏi tiền cửa hàng đang có → get_account_balances.",
        ("Tôi đang nợ đại lý bao nhiêu tiền?", "Có khoản nợ nhà cung cấp nào trễ hạn chưa?",
         "Đang nợ mối nào nhiều nhất?"),
        NoParams,
    ),
    ToolSpec(
        "get_account_balances",
        "Số dư hiện tại của từng tài khoản tiền (tiền mặt, ngân hàng, ví điện tử) và tổng số dư.",
        "Hỏi cửa hàng đang có bao nhiêu tiền, tiền mặt trong két, số dư ngân hàng hoặc ví.",
        "Hỏi bán được bao nhiêu (doanh thu) → get_today_overview hoặc get_revenue_by_period. "
        "Hỏi số tài khoản ngân hàng của một người → route personal.",
        ("Trong két còn bao nhiêu tiền mặt?", "Tài khoản ngân hàng của tiệm đang có bao nhiêu?",
         "Tổng tiền cửa hàng đang giữ là bao nhiêu?"),
        NoParams,
    ),
    ToolSpec(
        "get_pending_invoices",
        "Hóa đơn đang chờ khách thanh toán: số lượng, tổng tiền, hóa đơn chờ lâu nhất (phút).",
        "Hỏi còn hóa đơn nào chưa thu tiền, đơn đang chờ chuyển khoản, đơn treo chưa thanh toán.",
        "Hỏi cửa hàng nợ nhà cung cấp → get_supplier_debt. Hỏi một khách cụ thể chưa trả tiền → route personal.",
        ("Có đơn nào khách chưa chuyển khoản không?", "Đang treo bao nhiêu hóa đơn chưa thu tiền?",
         "Hóa đơn chờ thanh toán lâu nhất là bao lâu rồi?"),
        NoParams,
    ),
    ToolSpec(
        "get_current_tax_preview",
        "Số thuế tạm tính của kỳ kê khai hiện tại của cửa hàng: doanh thu tính thuế, thuế theo từng nhóm ngành.",
        "Hỏi kỳ này cửa hàng phải nộp bao nhiêu thuế, thuế tạm tính, doanh thu dùng để tính thuế của cửa hàng.",
        "Hỏi quy định chung không gắn với số liệu cửa hàng (thuế suất, ngưỡng doanh thu, hạn nộp, cách kê khai, "
        "hồ sơ) → route docs.",
        ("Quý này tiệm tôi đóng thuế khoảng bao nhiêu?", "Thuế tạm tính kỳ này của cửa hàng là bao nhiêu?",
         "Tiệm mình đang tạm tính thuế theo nhóm ngành nào?"),
        NoParams,
    ),
)
TOOL_NAMES: tuple[str, ...] = tuple(s.name for s in TOOL_SPECS)


class ToolRegistry:
    """Tool whitelist: only names in `TOOL_SPECS`, each name with exactly one runner."""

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
# REPORTING PERIODS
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
    """Date range [from, to] (Vietnam time, inclusive) of the period; weeks start on Monday."""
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
