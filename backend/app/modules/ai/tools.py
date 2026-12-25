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
    "this_month", "last_month", "this_quarter", "last_quarter", "this_year", "last_year",
    "month", "quarter", "custom",
]
MAX_CUSTOM_DAYS = 366
# Longest possible length in days of each period code; codes not listed span at most 31 days
_PERIOD_MAX_DAYS = {"this_year": 366, "last_year": 366, "this_quarter": 92, "last_quarter": 92, "quarter": 92}


# ==========================================
# PARAMETER SCHEMAS
# ==========================================
# `Field(description=...)` text is shown to the plan model next to the param name (prompts.tool_catalog).
class NoParams(BaseModel):
    model_config = ConfigDict(extra="forbid")


class PeriodParams(BaseModel):
    """Periods are fixed codes so the LLM never computes dates. `month`, `quarter` and `date_from`/`date_to` only go
    with `period = month`, `quarter` and `custom`; `custom` is for dates the user states explicitly."""
    model_config = ConfigDict(extra="forbid")

    period: Period
    month: Optional[str] = Field(None, pattern=r"^\d{4}-(0[1-9]|1[0-2])$")
    quarter: Optional[str] = Field(None, pattern=r"^\d{4}-Q[1-4]$", description='"YYYY-Qn", chỉ khi period = quarter')
    date_from: Optional[date] = Field(None, description='"YYYY-MM-DD", chỉ khi period = custom')
    date_to: Optional[date] = Field(None, description='"YYYY-MM-DD", chỉ khi period = custom')

    @model_validator(mode="after")
    def _fields_match_period(self) -> "PeriodParams":
        if (self.period == "month") != (self.month is not None):
            raise ValueError("month chỉ dùng và bắt buộc khi period = month")
        if (self.period == "quarter") != (self.quarter is not None):
            raise ValueError("quarter chỉ dùng và bắt buộc khi period = quarter")
        if self.period != "custom":
            if self.date_from is not None or self.date_to is not None:
                raise ValueError("date_from, date_to chỉ dùng khi period = custom")
        elif (self.date_from is None or self.date_to is None or self.date_from > self.date_to
              or (self.date_to - self.date_from).days >= MAX_CUSTOM_DAYS):
            raise ValueError(f"period = custom cần date_from ≤ date_to, tối đa {MAX_CUSTOM_DAYS} ngày")
        return self

    def max_days(self) -> int:
        if self.period == "custom":
            return (self.date_to - self.date_from).days + 1
        return _PERIOD_MAX_DAYS.get(self.period, 31)


class TopProductsParams(PeriodParams):
    limit: int = Field(5, ge=1, le=10, description="1–10, mặc định 5")
    sort_by: Literal["quantity", "revenue", "gross_profit"] = Field(
        "quantity", description="quantity = số lượng | revenue = doanh thu | gross_profit = lãi gộp; mặc định quantity")
    order: Literal["top", "bottom"] = Field(
        "top", description="top = cao nhất | bottom = thấp nhất (hàng ế, tính cả món không bán được); mặc định top")


class ComparePeriodsParams(PeriodParams):
    compare_to: Literal["previous_period", "same_period_last_year"] = Field(
        ..., description="previous_period = kỳ liền trước | same_period_last_year = cùng kỳ năm trước")


class BreakdownParams(PeriodParams):
    group_by: Literal["day", "week", "month"] = Field(
        ..., description="day (chỉ cho kỳ tối đa 31 ngày) | week (kỳ tối đa 30 tuần) | month")

    @model_validator(mode="after")
    def _rows_fit(self) -> "BreakdownParams":
        limit = {"day": 31, "week": 210}.get(self.group_by)  # keeps the result at ≤ 31 rows
        if limit is not None and self.max_days() > limit:
            raise ValueError(f"group_by = {self.group_by} chỉ dùng cho kỳ tối đa {limit} ngày")
        return self


class InventoryParams(BaseModel):
    model_config = ConfigDict(extra="forbid")

    sort_by: Literal["quantity", "value"] = Field(
        "value", description="quantity = số lượng tồn | value = giá trị tồn theo giá vốn; mặc định value")
    limit: int = Field(5, ge=1, le=10, description="1–10, mặc định 5")


class ProductStatusParams(PeriodParams):
    period: Period = "this_month"
    product_query: str = Field(..., min_length=2, max_length=60,
                               description="tên hoặc một phần tên mặt hàng, chép đúng như người dùng viết, có dấu hay không dấu đều được")


