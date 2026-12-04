"""QA hộp đen độc lập cho engine thuế M11 (S1). Kỳ vọng tính tay từ spec 3.x và ADR 5.x, không đọc thân engine.

Doanh thu nhập vào là doanh thu RÒNG từng quý. DISTRIBUTION: VAT 1%, TNCN 0,5%, mốc 1 tỷ, trần 3 tỷ.
"""

from datetime import date
from decimal import Decimal

import pytest
from tax_engine_fixtures import (
    D,
    DISTRIBUTION,
    TR,
    TY,
    hkd_rules,
    inputs,
    profile,
    quarterly,
    warning_codes,
)

from app.modules.tax.engine.codes import WarningCode
from app.modules.tax.engine.compute import compute
from app.modules.tax.engine.types import RevenueBucket, SettlementIn, Severity

PCT = "REVENUE_PERCENT"
PROF = "PROFIT_BASED"


def _run(rev, *, through=4, settlement=None, rules=None, **pk):
    return compute(profile(**pk), rules or hkd_rules(), inputs(quarterly(*rev), through, settlement))


def _series(res, attr):
    return [getattr(q, attr) for q in res.quarters]


# ---------------------------------------------------------------- Ca A
def test_qa_spec38_case_a_under_1b_all_zero():
    for red in (False, True):
        res = _run([200 * TR] * 4, pit_reduction=red)
        assert _series(res, "revenue_cum") == [200 * TR, 400 * TR, 600 * TR, 800 * TR]
        for attr in ("vat_cum", "vat_period", "pit_cum", "pit_period", "pit_after_reduction_cum"):
            assert _series(res, attr) == [0, 0, 0, 0], attr
        assert WarningCode.NEAR_EXEMPT_THRESHOLD in warning_codes(res, 4)
        assert not res.blocked


# ---------------------------------------------------------------- Ca B
def test_qa_spec38_case_b_percent_with_30_reduction():
    res = _run([400 * TR, 500 * TR, 600 * TR, 500 * TR], pit_reduction=True)
    assert _series(res, "revenue_cum") == [400 * TR, 900 * TR, 1500 * TR, 2000 * TR]
    assert _series(res, "vat_cum") == [0, 0, 15_000_000, 20_000_000]
    assert _series(res, "vat_period") == [0, 0, 15_000_000, 5_000_000]
    assert _series(res, "pit_cum") == [0, 0, 2_500_000, 5_000_000]
    assert _series(res, "pit_period") == [0, 0, 2_500_000, 2_500_000]
    assert _series(res, "pit_after_reduction_cum") == [0, 0, 1_750_000, 3_500_000]
    assert _series(res, "pit_after_reduction_period") == [0, 0, 1_750_000, 1_750_000]
    assert WarningCode.NEAR_EXEMPT_THRESHOLD in warning_codes(res, 2)
    assert WarningCode.EXEMPT_THRESHOLD_EXCEEDED in warning_codes(res, 3)


def test_qa_spec38_case_b_without_reduction_after_equals_before():
    res = _run([400 * TR, 500 * TR, 600 * TR, 500 * TR])
    assert _series(res, "pit_after_reduction_cum") == _series(res, "pit_cum")


# ---------------------------------------------------------------- Ca D
def _settle(cogs=2 * TY, groups=None, paid=15_000_000, disaster=0):
    return SettlementIn(D(cogs), groups if groups is not None else {"D": D(400 * TR)}, None if paid is None else D(paid), D(disaster))


def test_qa_spec38_case_d_profit_no_reduction():
    res = _run([900 * TR, 700 * TR, 800 * TR, 600 * TR], settlement=_settle(), method=PROF)
    assert _series(res, "revenue_cum") == [900 * TR, 1600 * TR, 2400 * TR, 3 * TY]
    assert _series(res, "vat_cum") == [0, 16_000_000, 24_000_000, 30_000_000]
    assert _series(res, "provisional_cum") == [0, 8_000_000, 12_000_000, 15_000_000]
    assert _series(res, "provisional_period") == [0, 8_000_000, 4_000_000, 3_000_000]
    s = res.settlement
    assert (s.l09, s.l10, s.l11, s.l12, s.l13, s.l13a) == (3 * TY, 2400 * TR, 600 * TR, D("0.15"), 90_000_000, 0)
    assert (s.l14, s.l15, s.l16, s.l17, s.l18, s.l19, s.l20) == (0, 15_000_000, 0, 75_000_000, 0, 75_000_000, 0)
    assert not res.blocked  # 3 tỷ đúng không vượt 3 tỷ
    assert WarningCode.NEAR_PCT_MAX in warning_codes(res, 3)
    assert WarningCode.PROVISIONAL_IS_SUGGESTION in warning_codes(res)


