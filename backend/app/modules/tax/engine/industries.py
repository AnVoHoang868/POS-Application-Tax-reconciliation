"""Ngành không dùng được trong v1: chưa hỗ trợ hoặc chưa xác minh VAT (spec 3.2, ADR 5.4)."""

from collections.abc import Iterable, Mapping

from app.modules.tax.engine.types import IndustryRateIn, RevenueBucket, RuleSetIn


# Ngành có tính được thuế ở v1 không: được hỗ trợ và đã có tỷ lệ GTGT.
def is_computable(rate: IndustryRateIn) -> bool:
    """Ngành có số thuế trong v1: được hỗ trợ và đã có thuế suất GTGT."""
    return rate.supported_v1 and rate.vat_rate is not None


# Lọc ra các mã ngành tính được thuế.
def computable_codes(rates: Mapping[str, IndustryRateIn], codes: Iterable[str]) -> set[str]:
    return {code for code in codes if is_computable(rates[code])}


# Các ngành có doanh thu nhưng chưa được hỗ trợ; dùng để sinh cảnh báo chặn.
def unsupported_industries(buckets: Iterable[RevenueBucket], rules: RuleSetIn) -> set[str]:
    return {b.industry_code for b in buckets if b.revenue != 0 and not rules.rates[b.industry_code].supported_v1}


# Các ngành có doanh thu nhưng chưa có tỷ lệ GTGT; dùng để sinh cảnh báo chặn.
def unverified_vat_industries(buckets: Iterable[RevenueBucket], rules: RuleSetIn) -> set[str]:
    return {b.industry_code for b in buckets if b.revenue != 0 and rules.rates[b.industry_code].vat_rate is None}
