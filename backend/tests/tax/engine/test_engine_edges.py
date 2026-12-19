"""Ca biên của engine thuế: ngưỡng, làm tròn, hàng trả, giảm thuế, vượt 3 tỷ, quyết toán. Không cần DB."""

from dataclasses import replace
from datetime import date

import pytest
from tax_engine_fixtures import (
    D,
    DISTRIBUTION,
    LEASING,
    SERVICE,
    TR,
    TY,
    hkd_rules,
    inputs,
    profile,
    quarterly,
    warning_codes,
)

from app.modules.tax.engine.allocation import allocate_deduction
from app.modules.tax.engine.codes import WarningCode
from app.modules.tax.engine.compute import compute
from app.modules.tax.engine.pit import reduction_applies
from app.modules.tax.engine.types import ReductionIn, RevenueBucket, SettlementIn, Severity


def _q1(amount: int, **profile_kwargs):
    return compute(profile(**profile_kwargs), hkd_rules(), inputs(quarterly(amount), through=1)).quarters[0]


# --- ngưỡng và làm tròn ---------------------------------------------------------------


def test_exactly_one_billion_is_exempt():
    q = _q1(TY)
    assert (q.vat_cum, q.pit_cum) == (0, 0)


def test_one_dong_over_threshold_taxes_whole_revenue_for_vat():
    q = _q1(TY + 1)
    assert q.vat_cum == 10_000_000  # 10.000.000,01 làm tròn xuống
    assert q.pit_cum == 0  # 1 đồng x 0,5% = 0,005


@pytest.mark.parametrize(
    ("revenue", "vat", "pit"),
    [
        (TY + 50, 10_000_001, 0),  # VAT 10.000.000,5 làm tròn lên; PIT 0,25
        (TY + 100, 10_000_001, 1),  # PIT 0,5 làm tròn lên
    ],
)
def test_half_up_rounding_once_on_cumulative(revenue, vat, pit):
    q = _q1(revenue)
    assert (q.vat_cum, q.pit_cum) == (vat, pit)


def test_fractional_revenue_is_not_rounded_before_tax():
    # 1.000.000.049,9 x 1% = 10.000.000,499 -> 10.000.000. Làm tròn doanh thu trước (…050) sẽ ra 10.000.001.
    bucket = RevenueBucket(DISTRIBUTION, 1, False, D("1000000049.9"))
    result = compute(profile(), hkd_rules(), inputs((bucket,), 1))
    assert result.quarters[0].vat_cum == 10_000_000


def test_quarter_figures_are_difference_of_rounded_cumulatives():
    # Q1: VAT 10.000.000,5 -> 10.000.001. Q2: lũy kế 1.000.000.100 x 1% = 10.000.001,0 -> 10.000.001.
    # Làm tròn riêng từng quý sẽ ra Q2 = round(0,5) = 1; làm tròn lũy kế cho Q2 = 0.
    result = compute(profile(), hkd_rules(), inputs(quarterly(TY + 50, 50), through=2))
    q1, q2 = result.quarters[:2]
    assert (q1.vat_cum, q2.vat_cum, q2.vat_period) == (10_000_001, 10_000_001, 0)


# --- hàng trả lại, VAT quý âm -------------------------------------------------------------


def test_negative_quarter_when_return_drops_cumulative_below_threshold():
    result = compute(profile(), hkd_rules(), inputs(quarterly(0, 0, 1100 * TR, -200 * TR)))
    q3, q4 = result.quarters[2:]
    assert (q3.vat_cum, q3.pit_cum) == (11_000_000, 500_000)
    assert (q4.vat_cum, q4.vat_period) == (0, -11_000_000)
    assert (q4.pit_cum, q4.pit_period) == (0, -500_000)
    assert warning_codes(result, 4) == [
        WarningCode.NEGATIVE_NET_REVENUE,
        WarningCode.NEGATIVE_QUARTER_PIT,
        WarningCode.NEGATIVE_QUARTER_VAT,
        WarningCode.REVENUE_BACK_UNDER_EXEMPT,
    ]
    info_codes = {WarningCode.NEGATIVE_NET_REVENUE, WarningCode.REVENUE_BACK_UNDER_EXEMPT}
    negatives = [w for w in result.warnings if w.quarter == 4 and w.code not in info_codes]
    assert all(w.severity == Severity.WARNING for w in negatives)


