"""M10 Q-M10-02 (decided 2026-11-03): a row with unreadable money rejects the WHOLE file; format errors that do not
touch money stay row-level only while the totals and the balance chain can still be verified.

Covers: reject-on-bad-money for every money issue code, no silent re-anchoring of the chain after a dropped row,
undated money rows (suspicion #4), opening + closing label on one row (#2), negative debit (#3).
All statements are synthetic (statement_builders).
"""
from __future__ import annotations

import json

import pytest

from app.core.errors import AppError
from app.modules.reconciliation.statement.analysis import analyze

from statement_builders import (
    FAKE_ACCOUNT_MB, Txn, generic_grid, mb_grid, to_csv, to_xlsx,
)

ROW_11 = 10   # grid index of sheet row 11 (second data row of the MB layout)
DEBIT, CREDIT, BALANCE = 4, 5, 6


def reject(grid, account=FAKE_ACCOUNT_MB, make=to_xlsx) -> AppError:
    with pytest.raises(AppError) as exc:
        analyze(make(grid), account)
    return exc.value


class TestMoneyRowsRejectTheFile:
    @pytest.mark.parametrize("column,value,code", [
        (DEBIT, "12x", "AMOUNT_INVALID"),
        (DEBIT, "120,000.5", "DECIMAL_AMOUNT"),
        (CREDIT, "10,000", "BOTH_SIDES_SET"),           # row 11 is a debit row: both sides set
        (DEBIT, None, "NO_AMOUNT"),
        (DEBIT, "-120,000", "NEGATIVE_AMOUNT"),         # suspicion #3: a negative debit is not read as an absolute value
        (BALANCE, "zz", "BALANCE_INVALID"),
    ])
    def test_each_money_issue_rejects_with_row_and_reason(self, column, value, code):
        grid = mb_grid()
        grid[ROW_11][column] = value
        err = reject(grid)
        assert (err.code, err.status_code) == ("IMPORT_FILE_INVALID", 422)
        assert err.details == {"reason": "ROW_MONEY_UNREADABLE", "rows": [{"row": 11, "reason": code}],
                               "total_bad_rows": 1}

    def test_details_never_contain_cell_contents(self):
        grid = mb_grid()
        grid[ROW_11][DEBIT] = "SECRET-12x"
        grid[ROW_11][7] = "SECRET-NAME"
        assert "SECRET" not in json.dumps(reject(grid).details)

    def test_csv_is_rejected_the_same_way(self):
        grid = mb_grid()
        grid[ROW_11][DEBIT] = "12x"
        assert reject(grid, make=to_csv).details["rows"] == [{"row": 11, "reason": "AMOUNT_INVALID"}]

    def test_rejected_even_when_no_check_could_have_run(self):
        txns = [Txn("01/01/2026 10:00:00", credit=5_000, ref="R1"), Txn("02/01/2026 10:00:00", debit=1_000, ref="R2")]
        grid = generic_grid(txns, with_balance=False)       # no balance column: nothing to verify against
        grid[3][1] = "1,0x0"
        err = reject(grid, account=None)
        assert err.details["rows"] == [{"row": 4, "reason": "AMOUNT_INVALID"}]

    def test_reported_rows_are_capped_but_counted(self):
        txns = [Txn(f"01/01/2026 10:00:{i:02d}", credit=1_000, ref=f"R{i}") for i in range(30)]
        grid = generic_grid(txns, with_balance=False)
        for row in grid[2:]:
            row[2] = "x"
        err = reject(grid, account=None)
        assert err.details["total_bad_rows"] == 30 and len(err.details["rows"]) == 20
        assert err.details["rows"][0] == {"row": 3, "reason": "AMOUNT_INVALID"}

    def test_unreadable_money_is_reported_before_a_balance_mismatch(self):
        grid = mb_grid(tamper_balance_row=3)
        grid[ROW_11][DEBIT] = "12x"
        assert reject(grid).details["reason"] == "ROW_MONEY_UNREADABLE"


