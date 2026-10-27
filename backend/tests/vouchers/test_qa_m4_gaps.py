"""QA M4: boundaries and MC/DC of pure voucher / loyalty / phone logic (clock injected, no DB).

Truy vết: BR-POS-03, M4-R1, M4-R2, M4-R3, AC-2, AC-4. Dùng `now` truyền vào để kiểm ranh giới 00:00 giờ Việt Nam.
"""
from datetime import datetime, timedelta, timezone

import pytest

from app.db.models.voucher import Voucher
from app.modules.customers.schemas import normalize_phone
from app.modules.vouchers.schemas import check_rules
from app.services.loyalty import LoyaltyConfig, loyalty_config
from app.services.vouchers import check_voucher_rules, compute_discount, effective_status, normalize_code

VN = timezone(timedelta(hours=7))


def voucher(**kw) -> Voucher:
    base = dict(code="X", discount_type="PERCENT", discount_value=10, max_discount_amount=None, min_order_amount=0,
                usage_limit=None, per_customer_limit=None, used_count=0, status="ACTIVE", start_date=None, end_date=None)
    base.update(kw)
    return Voucher(**base)


def test_m4_br_pos_03_expiry_boundary_at_vietnam_midnight():
    end = datetime(2026, 10, 27, 23, 59, 59, tzinfo=VN)
    just_before = end - timedelta(seconds=1)
    v = voucher(end_date=end)
    assert check_voucher_rules(v, 1000, just_before).valid
    assert check_voucher_rules(v, 1000, end).valid                       # end_date inclusive
    expired = check_voucher_rules(v, 1000, end + timedelta(microseconds=1))
    assert not expired.valid and expired.reason == "VOUCHER_EXPIRED"
    midnight_vn = datetime(2026, 10, 28, 0, 0, 0, tzinfo=VN)
    assert check_voucher_rules(v, 1000, midnight_vn).reason == "VOUCHER_EXPIRED"
    assert effective_status(v, end) == "ACTIVE"
    assert effective_status(v, midnight_vn) == "EXPIRED"


def test_m4_br_pos_03_start_boundary_at_vietnam_midnight():
    start = datetime(2026, 10, 28, 0, 0, 0, tzinfo=VN)
    v = voucher(start_date=start)
    before = check_voucher_rules(v, 1000, start - timedelta(microseconds=1))
    assert not before.valid and before.reason == "VOUCHER_NOT_STARTED"
    assert check_voucher_rules(v, 1000, start).valid                    # start_date inclusive
    # 17:00 UTC of the previous day is exactly 00:00 Vietnam time
    assert check_voucher_rules(v, 1000, datetime(2026, 10, 27, 17, 0, 0, tzinfo=timezone.utc)).valid
    assert not check_voucher_rules(v, 1000, datetime(2026, 10, 27, 16, 59, 59, tzinfo=timezone.utc)).valid


@pytest.mark.parametrize("amount,valid,discount", [
    (199_999, False, 0), (200_000, True, 20_000), (200_001, True, 20_000),
    (499_999, True, 49_999), (500_000, True, 50_000), (500_010, True, 50_000), (1_000_000, True, 50_000),
])
def test_m4_ac2_percent_with_cap_and_minimum_boundaries(amount, valid, discount):
    v = voucher(discount_value=10, max_discount_amount=50_000, min_order_amount=200_000)
    check = check_voucher_rules(v, amount, datetime.now(timezone.utc))
    assert (check.valid, check.discount_amount) == (valid, discount)
    if not valid:
        assert check.reason == "VOUCHER_MIN_ORDER_NOT_MET"


@pytest.mark.parametrize("used,limit,ok", [(0, 2, True), (1, 2, True), (2, 2, False), (3, 2, False), (5, None, True)])
def test_m4_br_pos_03_usage_limit_boundaries(used, limit, ok):
    check = check_voucher_rules(voucher(usage_limit=limit, used_count=used), 1000, datetime.now(timezone.utc))
    assert check.valid is ok
    assert ok or check.reason == "VOUCHER_USAGE_EXCEEDED"


@pytest.mark.parametrize("customer_used,limit,ok", [(0, 1, True), (1, 1, False), (2, 1, False), (None, 1, True), (5, None, True), (1, 2, True)])
def test_m4_per_customer_limit_condition_coverage(customer_used, limit, ok):
    check = check_voucher_rules(voucher(per_customer_limit=limit), 1000, datetime.now(timezone.utc), customer_used)
    assert check.valid is ok
    assert ok or check.reason == "VOUCHER_CUSTOMER_LIMIT_EXCEEDED"


def test_m4_reason_priority_inactive_then_start_then_end_then_min_then_usage_then_customer():
    now = datetime(2026, 10, 27, 12, 0, tzinfo=timezone.utc)
    all_bad = dict(status="INACTIVE", start_date=now + timedelta(days=1), end_date=now - timedelta(days=1),
                   min_order_amount=10_000, usage_limit=1, used_count=1, per_customer_limit=1)
    order = ["VOUCHER_INACTIVE", "VOUCHER_NOT_STARTED", "VOUCHER_EXPIRED", "VOUCHER_MIN_ORDER_NOT_MET",
             "VOUCHER_USAGE_EXCEEDED", "VOUCHER_CUSTOMER_LIMIT_EXCEEDED"]
    for reason in order:
        assert check_voucher_rules(voucher(**all_bad), 1, now, 5).reason == reason
        if reason == "VOUCHER_INACTIVE":
            all_bad["status"] = "ACTIVE"
        elif reason == "VOUCHER_NOT_STARTED":
            all_bad["start_date"] = None
        elif reason == "VOUCHER_EXPIRED":
            all_bad["end_date"] = None
        elif reason == "VOUCHER_MIN_ORDER_NOT_MET":
            all_bad["min_order_amount"] = 0
        elif reason == "VOUCHER_USAGE_EXCEEDED":
            all_bad["usage_limit"] = None