# --- giảm VAT 20% ------------------------------------------------------------------------


def _reduced_q4(**profile_kwargs):
    return compute(
        profile(**profile_kwargs), hkd_rules(), inputs(quarterly(0, 0, 0, 2 * TY, reduced=True))
    )


def test_vat_reduction_20_applies_when_enabled_and_in_validity():
    result = _reduced_q4(vat_reduction=True)
    assert result.quarters[3].vat_cum == 16_000_000
    assert WarningCode.VAT_REDUCTION_NOT_APPLIED not in warning_codes(result)


def test_vat_reduction_20_off_by_profile_flag():
    result = _reduced_q4(vat_reduction=False)
    assert result.quarters[3].vat_cum == 20_000_000
    (warning,) = [w for w in result.warnings if w.code == WarningCode.VAT_REDUCTION_NOT_APPLIED]
    assert (warning.severity, warning.quarter, warning.params["reason"]) == (Severity.INFO, 4, "PROFILE_DISABLED")


def test_vat_reduction_20_expired_after_program_end():
    result = _reduced_q4(vat_reduction=True, year=2027)
    assert result.quarters[3].vat_cum == 20_000_000
    (warning,) = [w for w in result.warnings if w.code == WarningCode.VAT_REDUCTION_NOT_APPLIED]
    assert warning.params["reason"] == "OUT_OF_VALIDITY"


def test_vat_reduction_20_uses_each_buckets_own_quarter_validity():
    rules = hkd_rules()
    short = ReductionIn("VAT_REDUCTION_20", D("0.20"), date(2026, 1, 1), date(2026, 9, 30))
    rules = replace(rules, reductions={**rules.reductions, "VAT_REDUCTION_20": short})
    buckets = quarterly(0, 0, 1 * TY, 1 * TY, reduced=True)  # Q3 trong hạn, Q4 hết hạn
    result = compute(profile(vat_reduction=True), rules, inputs(buckets))
    assert result.quarters[3].vat_cum == 8_000_000 + 10_000_000
    assert warning_codes(result, 4) == [WarningCode.EXEMPT_THRESHOLD_EXCEEDED, WarningCode.VAT_REDUCTION_NOT_APPLIED]


def test_vat_reduction_20_mixes_reduced_and_full_rate_revenue():
    buckets = quarterly(0, 0, 0, 1 * TY, reduced=True) + quarterly(0, 0, 0, 1 * TY)
    result = compute(profile(vat_reduction=True), hkd_rules(), inputs(buckets))
    assert result.quarters[3].vat_cum == 8_000_000 + 10_000_000
    assert {(line.is_vat_reduced_20, line.vat_cum) for line in result.quarters[3].lines} == {
        (True, 8_000_000),
        (False, 10_000_000),
    }


def test_vat_reduction_20_missing_program_is_not_applied():
    rules = replace(hkd_rules(), reductions={})
    result = compute(profile(vat_reduction=True), rules, inputs(quarterly(0, 0, 0, 2 * TY, reduced=True)))
    assert result.quarters[3].vat_cum == 20_000_000
    (warning,) = [w for w in result.warnings if w.code == WarningCode.VAT_REDUCTION_NOT_APPLIED]
    assert warning.params["reason"] == "PROGRAM_MISSING"


# --- giảm 30% TNCN -----------------------------------------------------------------------


@pytest.mark.parametrize(
    ("year", "enabled", "expected_after"),
    [
        (2026, True, 3_500_000),
        (2027, True, 3_500_000),
        (2028, True, 5_000_000),  # ngoài kỳ 2026-2027
        (2025, True, 5_000_000),
        (2026, False, 5_000_000),  # tắt bằng cờ hồ sơ
    ],
)
def test_pit_reduction_30_by_tax_year_and_flag(year, enabled, expected_after):
    result = compute(
        profile(year=year, pit_reduction=enabled), hkd_rules(), inputs(quarterly(400 * TR, 500 * TR, 600 * TR, 500 * TR))
    )
    last = result.quarters[3]
    assert (last.pit_cum, last.pit_after_reduction_cum) == (5_000_000, expected_after)


