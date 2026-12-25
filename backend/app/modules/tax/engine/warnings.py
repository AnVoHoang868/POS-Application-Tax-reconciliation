"""Cảnh báo của engine (ADR 5.4). Thứ tự: theo quý tăng dần, rồi code, rồi params."""

from collections.abc import Iterable, Sequence
from decimal import Decimal

from app.modules.tax.engine.codes import ParamCode, PitMethod, ProvisionalMode, ReductionCode, WarningCode
from app.modules.tax.engine.decimals import ZERO
from app.modules.tax.engine.industries import unsupported_industries, unverified_vat_industries
from app.modules.tax.engine.state import QuarterState
from app.modules.tax.engine.types import (
    ProfileIn,
    QuarterOut,
    RevenueBucket,
    RuleSetIn,
    Severity,
    TaxWarning,
)
from app.modules.tax.engine.vat import reduction_block_reason


# Cảnh báo ngưỡng doanh thu: gần hoặc vượt 1 tỷ (và trần 3 tỷ của phương pháp %); mỗi loại chỉ báo một lần ở
# quý đầu tiên thỏa điều kiện.
def _threshold_warnings(
    totals: Sequence[Decimal], rules: RuleSetIn, profile: ProfileIn
) -> list[TaxWarning]:
    """Cảnh báo ngưỡng 1 tỷ và 3 tỷ; các mức "gần" và "vượt" chỉ báo ở quý đầu tiên thỏa."""
    exempt = rules.params[ParamCode.EXEMPT_THRESHOLD]
    pct_max = rules.params[ParamCode.PCT_METHOD_MAX]
    ratio = rules.params[ParamCode.WARN_RATIO]
    found: list[TaxWarning] = []
    seen: set[WarningCode] = set()

    def first_time(code: WarningCode) -> bool:
        if code in seen:
            return False
        seen.add(code)
        return True

    for quarter, total in enumerate(totals, start=1):
        # "Gần ngưỡng" không báo lại sau khi một quý trước đã vượt chính ngưỡng đó (vd. hàng trả kéo lùi).
        near_exempt = ratio * exempt <= total <= exempt and WarningCode.EXEMPT_THRESHOLD_EXCEEDED not in seen
        near_pct_max = ratio * pct_max <= total <= pct_max and WarningCode.OVER_PCT_MAX not in seen
        if near_exempt and first_time(WarningCode.NEAR_EXEMPT_THRESHOLD):
            found.append(TaxWarning(WarningCode.NEAR_EXEMPT_THRESHOLD, Severity.WARNING, quarter))
        if total > exempt and first_time(WarningCode.EXEMPT_THRESHOLD_EXCEEDED):
            found.append(
                TaxWarning(WarningCode.EXEMPT_THRESHOLD_EXCEEDED, Severity.WARNING, quarter, {"quarter": str(quarter)})
            )
        if near_pct_max and first_time(WarningCode.NEAR_PCT_MAX):
            found.append(TaxWarning(WarningCode.NEAR_PCT_MAX, Severity.WARNING, quarter))
        if total > pct_max and first_time(WarningCode.OVER_PCT_MAX):
            forced = profile.pit_method == PitMethod.REVENUE_PERCENT
            params = {"method_forced_next_year": str(forced).lower()}
            found.append(TaxWarning(WarningCode.OVER_PCT_MAX, Severity.WARNING, quarter, params))
    return found


# Cảnh báo thông tin: cả năm không vượt 1 tỷ, hoặc đã vượt rồi quay về dưới 1 tỷ do trả hàng (thuế đã nộp
# thành nộp thừa).
def _exempt_status_warnings(totals: Sequence[Decimal], rules: RuleSetIn) -> list[TaxWarning]:
    """Information only: where the year stands against the exempt threshold when the household owes no tax.

    YEAR_WITHIN_EXEMPT: cumulative revenue never passed the threshold (ND68 Điều 8: the household notifies its yearly
    revenue on 01/TKN-CNKD instead of filing quarterly returns). REVENUE_BACK_UNDER_EXEMPT: it passed the threshold and
    then fell back under it (returns), so tax paid in earlier quarters is overpaid (ND68 Điều 12). Whether that quarter's
    return must still be filed has no official guidance, so neither warning blocks anything."""
    exempt = rules.params[ParamCode.EXEMPT_THRESHOLD]
    if not totals:
        return []
    exceeded_before = False
    for quarter, total in enumerate(totals, start=1):
        if exceeded_before and total <= exempt:
            return [TaxWarning(WarningCode.REVENUE_BACK_UNDER_EXEMPT, Severity.INFO, quarter)]
        exceeded_before = exceeded_before or total > exempt
    if not exceeded_before and totals[-1] > ZERO:
        return [TaxWarning(WarningCode.YEAR_WITHIN_EXEMPT, Severity.INFO, len(totals))]
    return []