def test_qa_spec38_case_d_profit_with_30_reduction():
    res = _run(
        [900 * TR, 700 * TR, 800 * TR, 600 * TR],
        settlement=_settle(paid=10_500_000),
        method=PROF,
        pit_reduction=True,
    )
    assert _series(res, "provisional_after_reduction_cum") == [0, 5_600_000, 8_400_000, 10_500_000]
    assert _series(res, "provisional_after_reduction_period") == [0, 5_600_000, 2_800_000, 2_100_000]
    s = res.settlement
    assert (s.l13, s.l13a, s.l15, s.l17, s.l18, s.l19, s.l20) == (
        90_000_000, 27_000_000, 10_500_000, 52_500_000, 0, 52_500_000, 0)


# ---------------------------------------------------------------- Biên 1 tỷ
@pytest.mark.parametrize(
    "rev,vat,pit",
    [
        (TY - 1, 0, 0),
        (TY, 0, 0),
        (TY + 1, 10_000_000, 0),          # VAT 10.000.000,01 ; PIT 0,005
        (TY + 50, 10_000_001, 0),         # VAT 10.000.000,5 -> half up ; PIT 0,25
        (TY + 100, 10_000_001, 1),        # VAT 10.000.001,00 ; PIT 0,5 -> half up = 1 (banker's = 0)
        (TY + 300, 10_000_003, 2),        # PIT 1,5 -> 2
        (TY + 500, 10_000_005, 3),        # PIT 2,5 -> 3 (banker's = 2)
    ],
)
def test_qa_boundary_1b_and_rounding_half_up(rev, vat, pit):
    q = _run([rev], through=1).quarters[0]
    assert (q.vat_cum, q.pit_cum) == (vat, pit)


def test_qa_rounding_half_up_with_fractional_revenue_input():
    # R = 1.000.000.049,5 -> VAT 10.000.000,495 -> 10.000.000 ; R = ...050,5 -> 10.000.000,505 -> 10.000.001
    lo = compute(profile(), hkd_rules(), inputs((RevenueBucket(DISTRIBUTION, 1, False, D("1000000049.5")),), 1))
    hi = compute(profile(), hkd_rules(), inputs((RevenueBucket(DISTRIBUTION, 1, False, D("1000000050.5")),), 1))
    assert lo.quarters[0].vat_cum == 10_000_000
    assert hi.quarters[0].vat_cum == 10_000_001
    # PIT exact = 0,005 * 100,0 = 0,5 -> 1 ; R = ...099,9 -> 0,4995 -> 0
    a = compute(profile(), hkd_rules(), inputs((RevenueBucket(DISTRIBUTION, 1, False, D("1000000100.0")),), 1))
    b = compute(profile(), hkd_rules(), inputs((RevenueBucket(DISTRIBUTION, 1, False, D("1000000099.9")),), 1))
    assert a.quarters[0].pit_cum == 1
    assert b.quarters[0].pit_cum == 0


def test_qa_reduction_30_rounds_once_on_unrounded_pit():
    # Quyết định A (spec 3.7): sau giảm = round(PIT_cum đã làm tròn x 0,7). R-T = 100 -> PIT_cum = 1 -> round(0,7) = 1
    q = _run([TY + 100], through=1, pit_reduction=True).quarters[0]
    assert q.pit_cum == 1
    assert q.pit_after_reduction_cum == 1
    # R-T = 3000 -> PIT 15 ; sau giảm 10,5 -> 11 (half up)
    q = _run([TY + 3000], through=1, pit_reduction=True).quarters[0]
    assert (q.pit_cum, q.pit_after_reduction_cum) == (15, 11)


