"""4 ca vàng của spec 3.8 / ADR 5.5, khớp từng đồng. Không cần DB."""

import pytest
from tax_engine_fixtures import (
    D,
    DISTRIBUTION,
    SERVICE,
    TR,
    TY,
    hkd_rules,
    inputs,
    multi_industry_rules,
    profile,
    quarterly,
    warning_codes,
)

from app.modules.tax.engine.codes import WarningCode
from app.modules.tax.engine.compute import ENGINE_VERSION, compute
from app.modules.tax.engine.types import SettlementIn


def _rows(result, *attrs):
    return [tuple(getattr(q, a) for a in attrs) for q in result.quarters]


@pytest.mark.parametrize("pit_reduction", [False, True])
def test_case_a_under_one_billion_has_no_tax(pit_reduction):
    buckets = quarterly(200 * TR, 200 * TR, 200 * TR, 200 * TR)
    result = compute(profile(pit_reduction=pit_reduction), hkd_rules(), inputs(buckets))

    assert _rows(result, "revenue_cum") == [(200 * TR,), (400 * TR,), (600 * TR,), (800 * TR,)]
    assert _rows(result, "vat_cum", "vat_period", "pit_cum", "pit_period") == [(0, 0, 0, 0)] * 4
    assert _rows(result, "pit_after_reduction_cum") == [(0,)] * 4
    assert warning_codes(result, 4) == [WarningCode.NEAR_EXEMPT_THRESHOLD, WarningCode.YEAR_WITHIN_EXEMPT]
    assert warning_codes(result) == [WarningCode.NEAR_EXEMPT_THRESHOLD, WarningCode.YEAR_WITHIN_EXEMPT]
    assert not result.blocked
    assert result.engine_version == ENGINE_VERSION


def test_case_b_percent_method_matches_spec_table():
    buckets = quarterly(400 * TR, 500 * TR, 600 * TR, 500 * TR)
    result = compute(profile(pit_reduction=True), hkd_rules(), inputs(buckets))

    assert _rows(result, "revenue_cum") == [(400 * TR,), (900 * TR,), (1500 * TR,), (2000 * TR,)]
    assert _rows(result, "vat_cum", "vat_period") == [(0, 0), (0, 0), (15_000_000, 15_000_000), (20_000_000, 5_000_000)]
    assert _rows(result, "pit_cum", "pit_period") == [(0, 0), (0, 0), (2_500_000, 2_500_000), (5_000_000, 2_500_000)]
    assert _rows(result, "pit_after_reduction_cum", "pit_after_reduction_period") == [
        (0, 0),
        (0, 0),
        (1_750_000, 1_750_000),
        (3_500_000, 1_750_000),
    ]
    assert warning_codes(result, 2) == [WarningCode.NEAR_EXEMPT_THRESHOLD]
    assert warning_codes(result, 3) == [WarningCode.EXEMPT_THRESHOLD_EXCEEDED]
    assert warning_codes(result, 1) == warning_codes(result, 4) == []
    assert all(q.provisional_cum is None for q in result.quarters)
    assert result.settlement is None


def test_case_c_multi_industry_deducts_one_billion_from_highest_rate_first():
    buckets = quarterly(1200 * TR, industry=DISTRIBUTION) + quarterly(600 * TR, industry=SERVICE)
    result = compute(profile(), multi_industry_rules(), inputs(buckets, through=1))

    quarter = result.quarters[0]
    assert quarter.vat_cum == 42_000_000  # 12.000.000 + 30.000.000
    assert quarter.pit_cum == 4_000_000  # (1,2 tỷ - 0,4 tỷ) x 0,5%; dịch vụ được trừ hết 0,6 tỷ trước
    by_industry = {line.industry_code: line for line in quarter.lines}
    assert by_industry[SERVICE].pit_taxable_revenue == 0
    assert by_industry[DISTRIBUTION].pit_taxable_revenue == 800 * TR
    assert not result.blocked


