"""M10 round B1: the pure matching algorithm (BR-REC-02/03, BR-M10-12..17, 27; ADR D-09, D-10). No DB, no clock.

Synthetic data only. Covers the decision table of `matching.decide`, the money comparison (boundaries and MC/DC),
code extraction (AC-M10-49), same-file settling (AC-M10-57) and the pure suggestion ranking (AC-M10-44, Q-M10-23).
"""
from __future__ import annotations

import inspect
import pathlib
import uuid
from dataclasses import replace
from datetime import datetime, timedelta, timezone

import pytest

from app.db.enum import ConfirmationSource, InvoiceStatus, PaymentStatus
from app.modules.pos.bank_match import ConfirmStatus, PaymentSnapshot
from app.modules.reconciliation import matching
from app.modules.reconciliation.matching import (
    BankLine, MatchResult as R, Reason, after_confirm, decide, extract_transfer_codes, match_lines,
    normalize_content, rank_suggestions,
)

NOW = datetime(2026, 11, 3, 3, 0, 0, tzinfo=timezone.utc)
ACC = uuid.UUID(int=1)
OTHER = uuid.UUID(int=2)
CODE = "PTK7M2Q9XR"
CODE2 = "PTH3N8W4ZD"


def snap(code=CODE, amount=279_000, *, status=PaymentStatus.PENDING, source=None, account=ACC,
         invoice_status=InvoiceStatus.PENDING_PAYMENT, expires=NOW + timedelta(minutes=10), created=NOW,
         pid=None) -> PaymentSnapshot:
    return PaymentSnapshot(
        payment_id=pid or uuid.uuid4(), invoice_id=uuid.uuid4(), invoice_code="HD-1", account_id=account,
        method="BANK_TRANSFER", amount=amount, transfer_code=code, status=status.value,
        confirmation_source=source.value if source else None, confirmed_at=None,
        invoice_status=invoice_status.value, pending_expires_at=expires, created_at=created)


def line(desc=f"CK {CODE}", amount=279_000, *, credit=True, at=NOW, row=1, key=None) -> BankLine:
    return BankLine(key=key if key is not None else row, transaction_time=at, row_number=row, amount=amount,
                    is_credit=credit, description=desc)


def one(payment: PaymentSnapshot, ln: BankLine | None = None, **kw):
    return decide(ln or line(f"CK {payment.transfer_code}"), account_id=ACC,
                  payments={payment.transfer_code: [payment]}, now=NOW, **kw)


# ------------------------------------------------------------------ normalisation and code extraction (BR-M10-12)
class TestCodeExtraction:
    @pytest.mark.parametrize("text", [CODE, CODE.lower(), "PTK7 M2Q9 XR", "Chuyển khoản PTK7M2Q9XR cảm ơn",
                                      "pt k7m2 q9xr", "abcPTK7M2Q9XRxyz", "PTK7\tM2Q9\nXR"])
    def test_the_four_spec_forms_and_more(self, text):
        assert extract_transfer_codes(text)[0] == CODE

    def test_m9_receipt_code_is_not_a_transfer_code(self):
        assert extract_transfer_codes("CK PT000045 tien hang") == []

    @pytest.mark.parametrize("bad", ["PTK7M2Q9X", "PTK7M2Q", "PTI7M2Q9XR", "PTO7M2Q9XR", "PT07M2Q9XR", "PT17M2Q9XR",
                                     "PK7M2Q9XRAB", "TK7M2Q9XR", ""])
    def test_alphabet_and_length_are_enforced(self, bad):
        assert extract_transfer_codes(bad) == []

    def test_every_char_of_the_alphabet_is_accepted(self):
        alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        for i in range(0, len(alphabet) - 7):
            code = "PT" + alphabet[i:i + 8]
            assert extract_transfer_codes(code) == [code]

    def test_two_codes_keep_text_order_and_are_unique(self):
        assert extract_transfer_codes(f"{CODE2} roi {CODE} va {CODE2}") == [CODE2, CODE]

    def test_a_code_hidden_behind_another_pt_prefix_is_still_found(self):
        assert CODE in extract_transfer_codes("PT" + CODE)

    def test_normalisation_uppercases_strips_marks_and_whitespace(self):
        assert normalize_content("  Chuyển  khoản đơn\thàng ") == "CHUYENKHOANDONHANG"
        assert normalize_content(None) == "" and normalize_content("") == ""

    def test_code_with_vietnamese_diacritics_around_it(self):
        assert extract_transfer_codes("Đơn hàng: ptk7m2q9xr — cảm ơn") == [CODE]


