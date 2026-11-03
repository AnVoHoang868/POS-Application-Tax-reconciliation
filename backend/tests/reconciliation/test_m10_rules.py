"""M10 round B2a: pure rules of the resolve table (SPEC 5.5, P-09, Q-M10-25) and the review-hours setting. No database."""
from __future__ import annotations

import pytest

from app.modules.reconciliation import rules
from app.modules.reconciliation.rules import Action
from app.services.store_settings import manual_confirm_review_hours

MATCH, INCOME, REFUND, COLLECT, IGNORE = (Action.MATCH_TO_PAYMENT, Action.RECORD_OTHER_INCOME, Action.REFUND_CUSTOMER,
                                          Action.COLLECT_REMAINDER, Action.IGNORE)


@pytest.mark.parametrize("result,reason,expected", [
    ("UNMATCHED", "NO_CODE", [MATCH, INCOME, IGNORE]),
    ("UNMATCHED", "AMBIGUOUS_CODE", [MATCH, INCOME, IGNORE]),
    ("UNMATCHED", "MULTIPLE_CODES", [MATCH, INCOME, IGNORE]),
    ("UNMATCHED", "NOT_PENDING", [MATCH, INCOME, IGNORE]),
    ("UNMATCHED", "ACCOUNT_MISMATCH", [MATCH, INCOME, IGNORE]),
    ("UNMATCHED", "ALREADY_SETTLED", [MATCH, INCOME, IGNORE]),
    ("UNMATCHED", "EXPIRED_PAYMENT", [REFUND, INCOME, IGNORE]),           # no MATCH_TO_PAYMENT; REFUND only here
    ("OVERPAID", None, [REFUND, INCOME, IGNORE]),                          # P-09: no MATCH_TO_PAYMENT
    ("UNDERPAID", None, [COLLECT, IGNORE]),
    ("MATCHED", None, []), ("MANUAL_CONFIRMED", None, []), ("DUPLICATE", None, []),
])
def test_action_table_for_unhandled_results(result, reason, expected):
    assert rules.static_actions(result, reason, "UNHANDLED") == expected


@pytest.mark.parametrize("status", ["RESOLVED", "IGNORED"])
def test_handled_results_allow_nothing(status):
    assert rules.static_actions("UNMATCHED", "NO_CODE", status) == []


def test_income_amount_is_the_excess_only_for_overpaid():
    assert rules.recorded_income_amount("UNMATCHED", 0, 500_000) == 500_000
    assert rules.recorded_income_amount("OVERPAID", 279_000, 300_000) == 21_000


def test_overpaid_and_expired_never_offer_a_match_and_never_collect():
    for result, reason in (("OVERPAID", None), ("UNMATCHED", "EXPIRED_PAYMENT")):
        assert Action.MATCH_TO_PAYMENT not in rules.static_actions(result, reason, "UNHANDLED")
        assert Action.COLLECT_REMAINDER not in rules.static_actions(result, reason, "UNHANDLED")
    assert Action.REFUND_CUSTOMER not in rules.static_actions("UNMATCHED", "NO_CODE", "UNHANDLED")


@pytest.mark.parametrize("settings,hours", [
    ({}, 48), ({"manual_confirm_review_hours": 1}, 1), ({"manual_confirm_review_hours": 72}, 72),
    ({"manual_confirm_review_hours": 0}, 48), ({"manual_confirm_review_hours": -5}, 48),
    ({"manual_confirm_review_hours": "12"}, 48), ({"manual_confirm_review_hours": True}, 48),
    ({"manual_confirm_review_hours": None}, 48),
])
def test_review_hours_setting_defaults_to_48(settings, hours):
    assert manual_confirm_review_hours(settings) == hours