class SupplierDebtParams(BaseModel):
    model_config = ConfigDict(extra="forbid")

    due_within_days: int = Field(7, ge=1, le=90, description="số ngày tới cần xem nợ đến hạn, 1–90; mặc định 7")


class TaxYearParams(BaseModel):
    model_config = ConfigDict(extra="forbid")

    tax_year: Optional[int] = Field(None, ge=2026, le=2100,
                                    description="năm thuế, ví dụ 2026; để null = năm hiện tại")


class ReconciliationIssuesParams(PeriodParams):
    """`period` is optional here: none means every unhandled line, whatever its date."""
    period: Optional[Period] = Field(None, description="kỳ theo ngày giao dịch, bỏ trống = mọi lúc; không áp dụng "
                                                       "cho unverified")
    kind: Literal["pending", "underpaid", "overpaid", "unmatched", "unverified"] = Field(
        "pending", description="pending = mọi khoản tiền vào chưa xử lý | underpaid = khách chuyển thiếu | "
                               "overpaid = chuyển thừa | unmatched = không khớp hóa đơn nào | "
                               "unverified = thanh toán thu ngân đã xác nhận nhưng chưa thấy trên sao kê; mặc định pending")
    invoice_code: Optional[str] = Field(None, min_length=3, max_length=30,
                                        description="mã hóa đơn cần tra, ví dụ HD000231; chỉ điền khi người dùng nêu mã")
    limit: int = Field(5, ge=1, le=10, description="1–10, mặc định 5")


GuideTopic = Literal["einvoice_sepay", "statement_import", "resolve_reconciliation", "bank_auto_sync", "tax_filing",
                     "etax_mobile"]