# ------------------------------------------------------------------ money: boundaries and MC/DC (BR-M10-13)
class TestMoney:
    P = 279_000

    @pytest.mark.parametrize("amount,result,confirm", [
        (P, R.MATCHED, True), (P - 1, R.UNDERPAID, False), (P + 1, R.OVERPAID, True),
        (1, R.UNDERPAID, False), (P * 10, R.OVERPAID, True),
    ])
    def test_pending_payment_compares_with_its_own_amount(self, amount, result, confirm):
        d = one(snap(amount=self.P), line(amount=amount))
        assert (d.result, d.reason, d.confirm) == (result, None, confirm)
        assert (d.expected_amount, d.actual_amount) == (self.P, amount)

    def test_overpaid_still_confirms_only_the_payment_amount(self):
        d = one(snap(amount=self.P), line(amount=300_000))
        assert d.result is R.OVERPAID and d.confirm and d.expected_amount == self.P and d.actual_amount == 300_000

    def test_underpaid_never_confirms(self):
        assert one(snap(amount=self.P), line(amount=259_000)).confirm is False

    def test_each_money_condition_flips_the_result_alone_mcdc(self):
        # MC/DC over (amount == p), (amount < p) on a pending, valid, same-account payment: one changed input per pair
        base = one(snap(amount=self.P), line(amount=self.P)).result              # T,F  -> MATCHED
        assert one(snap(amount=self.P), line(amount=self.P - 1)).result != base  # F,T  -> UNDERPAID
        assert one(snap(amount=self.P), line(amount=self.P + 1)).result != base  # F,F  -> OVERPAID
        assert one(snap(amount=self.P), line(amount=self.P - 1)).result != \
            one(snap(amount=self.P), line(amount=self.P + 1)).result

    def test_manual_confirmed_by_amount_never_confirms_again(self):
        manual = snap(status=PaymentStatus.CONFIRMED, source=ConfirmationSource.MANUAL)
        for amount, result in ((279_000, R.MANUAL_CONFIRMED), (278_000, R.UNDERPAID), (280_000, R.OVERPAID)):
            d = one(manual, line(amount=amount))
            assert (d.result, d.confirm, d.reason) == (result, False, None)

    def test_expected_amount_of_unmatched_is_zero_and_actual_is_the_line(self):
        d = one(snap(status=PaymentStatus.EXPIRED), line(amount=123))
        assert (d.result, d.expected_amount, d.actual_amount) == (R.UNMATCHED, 0, 123)