def test_case_c_with_real_rule_set_is_blocked_as_unsupported_industry():
    buckets = quarterly(1200 * TR, industry=DISTRIBUTION) + quarterly(600 * TR, industry=SERVICE)
    result = compute(profile(), hkd_rules(), inputs(buckets, through=1))

    assert result.blocked
    q = result.quarters[0]                      # ngưỡng và khoản trừ tính trên toàn bộ 1,8 tỷ; thuế chỉ phần DISTRIBUTION
    assert q.computed is True and q.partial is True and q.revenue_cum == 1800 * TR
    assert q.vat_cum == 12_000_000 and q.pit_cum == 4_000_000     # trừ 1 tỷ: SERVICE 600tr trước, DISTRIBUTION 400tr
    service_line = next(line for line in q.lines if line.industry_code == SERVICE)
    assert service_line.vat_cum is None and service_line.pit_cum is None and service_line.revenue_cum == 600 * TR
    (warning,) = [w for w in result.warnings if w.code == WarningCode.UNSUPPORTED_INDUSTRY]
    assert warning.params["industry_code"] == SERVICE


D_BUCKETS = quarterly(900 * TR, 700 * TR, 800 * TR, 600 * TR)


def _case_d(pit_reduction: bool, paid: int):
    settlement = SettlementIn(cogs=D(2 * TY), expense_groups={"D": D(400 * TR)}, pit_provisional_paid=D(paid))
    return compute(
        profile(method="PROFIT_BASED", pit_reduction=pit_reduction),
        hkd_rules(),
        inputs(D_BUCKETS, settlement=settlement),
    )


def test_case_d_vat_and_provisional_without_reduction():
    result = _case_d(False, 15_000_000)

    assert _rows(result, "revenue_cum") == [(900 * TR,), (1600 * TR,), (2400 * TR,), (3000 * TR,)]
    assert _rows(result, "vat_cum") == [(0,), (16_000_000,), (24_000_000,), (30_000_000,)]
    assert _rows(result, "vat_period") == [(0,), (16_000_000,), (8_000_000,), (6_000_000,)]
    assert _rows(result, "provisional_cum") == [(0,), (8_000_000,), (12_000_000,), (15_000_000,)]
    assert _rows(result, "provisional_period") == [(0,), (8_000_000,), (4_000_000,), (3_000_000,)]
    assert all(q.pit_cum is None for q in result.quarters)
    assert warning_codes(result, 1) == [WarningCode.NEAR_EXEMPT_THRESHOLD, WarningCode.PROVISIONAL_IS_SUGGESTION]
    assert warning_codes(result, 2) == [WarningCode.EXEMPT_THRESHOLD_EXCEEDED]
    assert warning_codes(result, 3) == [WarningCode.NEAR_PCT_MAX]
    assert warning_codes(result, 4) == []
    assert not result.blocked

    s = result.settlement
    assert (s.l09, s.l10, s.l11, s.l12, s.l13, s.l13a) == (3 * TY, 2400 * TR, 600 * TR, D("0.15"), 90_000_000, 0)
    assert s.l10_groups == {"A": 2 * TY, "B": 0, "C": 0, "D": 400 * TR, "DD": 0, "E": 0}
    assert (s.l14, s.l15, s.l16) == (0, 15_000_000, 0)
    assert (s.l17, s.l18, s.l19, s.l20) == (75_000_000, 0, 75_000_000, 0)


def test_case_d_with_thirty_percent_reduction():
    result = _case_d(True, 10_500_000)

    assert _rows(result, "provisional_after_reduction_cum") == [(0,), (5_600_000,), (8_400_000,), (10_500_000,)]
    assert _rows(result, "provisional_after_reduction_period") == [(0,), (5_600_000,), (2_800_000,), (2_100_000,)]
    assert sum(q.provisional_after_reduction_period for q in result.quarters) == 10_500_000

    s = result.settlement
    assert (s.l13, s.l13a, s.l15) == (90_000_000, 27_000_000, 10_500_000)
    assert (s.l17, s.l18, s.l19, s.l20) == (52_500_000, 0, 52_500_000, 0)


def test_case_d_vat_is_not_affected_by_reduction_flag_or_method():
    plain = _case_d(False, 15_000_000)
    reduced = _case_d(True, 10_500_000)
    percent = compute(profile(method="REVENUE_PERCENT", pit_reduction=True), hkd_rules(), inputs(D_BUCKETS))
    assert _rows(plain, "vat_cum") == _rows(reduced, "vat_cum") == _rows(percent, "vat_cum")
    assert _rows(plain, "vat_period") == _rows(percent, "vat_period")
