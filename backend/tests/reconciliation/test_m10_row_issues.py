"""M10 row level problems and dedup (Q-M10-02, BR-M10-04, 07, 08; AC-M10-17)."""
from __future__ import annotations

import json

from app.modules.reconciliation.statement.analysis import analyze

from statement_builders import FAKE_ACCOUNT_MB, Txn, generic_grid, mb_grid, to_csv, to_xlsx


# ------------------------------------------------------------------ row level problems (Q-M10-02)
class TestRowIssues:
    def _mb(self, mutate):
        grid = mb_grid()
        mutate(grid)
        return analyze(to_xlsx(grid), FAKE_ACCOUNT_MB)

    def test_bad_date_row_is_reported_and_other_rows_survive(self):
        a = self._mb(lambda g: g[10].__setitem__(1, "32/13/2026 10:00:00"))   # row 11
        assert [(r.row_number, r.issues) for r in a.rows if r.issues] == [(11, ["DATE_INVALID"])]
        assert sum(1 for r in a.rows if r.txn is not None) == 3
        assert a.integrity.balance_check == "PASSED"      # money of the bad row still feeds the chain and totals

    def test_wrong_date_format_for_the_profile_is_a_row_error(self):
        a = self._mb(lambda g: g[11].__setitem__(1, "09-06-2026 08:15:30"))   # VietinBank style inside an MB file
        assert [r.issues for r in a.rows if r.issues] == [["DATE_INVALID"]]

    def test_empty_date_row_with_description_is_a_row_error(self):
        a = self._mb(lambda g: g[10].__setitem__(1, None))
        assert [r.issues for r in a.rows if r.issues] == [["DATE_INVALID"]]

    def test_row_without_code_and_without_balance_is_rejected(self):
        txns = [Txn("01/01/2026 10:00:00", credit=5_000, ref="R1"), Txn("02/01/2026 10:00:00", debit=1_000, ref=None)]
        a = analyze(to_csv(generic_grid(txns, with_balance=False)), None)
        assert [(r.row_number, r.issues) for r in a.rows if r.issues] == [(4, ["NO_DEDUP_KEY"])]
        assert a.rows[0].source_transaction_id == "R1" and a.rows[1].txn is None

    def test_row_without_code_but_with_balance_is_hashed(self):
        txns = [Txn("01/01/2026 10:00:00", credit=5_000, ref=None)]
        a = analyze(to_csv(generic_grid(txns)), None)
        assert a.rows[0].source_transaction_id.startswith("H:") and a.rows[0].issues == []

    def test_repeated_code_with_same_content_is_an_in_file_duplicate(self):
        txns = [Txn("01/01/2026 10:00:00", credit=5_000, ref="R1"), Txn("01/01/2026 10:00:00", credit=5_000, ref="R1")]
        grid = generic_grid(txns, with_balance=False)
        a = analyze(to_csv(grid), None)
        assert [r.in_file_duplicate for r in a.rows] == [False, True]

    def test_repeated_code_with_different_content_is_rejected_not_dropped(self):
        txns = [Txn("01/01/2026 10:00:00", credit=5_000, ref="R1"), Txn("02/01/2026 10:00:00", credit=9_000, ref="R1")]
        a = analyze(to_csv(generic_grid(txns, with_balance=False)), None)
        assert [r.issues for r in a.rows] == [[], ["SOURCE_ID_CONFLICT"]]

    def test_too_long_description_is_a_row_error(self):
        txns = [Txn("01/01/2026 10:00:00", credit=5_000, ref="R1", desc="x" * 1001)]
        a = analyze(to_csv(generic_grid(txns, with_balance=False)), None)
        assert a.rows[0].issues == ["TOO_LONG"]

    def test_issue_codes_never_contain_cell_values(self):
        txns = [Txn("01/01/2026 10:00:00", credit=5_000, ref="R1", desc="SECRET-NAME " + "x" * 1001)]
        a = analyze(to_csv(generic_grid(txns, with_balance=False)), None)
        assert "SECRET" not in json.dumps([r.issues for r in a.rows])

    def test_formula_text_is_kept_as_text_and_never_evaluated(self):
        grid = mb_grid()
        grid[9][7] = "=HYPERLINK(\"http://evil.example\",\"x\")"
        a = analyze(to_csv(grid), FAKE_ACCOUNT_MB)
        assert a.rows[0].txn.description.startswith("=HYPERLINK")       # plain text, nothing ran

    def test_xlsx_formula_cells_are_read_as_cached_value_only(self):
        grid = mb_grid()
        grid[9][7] = "=1+1"      # openpyxl writes a real formula cell without a cached value
        a = analyze(to_xlsx(grid), FAKE_ACCOUNT_MB)
        assert a.rows[0].issues == [] and a.rows[0].txn.description == ""