# ---------------------------------------------------------------- Hàng trả: lũy kế rơi dưới 1 tỷ
def test_qa_return_drops_cumulative_below_1b_negative_quarter():
    res = _run([600 * TR, 700 * TR, -400 * TR, 200 * TR])
    assert _series(res, "revenue_cum") == [600 * TR, 1300 * TR, 900 * TR, 1100 * TR]
    assert _series(res, "vat_cum") == [0, 13_000_000, 0, 11_000_000]
    assert _series(res, "vat_period") == [0, 13_000_000, -13_000_000, 11_000_000]
    assert _series(res, "pit_cum") == [0, 1_500_000, 0, 500_000]
    assert _series(res, "pit_period") == [0, 1_500_000, -1_500_000, 500_000]
    codes3 = warning_codes(res, 3)
    assert WarningCode.NEGATIVE_QUARTER_VAT in codes3 and WarningCode.NEGATIVE_QUARTER_PIT in codes3
    assert WarningCode.NEGATIVE_QUARTER_VAT not in warning_codes(res, 4)


# ---------------------------------------------------------------- 3 tỷ
def test_qa_exactly_3b_computed_and_3b_plus_1_blocked():
    q = _run([3 * TY], through=1).quarters[0]
    assert q.computed and (q.vat_cum, q.pit_cum) == (30_000_000, 10_000_000)
    res = _run([3 * TY + 1], through=1)
    q = res.quarters[0]
    assert not q.computed and res.blocked
    assert q.vat_cum is None and q.pit_cum is None and q.vat_period is None and q.pit_after_reduction_cum is None
    over = [w for w in res.warnings if w.code == WarningCode.OVER_PCT_MAX]
    assert over and over[0].severity == Severity.BLOCKING
    assert over[0].params.get("method_forced_next_year") in (True, "true", "True")


def test_qa_over_3b_profit_based_not_forced_flag():
    res = _run([3 * TY + 1], through=1, method=PROF)
    assert res.blocked
    over = [w for w in res.warnings if w.code == WarningCode.OVER_PCT_MAX]
    assert over and over[0].params.get("method_forced_next_year") not in (True, "true", "True")


# ---------------------------------------------------------------- Giảm VAT 20% + giảm TNCN 30%
def test_qa_vat20_and_pit30_combined():
    buckets = (
        RevenueBucket(DISTRIBUTION, 1, True, D(1_200 * TR)),
        RevenueBucket(DISTRIBUTION, 1, False, D(800 * TR)),
    )
    res = compute(profile(vat_reduction=True, pit_reduction=True), hkd_rules(), inputs(buckets, 1))
    q = res.quarters[0]
    # VAT = 0,8% * 1,2 tỷ + 1% * 0,8 tỷ = 9.600.000 + 8.000.000 ; PIT = 0,5% * 1 tỷ = 5.000.000 ; sau giảm 3.500.000
    assert (q.revenue_cum, q.vat_cum, q.pit_cum, q.pit_after_reduction_cum) == (2 * TY, 17_600_000, 5_000_000, 3_500_000)
    assert WarningCode.VAT_REDUCTION_NOT_APPLIED not in warning_codes(res)


def test_qa_vat20_flag_off_not_applied_with_info_warning():
    buckets = (RevenueBucket(DISTRIBUTION, 1, True, D(2 * TY)),)
    res = compute(profile(vat_reduction=False), hkd_rules(), inputs(buckets, 1))
    assert res.quarters[0].vat_cum == 20_000_000
    w = [x for x in res.warnings if x.code == WarningCode.VAT_REDUCTION_NOT_APPLIED]
    assert w and w[0].severity == Severity.INFO


def test_qa_vat20_expired_in_2027_but_pit30_still_applies():
    buckets = (RevenueBucket(DISTRIBUTION, 1, True, D(2 * TY)),)
    res = compute(profile(year=2027, vat_reduction=True, pit_reduction=True), hkd_rules(), inputs(buckets, 1))
    q = res.quarters[0]
    assert q.vat_cum == 20_000_000  # VAT_REDUCTION_20 hết hạn 31/12/2026
    assert q.pit_after_reduction_cum == 3_500_000
    assert WarningCode.VAT_REDUCTION_NOT_APPLIED in warning_codes(res)


