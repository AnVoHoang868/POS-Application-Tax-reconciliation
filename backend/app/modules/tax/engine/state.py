"""Trạng thái lũy kế của một quý, dựng một lần rồi dùng lại (ADR 5.2 ký hiệu Rev_cum, R(q))."""

from collections.abc import Iterable
from dataclasses import dataclass
from decimal import Decimal

from app.modules.tax.engine.decimals import ZERO
from app.modules.tax.engine.pit import taxable_revenue_by_industry
from app.modules.tax.engine.revenue import (
    Cell,
    buckets_upto,
    cumulative_by_cell,
    cumulative_by_industry,
    total_revenue,
)
from app.modules.tax.engine.types import RevenueBucket, RuleSetIn


@dataclass(frozen=True, slots=True)
class QuarterState:
    quarter: int
    buckets: tuple[RevenueBucket, ...]  # bucket của các quý <= quarter
    cells: dict[Cell, Decimal]  # luôn có ô (ngành, False) cho mọi ngành có bucket
    by_industry: dict[str, Decimal]
    total: Decimal  # R(q), chưa làm tròn
    taxable: dict[str, Decimal]  # doanh thu tính TNCN % theo ngành, sau khoản trừ 1 tỷ


# Dựng trạng thái lũy kế đến hết quý q: cộng bucket từ quý 1 đến q, tính tổng doanh thu và doanh thu chịu
# TNCN. Dựng một lần cho mỗi quý rồi dùng chung cho các hàm tính thuế.
def build_state(rules: RuleSetIn, buckets: Iterable[RevenueBucket], quarter: int) -> QuarterState:
    upto = tuple(buckets_upto(buckets, quarter))
    cells = cumulative_by_cell(upto)
    for industry_code in {code for code, _ in cells}:
        cells.setdefault((industry_code, False), ZERO)
    by_industry = cumulative_by_industry(cells)
    total = total_revenue(cells)
    taxable = taxable_revenue_by_industry(by_industry, rules, total)
    return QuarterState(quarter, upto, cells, by_industry, total, taxable)