class AppGuideParams(BaseModel):
    model_config = ConfigDict(extra="forbid")

    topic: GuideTopic = Field(
        description="einvoice_sepay = kết nối SePay để phát hành hóa đơn điện tử | statement_import = nhập sao kê "
                    "ngân hàng | resolve_reconciliation = xử lý khoản trong tab Cần xử lý của Đối soát | "
                    "bank_auto_sync = tiền chuyển khoản tự về và tự khớp qua SePay | tax_filing = phần mềm hỗ trợ tờ khai, mẫu, sổ nào và "
                    "xuất ở đâu | etax_mobile = các bước khai thuế, thông báo doanh thu và nộp tiền thuế trên ứng dụng "
                    "eTax Mobile của cơ quan thuế")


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
        "Hỏi một kỳ khác hôm nay (hôm qua, tuần, tháng, quý, năm) → get_revenue_by_period. "
        "Hỏi số đơn hủy, số phiếu trả hàng hôm nay → get_revenue_by_period với period = today. "
        "Hỏi hôm nay hơn hay kém hôm qua → compare_revenue_periods. "
        "Hỏi tiền đang có trong két hay tài khoản → get_account_balances. "
        "Xin thống kê, báo cáo chi tiết doanh thu → get_sales_report.",
        ("Nay bán được nhiêu rồi?", "Từ sáng tới giờ có mấy đơn?", "Hôm nay lời được bao nhiêu?"),
        NoParams,
    ),
    ToolSpec(
        "get_revenue_by_period",
        "Doanh thu, số hóa đơn, lợi nhuận gộp, giá trị trung bình mỗi hóa đơn, trung bình mỗi ngày, số đơn hủy, "
        "số phiếu trả hàng và tiền hoàn trả của một kỳ.",
        "Hỏi doanh thu, doanh số, số đơn, lãi gộp, trung bình mỗi đơn hoặc mỗi ngày, số đơn hủy, số phiếu trả hàng "
        "của một kỳ (hôm qua, tuần, tháng, quý, năm, một tháng hoặc quý cụ thể, khoảng ngày người dùng nêu rõ). "
        "So hai kỳ không liền nhau thì gọi một lần cho mỗi kỳ.",
        "So với kỳ liền trước hoặc cùng kỳ năm trước → compare_revenue_periods. "
        "Hỏi tháng, tuần hay ngày nào cao nhất, thấp nhất → get_revenue_breakdown. "
        "Hỏi mặt hàng nào bán chạy → get_top_products. Hỏi thuế phải nộp → get_current_tax_preview. "
        "Hỏi đối soát ngân hàng → get_reconciliation_overview.",
        ("Tuần rồi bán được bao nhiêu?", "Doanh số tháng 3 năm nay thế nào?", "Quý rồi lời gộp được bao nhiêu?",
         "Từ 1/11 đến 10/11 có mấy đơn bị hủy?"),
        PeriodParams,
    ),
    ToolSpec(
        "compare_revenue_periods",
        "So sánh doanh thu một kỳ với kỳ liền trước hoặc cùng kỳ năm trước: số của hai kỳ, mức chênh, phần trăm "
        "thay đổi, và so sánh theo trung bình ngày khi một kỳ chưa trọn.",
        "Hỏi tăng hay giảm, hơn hay kém, chênh bao nhiêu hoặc bao nhiêu phần trăm so với kỳ liền trước (hôm nay so "
        "hôm qua, tuần này so tuần trước, tháng, quý, năm) hoặc so với cùng kỳ năm ngoái. Người dùng nêu tên hai kỳ "
        "liền nhau (\"quý 3 so với quý 2\", \"tháng 10 so với tháng 9\") cũng dùng công cụ này: period là kỳ sau, "
        "compare_to = previous_period.",
        "So hai kỳ không liền nhau và không cùng kỳ năm trước (ví dụ tháng 2 với tháng 10) → get_revenue_by_period, "
        "mỗi kỳ một lần. Chỉ hỏi số của một kỳ → get_revenue_by_period. So sánh từng mặt hàng → get_top_products.",
        ("Tháng này so với tháng trước bán hơn hay kém?", "Tháng 10 so với tháng 9 tăng hay giảm?",
         "So cùng kỳ năm ngoái thì tháng 10 ra sao?"),
        ComparePeriodsParams,
    ),
    ToolSpec(
        "get_revenue_breakdown",
        "Doanh thu của một kỳ chia theo ngày, tuần hoặc tháng, kèm mốc cao nhất, thấp nhất và mức trung bình.",
        "Hỏi tháng, tuần hoặc ngày nào bán tốt nhất hay kém nhất trong một kỳ; muốn xem doanh thu từng tháng trong "
        "năm hay quý, từng ngày trong tuần hay tháng.",
        "Chỉ cần tổng của kỳ → get_revenue_by_period. So với kỳ trước → compare_revenue_periods. "
        "Hỏi theo mặt hàng → get_top_products. Xin thống kê, báo cáo chi tiết cả kỳ → get_sales_report.",
        ("Năm ngoái tháng nào bán đắt nhất?", "Tuần rồi ngày nào vắng khách nhất?",
         "Cho xem doanh thu từng tháng của năm nay"),
        BreakdownParams,
    ),
    ToolSpec(
        "get_sales_report",
        "Báo cáo bán hàng chi tiết của một kỳ trong một lần gọi: doanh thu, số hóa đơn, lãi gộp, trung bình mỗi "
        "hóa đơn và mỗi ngày, đơn hủy, trả hàng; doanh thu chia theo ngày (kỳ tối đa một tháng) hoặc theo tháng, "
        "kèm mốc cao nhất và thấp nhất; 5 mặt hàng mang về nhiều tiền nhất; tiền thực nhận bằng tiền mặt và "
        "chuyển khoản.",
        "Xin thống kê, báo cáo, tổng kết hoặc xem chi tiết tình hình bán hàng, doanh thu của một kỳ; hỏi khách trả "
        "tiền mặt hay chuyển khoản bao nhiêu. Không nêu kỳ thì period = this_month.",
        "Chỉ hỏi một con số (doanh thu, số đơn, lãi) → get_revenue_by_period. Chỉ hỏi ngày hay tháng nào cao "
        "nhất → get_revenue_breakdown. So với kỳ trước → compare_revenue_periods. Chỉ hỏi mặt hàng bán chạy → "
        "get_top_products. Hỏi số dư tiền hiện có → get_account_balances.",
        ("Tổng kết tình hình buôn bán tháng 10 giúp tôi", "Cho bản báo cáo bán hàng quý này",
         "Tuần rồi khách trả tiền mặt bao nhiêu, chuyển khoản bao nhiêu?"),
        PeriodParams,
    ),
    ToolSpec(
        "get_top_products",
        "Xếp hạng mặt hàng trong kỳ theo số lượng bán, doanh thu hoặc lãi gộp, từ cao xuống (bán chạy) hoặc từ "
        "thấp lên (bán chậm, ế), kèm tồn kho hiện tại của từng món.",
        "Hỏi món bán chạy nhất (sort_by = quantity), mang về nhiều tiền nhất (revenue), lãi nhiều nhất "
        "(gross_profit); hỏi món ế nhất, bán chậm nhất, không bán được (order = bottom); muốn xem top N mặt hàng.",
        "Hỏi tổng doanh thu, không theo từng món → get_revenue_by_period. "
        "Hỏi hàng sắp hết, cần nhập thêm → get_low_stock_and_near_expiry. "
        "Hỏi kho còn tồn món nào nhiều, giá trị hàng tồn → get_inventory_overview. "
        "Câu hỏi nêu tên một mặt hàng cụ thể → get_product_status. "
        "Hỏi một khách cụ thể mua gì → route personal.",
        ("Tuần này món nào bán đắt nhất?", "Cho xem 3 món bán chạy tháng trước",
         "Năm nay hàng nào đem lại nhiều doanh thu nhất?", "Quý này món nào ế nhất?"),
        TopProductsParams,
    ),
    ToolSpec(
        "get_low_stock_and_near_expiry",
        "Hàng tồn dưới mức tối thiểu và lô hàng sắp hết hạn sử dụng.",
        "Hỏi hàng sắp hết, cần nhập thêm gì, tồn kho thấp, hàng cận date, gần hết hạn hoặc món nào đã hết hạn.",
        "Hỏi mặt hàng bán chạy → get_top_products. Hỏi tiền còn nợ nơi nhập hàng → get_supplier_debt. "
        "Hỏi món tồn nhiều nhất, tổng giá trị hàng tồn, giá trị hàng đã hết hạn → get_inventory_overview. "
        "Hỏi tồn của một món nêu tên → get_product_status.",
        ("Có món nào sắp cạn hàng không?", "Mai cần nhập thêm những gì?", "Hàng nào gần hết hạn sử dụng?"),
        NoParams,
    ),
    ToolSpec(
        "get_inventory_overview",
        "Tổng quan tồn kho: tổng giá trị tồn theo giá vốn, số mặt hàng, số món đã hết hàng, các món tồn nhiều nhất, "
        "và hàng đã hết hạn còn tồn.",
        "Hỏi kho còn tồn món nào nhiều nhất (sort_by = quantity), vốn đang nằm ở hàng nào (sort_by = value), tổng "
        "giá trị hàng tồn, cửa hàng có bao nhiêu mặt hàng, tổng số lượng và giá trị hàng đã hết hạn còn tồn.",
        "Hỏi hàng sắp hết, sắp hết hạn, hoặc món nào đã hết hạn → get_low_stock_and_near_expiry. "
        "Hỏi món bán chậm, ế → get_top_products với order = bottom. "
        "Hỏi tồn của một món nêu tên → get_product_status.",
        ("Vốn đang đọng ở hàng nào nhiều nhất?", "Hàng trong kho đáng giá bao nhiêu?",
         "Món nào đang còn nhiều nhất trong kho?"),
        InventoryParams,
    ),
    ToolSpec(
        "get_product_status",
        "Tình trạng của một mặt hàng tìm theo tên: tồn kho, giá bán, số lượng và doanh thu bán trong kỳ, hạn dùng "
        "gần nhất.",
        "Câu hỏi nêu tên một mặt hàng: còn bao nhiêu, bán được bao nhiêu trong kỳ, giá bao nhiêu, khi nào hết hạn. "
        "product_query là tên món như người dùng viết; không nêu kỳ thì period = this_month.",
        "Không nêu tên món nào → get_top_products hoặc get_inventory_overview. "
        "Tên trong câu hỏi là khách hàng hoặc nhân viên → route personal. Tên nhà cung cấp → get_supplier_debt.",
        ("Bia lon còn bao nhiêu, tháng rồi bán được mấy lon?", "Trứng gà hiện còn mấy vỉ?",
         "Dầu ăn tháng này bán được bao nhiêu chai?"),
        ProductStatusParams,
    ),
    ToolSpec(
        "get_supplier_debt",
        "Nợ nhà cung cấp: tổng nợ, nợ quá hạn, nợ sắp đến hạn, các nhà cung cấp đang nợ nhiều nhất, và từng khoản "
        "nợ quá hạn hoặc sắp đến hạn kèm hạn trả.",
        "Hỏi cửa hàng còn nợ nhà cung cấp, đại lý, mối lấy hàng bao nhiêu; nợ ai nhiều nhất; khoản nào quá hạn và "
        "quá bao lâu; sắp tới phải trả những khoản nào (due_within_days = số ngày người dùng nêu).",
        "Hỏi hóa đơn khách chưa thanh toán cho cửa hàng → get_pending_invoices. "
        "Hỏi tiền cửa hàng đang có → get_account_balances.",
        ("Tôi đang nợ đại lý bao nhiêu tiền?", "Có khoản nợ nhà cung cấp nào trễ hạn chưa?",
         "Đang nợ mối nào nhiều nhất?", "Trong 10 ngày tới phải trả mối nào bao nhiêu?"),
        SupplierDebtParams,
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
        "Tình trạng thuế của cửa hàng trong một năm, do hệ thống tính sẵn: doanh thu lũy kế, ngưỡng miễn thuế và "
        "nhóm doanh thu hiện tại, phương pháp tính thuế, thuế tạm tính của quý hiện tại (GTGT, TNCN, tổng; quý "
        "chưa kết thúc thì is_running = true, có mặt hàng chưa gán ngành thì tax_incomplete = true), nghĩa vụ hóa "
        "đơn điện tử kèm hạn, cảnh báo, các quý đã nộp tờ khai kèm số thuế và mặt hàng chưa gán ngành nghề.",
        "Hỏi kỳ này cửa hàng phải nộp bao nhiêu thuế, thuế tạm tính, doanh thu tính thuế, doanh thu năm nay đã tới "
        "đâu so với ngưỡng, cửa hàng thuộc nhóm doanh thu nào, đã phải dùng hóa đơn điện tử chưa, có cảnh báo gì về "
        "thuế không, thuế đã nộp có được hoàn hay bù trừ không khi doanh thu cả năm không vượt ngưỡng, cuối năm hay kỳ "
        "này phải nộp tờ khai hay hồ sơ nào (loại hồ sơ và hạn có sẵn). Hỏi năm khác thì điền tax_year.",
        "Hỏi quy định chung không gắn với số liệu cửa hàng (thuế suất, ngưỡng doanh thu, hạn nộp, cách kê khai, "
        "hồ sơ) → route docs. Hỏi tờ khai đã nộp chưa, hạn nộp tờ khai → get_tax_declarations. Hỏi số hóa đơn "
        "chưa xuất hóa đơn điện tử → get_einvoice_status.",
        ("Quý này tiệm tôi đóng thuế khoảng bao nhiêu?", "Thuế tạm tính kỳ này của cửa hàng là bao nhiêu?",
         "Năm nay tôi bán tới đâu rồi so với mốc 1 tỷ?", "Tiệm mình có cảnh báo gì về thuế không?",
         "Quý trước đã đóng thuế mà giờ cả năm chưa tới 1 tỷ thì tiền thuế đó tính sao?"),
        TaxYearParams,
    ),
    ToolSpec(
        "get_tax_declarations",
        "Các tờ khai thuế của cửa hàng: từng kỳ (quý, cả năm), trạng thái nháp / đã chốt / đã nộp, hạn nộp, số ngày "
        "còn lại tới hạn (âm là đã trễ), ngày nộp, số thuế phải nộp theo tờ khai; kèm tờ khai sắp đến hạn gần nhất.",
        "Hỏi tờ khai quý nào đã nộp hay chưa, còn tờ khai nào đang nháp, hạn nộp tờ khai sắp tới là ngày nào, còn "
        "mấy ngày nữa đến hạn, có tờ khai nào quá hạn không.",
        "Hỏi số thuế tạm tính của kỳ đang chạy, hoặc phải nộp tờ khai nào → get_current_tax_preview. Hỏi quy định "
        "chung về hạn nộp, kỳ kê khai → route docs.",
        ("Tờ khai quý 2 tôi nộp chưa?", "Còn mấy ngày nữa tới hạn nộp tờ khai?", "Có tờ khai nào quá hạn không?"),
        TaxYearParams,
    ),
    ToolSpec(
        "get_einvoice_status",
        "Hóa đơn điện tử của cửa hàng: nghĩa vụ hiện tại và hạn đăng ký, trạng thái đăng ký với nhà cung cấp, số "
        "hóa đơn bán trong năm chưa có hóa đơn điện tử (kèm tổng tiền, hóa đơn gửi lỗi) và danh sách vài hóa đơn gần nhất.",
        "Hỏi đã đăng ký hóa đơn điện tử chưa, có bao nhiêu đơn chưa xuất hóa đơn điện tử, hóa đơn nào gửi lỗi, "
        "còn hạn đăng ký hay không.",
        "Hỏi doanh thu bao nhiêu thì phải dùng hóa đơn điện tử (quy định chung) → route docs. Hỏi hóa đơn khách "
        "chưa trả tiền → get_pending_invoices.",
        ("Tiệm tôi đăng ký hóa đơn điện tử chưa?", "Còn mấy đơn chưa xuất hóa đơn điện tử?",
         "Hóa đơn điện tử nào gửi bị lỗi?"),
        NoParams,
    ),
    ToolSpec(
        "get_reconciliation_overview",
        "Tổng quan đối soát sao kê ngân hàng: số khoản tiền vào theo kết quả (khớp, chuyển thiếu, chuyển thừa, không "
        "khớp) và đã xử lý hay chưa, tổng tiền còn chờ xử lý, số thanh toán chưa xác minh, số dư sổ so với số dư trên "
        "sao kê mới nhất của từng tài khoản ngân hàng, tiền chuyển khoản có đang tự về qua SePay không (lần nhận gần "
        "nhất).",
        "Hỏi đối soát ngân hàng thế nào, sao kê nhập vào khớp được bao nhiêu khoản, còn bao nhiêu khoản chưa xử lý, "
        "số dư sổ và sao kê có lệch không, tiền chuyển khoản có đang tự về không.",
        "Hỏi từng khoản cụ thể (khoản nào thiếu, thừa, hóa đơn nào) → get_reconciliation_issues. Hỏi số dư hiện có → "
        "get_account_balances. Hỏi cách làm trong ứng dụng → get_app_guide.",
        ("Đối soát ngân hàng tháng này sao rồi?", "Sao kê vừa nhập khớp được mấy khoản?",
         "Số dư sổ với sao kê có lệch nhau không?", "Hôm nay SePay còn báo tiền về cho tiệm không?"),
        NoParams,
    ),
    ToolSpec(
        "get_reconciliation_issues",
        "Danh sách khoản tiền vào cần xử lý trong đối soát ngân hàng: mã hóa đơn, số dự kiến, số thực nhận, chênh "
        "lệch, lý do, ngày giao dịch, nguồn (SePay tự báo, nhập sao kê, nhập tay), lọc được theo kỳ; hoặc các thanh "
        "toán thu ngân đã xác nhận nhưng chưa thấy tiền về kèm số giờ chờ. Có thể tra theo mã hóa đơn.",
        "Hỏi khoản nào khách chuyển thiếu, chuyển thừa, khoản nào không khớp hóa đơn, có khoản bất thường nào (trong "
        "một kỳ), hóa đơn mã X đã khớp sao kê chưa, thanh toán nào chờ xác minh lâu nhất.",
        "Hỏi số tổng, tình hình chung → get_reconciliation_overview. Hỏi về một khách hàng cụ thể → route personal. "
        "Hỏi cách xử lý một khoản trong ứng dụng → get_app_guide.",
        ("Khoản nào khách chuyển thiếu tiền?", "Hóa đơn HD000231 đã khớp với sao kê chưa?",
         "Thanh toán nào thu ngân xác nhận mà chưa thấy tiền về?", "Tháng trước có khoản tiền vào nào lạ không?"),
        ReconciliationIssuesParams,
    ),
    ToolSpec(
        "get_app_guide",
        "Các bước thao tác trong ứng dụng PosTax do hệ thống soạn sẵn theo đúng tên màn hình và nút (không phải quy "
        "định pháp luật), kèm tình trạng hiện tại của cửa hàng: kết nối SePay để phát hành hóa đơn điện tử, nhập sao "
        "kê ngân hàng, xử lý khoản trong tab Cần xử lý, tiền chuyển khoản tự về qua SePay, các tờ khai, mẫu và sổ phần mềm "
        "lập được và chỗ xuất; và các bước khai thuế, nộp tiền thuế trên ứng dụng eTax Mobile của cơ quan thuế, kèm "
        "hồ sơ, kỳ và hạn cửa hàng cần nộp.",
        "Hỏi cách làm, các bước, chỗ nào trong ứng dụng: nhập khóa SePay, kết nối hóa đơn điện tử, nhập sao kê, xử lý "
        "khoản chuyển thiếu, thừa hay không khớp, vì sao tiền chuyển khoản không tự về, phần mềm hỗ trợ tờ khai hay sổ nào. "
        "Hỏi các bước khai thuế, nộp tờ khai, nộp tiền thuế trên eTax Mobile hay trên điện thoại.",
        "Chỉ hỏi tình trạng mà không hỏi cách làm → get_einvoice_status hoặc get_reconciliation_overview. Hỏi quy "
        "định pháp luật về hóa đơn điện tử, hay có được nộp thuế điện tử không → route docs. Yêu cầu trợ lý tự làm "
        "thay → route action.",
        ("Nhập khóa SePay ở chỗ nào trong ứng dụng?", "Hướng dẫn mình nhập sao kê ngân hàng với",
         "Khoản khách chuyển dư tiền thì xử lý trên app ra sao?", "Khai thuế bằng eTax Mobile gồm những bước nào?"),
        AppGuideParams,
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
    "this_month": "tháng này", "last_month": "tháng trước", "this_quarter": "quý này", "last_quarter": "quý trước",
    "this_year": "năm nay", "last_year": "năm ngoái",
}


