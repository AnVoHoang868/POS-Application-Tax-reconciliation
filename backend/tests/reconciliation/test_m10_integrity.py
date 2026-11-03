"""M10 whole-file integrity: balance chain, totals, account number (BR-M10-03, 09, 10, 11; AC-M10-13, 14, 20)."""
from __future__ import annotations

import pytest

from app.core.errors import AppError
from app.modules.reconciliation.statement.analysis import analyze

from statement_builders import (
    FAKE_ACCOUNT_MB, FAKE_ACCOUNT_VTB, Txn, generic_grid, mb_grid, to_csv, to_xlsx, vtb_grid,
)


def code_of(exc: pytest.ExceptionInfo[AppError]) -> str:
    return exc.value.code


# ------------------------------------------------------------------ integrity (AC-M10-13, 14, 20)
class TestIntegrity:
    @pytest.mark.parametrize("grid_fn,account,row", [
        (mb_grid, FAKE_ACCOUNT_MB, 10 + 2), (vtb_grid, FAKE_ACCOUNT_VTB, 9 + 2),
    ])
    def test_balance_changed_on_one_row_rejects_whole_file(self, grid_fn, account, row):
        grid = grid_fn(tamper_balance_row=3)
        with pytest.raises(AppError) as exc:
            analyze(to_xlsx(grid), account)
        assert code_of(exc) == "IMPORT_BALANCE_MISMATCH" and exc.value.status_code == 422
        assert exc.value.details == {"check": "CHAIN", "row": row, "expected": exc.value.details["expected"],
                                     "actual": exc.value.details["expected"] + (777 if grid_fn is mb_grid else 555)}

    def test_first_row_is_checked_against_opening_balance(self):
        with pytest.raises(AppError) as exc:
            analyze(to_xlsx(mb_grid(tamper_balance_row=1)), FAKE_ACCOUNT_MB)
        assert exc.value.details["row"] == 10 and exc.value.details["check"] == "CHAIN"

    def test_closing_total_mismatch(self):
        with pytest.raises(AppError) as exc:
            analyze(to_xlsx(mb_grid(closing_delta=1)), FAKE_ACCOUNT_MB)
        assert code_of(exc) == "IMPORT_BALANCE_MISMATCH"
        assert exc.value.details["check"] == "CLOSING_TOTAL"

    def test_vietin_totals_row_mismatch(self):
        grid = vtb_grid()
        grid[-3][2] = "999"   # tamper "Doanh so phat sinh" debit sum
        with pytest.raises(AppError) as exc:
            analyze(to_xlsx(grid), FAKE_ACCOUNT_VTB)
        assert exc.value.details["check"] == "TOTALS_ROW"

    def test_account_number_mismatch(self):
        with pytest.raises(AppError) as exc:
            analyze(to_xlsx(mb_grid()), "0000000000")
        assert code_of(exc) == "IMPORT_ACCOUNT_MISMATCH" and exc.value.status_code == 422
        with pytest.raises(AppError) as exc:
            analyze(to_xlsx(vtb_grid()), FAKE_ACCOUNT_MB)
        assert code_of(exc) == "IMPORT_ACCOUNT_MISMATCH"

    def test_account_number_compared_by_digits(self):
        assert analyze(to_xlsx(mb_grid()), "9900-1122 33445").integrity.balance_check == "PASSED"

    def test_selected_account_without_number_cannot_match_a_file_with_one(self):
        with pytest.raises(AppError) as exc:
            analyze(to_xlsx(mb_grid()), None)
        assert code_of(exc) == "IMPORT_ACCOUNT_MISMATCH"

    def test_no_account_number_in_file_is_only_a_warning(self):
        a = analyze(to_xlsx(mb_grid(account=None)), FAKE_ACCOUNT_MB)
        assert "ACCOUNT_NUMBER_NOT_IN_FILE" in a.warnings and a.integrity.balance_check == "PASSED"

    def test_no_balance_column_skips_the_check(self):
        txns = [Txn("01/01/2026 10:00:00", credit=5_000, ref="R1"), Txn("02/01/2026 10:00:00", debit=1_000, ref="R2")]
        a = analyze(to_csv(generic_grid(txns, with_balance=False)), None)
        assert a.profile_code == "GENERIC"
        assert a.integrity.balance_check == "SKIPPED" and "BALANCE_CHECK_SKIPPED" in a.warnings
        assert all(not r.issues for r in a.rows)

    def test_generic_with_balance_column_checks_the_chain(self):
        txns = [Txn("01/01/2026 10:00:00", credit=5_000, ref="R1"), Txn("02/01/2026 10:00:00", debit=1_000, ref="R2")]
        assert analyze(to_csv(generic_grid(txns)), None).integrity.balance_check == "PASSED"
        grid = generic_grid(txns)
        grid[3][3] = "9,999"
        with pytest.raises(AppError) as exc:
            analyze(to_csv(grid), None)
        assert exc.value.details["row"] == 4

    def test_without_opening_balance_the_chain_and_totals_are_still_checked(self):
        grid = vtb_grid()
        del grid[7]                      # drop the "So du dau ky" label row
        a = analyze(to_xlsx(grid), FAKE_ACCOUNT_VTB)
        assert a.integrity.opening_balance is None and a.integrity.balance_check == "PASSED"
        grid = vtb_grid(tamper_balance_row=3)
        del grid[7]
        with pytest.raises(AppError) as exc:
            analyze(to_xlsx(grid), FAKE_ACCOUNT_VTB)
        assert exc.value.details["check"] == "CHAIN"
