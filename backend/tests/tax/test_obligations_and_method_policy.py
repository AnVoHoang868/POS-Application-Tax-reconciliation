"""Hàm thuần của S4: nghĩa vụ hóa đơn điện tử (ngày truyền vào) và chính sách phương pháp TNCN (khóa 2 năm, ép > 3 tỷ)."""
from datetime import date
from decimal import Decimal

import pytest

from app.db.models.tax import TaxProfile
from app.modules.tax.engine.codes import PitMethod
from app.modules.tax.service.codes import EinvoiceObligation as Status, MethodSource
from app.modules.tax.service.method_policy import LockReason, free_decision, required_method
from app.modules.tax.service.obligations import ObligationInput, evaluate_obligation

T = Decimal(1_000_000_000)
M = Decimal(3_000_000_000)
TODAY = date(2026, 11, 16)


def _obligation(*, cumulative=(), prior=None, registered=False, today=TODAY, year=2026):
    return evaluate_obligation(ObligationInput(
        tax_year=year, cumulative_revenue=[Decimal(v) for v in cumulative], prior_year_revenue=prior,
        registered=registered, exempt_threshold=T, register_days=30, today=today))


def test_below_or_at_threshold_is_not_required():
    result = _obligation(cumulative=(200_000_000, 1_000_000_000), prior=T)       # đúng 1 tỷ không vượt

    assert (result.status, result.deadline, result.overdue) == (Status.NOT_REQUIRED, None, False)


@pytest.mark.parametrize("quarter, last_day", [(1, date(2026, 4, 30)), (2, date(2026, 7, 30)), (3, date(2026, 10, 30)),
                                               (4, date(2027, 1, 30))])
def test_exceeding_in_quarter_gives_deadline_last_day_plus_30(quarter, last_day):
    cumulative = [Decimal(0)] * (quarter - 1) + [Decimal(1_000_000_001)]

    result = _obligation(cumulative=cumulative, today=date(2026, 1, 1))

    assert result.status == Status.REQUIRED_PENDING_REGISTRATION and result.deadline == last_day


def test_first_exceeding_quarter_wins_even_if_later_quarters_are_lower():
    result = _obligation(cumulative=(500_000_000, 1_200_000_000, 900_000_000, 1_100_000_000))

    assert result.deadline == date(2026, 7, 30)                                  # Q2 + 30 ngày


def test_prior_year_above_threshold_is_required_from_start_of_year():
    result = _obligation(prior=Decimal(1_500_000_000), today=date(2026, 1, 31))

    assert result.status == Status.REQUIRED_PENDING_REGISTRATION
    assert result.deadline == date(2026, 1, 31) and result.overdue is False      # 01/01 + 30 ngày, đúng hạn
    assert _obligation(prior=Decimal(1_500_000_000), today=date(2026, 2, 1)).overdue is True


def test_prior_year_wins_over_later_quarter_deadline():
    result = _obligation(cumulative=(0, 0, 1_100_000_000), prior=Decimal(2_000_000_000))

    assert result.deadline == date(2026, 1, 31)


def test_registered_store_has_no_deadline():
    required = _obligation(cumulative=(1_100_000_000,), registered=True)
    optional = _obligation(cumulative=(400_000_000,), registered=True)

    assert (required.status, required.deadline, required.overdue) == (Status.REGISTERED, None, False)
    assert (optional.status, optional.deadline) == (Status.OPTIONAL_REGISTERED, None)


def test_overdue_only_after_deadline_day():
    on_deadline = _obligation(cumulative=(1_100_000_000,), today=date(2026, 4, 30))
    day_after = _obligation(cumulative=(1_100_000_000,), today=date(2026, 5, 1))

    assert on_deadline.overdue is False and day_after.overdue is True


def _profile(year: int, method: PitMethod, locked_until=None, source=MethodSource.CHOSEN) -> TaxProfile:
    return TaxProfile(tax_year=year, pit_method=method.value, method_locked_until_year=locked_until,
                      method_source=source.value)