def test_pit_reduction_30_applies_to_rounded_cumulative():
    # Quyết định A (spec 3.7): sau giảm = round(PIT_cum đã làm tròn x 0,7); lệch có chủ ý so với ADR 5.2 bước 4.
    q = _q1(TY + 100, pit_reduction=True)  # PIT 0,5 -> 1 -> round(0,7) = 1 (ADR cũ cho 0)
    assert (q.pit_cum, q.pit_after_reduction_cum) == (1, 1)
    q = _q1(TY + 3000, pit_reduction=True)  # PIT 15 -> round(10,5) = 11
    assert (q.pit_cum, q.pit_after_reduction_cum) == (15, 11)


def test_pit_reduction_30_not_applied_above_revenue_cap():
    rules = hkd_rules()
    assert reduction_applies(profile(pit_reduction=True), rules, D(10 * TY)) is True
    assert reduction_applies(profile(pit_reduction=True), rules, D(10 * TY + 1)) is False


# --- vượt 3 tỷ, ngành không hỗ trợ ----------------------------------------------------------


def test_exactly_three_billion_is_still_computed():
    q = _q1(3 * TY)
    assert q.computed and q.pit_cum == 10_000_000


@pytest.mark.parametrize(("method", "forced"), [("REVENUE_PERCENT", "true"), ("PROFIT_BASED", "false")])
def test_over_three_billion_is_computed_and_only_warns(method, forced):
    # ND68 Điều 4.5.d: the profit method is required from the NEXT year, so the quarter is still computed.
    result = compute(profile(method=method), hkd_rules(), inputs(quarterly(3 * TY + 1), through=1))
    q = result.quarters[0]
    assert q.computed is True
    assert q.vat_cum == 30_000_000 and q.vat_period == 30_000_000
    assert not result.blocked
    (warning,) = [w for w in result.warnings if w.code == WarningCode.OVER_PCT_MAX]
    assert warning.severity == Severity.WARNING
    assert warning.params["method_forced_next_year"] == forced


def test_settlement_is_skipped_when_over_three_billion():
    settlement = SettlementIn(D(0), {}, D(0))
    result = compute(
        profile(method="PROFIT_BASED"), hkd_rules(), inputs(quarterly(0, 0, 0, 3 * TY + 1), settlement=settlement)
    )
    assert result.settlement is None and result.blocked


def test_industry_with_unverified_vat_rate_is_blocked_with_both_warnings():
    result = compute(profile(), hkd_rules(), inputs(quarterly(2 * TY, industry=LEASING), through=1))
    codes = warning_codes(result)
    assert WarningCode.VAT_RATE_UNVERIFIED in codes and WarningCode.UNSUPPORTED_INDUSTRY in codes
    assert result.quarters[0].computed is True and result.quarters[0].partial is True
    assert result.quarters[0].vat_cum == 0 and result.blocked


def test_zero_revenue_in_unsupported_industry_does_not_block():
    buckets = quarterly(500 * TR) + quarterly(0, industry=SERVICE)
    result = compute(profile(), hkd_rules(), inputs(buckets, through=1))
    assert result.quarters[0].computed and not result.blocked


# --- tạm nộp theo PROVISIONAL_MODE -----------------------------------------------------------


def test_provisional_mode_none_has_no_figures_and_no_suggestion_note():
    result = compute(profile(method="PROFIT_BASED", mode="NONE"), hkd_rules(), inputs(quarterly(TY, TY)))
    assert all(q.provisional_cum is None and q.provisional_after_reduction_cum is None for q in result.quarters)
    assert WarningCode.PROVISIONAL_IS_SUGGESTION not in warning_codes(result)
    assert result.quarters[1].vat_cum == 20_000_000


def test_provisional_mode_profit_rate_uses_fifteen_percent_of_all_revenue():
    result = compute(
        profile(method="PROFIT_BASED", mode="PROFIT_RATE_ON_REVENUE"), hkd_rules(), inputs(quarterly(900 * TR, 700 * TR), 2)
    )
    assert [q.provisional_cum for q in result.quarters] == [0, 240_000_000]


# --- quyết toán ------------------------------------------------------------------------------


def _settle(revenue, *, cogs=0, groups=None, paid=0, reduction=False, disaster=0):
    settlement = SettlementIn(D(cogs), groups or {}, None if paid is None else D(paid), D(disaster))
    result = compute(
        profile(method="PROFIT_BASED", pit_reduction=reduction),
        hkd_rules(),
        inputs(quarterly(0, 0, 0, revenue), settlement=settlement),
    )
    return result, result.settlement


