"""M10 bank profiles: registry, signature recognition, MB and VietinBank layouts (BR-M10-02, 04, AC-M10-16)."""
from __future__ import annotations

from datetime import datetime, timezone

import pytest

from app.core.errors import AppError
from app.modules.reconciliation.statement import profiles
from app.modules.reconciliation.statement.analysis import analyze
from app.modules.reconciliation.statement.engine import detect_profile
from app.modules.reconciliation.statement.profiles.base import fold

from statement_builders import (
    FAKE_ACCOUNT_MB, FAKE_ACCOUNT_VTB, Txn, generic_grid, mb_grid, to_csv, to_xlsx, vtb_grid,
)


class TestProfiles:
    def test_each_layout_matches_exactly_one_profile(self):
        for grid, expected in ((mb_grid(), "MB"), (vtb_grid(), "VIETINBANK")):
            hits = [p.code for p in profiles.PROFILES
                    if p.signatures and all(s in " ".join(fold(c) for r in grid[:30] for c in r)
                                            for s in p.signatures)]
            assert hits == [expected]
            assert detect_profile(grid).code == expected

    def test_unknown_layout_falls_back_to_generic(self):
        assert detect_profile(generic_grid([Txn("01/01/2026 10:00:00", credit=1)])).code == "GENERIC"

    def test_signatures_are_distinct(self):
        sigs = [p.signatures for p in profiles.PROFILES]
        assert len(set(sigs)) == len(sigs)

    def test_registry_lookup(self):
        assert profiles.get("MB").provider == "MB"
        assert profiles.get("NOPE") is None


# ------------------------------------------------------------------ MB
class TestMbProfile:
    @pytest.mark.parametrize("make", [to_xlsx, to_csv], ids=["xlsx", "csv"])
    def test_happy_path(self, make):
        a = analyze(make(mb_grid()), FAKE_ACCOUNT_MB)
        assert a.profile_code == "MB" and a.provider == "MB"
        assert len(a.rows) == 4 and all(not r.issues for r in a.rows)
        assert a.integrity.balance_check == "PASSED"
        assert (a.integrity.opening_balance, a.integrity.closing_balance) == (1_000_000, 2_980_000)
        assert a.integrity.statement_end_balance == 2_980_000
        assert a.warnings == []
        first = a.rows[0].txn
        assert first.amount == 500_000 and first.transaction_type == "CREDIT"
        assert first.transaction_time == datetime(2026, 6, 8, 2, 30, tzinfo=timezone.utc)
        assert a.rows[1].txn.transaction_type == "DEBIT"
        assert a.rows[0].source_transaction_id == "FT26000000000001"   # bank reference wins (BR-M10-04 step 1)

    def test_counterparty_account_is_masked_and_never_stored_in_full(self):
        a = analyze(to_xlsx(mb_grid()), FAKE_ACCOUNT_MB)
        txn = a.rows[0].txn
        assert txn.counterparty_account_masked == "******0123"
        assert txn.counterparty_name == "NGUYEN VAN TEST"
        assert "1234567890123" not in repr(a)

    def test_row_numbers_are_sheet_rows(self):
        a = analyze(to_xlsx(mb_grid()), FAKE_ACCOUNT_MB)
        assert [r.row_number for r in a.rows] == [10, 11, 12, 13]

    def test_totals_row_without_label_is_still_read(self):
        ok = analyze(to_xlsx(mb_grid(labeled_totals=False)), FAKE_ACCOUNT_MB)
        assert ok.integrity.balance_check == "PASSED" and len(ok.rows) == 4
        with pytest.raises(AppError) as exc:
            analyze(to_xlsx(mb_grid(labeled_totals=False, totals_delta=1)), FAKE_ACCOUNT_MB)
        assert exc.value.details["check"] == "TOTALS_ROW"

    def test_works_without_english_subheader(self):
        a = analyze(to_xlsx(mb_grid(with_subheader=False)), FAKE_ACCOUNT_MB)
        assert len(a.rows) == 4 and a.integrity.balance_check == "PASSED"

    def test_excel_date_cells_are_accepted(self):
        grid = mb_grid()
        grid[9][1] = datetime(2026, 6, 8, 9, 30, 0)
        a = analyze(to_xlsx(grid), FAKE_ACCOUNT_MB)
        assert a.rows[0].issues == []
        assert a.rows[0].txn.transaction_time == datetime(2026, 6, 8, 2, 30, tzinfo=timezone.utc)


# ------------------------------------------------------------------ VietinBank
class TestVietinProfile:
    @pytest.mark.parametrize("make", [to_xlsx, to_csv], ids=["xlsx", "csv"])
    def test_happy_path(self, make):
        a = analyze(make(vtb_grid()), FAKE_ACCOUNT_VTB)
        assert a.profile_code == "VIETINBANK"
        assert len(a.rows) == 5 and all(not r.issues for r in a.rows)
        assert a.integrity.balance_check == "PASSED"
        assert (a.integrity.opening_balance, a.integrity.closing_balance) == (591_169, 1_691_169)
        assert a.rows[0].txn.transaction_time == datetime(2026, 9, 30, 1, 0, tzinfo=timezone.utc)

    def test_rows_without_code_are_hashed_and_twins_stay_distinct(self):
        a = analyze(to_xlsx(vtb_grid()), FAKE_ACCOUNT_VTB)
        ids = [r.source_transaction_id for r in a.rows]
        assert ids[2].startswith("H:") and ids[3].startswith("H:") and len(ids[2]) == 66
        assert len(set(ids)) == 5 and not any(r.in_file_duplicate for r in a.rows)
        again = analyze(to_csv(vtb_grid()), FAKE_ACCOUNT_VTB)
        assert [r.source_transaction_id for r in again.rows] == ids          # stable across files and formats

    def test_hash_includes_balance(self):
        base = default_twins = [Txn("01-10-2026 09:00:00", debit=10_000, ref=None, desc="Phi")]
        a = analyze(to_xlsx(vtb_grid(base, opening=100_000)), FAKE_ACCOUNT_VTB)
        b = analyze(to_xlsx(vtb_grid(default_twins, opening=200_000)), FAKE_ACCOUNT_VTB)
        assert a.rows[0].source_transaction_id != b.rows[0].source_transaction_id