def vn_date(d: date) -> str:
    return d.strftime("%d/%m/%Y")


def range_label(d_from: date, d_to: date) -> str:
    """Vietnamese name of a date range: a day, whole month, quarter or year when it is one, else "từ … đến …"."""
    if d_from == d_to:
        return f"ngày {vn_date(d_from)}"
    if d_from.day == 1 and (d_to + timedelta(days=1)).day == 1 and d_from.year == d_to.year:
        months = d_to.month - d_from.month + 1
        if months == 1:
            return f"tháng {d_from.month}/{d_from.year}"
        if months == 3 and d_from.month % 3 == 1:
            return f"quý {(d_from.month + 2) // 3}/{d_from.year}"
        if months == 12:
            return f"năm {d_from.year}"
    return f"từ {vn_date(d_from)} đến {vn_date(d_to)}"


def period_label(params: PeriodParams) -> str:
    if params.period == "month":
        year, month = params.month.split("-")
        return f"tháng {int(month)}/{year}"
    if params.period == "quarter":
        return f"quý {params.quarter[-1]}/{params.quarter[:4]}"
    if params.period == "custom":
        return range_label(params.date_from, params.date_to)
    return PERIOD_LABELS[params.period]


def _month_bounds(year: int, month: int) -> tuple[date, date]:
    start = date(year, month, 1)
    nxt = date(year + 1, 1, 1) if month == 12 else date(year, month + 1, 1)
    return start, nxt - timedelta(days=1)