def test_qa_pit30_not_applied_outside_valid_years():
    for year in (2025, 2028):
        q = _run([2 * TY], through=1, year=year, pit_reduction=True).quarters[0]
        assert q.pit_after_reduction_cum == q.pit_cum == 5_000_000, year


def test_qa_vat20_boundary_valid_to_2026_q4_applies():
    buckets = (RevenueBucket(DISTRIBUTION, 4, True, D(2 * TY)),)
    res = compute(profile(vat_reduction=True), hkd_rules(), inputs(buckets, 4))
    assert res.quarters[3].vat_cum == 16_000_000


# ---------------------------------------------------------------- Quyết toán: lỗ, nộp thừa, [17]
def test_qa_settlement_loss_expenses_exceed_revenue():
    res = _run([2 * TY, 0, 0, 0], settlement=_settle(cogs=2_500 * TR, groups={"D": D(500 * TR)}, paid=5_000_000), method=PROF)
    s = res.settlement
    assert (s.l09, s.l10, s.l11, s.l13, s.l13a) == (2 * TY, 3 * TY, -TY, 0, 0)
    assert (s.l17, s.l18, s.l19, s.l20) == (0, 0, 0, 5_000_000)


def test_qa_settlement_overpaid_provisional_greater_than_due():
    # R=1,6 tỷ ; chi 1,4 tỷ ; l11=200tr ; l13=30tr ; đã nộp 40tr -> thừa 10tr
    res = _run([400 * TR] * 4, settlement=_settle(cogs=1_400 * TR, groups={}, paid=40_000_000), method=PROF)
    s = res.settlement
    assert (s.l11, s.l13, s.l17, s.l18, s.l19, s.l20) == (200 * TR, 30_000_000, 0, 0, 0, 10_000_000)


def test_qa_settlement_overpaid_with_reduction_30():
    # l13=30tr ; l13a=9tr ; đã nộp 25tr -> net = 30-9-25 = -4tr
    res = _run([400 * TR] * 4, settlement=_settle(cogs=1_400 * TR, groups={}, paid=25_000_000), method=PROF, pit_reduction=True)
    s = res.settlement
    assert (s.l13, s.l13a, s.l17, s.l20) == (30_000_000, 9_000_000, 0, 4_000_000)


@pytest.mark.parametrize(
    "paid,l17,l18,l19",
    [
        (89_949_999, 50_001, 0, 50_001),   # [17]=50.001 -> không miễn
        (89_950_000, 50_000, 50_000, 0),   # [17]=50.000 -> miễn
        (89_950_001, 49_999, 49_999, 0),
        (90_000_000, 0, 0, 0),
    ],
)
def test_qa_settlement_small_exempt_boundary(paid, l17, l18, l19):
    res = _run([900 * TR, 700 * TR, 800 * TR, 600 * TR], settlement=_settle(paid=paid), method=PROF)
    s = res.settlement
    assert (s.l13, s.l17, s.l18, s.l19, s.l20) == (90_000_000, l17, l18, l19, 0)


def test_qa_settlement_overpaid_by_1_dong():
    res = _run([900 * TR, 700 * TR, 800 * TR, 600 * TR], settlement=_settle(paid=90_000_001), method=PROF)
    s = res.settlement
    assert (s.l17, s.l18, s.l19, s.l20) == (0, 0, 0, 1)


def test_qa_settlement_disaster_reduction_l16():
    res = _run([900 * TR, 700 * TR, 800 * TR, 600 * TR], settlement=_settle(paid=15_000_000, disaster=5_000_000), method=PROF)
    assert (res.settlement.l16, res.settlement.l17) == (5_000_000, 70_000_000)


