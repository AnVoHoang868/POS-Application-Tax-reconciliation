"""Kiểm tính chất của engine thuế trên dữ liệu ngẫu nhiên có seed cố định. Không cần DB."""

import random

import pytest
from tax_engine_fixtures import D, DISTRIBUTION, hkd_rules, inputs, profile

from app.modules.tax.engine.compute import compute
from app.modules.tax.engine.types import RevenueBucket

SEED = 20261116
CASES = 60
MAX_QUARTER_REVENUE = 375_000_000  # tối đa 8 bucket, tổng không vượt 3 tỷ


def _random_buckets(rng: random.Random) -> tuple[RevenueBucket, ...]:
    return tuple(
        RevenueBucket(DISTRIBUTION, quarter, rng.random() < 0.3, D(rng.randint(0, MAX_QUARTER_REVENUE)))
        for quarter in range(1, 5)
        for _ in range(rng.randint(1, 2))
    )


def _cases():
    rng = random.Random(SEED)
    for _ in range(CASES):
        method = rng.choice(["REVENUE_PERCENT", "PROFIT_BASED"])
        mode = rng.choice(["INDUSTRY_RATE_ON_REVENUE", "PROFIT_RATE_ON_REVENUE", "NONE"])
        yield (
            profile(method=method, mode=mode, vat_reduction=rng.random() < 0.5, pit_reduction=rng.random() < 0.5),
            inputs(_random_buckets(rng)),
        )


CASE_LIST = list(_cases())


def _series(result, cum_attr, period_attr):
    return [getattr(q, cum_attr) for q in result.quarters], [getattr(q, period_attr) for q in result.quarters]


@pytest.mark.parametrize(("prof", "data"), CASE_LIST)
def test_sum_of_quarters_equals_final_cumulative(prof, data):
    result = compute(prof, hkd_rules(), data)
    for cum_attr, period_attr in [
        ("revenue_cum", "revenue_period"),
        ("vat_cum", "vat_period"),
        ("pit_cum", "pit_period"),
        ("pit_after_reduction_cum", "pit_after_reduction_period"),
        ("provisional_cum", "provisional_period"),
        ("provisional_after_reduction_cum", "provisional_after_reduction_period"),
    ]:
        cums, periods = _series(result, cum_attr, period_attr)
        if cums[-1] is None:
            assert all(p is None for p in periods)
        else:
            assert sum(periods) == cums[-1]


@pytest.mark.parametrize(("prof", "data"), CASE_LIST)
def test_compute_is_deterministic_and_idempotent(prof, data):
    assert compute(prof, hkd_rules(), data) == compute(prof, hkd_rules(), data)


@pytest.mark.parametrize(("prof", "data"), CASE_LIST)
def test_cumulatives_do_not_decrease_without_returns(prof, data):
    result = compute(prof, hkd_rules(), data)
    for attr in [
        "revenue_cum",
        "vat_cum",
        "pit_cum",
        "pit_after_reduction_cum",
        "provisional_cum",
        "provisional_after_reduction_cum",
    ]:
        values = [getattr(q, attr) for q in result.quarters if getattr(q, attr) is not None]
        assert values == sorted(values)


@pytest.mark.parametrize(("prof", "data"), CASE_LIST)
def test_reduction_never_increases_tax_and_vat_never_exceeds_full_rate(prof, data):
    result = compute(prof, hkd_rules(), data)
    for q in result.quarters:
        if q.pit_cum is not None:
            assert q.pit_after_reduction_cum <= q.pit_cum
        if q.provisional_cum is not None:
            assert q.provisional_after_reduction_cum <= q.provisional_cum
        assert q.vat_cum <= round(q.revenue_cum * D("0.01")) + 1


def test_inputs_are_not_mutated():
    prof, data = CASE_LIST[0]
    snapshot = (prof, data, hkd_rules())
    compute(prof, hkd_rules(), data)
    assert (prof, data, hkd_rules()) == snapshot