# ------------------------------------------------------------------ decision table for one code
class TestDecisionTable:
    def test_no_code_in_text(self):
        d = decide(line("chuyen tien an trua"), account_id=ACC, payments={}, now=NOW)
        assert (d.result, d.reason, d.payment_id) == (R.UNMATCHED, Reason.NO_CODE, None)

    def test_code_shape_but_unknown_in_store_is_no_code(self):
        d = decide(line(f"CK {CODE}"), account_id=ACC, payments={}, now=NOW)
        assert (d.result, d.reason) == (R.UNMATCHED, Reason.NO_CODE)

    def test_account_mismatch_does_not_match_even_when_amount_equals(self):
        p = snap(account=OTHER)
        d = one(p)
        assert (d.result, d.reason, d.payment_id, d.confirm) == (R.UNMATCHED, Reason.ACCOUNT_MISMATCH,
                                                                 p.payment_id, False)

    def test_account_mismatch_wins_over_status(self):
        assert one(snap(account=OTHER, status=PaymentStatus.EXPIRED)).reason is Reason.ACCOUNT_MISMATCH
        assert one(snap(account=OTHER, status=PaymentStatus.CONFIRMED,
                        source=ConfirmationSource.MANUAL)).reason is Reason.ACCOUNT_MISMATCH

    @pytest.mark.parametrize("status", [PaymentStatus.EXPIRED, PaymentStatus.CANCELLED])
    def test_dead_payment_is_expired_payment(self, status):
        p = snap(status=status)
        d = one(p)
        assert (d.result, d.reason, d.payment_id, d.confirm) == (R.UNMATCHED, Reason.EXPIRED_PAYMENT, p.payment_id,
                                                                 False)

    def test_pending_past_expiry_is_expired_payment_boundary_inclusive(self):
        # AC-M10-32: exactly now counts as expired (<=), one second later is still payable
        assert one(snap(expires=NOW)).reason is Reason.EXPIRED_PAYMENT
        assert one(snap(expires=NOW - timedelta(seconds=1))).reason is Reason.EXPIRED_PAYMENT
        assert one(snap(expires=NOW + timedelta(seconds=1))).result is R.MATCHED
        assert one(snap(expires=None)).result is R.MATCHED          # MC/DC: second operand of `is not None and <= now`

    def test_confirmed_by_bank_match_is_already_settled(self):
        d = one(snap(status=PaymentStatus.CONFIRMED, source=ConfirmationSource.BANK_MATCH))
        assert (d.result, d.reason) == (R.UNMATCHED, Reason.ALREADY_SETTLED)

    def test_confirmed_instant_or_without_source_is_already_settled(self):
        assert one(snap(status=PaymentStatus.CONFIRMED, source=ConfirmationSource.INSTANT)).reason \
            is Reason.ALREADY_SETTLED
        assert one(snap(status=PaymentStatus.CONFIRMED)).reason is Reason.ALREADY_SETTLED

    def test_refunded_is_not_pending(self):
        d = one(snap(status=PaymentStatus.REFUNDED))
        assert (d.result, d.reason) == (R.UNMATCHED, Reason.NOT_PENDING)

    def test_pending_payment_of_a_non_pending_invoice_is_not_pending(self):
        assert one(snap(invoice_status=InvoiceStatus.COMPLETED)).reason is Reason.NOT_PENDING

    def test_not_locked_payment_is_not_pending(self):
        p = snap()
        d = one(p, locked_payment_ids=set())
        assert (d.result, d.reason, d.payment_id) == (R.UNMATCHED, Reason.NOT_PENDING, p.payment_id)
        assert one(p, locked_payment_ids={p.payment_id}).result is R.MATCHED

    def test_two_payments_with_one_code_are_ambiguous(self):
        a, b = snap(), snap()
        d = decide(line(), account_id=ACC, payments={CODE: [a, b]}, now=NOW)
        assert (d.result, d.reason, d.payment_id) == (R.UNMATCHED, Reason.AMBIGUOUS_CODE, None)


# ------------------------------------------------------------------ several codes in one text (BR-M10-12, Q-M10-24)
class TestSeveralCodes:
    def test_one_pending_among_several_wins(self):
        dead, live = snap(CODE, status=PaymentStatus.EXPIRED), snap(CODE2)
        d = decide(line(f"{CODE} {CODE2}"), account_id=ACC, payments={CODE: [dead], CODE2: [live]}, now=NOW)
        assert (d.result, d.payment_id) == (R.MATCHED, live.payment_id)

    def test_two_pending_codes_are_multiple_codes(self):
        a, b = snap(CODE), snap(CODE2)
        d = decide(line(f"{CODE} {CODE2}"), account_id=ACC, payments={CODE: [a], CODE2: [b]}, now=NOW)
        assert (d.result, d.reason, d.payment_id, d.confirm) == (R.UNMATCHED, Reason.MULTIPLE_CODES, None, False)

    def test_no_pending_takes_the_first_code_by_position_q_m10_24(self):
        expired = snap(CODE, status=PaymentStatus.EXPIRED)
        manual = snap(CODE2, status=PaymentStatus.CONFIRMED, source=ConfirmationSource.MANUAL)
        pay = {CODE: [expired], CODE2: [manual]}
        first = decide(line(f"{CODE} {CODE2}"), account_id=ACC, payments=pay, now=NOW)
        assert (first.reason, first.payment_id) == (Reason.EXPIRED_PAYMENT, expired.payment_id)
        second = decide(line(f"{CODE2} {CODE}"), account_id=ACC, payments=pay, now=NOW)
        assert (second.result, second.payment_id) == (R.MANUAL_CONFIRMED, manual.payment_id)

    def test_unknown_code_is_ignored_next_to_a_known_one(self):
        p = snap(CODE)
        d = decide(line(f"PTAAAAAAAA {CODE}"), account_id=ACC, payments={CODE: [p]}, now=NOW)
        assert d.result is R.MATCHED and d.payment_id == p.payment_id