def test_qa_settlement_paid_none_blocks_finalize():
    res = _run([900 * TR, 700 * TR, 800 * TR, 600 * TR], settlement=_settle(paid=None), method=PROF)
    s = res.settlement
    assert (s.l15, s.l17, s.l18, s.l19, s.l20) == (None, None, None, None, None)
    assert s.l13 == 90_000_000
    w = [x for x in res.warnings if x.code == WarningCode.PROVISIONAL_PAID_REQUIRED]
    assert w and w[0].severity == Severity.BLOCKING and res.blocked


def test_qa_settlement_revenue_le_1b_everything_paid_becomes_overpaid():
    res = _run([200 * TR] * 4, settlement=_settle(cogs=100 * TR, groups={}, paid=5_000_000), method=PROF)
    s = res.settlement
    assert (s.l13, s.l13a, s.l17, s.l19, s.l20) == (0, 0, 0, 0, 5_000_000)
    assert WarningCode.SETTLEMENT_NOT_REQUIRED in warning_codes(res)


def test_qa_settlement_exactly_1b_is_not_required():
    res = _run([TY, 0, 0, 0], settlement=_settle(cogs=0, groups={}, paid=0), method=PROF)
    assert res.settlement.l13 == 0 and WarningCode.SETTLEMENT_NOT_REQUIRED in warning_codes(res)


def test_qa_settlement_cogs_fractional_and_group_rounding():
    # cogs 100,5 + A 0,5 = 101 ; D 0,5 -> 1 (half up) ; l10 = 102
    res = _run(
        [900 * TR, 700 * TR, 800 * TR, 600 * TR],
        settlement=SettlementIn(D("100.5"), {"A": D("0.5"), "D": D("0.5")}, D(0)),
        method=PROF,
    )
    s = res.settlement
    assert s.l10_groups["A"] == 101 and s.l10_groups["D"] == 1 and s.l10 == 102
    assert s.l11 == 3 * TY - 102


def test_qa_settlement_with_revenue_percent_method_raises():
    # Quyết định D: có settlement mà pit_method = REVENUE_PERCENT là đầu vào sai cấu trúc.
    with pytest.raises(ValueError):
        _run([2 * TY, 0, 0, 0], settlement=_settle(), method=PCT)


# ---------------------------------------------------------------- Quý trống giữa năm
def test_qa_gap_quarters_between_revenue_quarters():
    buckets = (
        RevenueBucket(DISTRIBUTION, 1, False, D(1_500 * TR)),
        RevenueBucket(DISTRIBUTION, 3, False, D(500 * TR)),
    )
    res = compute(profile(pit_reduction=True), hkd_rules(), inputs(buckets, 4))
    assert _series(res, "revenue_cum") == [1500 * TR, 1500 * TR, 2000 * TR, 2000 * TR]
    assert _series(res, "revenue_period") == [1500 * TR, 0, 500 * TR, 0]
    assert _series(res, "vat_cum") == [15_000_000, 15_000_000, 20_000_000, 20_000_000]
    assert _series(res, "vat_period") == [15_000_000, 0, 5_000_000, 0]
    assert _series(res, "pit_period") == [2_500_000, 0, 2_500_000, 0]
    assert _series(res, "pit_after_reduction_period") == [1_750_000, 0, 1_750_000, 0]


def test_qa_no_revenue_at_all():
    res = compute(profile(), hkd_rules(), inputs((), 4))
    assert len(res.quarters) == 4
    assert all(q.vat_cum == 0 and q.pit_cum == 0 and q.revenue_cum == 0 and q.computed for q in res.quarters)
    assert not res.blocked


def test_qa_first_revenue_in_q4_only():
    res = compute(profile(), hkd_rules(), inputs((RevenueBucket(DISTRIBUTION, 4, False, D(2 * TY)),), 4))
    assert _series(res, "vat_period") == [0, 0, 0, 20_000_000]
    assert _series(res, "pit_period") == [0, 0, 0, 5_000_000]


# ---------------------------------------------------------------- Σ kỳ = lũy kế cuối (bất biến)
def test_qa_invariant_sum_of_periods_equals_last_cumulative():
    res = _run([333_333_333, 333_333_334, 500_000_001, -250_000_007], pit_reduction=True)
    for cum, per in (("vat_cum", "vat_period"), ("pit_cum", "pit_period"),
                     ("pit_after_reduction_cum", "pit_after_reduction_period")):
        assert sum(_series(res, per)) == res.quarters[-1].__getattribute__(cum)
    assert sum(_series(res, "revenue_period")) == res.quarters[-1].revenue_cum


