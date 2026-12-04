"""Ranh giới quý/năm giờ Việt Nam và hạn nộp của engine thuế (spec 3.3, R9). Không cần DB."""

from datetime import UTC, date, datetime

import pytest

from app.modules.tax.engine.periods import due_date, quarter_first_day, quarter_last_day, quarter_of, quarter_range_utc


def test_quarter_boundaries():
    assert quarter_first_day(2026, 3) == date(2026, 7, 1)
    assert quarter_last_day(2026, 4) == date(2026, 12, 31)
    assert quarter_last_day(2028, 1) == date(2028, 3, 31)
    assert [quarter_of(date(2026, m, 15)) for m in range(1, 13)] == [1, 1, 1, 2, 2, 2, 3, 3, 3, 4, 4, 4]


def test_quarter_range_uses_vietnam_midnight_in_utc():
    start, end = quarter_range_utc(2026, 1)
    assert start == datetime(2025, 12, 31, 17, tzinfo=UTC)
    assert end == datetime(2026, 3, 31, 17, tzinfo=UTC)


@pytest.mark.parametrize("quarter", [0, 5])
def test_quarter_out_of_range_raises(quarter):
    with pytest.raises(ValueError):
        quarter_first_day(2026, quarter)


def test_due_dates():
    # 31/10/2026 is a Saturday and 31/01/2027 a Sunday: both move to the next Monday.
    assert [due_date(2026, "QUARTER", q) for q in (1, 2, 3, 4)] == [
        date(2026, 4, 30), date(2026, 7, 31), date(2026, 11, 2), date(2027, 2, 1),
    ]
    assert due_date(2026, "ANNUAL_NOTICE", 0) == date(2027, 2, 1)
    assert due_date(2026, "ANNUAL_SETTLEMENT", 0) == date(2027, 3, 31)       # Wednesday: unchanged
    assert due_date(2027, "QUARTER", 4) == date(2028, 1, 31)                  # Monday: unchanged