# ------------------------------------------------------------------ one statement: ordering, debit, settling
class TestMatchLines:
    def test_debit_rows_get_no_decision(self):
        p = snap()
        assert match_lines([line(credit=False)], account_id=ACC, payments={CODE: [p]}, now=NOW) == []

    def test_earlier_transaction_settles_the_payment_and_the_later_one_is_already_settled(self):
        # AC-M10-57: ordered by transaction_time, not by file order
        p = snap()
        late = line(row=10, at=NOW + timedelta(hours=1), key="late")
        early = line(row=20, at=NOW, key="early")
        out = match_lines([late, early], account_id=ACC, payments={CODE: [p]}, now=NOW)
        assert [(d.key, d.result, d.reason) for d in out] == [
            ("early", R.MATCHED, None), ("late", R.UNMATCHED, Reason.ALREADY_SETTLED)]
        assert out[1].payment_id == p.payment_id

    def test_same_time_falls_back_to_row_number(self):
        p = snap()
        out = match_lines([line(row=2, key="b"), line(row=1, key="a")], account_id=ACC, payments={CODE: [p]}, now=NOW)
        assert [d.key for d in out] == ["a", "b"] and out[1].reason is Reason.ALREADY_SETTLED

    def test_underpaid_does_not_settle_the_payment(self):
        p = snap()
        out = match_lines([line(amount=100, row=1), line(amount=279_000, row=2)], account_id=ACC,
                          payments={CODE: [p]}, now=NOW)
        assert [d.result for d in out] == [R.UNDERPAID, R.MATCHED]

    def test_overpaid_settles_and_a_repeat_is_already_settled(self):
        p = snap()
        out = match_lines([line(amount=300_000, row=1), line(amount=279_000, row=2)], account_id=ACC,
                          payments={CODE: [p]}, now=NOW)
        assert [(d.result, d.reason) for d in out] == [(R.OVERPAID, None), (R.UNMATCHED, Reason.ALREADY_SETTLED)]

    def test_manual_confirmed_settles_once(self):
        p = snap(status=PaymentStatus.CONFIRMED, source=ConfirmationSource.MANUAL)
        out = match_lines([line(row=1), line(row=2)], account_id=ACC, payments={CODE: [p]}, now=NOW)
        assert [(d.result, d.reason) for d in out] == [(R.MANUAL_CONFIRMED, None),
                                                       (R.UNMATCHED, Reason.ALREADY_SETTLED)]

    def test_two_invoices_with_different_codes_match_by_the_amount_of_the_coded_payment(self):
        # AC-M10-5: 150,000 with P1's code is compared with P1 (279,000), never with P2 (150,000)
        p1, p2 = snap(CODE, 279_000), snap(CODE2, 150_000)
        d = match_lines([line(f"CK {CODE}", 150_000)], account_id=ACC, payments={CODE: [p1], CODE2: [p2]}, now=NOW)[0]
        assert (d.result, d.payment_id, d.expected_amount, d.actual_amount) == (R.UNDERPAID, p1.payment_id, 279_000,
                                                                               150_000)

    def test_duplicate_is_never_produced(self):
        lines = [line(row=i, amount=a, desc=desc) for i, (a, desc) in enumerate(
            [(279_000, CODE), (279_000, CODE), (5, "x"), (1, CODE2)], start=1)]
        out = match_lines(lines, account_id=ACC, payments={CODE: [snap()], CODE2: [snap(CODE2, 9)]}, now=NOW)
        assert "DUPLICATE" not in {d.result.value for d in out}

    def test_result_set_is_the_five_spec_values(self):
        # `R` is the shared db enum (round C, W-1); it also names DUPLICATE, which the matcher never yields (BR-M10-08)
        assert {r.value for r in R} - {"DUPLICATE"} == {"MATCHED", "UNDERPAID", "OVERPAID", "UNMATCHED",
                                                      "MANUAL_CONFIRMED"}


# ------------------------------------------------------------------ result of the M5 confirmation (defensive mapping)
class TestAfterConfirm:
    def decision(self):
        return one(snap(), line(amount=279_000))

    def test_confirmed_keeps_the_decision(self):
        d = self.decision()
        assert after_confirm(d, ConfirmStatus.CONFIRMED, None) is d

    def test_already_confirmed_by_bank_match_is_already_settled(self):
        d = after_confirm(self.decision(), ConfirmStatus.ALREADY_CONFIRMED, "BANK_MATCH")
        assert (d.result, d.reason, d.confirm) == (R.UNMATCHED, Reason.ALREADY_SETTLED, False)

    @pytest.mark.parametrize("amount,result", [(279_000, R.MANUAL_CONFIRMED), (200_000, R.UNDERPAID),
                                                (300_000, R.OVERPAID)])
    def test_already_confirmed_by_hand_follows_the_amount(self, amount, result):
        original = replace(self.decision(), actual_amount=amount)
        d = after_confirm(original, ConfirmStatus.ALREADY_CONFIRMED, "MANUAL")
        assert (d.result, d.confirm, d.expected_amount, d.actual_amount) == (result, False, 279_000, amount)

    def test_expired_and_not_pending(self):
        assert after_confirm(self.decision(), ConfirmStatus.EXPIRED, None).reason is Reason.EXPIRED_PAYMENT
        assert after_confirm(self.decision(), ConfirmStatus.NOT_PENDING, None).reason is Reason.NOT_PENDING


