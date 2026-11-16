"""Thuế GTGT lũy kế và giảm 20% (spec 3.4, ADR 5.2 bước 1-2)."""

from collections.abc import Iterable
from decimal import Decimal

from app.modules.tax.engine.codes import ReductionCode
from app.modules.tax.engine.decimals import ONE, ZERO
from app.modules.tax.engine.industries import is_computable
from app.modules.tax.engine.periods import quarter_first_day, quarter_last_day
from app.modules.tax.engine.types import ProfileIn, RevenueBucket, RuleSetIn

REASON_PROFILE_DISABLED = "PROFILE_DISABLED"
REASON_PROGRAM_MISSING = "PROGRAM_MISSING"
REASON_OUT_OF_VALIDITY = "OUT_OF_VALIDITY"


def reduction_block_reason(profile: ProfileIn, rules: RuleSetIn, quarter: int) -> str | None:
    """Lý do chưa được giảm VAT 20% cho doanh thu của `quarter`; None nghĩa là được giảm.

    Quý phải nằm trọn trong hiệu lực của chương trình (ADR 5.2 bước 1). Ngày hiệu lực
    nằm trong `rules.reductions`, engine không đọc giờ hệ thống."""
    if not profile.vat_reduction_enabled:
        return REASON_PROFILE_DISABLED
    program = rules.reductions.get(ReductionCode.VAT_REDUCTION_20)
    if program is None:
        return REASON_PROGRAM_MISSING
    starts = quarter_first_day(profile.tax_year, quarter)
    ends = quarter_last_day(profile.tax_year, quarter)
    if starts < program.valid_from or ends > program.valid_to:
        return REASON_OUT_OF_VALIDITY
    return None


def bucket_vat_exact(bucket: RevenueBucket, profile: ProfileIn, rules: RuleSetIn) -> Decimal:
    """VAT chưa làm tròn của một bucket; hệ số giảm theo quý của chính bucket."""
    rate = rules.rates[bucket.industry_code].vat_rate
    if rate is None:
        raise ValueError(f"ngành {bucket.industry_code} chưa có vat_rate")
    if bucket.is_vat_reduced_20 and reduction_block_reason(profile, rules, bucket.quarter) is None:
        rate *= ONE - rules.reductions[ReductionCode.VAT_REDUCTION_20].rate
    return rate * bucket.revenue


def vat_exact(buckets: Iterable[RevenueBucket], profile: ProfileIn, rules: RuleSetIn) -> Decimal:
    """Chỉ cộng bucket của ngành có số thuế (`is_computable`); ngành lạ không có VAT trong v1."""
    return sum((bucket_vat_exact(b, profile, rules) for b in buckets if is_computable(rules.rates[b.industry_code])),
               ZERO)