def test_settlement_without_provisional_paid_is_blocking_and_leaves_balance_lines_empty():
    result, s = _settle(2 * TY, cogs=TY, paid=None)
    assert (s.l13, s.l15, s.l17, s.l18, s.l19, s.l20) == (150_000_000, None, None, None, None, None)
    assert result.blocked and WarningCode.PROVISIONAL_PAID_REQUIRED in warning_codes(result)


def test_settlement_small_amount_is_exempt_up_to_fifty_thousand():
    _, s = _settle(2 * TY, cogs=TY, paid=150_000_000 - 50_000)
    assert (s.l17, s.l18, s.l19) == (50_000, 50_000, 0)
    _, s = _settle(2 * TY, cogs=TY, paid=150_000_000 - 50_001)
    assert (s.l17, s.l18, s.l19) == (50_001, 0, 50_001)


def test_settlement_overpaid_goes_to_line_20():
    _, s = _settle(2 * TY, cogs=TY, paid=160_000_000)
    assert (s.l17, s.l19, s.l20) == (0, 0, 10_000_000)


def test_settlement_disaster_reduction_is_subtracted():
    _, s = _settle(2 * TY, cogs=TY, paid=100_000_000, disaster=20_000_000)
    assert (s.l16, s.l17) == (20_000_000, 30_000_000)


def test_settlement_loss_gives_zero_tax():
    _, s = _settle(2 * TY, cogs=3 * TY, paid=0)
    assert (s.l11, s.l13, s.l13a, s.l17) == (-TY, 0, 0, 0)