def test_qa_deterministic_and_bucket_order_independent():
    b = quarterly(400 * TR, 500 * TR, 600 * TR, 500 * TR)
    r1 = compute(profile(), hkd_rules(), inputs(b, 4))
    r2 = compute(profile(), hkd_rules(), inputs(tuple(reversed(b)), 4))
    assert r1 == r2


# ---------------------------------------------------------------- Đầu vào xấu
def test_qa_bad_through_quarter_raises():
    for tq in (0, 5, -1):
        with pytest.raises(ValueError):
            compute(profile(), hkd_rules(), inputs(quarterly(TR), tq))


@pytest.mark.parametrize("quarter", [0, 5, -1])
def test_qa_bad_bucket_quarter_raises(quarter):
    with pytest.raises(ValueError):
        compute(profile(), hkd_rules(), inputs((RevenueBucket(DISTRIBUTION, quarter, False, D(TR)),), 4))


def test_qa_bucket_quarter_beyond_through_quarter_raises():
    with pytest.raises(ValueError):
        compute(profile(), hkd_rules(), inputs(quarterly(TR, TR, TR), through=2))


def test_qa_unknown_industry_raises():
    with pytest.raises(ValueError):
        compute(profile(), hkd_rules(), inputs((RevenueBucket("NOPE", 1, False, D(TR)),), 1))


def test_qa_duplicate_bucket_same_key_is_summed():
    # ADR 5.2: Rev_cum là tổng revenue của các bucket cùng (ngành, cờ, quý <= q)
    dup = (
        RevenueBucket(DISTRIBUTION, 1, False, D(1_000 * TR)),
        RevenueBucket(DISTRIBUTION, 1, False, D(1_000 * TR)),
    )
    q = compute(profile(), hkd_rules(), inputs(dup, 1)).quarters[0]
    assert (q.revenue_cum, q.vat_cum, q.pit_cum) == (2 * TY, 20_000_000, 5_000_000)


def test_qa_negative_first_quarter_revenue_no_crash_zero_tax():
    q = _run([-100 * TR], through=1).quarters[0]
    assert (q.revenue_cum, q.vat_cum, q.pit_cum) == (-100 * TR, 0, 0)


FULL_YEAR = [900 * TR, 700 * TR, 800 * TR, 600 * TR]


@pytest.mark.parametrize(
    "settlement",
    [
        SettlementIn(D(0), {"D": D(-1)}, D(0)),
        SettlementIn(D(0), {"A": D(-1)}, D(0)),
        SettlementIn(D(0), {}, D(-1)),
        SettlementIn(D(0), {}, D(0), D(-1)),
    ],
    ids=["expense_group_negative", "expense_group_a_negative", "paid_negative", "disaster_negative"],
)
def test_qa_negative_settlement_inputs_raise(settlement):
    # Quyết định B: số tạm nộp, [16] và chi phí theo nhóm âm là đầu vào sai.
    with pytest.raises(ValueError):
        _run(FULL_YEAR, settlement=settlement, method=PROF)


def test_qa_negative_net_cogs_is_accepted_with_info_warning():
    res = _run(FULL_YEAR, settlement=SettlementIn(D(-1), {}, D(0)), method=PROF)
    assert res.settlement.l10_groups["A"] == -1
    (warning,) = [w for w in res.warnings if w.code == WarningCode.NEGATIVE_NET_COGS]
    assert warning.severity == Severity.INFO and not res.blocked


def test_qa_unknown_expense_group_key_raises():
    with pytest.raises(ValueError):
        _run(FULL_YEAR, settlement=SettlementIn(D(0), {"Z": D(5)}, D(0)), method=PROF)


def test_qa_unsupported_industry_blocks_with_real_ruleset():
    res = compute(profile(), hkd_rules(), inputs(quarterly(2 * TY, industry="SERVICE_NO_MATERIAL"), 1))
    assert res.blocked
    assert WarningCode.UNSUPPORTED_INDUSTRY in warning_codes(res)
    assert res.quarters[0].vat_cum == 0 and res.quarters[0].pit_cum == 0


