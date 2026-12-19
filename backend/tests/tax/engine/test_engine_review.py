"""Vòng sửa S1 sau QA và code-review: kiểm tra đầu vào, phạm vi 3 tỷ, dòng ngành, cảnh báo, biên bổ sung."""

from dataclasses import replace

import pytest
from tax_engine_fixtures import (
    D,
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

from app.modules.tax.engine.codes import ParamCode, WarningCode
from app.modules.tax.engine.compute import compute
from app.modules.tax.engine.types import SettlementIn, Severity

PROFIT = "PROFIT_BASED"


def _q1(amount: int, **profile_kwargs):
    return compute(profile(**profile_kwargs), hkd_rules(), inputs(quarterly(amount), through=1))


def _settle(revenue: int, settlement: SettlementIn, **profile_kwargs):
    return compute(
        profile(method=PROFIT, **profile_kwargs), hkd_rules(), inputs(quarterly(0, 0, 0, revenue), settlement=settlement)
    )


# --- E: kiểm hồ sơ và bộ luật ---------------------------------------------------------------


def test_unknown_pit_method_or_provisional_mode_raises():
    with pytest.raises(ValueError):
        compute(profile(method="LOTTERY"), hkd_rules(), inputs(quarterly(1)))
    with pytest.raises(ValueError):
        compute(profile(mode="GUESS"), hkd_rules(), inputs(quarterly(1)))


@pytest.mark.parametrize("code", list(ParamCode))
def test_missing_rule_parameter_raises_readable_error(code):
    rules = hkd_rules()
    params = {k: v for k, v in rules.params.items() if k != code}
    with pytest.raises(ValueError, match=code.value):
        compute(profile(), replace(rules, params=params), inputs(quarterly(1)))


# --- F: vượt 3 tỷ thì cả năm ngoài phạm vi -----------------------------------------------------


@pytest.mark.parametrize("method", ["REVENUE_PERCENT", PROFIT])
def test_quarters_after_exceeding_three_billion_are_still_computed_when_returns_pull_back(method):
    buckets = quarterly(0, 0, 3100 * TR, -200 * TR)  # R(3) = 3,1 tỷ, R(4) = 2,9 tỷ
    result = compute(profile(method=method), hkd_rules(), inputs(buckets))
    q3, q4 = result.quarters[2:]
    assert (q3.computed, q4.computed) == (True, True)
    assert (q3.vat_cum, q4.vat_cum, q4.vat_period) == (31_000_000, 29_000_000, -2_000_000)
    assert not result.blocked
    assert warning_codes(result).count(WarningCode.OVER_PCT_MAX) == 1


def test_year_that_crosses_three_billion_and_comes_back_keeps_every_quarter():
    # 1 tỷ, then 3,2 tỷ, then back to 2,7 tỷ: the year ends within the revenue method (ND68 Điều 4.5.d).
    result = compute(profile(), hkd_rules(), inputs(quarterly(1000 * TR, 2200 * TR, -500 * TR, 0)))
    assert [q.computed for q in result.quarters] == [True, True, True, True]
    assert [q.vat_cum for q in result.quarters] == [0, 32_000_000, 27_000_000, 27_000_000]
    assert [q.vat_period for q in result.quarters] == [0, 32_000_000, -5_000_000, 0]
    assert sum(q.vat_period for q in result.quarters) == result.quarters[-1].vat_cum
    assert warning_codes(result).count(WarningCode.OVER_PCT_MAX) == 1 and not result.blocked


def test_settlement_is_skipped_when_the_year_ends_over_three_billion():
    buckets = quarterly(0, 0, 3100 * TR, 100 * TR)
    result = compute(profile(method=PROFIT), hkd_rules(), inputs(buckets, settlement=SettlementIn(D(0), {}, D(0))))
    assert result.settlement is None and result.blocked


def test_settlement_is_computed_when_returns_bring_the_year_back_under_three_billion():
    buckets = quarterly(0, 0, 3100 * TR, -200 * TR)
    result = compute(profile(method=PROFIT), hkd_rules(), inputs(buckets, settlement=SettlementIn(D(0), {}, D(0))))
    assert result.settlement is not None and not result.blocked


# --- G: TNCN theo ngành luôn ở dòng (ngành, False) ----------------------------------------------


def test_pit_line_does_not_move_between_quarters():
    buckets = quarterly(0, 0, 1500 * TR, 0, reduced=True) + quarterly(0, 0, 0, 500 * TR)
    result = compute(profile(), hkd_rules(), inputs(buckets))
    for quarter in result.quarters:
        by_flag = {line.is_vat_reduced_20: line for line in quarter.lines}
        assert by_flag[True].pit_cum == by_flag[True].pit_period == 0
        assert by_flag[False].pit_cum == quarter.pit_cum
    q3, q4 = result.quarters[2:]
    assert [line.is_vat_reduced_20 for line in q3.lines] == [False, True]  # dòng False rỗng vẫn có ở Q3
    assert q3.lines[0].pit_period == 2_500_000 and q4.lines[0].pit_period == 2_500_000
    assert all(line.pit_period >= 0 for q in result.quarters for line in q.lines)


# --- H, B: cảnh báo số quý âm ----------------------------------------------------------------------


def test_negative_provisional_quarter_warns():
    result = compute(profile(method=PROFIT), hkd_rules(), inputs(quarterly(0, 0, 1100 * TR, -200 * TR)))
    q4 = result.quarters[3]
    assert q4.provisional_period == -5_500_000
    assert warning_codes(result, 4) == [
        WarningCode.NEGATIVE_NET_REVENUE,
        WarningCode.NEGATIVE_QUARTER_PROVISIONAL,
        WarningCode.NEGATIVE_QUARTER_VAT,
        WarningCode.REVENUE_BACK_UNDER_EXEMPT,
    ]
    assert WarningCode.NEGATIVE_QUARTER_PIT not in warning_codes(result)


def test_negative_net_revenue_is_info_and_not_blocking():
    result = compute(profile(), hkd_rules(), inputs(quarterly(500 * TR, -100 * TR)))
    (warning,) = [w for w in result.warnings if w.code == WarningCode.NEGATIVE_NET_REVENUE]
    assert (warning.quarter, warning.severity) == (2, Severity.INFO)
    assert not result.blocked


# --- C: quyết toán khi doanh thu năm <= 1 tỷ và chưa nhập số tạm nộp -------------------------------------


def test_settlement_under_threshold_without_paid_does_not_block():
    result = _settle(TY, SettlementIn(D(TY // 2), {}, None))
    s = result.settlement
    assert (s.l13, s.l15, s.l17, s.l18, s.l19, s.l20) == (0, 0, 0, 0, 0, 0)
    codes = warning_codes(result)
    assert WarningCode.YEAR_WITHIN_EXEMPT in codes                 # information about the 1 billion threshold
    assert [c for c in codes if c != WarningCode.YEAR_WITHIN_EXEMPT] == [
        WarningCode.PROVISIONAL_IS_SUGGESTION,
        WarningCode.NEAR_EXEMPT_THRESHOLD,
        WarningCode.SETTLEMENT_NOT_REQUIRED,
    ]
    assert not result.blocked


def test_settlement_over_threshold_without_paid_still_blocks():
    result = _settle(TY + 1, SettlementIn(D(0), {}, None))
    assert result.blocked and WarningCode.PROVISIONAL_PAID_REQUIRED in warning_codes(result)


# --- L: tất định, không phụ thuộc thứ tự bucket --------------------------------------------------------


def test_bucket_order_does_not_change_result_including_warning_order():
    buckets = quarterly(900 * TR) + quarterly(1 * TR, industry=SERVICE) + quarterly(2 * TR, industry=LEASING)
    forward = compute(profile(), hkd_rules(), inputs(buckets, through=1))
    backward = compute(profile(), hkd_rules(), inputs(tuple(reversed(buckets)), through=1))
    assert forward == backward
    unsupported = [w.params["industry_code"] for w in forward.warnings if w.code == WarningCode.UNSUPPORTED_INDUSTRY]
    assert unsupported == [LEASING, SERVICE]


# --- M: biên bổ sung -----------------------------------------------------------------------------------


def test_provisional_boundary_at_and_just_over_threshold():
    at = _q1(TY, method=PROFIT).quarters[0]
    over = _q1(TY + 1, method=PROFIT).quarters[0]
    assert at.provisional_cum == 0
    # 0,5% x 1.000.000.001 = 5.000.000,005 -> 5.000.000 (không phải 5.000.001)
    assert D("0.005") * (TY + 1) == D("5000000.005")
    assert over.provisional_cum == 5_000_000


def test_near_exempt_threshold_boundary_is_inclusive_at_eighty_percent():
    assert WarningCode.NEAR_EXEMPT_THRESHOLD not in warning_codes(_q1(800 * TR - 1))
    assert WarningCode.NEAR_EXEMPT_THRESHOLD in warning_codes(_q1(800 * TR))


def test_settlement_line_13a_rounds_half_up():
    # [11] = 100 -> [13] = 15 -> [13a] = 4,5 -> 5
    result = _settle(TY + 100, SettlementIn(D(TY), {}, D(0)), pit_reduction=True)
    s = result.settlement
    assert (s.l11, s.l13, s.l13a) == (100, 15, 5)
    assert s.l17 == 10


def test_settlement_group_a_merges_cogs_and_expense_before_rounding():
    result = _settle(2 * TY, SettlementIn(D("100.3"), {"A": D("0.3")}, D(0)))
    assert result.settlement.l10_groups["A"] == 101  # 100,6 làm tròn một lần; làm tròn riêng sẽ ra 100