def _quarter_bounds(year: int, quarter: int) -> tuple[date, date]:
    return date(year, 3 * quarter - 2, 1), _month_bounds(year, 3 * quarter)[1]


def previous_range(d_from: date, d_to: date, compare_to: str) -> tuple[date, date]:
    """The range a period is compared with: the same dates one year earlier, or the period right before it.

    Whole calendar months (a month, quarter, year) step back by as many whole months; any other range steps
    back by its own length in days.
    """
    if compare_to == "same_period_last_year":
        def year_back(d: date) -> date:
            return d.replace(year=d.year - 1, day=28) if (d.month, d.day) == (2, 29) else d.replace(year=d.year - 1)
        return year_back(d_from), year_back(d_to)
    if d_from.day == 1 and (d_to + timedelta(days=1)).day == 1:
        months = (d_to.year - d_from.year) * 12 + d_to.month - d_from.month + 1
        index = d_from.year * 12 + d_from.month - 1 - months  # months since year 0 of the previous range's start
        return date(index // 12, index % 12 + 1, 1), d_from - timedelta(days=1)
    length = (d_to - d_from).days + 1
    return d_from - timedelta(days=length), d_from - timedelta(days=1)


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
    if p in ("this_quarter", "last_quarter"):
        year, quarter = today.year, (today.month + 2) // 3
        if p == "last_quarter":
            year, quarter = (year - 1, 4) if quarter == 1 else (year, quarter - 1)
        return _quarter_bounds(year, quarter)
    if p == "quarter":
        return _quarter_bounds(int(params.quarter[:4]), int(params.quarter[-1]))
    if p == "custom":
        return params.date_from, params.date_to
    year, month = params.month.split("-")
    return _month_bounds(int(year), int(month))