@pytest.mark.parametrize("typ,value,cap,amount,expected", [
    ("PERCENT", 3, None, 999, 29), ("PERCENT", 3, None, 33, 0), ("PERCENT", 100, None, 777, 777),
    ("PERCENT", 99, None, 101, 99), ("PERCENT", 10, 0, 1_000_000, 0), ("PERCENT", 50, 10, 100, 10),
    ("FIXED_AMOUNT", 50_000, None, 30_000, 30_000), ("FIXED_AMOUNT", 50_000, None, 50_001, 50_000),
    ("FIXED_AMOUNT", 1, None, 0, 0), ("PERCENT", 10, None, 0, 0),
])
def test_m4_compute_discount_partitions(typ, value, cap, amount, expected):
    assert compute_discount(voucher(discount_type=typ, discount_value=value, max_discount_amount=cap), amount) == expected


@pytest.mark.parametrize("typ,value,cap,usage,per,start,end,bad_fields", [
    ("PERCENT", 0, None, None, None, None, None, ["discount_value"]),
    ("PERCENT", 1, None, None, None, None, None, []),
    ("PERCENT", 100, None, None, None, None, None, []),
    ("PERCENT", 101, None, None, None, None, None, ["discount_value"]),
    ("FIXED_AMOUNT", 0, None, None, None, None, None, ["discount_value"]),
    ("FIXED_AMOUNT", 1, 5, None, None, None, None, ["max_discount_amount"]),
    ("FIXED_AMOUNT", 1, None, 0, None, None, None, ["usage_limit"]),
    ("FIXED_AMOUNT", 1, None, None, 0, None, None, ["per_customer_limit"]),
])
def test_m4_r3_check_rules_each_condition_flips_outcome(typ, value, cap, usage, per, start, end, bad_fields):
    got = [b["field"] for b in check_rules(discount_type=typ, discount_value=value, max_discount_amount=cap,
                                           usage_limit=usage, per_customer_limit=per, start_date=start, end_date=end)]
    assert got == bad_fields


def test_m4_r3_check_rules_date_order():
    t = datetime(2026, 1, 1, tzinfo=timezone.utc)
    base = dict(discount_type="PERCENT", discount_value=5, max_discount_amount=None, usage_limit=None, per_customer_limit=None)
    assert check_rules(**base, start_date=t, end_date=t) == [{"field": "end_date", "message": "must_be_after_start_date"}]
    assert check_rules(**base, start_date=t, end_date=t + timedelta(seconds=1)) == []
    assert check_rules(**base, start_date=None, end_date=t) == []
    assert check_rules(**base, start_date=t, end_date=None) == []


@pytest.mark.parametrize("raw,expected", [("  ab-1_c ", "AB-1_C"), ("abc", "ABC"), ("ÀB", "ÀB")])
def test_m4_r3_normalize_code(raw, expected):
    assert normalize_code(raw) == expected


@pytest.mark.parametrize("raw,expected", [
    (None, None), ("", None), ("   ", None), ("0981234567", "0981234567"), ("+84981234567", "0981234567"),
    ("84981234567", "0981234567"), ("0981 234-567", "0981234567"), ("0351234567", "0351234567"),
])
def test_m4_r1_normalize_phone_valid_forms(raw, expected):
    assert normalize_phone(raw) == expected


@pytest.mark.parametrize("raw", ["098123456", "09812345678", "0981234abc", "0281234567", "+14155552671", "12345678", "0" * 15])
def test_m4_r1_normalize_phone_invalid_forms(raw):
    with pytest.raises(ValueError):
        normalize_phone(raw)


@pytest.mark.parametrize("earn,redeem,enabled", [(None, None, False), (10_000, None, False), (None, 1000, False), (0, 1000, False),
                                                  (10_000, 0, False), (10_000, 1000, True)])
def test_m4_r2_loyalty_enabled_needs_both_keys(earn, redeem, enabled):
    cfg = LoyaltyConfig(earn, redeem)
    assert cfg.enabled is enabled
    if not enabled:
        assert cfg.points_earned(1_000_000) == 0 and cfg.redeem_amount(50) == 0


def test_m4_r2_points_rounding_and_boundaries():
    cfg = loyalty_config({"loyalty_earn_per_amount": 10_000, "loyalty_redeem_value": 1_000})
    assert [cfg.points_earned(a) for a in (-1, 0, 9_999, 10_000, 19_999, 20_000)] == [0, 0, 0, 1, 1, 2]
    assert [cfg.redeem_amount(p) for p in (-1, 0, 1, 150)] == [0, 0, 1_000, 150_000]
    assert loyalty_config(None).enabled is False