def test_settlement_at_or_below_threshold_refunds_whole_provisional():
    result, s = _settle(TY, cogs=TY // 2, paid=1_234_000)
    assert (s.l13, s.l13a, s.l17, s.l19, s.l20) == (0, 0, 0, 0, 1_234_000)
    assert WarningCode.SETTLEMENT_NOT_REQUIRED in warning_codes(result) and not result.blocked


def test_settlement_rounds_each_expense_group_once():
    _, s = _settle(2 * TY, cogs="100.5", groups={"B": D("0.5"), "DD": D("1.4")}, paid=0)
    assert s.l10_groups["A"] == 101 and s.l10_groups["B"] == 1 and s.l10_groups["DD"] == 1
    assert s.l10 == sum(s.l10_groups.values())


def test_settlement_with_revenue_percent_method_raises():
    settlement = SettlementIn(D(0), {}, D(0))
    with pytest.raises(ValueError):
        compute(profile(), hkd_rules(), inputs(quarterly(0, 0, 0, 2 * TY), settlement=settlement))


# --- đầu vào sai cấu trúc ------------------------------------------------------------------------


@pytest.mark.parametrize("through", [0, 5, -1])
def test_through_quarter_out_of_range_raises(through):
    with pytest.raises(ValueError):
        compute(profile(), hkd_rules(), inputs(quarterly(1), through=through))


def test_bucket_quarter_after_through_quarter_raises():
    with pytest.raises(ValueError):
        compute(profile(), hkd_rules(), inputs(quarterly(1, 2), through=1))


def test_unknown_industry_raises():
    with pytest.raises(ValueError):
        compute(profile(), hkd_rules(), inputs(quarterly(1, industry="NOPE"), through=1))


def test_settlement_requires_full_year():
    with pytest.raises(ValueError):
        compute(profile(method="PROFIT_BASED"), hkd_rules(), inputs(quarterly(1), 1, SettlementIn(D(0), {}, D(0))))


def test_unknown_expense_group_raises():
    with pytest.raises(ValueError):
        _settle(2 * TY, groups={"Z": D(1)})


# --- phân bổ khoản trừ ------------------------------------------------------------------------------


def test_allocation_deducts_from_highest_rate_first_and_carries_remainder():
    rates = {"DISTRIBUTION": D("0.005"), SERVICE: D("0.02")}
    revenue = {"DISTRIBUTION": D(1200 * TR), SERVICE: D(600 * TR)}
    assert allocate_deduction(revenue, rates, D(TY)) == {SERVICE: D(600 * TR), "DISTRIBUTION": D(400 * TR)}


def test_allocation_breaks_ties_by_industry_code_and_ignores_negative_revenue():
    rates = {"B": D("0.01"), "A": D("0.01"), "C": D("0.05")}
    revenue = {"A": D(100), "B": D(100), "C": D(-50)}
    assert allocate_deduction(revenue, rates, D(150)) == {"C": D(0), "A": D(100), "B": D(50)}


# --- ngành lạ không chặn cả quý; OVER_PCT_MAX phát một lần (engine m11-engine/2) ------------------


def test_unsupported_industry_counts_toward_thresholds_but_adds_no_tax():
    only_unsupported = compute(profile(), hkd_rules(), inputs(quarterly(2 * TY, industry=SERVICE), through=1))
    mixed = compute(profile(), hkd_rules(), inputs(quarterly(500 * TR) + quarterly(600 * TR, industry=SERVICE),
                                                   through=1))

    q = only_unsupported.quarters[0]
    assert (q.computed, q.partial, q.vat_cum, q.pit_cum) == (True, True, 0, 0) and only_unsupported.blocked
    assert mixed.quarters[0].revenue_cum == 1100 * TR                   # 1,1 tỷ trên TỔNG vượt ngưỡng 1 tỷ
    assert mixed.quarters[0].vat_cum == 5_000_000                       # nhưng VAT chỉ trên 500tr DISTRIBUTION
    assert WarningCode.EXEMPT_THRESHOLD_EXCEEDED in warning_codes(mixed)


def test_unsupported_industry_with_profit_rate_provisional_uses_supported_revenue_only():
    result = compute(profile(method="PROFIT_BASED", mode="PROFIT_RATE_ON_REVENUE"), hkd_rules(),
                     inputs(quarterly(1200 * TR) + quarterly(600 * TR, industry=SERVICE), through=1))

    assert result.quarters[0].provisional_cum == 180_000_000            # 15% x 1,2 tỷ DISTRIBUTION


def test_clean_quarter_is_not_partial():
    result = compute(profile(), hkd_rules(), inputs(quarterly(2 * TY), through=1))

    assert result.quarters[0].partial is False and not result.blocked


def test_over_pct_max_is_emitted_once_for_consecutive_quarters_above_three_billion():
    result = compute(profile(), hkd_rules(), inputs(quarterly(3100 * TR, 200 * TR, 0), through=3))

    over = [w for w in result.warnings if w.code == WarningCode.OVER_PCT_MAX]
    assert [w.quarter for w in over] == [1] and not result.blocked
    assert [q.computed for q in result.quarters] == [True, True, True]


# --- information about the exempt threshold (ND68 Điều 8, Điều 12) -------------------------


def test_year_that_never_passes_the_threshold_gets_one_info_warning():
    result = compute(profile(), hkd_rules(), inputs(quarterly(100 * TR, 100 * TR, 100 * TR, 100 * TR)))
    (warning,) = [w for w in result.warnings if w.code == WarningCode.YEAR_WITHIN_EXEMPT]
    assert (warning.quarter, warning.severity) == (4, Severity.INFO)
    assert WarningCode.REVENUE_BACK_UNDER_EXEMPT not in warning_codes(result)
    assert not result.blocked


def test_year_without_any_revenue_gets_no_threshold_info():
    result = compute(profile(), hkd_rules(), inputs(quarterly(0, 0, 0, 0)))
    assert WarningCode.YEAR_WITHIN_EXEMPT not in warning_codes(result)
    assert WarningCode.REVENUE_BACK_UNDER_EXEMPT not in warning_codes(result)


def test_year_over_the_threshold_gets_neither_info_warning():
    result = compute(profile(), hkd_rules(), inputs(quarterly(400 * TR, 400 * TR, 400 * TR, 100 * TR)))
    codes = warning_codes(result)
    assert WarningCode.YEAR_WITHIN_EXEMPT not in codes and WarningCode.REVENUE_BACK_UNDER_EXEMPT not in codes


def test_return_that_drops_the_year_under_the_threshold_warns_once_at_that_quarter():
    result = compute(profile(), hkd_rules(), inputs(quarterly(0, 0, 1100 * TR, -200 * TR)))
    (warning,) = [w for w in result.warnings if w.code == WarningCode.REVENUE_BACK_UNDER_EXEMPT]
    assert (warning.quarter, warning.severity) == (4, Severity.INFO)
    assert WarningCode.YEAR_WITHIN_EXEMPT not in warning_codes(result)
    assert not result.blocked


def test_revenue_exactly_at_the_threshold_still_counts_as_within_it():
    result = compute(profile(), hkd_rules(), inputs(quarterly(1000 * TR, 0, 0, 0)))
    assert WarningCode.YEAR_WITHIN_EXEMPT in warning_codes(result)