class TestFormatErrorsOutsideMoneyStayRowLevel:
    def test_dropped_row_does_not_re_anchor_the_chain(self):
        """Row 11 has a bad date (dropped from the import) but its money still walks the chain: a wrong balance on
        row 12 is still found (the chain is not restarted from row 12's own balance)."""
        grid = mb_grid(tamper_balance_row=3)
        grid[ROW_11][1] = "32/13/2026 10:00:00"
        err = reject(grid)
        assert err.code == "IMPORT_BALANCE_MISMATCH" and err.details["check"] == "CHAIN" and err.details["row"] == 12

    def test_dropped_row_money_still_counts_in_the_totals(self):
        grid = mb_grid()
        grid[ROW_11][1] = "32/13/2026 10:00:00"
        a = analyze(to_xlsx(grid), FAKE_ACCOUNT_MB)
        assert [(r.row_number, r.issues) for r in a.rows if r.issues] == [(11, ["DATE_INVALID"])]
        assert a.integrity.balance_check == "PASSED"
        grid[ROW_11][1] = "32/13/2026 10:00:00"
        grid[-4][4] = "1"      # the totals row no longer matches the sums including the dropped row
        assert reject(grid).details["check"] == "TOTALS_ROW"

    def test_too_long_row_is_dropped_but_checked(self):
        grid = mb_grid()
        grid[ROW_11][7] = "x" * 1001
        a = analyze(to_xlsx(grid), FAKE_ACCOUNT_MB)
        assert [(r.row_number, r.issues) for r in a.rows if r.issues] == [(11, ["TOO_LONG"])]
        assert a.integrity.balance_check == "PASSED"


class TestUndatedMoneyRows:
    """Suspicion #4: an undated row with money and no text must not silently become 'the totals line'."""

    def _blank_text(self, grid, idx):
        for col in (3, 7):          # reference number and description
            grid[idx][col] = None

    def test_row_between_transactions_is_a_data_row_with_a_bad_date(self):
        grid = mb_grid()
        grid[ROW_11][1] = None
        self._blank_text(grid, ROW_11)
        a = analyze(to_xlsx(grid), FAKE_ACCOUNT_MB)
        assert [(r.row_number, r.issues) for r in a.rows if r.issues] == [(11, ["DATE_INVALID"])]
        assert a.integrity.balance_check == "PASSED"      # its money is in the sums and the chain

    def test_it_is_not_taken_as_totals_even_if_totals_follow(self):
        grid = mb_grid(labeled_totals=False)
        grid[ROW_11][1] = None
        self._blank_text(grid, ROW_11)
        a = analyze(to_xlsx(grid), FAKE_ACCOUNT_MB)
        assert len(a.rows) == 4 and a.integrity.balance_check == "PASSED"

    def test_trailing_unlabeled_totals_line_is_still_read(self):
        a = analyze(to_xlsx(mb_grid(labeled_totals=False)), FAKE_ACCOUNT_MB)
        assert len(a.rows) == 4 and a.integrity.balance_check == "PASSED"


class TestOpeningAndClosingOnOneRow:
    """Suspicion #2: one row holding both balance labels."""

    def _grid_with_both_on_one_row(self, row):
        grid = mb_grid()
        closing = next(i for i, r in enumerate(grid) if r and isinstance(r[0], str) and "Closing Balance" in r[0])
        del grid[closing]
        opening = next(i for i, r in enumerate(grid) if r and isinstance(r[0], str) and "Opening Balance" in r[0])
        grid[opening] = row
        return grid

    def test_two_values_in_two_cells_are_both_read(self):
        grid = self._grid_with_both_on_one_row([
            "Số dư đầu kỳ/ Opening Balance: 1,000,000 VND", None, "Số dư cuối kỳ/ Closing Balance: 2,980,000 VND"])
        a = analyze(to_xlsx(grid), FAKE_ACCOUNT_MB)
        assert (a.integrity.opening_balance, a.integrity.closing_balance) == (1_000_000, 2_980_000)
        assert a.integrity.balance_check == "PASSED"

    def test_wrong_closing_on_the_shared_row_is_caught(self):
        grid = self._grid_with_both_on_one_row([
            "Số dư đầu kỳ/ Opening Balance: 1,000,000 VND", None, "Số dư cuối kỳ/ Closing Balance: 2,980,001 VND"])
        assert reject(grid).details["check"] in ("CLOSING_TOTAL", "END_BALANCE")

    def test_both_labels_in_one_cell_is_ambiguous(self):
        grid = self._grid_with_both_on_one_row([
            "Số dư đầu kỳ: 1,000,000 VND Số dư cuối kỳ: 2,980,000 VND"])
        assert reject(grid).details == {"reason": "BALANCE_LABEL_AMBIGUOUS"}

    def test_labels_without_values_are_ambiguous(self):
        grid = self._grid_with_both_on_one_row(["Số dư đầu kỳ/ Opening Balance", "Số dư cuối kỳ/ Closing Balance"])
        assert reject(grid).details == {"reason": "BALANCE_LABEL_AMBIGUOUS"}
