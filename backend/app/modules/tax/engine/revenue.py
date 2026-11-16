"""Gom doanh thu lũy kế theo (ngành, cờ giảm VAT) và theo ngành (ADR 5.2 ký hiệu Rev_cum)."""

from collections import defaultdict
from collections.abc import Iterable
from decimal import Decimal

from app.modules.tax.engine.decimals import ZERO
from app.modules.tax.engine.types import RevenueBucket

Cell = tuple[str, bool]


def buckets_upto(buckets: Iterable[RevenueBucket], quarter: int) -> list[RevenueBucket]:
    return [bucket for bucket in buckets if bucket.quarter <= quarter]


def cumulative_by_cell(buckets: Iterable[RevenueBucket]) -> dict[Cell, Decimal]:
    totals: dict[Cell, Decimal] = defaultdict(Decimal)
    for bucket in buckets:
        totals[(bucket.industry_code, bucket.is_vat_reduced_20)] += bucket.revenue
    return dict(totals)


def cumulative_by_industry(cells: dict[Cell, Decimal]) -> dict[str, Decimal]:
    totals: dict[str, Decimal] = defaultdict(Decimal)
    for (industry_code, _), revenue in cells.items():
        totals[industry_code] += revenue
    return dict(totals)


def total_revenue(cells: dict[Cell, Decimal]) -> Decimal:
    return sum(cells.values(), ZERO)
