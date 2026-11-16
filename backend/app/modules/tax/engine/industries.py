"""Ngành không dùng được trong v1: chưa hỗ trợ hoặc chưa xác minh VAT (spec 3.2, ADR 5.4)."""

from collections.abc import Iterable

from app.modules.tax.engine.types import RevenueBucket, RuleSetIn


def unsupported_industries(buckets: Iterable[RevenueBucket], rules: RuleSetIn) -> set[str]:
    return {b.industry_code for b in buckets if b.revenue != 0 and not rules.rates[b.industry_code].supported_v1}


def unverified_vat_industries(buckets: Iterable[RevenueBucket], rules: RuleSetIn) -> set[str]:
    return {b.industry_code for b in buckets if b.revenue != 0 and rules.rates[b.industry_code].vat_rate is None}