def test_qa_vat_rate_unverified_blocks():
    res = compute(profile(), hkd_rules(), inputs(quarterly(2 * TY, industry="LEASING"), 1))
    assert res.blocked and WarningCode.VAT_RATE_UNVERIFIED in warning_codes(res)


def test_qa_provisional_mode_none_and_profit_rate():
    r = _run([900 * TR, 700 * TR, 800 * TR, 600 * TR], method=PROF, mode="NONE")
    assert all(q.provisional_cum is None and q.provisional_period is None for q in r.quarters)
    r = _run([900 * TR, 700 * TR, 800 * TR, 600 * TR], method=PROF, mode="PROFIT_RATE_ON_REVENUE")
    # 15% x doanh thu lũy kế (chỉ khi R > 1 tỷ)
    assert _series(r, "provisional_cum") == [0, 240_000_000, 360_000_000, 450_000_000]


def test_qa_profit_method_has_no_pit_percent_numbers():
    r = _run([900 * TR, 700 * TR, 800 * TR, 600 * TR], method=PROF)
    assert all(q.pit_cum is None for q in r.quarters) or all(q.pit_cum == 0 for q in r.quarters)


def test_qa_year_mismatch_does_not_crash():
    res = _run([2 * TY], through=1, year=1999)
    assert res.quarters[0].vat_cum == 20_000_000


def test_qa_decimal_huge_scale_inputs_stay_exact():
    # phần thập phân thừa: 0,000000001 không làm lệch kết quả ở mốc
    q = compute(profile(), hkd_rules(),
                inputs((RevenueBucket(DISTRIBUTION, 1, False, D("1000000000.000000001")),), 1)).quarters[0]
    assert q.vat_cum == 10_000_000  # vượt mốc 1e-9 đồng -> tính trên toàn bộ
    q = compute(profile(), hkd_rules(),
                inputs((RevenueBucket(DISTRIBUTION, 1, False, D("999999999.999999999")),), 1)).quarters[0]
    assert q.vat_cum == 0


def test_qa_results_are_ints_and_l12_decimal():
    res = _run([900 * TR, 700 * TR, 800 * TR, 600 * TR], settlement=_settle(), method=PROF)
    assert isinstance(res.settlement.l12, Decimal)
    for q in res.quarters:
        assert type(q.vat_cum) is int and type(q.revenue_cum) is int
    assert type(res.settlement.l13) is int


def test_qa_inputs_unmodified_and_frozen():
    b = quarterly(TY)
    with pytest.raises(Exception):
        b[0].revenue = D(1)  # type: ignore[misc]


# ---------------------------------------------------------------- 30% cut vs the 10 billion yearly cap
def test_qa_pit_reduction_cap_warns_near_then_lost():
    res = _run([2 * TY, 7 * TY, 2 * TY, 0], method=PROF, pit_reduction=True)   # cumulative 2, 9, 11, 11 billion
    assert _series(res, "revenue_cum") == [2 * TY, 9 * TY, 11 * TY, 11 * TY]
    assert WarningCode.PIT_REDUCTION_NEAR_LIMIT in warning_codes(res, 2)
    lost = [w for w in res.warnings if w.code == WarningCode.PIT_REDUCTION_LOST]
    assert [(w.quarter, w.params) for w in lost] == [(3, {"quarter": "3"})] and lost[0].severity == Severity.WARNING
    assert warning_codes(res).count(WarningCode.PIT_REDUCTION_NEAR_LIMIT) == 1


def test_qa_pit_reduction_cap_silent_when_cut_is_off_or_far_below():
    off = _run([2 * TY, 7 * TY, 2 * TY, 0], method=PROF, pit_reduction=False)
    far = _run([100 * TR] * 4, method=PROF, pit_reduction=True)
    for res in (off, far):
        assert WarningCode.PIT_REDUCTION_NEAR_LIMIT not in warning_codes(res)
        assert WarningCode.PIT_REDUCTION_LOST not in warning_codes(res)