def test_free_choice_profit_based_locks_until_next_year():
    assert free_decision(2026, PitMethod.PROFIT_BASED).locked_until_year == 2027
    assert free_decision(2026, PitMethod.REVENUE_PERCENT).locked_until_year is None
    assert required_method(2026, None, None, None, M) is None


def test_previous_year_lock_requires_profit_based():
    previous = _profile(2026, PitMethod.PROFIT_BASED, locked_until=2027)

    required = required_method(2027, None, previous, None, M)

    assert (required.method, required.locked_until_year, required.reason) == (PitMethod.PROFIT_BASED, 2027,
                                                                              LockReason.LOCKED)
    assert required_method(2028, None, previous, None, M) is None                 # hết khóa


def test_own_row_lock_blocks_reverting_in_same_year():
    own = _profile(2026, PitMethod.PROFIT_BASED, locked_until=2027)

    assert required_method(2026, own, None, None, M).reason == LockReason.LOCKED
    assert required_method(2026, _profile(2026, PitMethod.REVENUE_PERCENT), None, None, M) is None


@pytest.mark.parametrize("prior, forced", [(3_000_000_000, False), (3_000_000_001, True)])
def test_prior_year_over_three_billion_forces_profit_based(prior, forced):
    required = required_method(2027, None, None, Decimal(prior), M)

    assert (required is not None) is forced
    if forced:
        assert (required.method, required.source, required.reason) == (
            PitMethod.PROFIT_BASED, MethodSource.FORCED_OVER_3B, LockReason.FORCED_OVER_3B)
        assert required.locked_until_year == 2027


def test_over_three_billion_forces_profit_based_regardless_of_previous_method():
    big = Decimal(4 * 10 ** 9)
    after_percent = required_method(2027, None, _profile(2026, PitMethod.REVENUE_PERCENT), big, M)
    after_unlocked_profit = required_method(
        2028, None, _profile(2027, PitMethod.PROFIT_BASED, locked_until=2027), big, M)
    after_forced_profit = required_method(
        2028, None, _profile(2027, PitMethod.PROFIT_BASED, locked_until=2027, source=MethodSource.FORCED_OVER_3B),
        big, M)

    for required in (after_percent, after_unlocked_profit, after_forced_profit):
        assert required.method == PitMethod.PROFIT_BASED and required.reason == LockReason.FORCED_OVER_3B
        assert required.source == MethodSource.FORCED_OVER_3B


def test_forcing_keeps_chosen_source_and_the_longer_lock():
    own = _profile(2026, PitMethod.PROFIT_BASED, locked_until=2027)             # CHOSEN, khóa phủ 2026 và 2027
    previous = _profile(2026, PitMethod.PROFIT_BASED, locked_until=2027)

    kept = required_method(2026, own, None, Decimal(4 * 10 ** 9), M)
    inherited = required_method(2027, None, previous, Decimal(4 * 10 ** 9), M)

    assert (kept.source, kept.locked_until_year) == (MethodSource.CHOSEN, 2027)   # max(2026, 2027)
    assert (inherited.source, inherited.locked_until_year) == (MethodSource.FORCED_OVER_3B, 2027)


def test_forced_profile_is_released_when_prior_revenue_no_longer_over_three_billion():
    forced = _profile(2026, PitMethod.PROFIT_BASED, locked_until=2026, source=MethodSource.FORCED_OVER_3B)
    forced_with_next_year_lock = _profile(2027, PitMethod.PROFIT_BASED, locked_until=2028,
                                          source=MethodSource.FORCED_OVER_3B)

    assert required_method(2026, forced, None, Decimal(2 * 10 ** 9), M) is None          # sửa số nhập nhầm: gỡ được
    assert required_method(2027, forced_with_next_year_lock, None, None, M) is None      # chỉ CHOSEN mới khóa
    assert required_method(2027, None, forced, Decimal(0), M) is None                    # bản ép năm trước không khóa kế thừa


# Legacy PROFIT_BASED coverage: the method is off by default (spec 16 point 51), these tests need it on.
import pytest as _pytest  # noqa: E402

pytestmark = _pytest.mark.usefixtures("profit_method_on")