# Cảnh báo gần hoặc vượt trần doanh thu của chương trình giảm 30% TNCN.
def _pit_reduction_limit_warnings(
    totals: Sequence[Decimal], profile: ProfileIn, rules: RuleSetIn
) -> list[TaxWarning]:
    """30% PIT cut vs the yearly revenue cap: one warning at the first quarter near it, one at the first quarter over it.

    Only when the cut is switched on and the tax year is inside the program. Once cumulative revenue passes the cap the
    engine stops applying the cut and the quarter's period figure carries the pay-back (declared on Mẫu 03)."""
    program = rules.reductions.get(ReductionCode.PIT_REDUCTION_30)
    if not profile.pit_reduction_enabled or program is None:
        return []
    if not program.valid_from.year <= profile.tax_year <= program.valid_to.year:
        return []
    cap = rules.params[ParamCode.PIT_REDUCTION_MAX_REVENUE]
    ratio = rules.params[ParamCode.WARN_RATIO]
    found: list[TaxWarning] = []
    lost = near = False
    for quarter, total in enumerate(totals, start=1):
        if total > cap and not lost:
            lost = True
            found.append(TaxWarning(WarningCode.PIT_REDUCTION_LOST, Severity.WARNING, quarter, {"quarter": str(quarter)}))
        elif ratio * cap <= total <= cap and not near and not lost:
            near = True
            found.append(TaxWarning(WarningCode.PIT_REDUCTION_NEAR_LIMIT, Severity.WARNING, quarter))
    return found


# Cảnh báo quý có số thuế hoặc doanh thu ròng âm (do trả hàng); số âm vẫn hiển thị nguyên.
def _negative_warnings(quarters: Iterable[QuarterOut]) -> list[TaxWarning]:
    """Số quý âm hiển thị nguyên, không đưa về 0 (spec 3.4); doanh thu ròng âm chỉ là thông tin."""
    checks = (
        ("vat_period", WarningCode.NEGATIVE_QUARTER_VAT, Severity.WARNING),
        ("pit_period", WarningCode.NEGATIVE_QUARTER_PIT, Severity.WARNING),
        ("provisional_period", WarningCode.NEGATIVE_QUARTER_PROVISIONAL, Severity.WARNING),
        ("revenue_period", WarningCode.NEGATIVE_NET_REVENUE, Severity.INFO),
    )
    found: list[TaxWarning] = []
    for out in quarters:
        for attribute, code, severity in checks:
            value = getattr(out, attribute)
            if value is not None and value < 0:
                found.append(TaxWarning(code, severity, out.quarter))
    return found


# Cảnh báo mức chặn cho ngành chưa hỗ trợ hoặc chưa có tỷ lệ GTGT, báo ở quý đầu tiên có doanh thu.
def _industry_warnings(buckets: Sequence[RevenueBucket], rules: RuleSetIn) -> list[TaxWarning]:
    """Mỗi ngành không dùng được báo một lần, ở quý đầu tiên có doanh thu."""
    found: list[TaxWarning] = []
    checks = (
        (WarningCode.UNSUPPORTED_INDUSTRY, unsupported_industries),
        (WarningCode.VAT_RATE_UNVERIFIED, unverified_vat_industries),
    )
    for code, finder in checks:
        for industry in sorted(finder(buckets, rules)):
            mine = [b for b in buckets if b.industry_code == industry and b.revenue != 0]
            revenue = sum((b.revenue for b in mine), ZERO)
            params = {"industry_code": industry, "revenue": str(revenue)}
            found.append(TaxWarning(code, Severity.BLOCKING, min(b.quarter for b in mine), params))
    return found


# Cảnh báo thông tin khi dòng có cờ giảm 20% nhưng không được áp, kèm lý do.
def _reduction_warnings(
    buckets: Sequence[RevenueBucket], profile: ProfileIn, rules: RuleSetIn
) -> list[TaxWarning]:
    found: list[TaxWarning] = []
    seen: set[tuple[int, str]] = set()
    for bucket in buckets:
        reason = reduction_block_reason(profile, rules, bucket.quarter)
        key = (bucket.quarter, bucket.industry_code)
        if bucket.is_vat_reduced_20 and bucket.revenue != 0 and reason and key not in seen:
            seen.add(key)
            params = {"industry_code": bucket.industry_code, "reason": reason}
            found.append(TaxWarning(WarningCode.VAT_REDUCTION_NOT_APPLIED, Severity.INFO, bucket.quarter, params))
    return found


# Khóa sắp xếp cảnh báo: theo quý, rồi mã, rồi tham số, để kết quả luôn ổn định.
def _sort_key(warning: TaxWarning) -> tuple[int, str, tuple[tuple[str, str], ...]]:
    return warning.quarter or 0, str(warning.code), tuple(sorted(warning.params.items()))


# Gộp cảnh báo của tất cả các quý và cảnh báo bổ sung rồi sắp xếp.
def collect_warnings(
    profile: ProfileIn,
    rules: RuleSetIn,
    states: Sequence[QuarterState],
    quarters: Sequence[QuarterOut],
    extra: Iterable[TaxWarning] = (),
) -> tuple[TaxWarning, ...]:
    """Gộp cảnh báo của các quý với `extra` (cảnh báo quyết toán), rồi sắp thứ tự."""
    buckets = states[-1].buckets
    found = _threshold_warnings([state.total for state in states], rules, profile)
    found += _pit_reduction_limit_warnings([state.total for state in states], profile, rules)
    found += _exempt_status_warnings([state.total for state in states], rules)
    found += _negative_warnings(quarters)
    found += _industry_warnings(buckets, rules)
    found += _reduction_warnings(buckets, profile, rules)
    if profile.pit_method == PitMethod.PROFIT_BASED and profile.provisional_mode != ProvisionalMode.NONE:
        found.append(TaxWarning(WarningCode.PROVISIONAL_IS_SUGGESTION, Severity.INFO, quarters[0].quarter))
    found += extra
    return tuple(sorted(found, key=_sort_key))
