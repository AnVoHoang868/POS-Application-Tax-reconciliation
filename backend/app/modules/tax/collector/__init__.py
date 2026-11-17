"""Collector M11: nơi DUY NHẤT của M11 đọc bảng nguồn của M1, M2, M5, M8, M9 (ADR-M11-0001 2.2, 6).

Mọi hàm nhận `(db, store_id, ...)`, chỉ SELECT trong giao dịch của người gọi, lọc `store_id` ở mọi truy vấn.
"""
from app.modules.tax.collector.costs import collect_cogs
from app.modules.tax.collector.digest import collect_source_digests
from app.modules.tax.collector.expenses import (
    collect_expense_groups, collect_group_a_total, get_expense_document,
)
from app.modules.tax.collector.products import collect_products_in_industries
from app.modules.tax.collector.revenue import collect_revenue_buckets
from app.modules.tax.collector.settlement import collect_settlement
from app.modules.tax.collector.snapshot_check import count_snapshot_mismatches

__all__ = [
    "collect_cogs", "collect_expense_groups", "collect_group_a_total", "collect_products_in_industries", "collect_revenue_buckets",
    "collect_settlement", "collect_source_digests", "count_snapshot_mismatches", "get_expense_document",
]