# ------------------------------------------------------------------ suggestions (BR-M10-16, Q-M10-23: "below 1%")
class TestSuggestions:
    T = NOW

    def cand(self, amount=279_000, *, age=timedelta(hours=1), status=PaymentStatus.PENDING, account=ACC, code=None):
        return snap(code or "PT" + uuid.uuid4().hex[:8].upper().translate(str.maketrans("01IO", "2345")),
                    amount, created=self.T - age, status=status, account=account)

    def test_ac_m10_44_scenario(self):
        same = [self.cand(age=timedelta(hours=h)) for h in (3, 1, 2)]
        half_pct = [self.cand(279_000 + 1_395, age=timedelta(hours=1)),       # 0.5% of 279,000 = 1,395
                    self.cand(279_000 - 1_395, age=timedelta(hours=2))]
        exactly_one_pct = self.cand(279_000 - 2_790)                          # 1.01% of the payment: excluded
        too_old = self.cand(age=timedelta(days=7, minutes=1))
        out = rank_suggestions(279_000, self.T, same + half_pct + [exactly_one_pct, too_old], account_id=ACC)
        assert len(out) == 5
        assert [s.same_amount for s in out] == [True, True, True, False, False]
        assert [s.difference_bp for s in out[3:]] == [49, 50]       # nearer to T first; bp = diff*10000/payment
        assert [s.payment.created_at for s in out[:3]] == sorted((s.created_at for s in same), reverse=True)
        assert exactly_one_pct not in [s.payment for s in out] and too_old not in [s.payment for s in out]

    def test_limit_is_five(self):
        assert len(rank_suggestions(279_000, self.T, [self.cand() for _ in range(9)], account_id=ACC)) == 5

    @pytest.mark.parametrize("delta,kept", [(0, True), (2_789, True), (2_790, False), (-2_789, True), (-2_790, False)])
    def test_one_percent_boundary_uses_the_payment_amount_as_denominator(self, delta, kept):
        cand = self.cand(279_000)
        assert bool(rank_suggestions(279_000 + delta, self.T, [cand], account_id=ACC)) is kept

    def test_window_is_closed_at_both_ends(self):
        assert rank_suggestions(279_000, self.T, [self.cand(age=timedelta(days=7))], account_id=ACC)
        assert rank_suggestions(279_000, self.T, [self.cand(age=timedelta(0))], account_id=ACC)
        assert not rank_suggestions(279_000, self.T, [self.cand(age=timedelta(days=7, seconds=1))], account_id=ACC)
        assert not rank_suggestions(279_000, self.T, [self.cand(age=-timedelta(seconds=1))], account_id=ACC)

    def test_other_account_or_not_pending_is_never_suggested(self):
        cands = [self.cand(account=OTHER), self.cand(status=PaymentStatus.CONFIRMED),
                 self.cand(status=PaymentStatus.EXPIRED)]
        assert rank_suggestions(279_000, self.T, cands, account_id=ACC) == []


# ------------------------------------------------------------------ structure
class TestPurity:
    def test_matching_has_no_db_clock_or_profile_knowledge(self):
        source = pathlib.Path(inspect.getsourcefile(matching)).read_text(encoding="utf-8")
        for forbidden in ("AsyncSession", "from sqlalchemy", "utcnow", "datetime.now", "statement.profiles",
                          "statement.engine", "time.time"):
            assert forbidden not in source, forbidden

    def test_pos_does_not_import_reconciliation(self):
        root = pathlib.Path(inspect.getsourcefile(matching)).parents[2]
        for path in (root / "modules" / "pos").glob("*.py"):
            assert "modules.reconciliation" not in path.read_text(encoding="utf-8"), path.name
