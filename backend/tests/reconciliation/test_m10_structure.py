"""M10 structure rules from the code review: registry-driven profile, enums instead of raw strings, amount-mode table,
pure preview builder (no I/O)."""
from __future__ import annotations

import dataclasses
import uuid

import pytest
from pydantic import ValidationError

from app.modules.reconciliation import importer
from app.modules.reconciliation.importer import _build_preview
from app.modules.reconciliation.schemas import ImportMapping
from app.modules.reconciliation.statement import profiles as registry
from app.modules.reconciliation.statement.amount_modes import AMOUNT_MODES
from app.modules.reconciliation.statement.analysis import PreviewWarning, analyze
from app.modules.reconciliation.statement.engine import detect_profile
from app.modules.reconciliation.statement.integrity import BalanceCheck
from app.modules.reconciliation.statement.issues import MONEY_ISSUES, RowIssue
from app.modules.reconciliation.statement.profiles.base import AmountMode, Field, TxnType

from statement_builders import FAKE_ACCOUNT_MB, Txn, generic_grid, mb_grid, to_csv, to_xlsx


class TestProfileRegistryDrivesTheSchema:
    def test_registered_codes_are_accepted(self):
        for profile in registry.ALL_PROFILES:
            assert ImportMapping(profile=profile.code).profile == profile.code
        assert ImportMapping().profile is None

    def test_unknown_code_is_refused_with_the_field_name(self):
        with pytest.raises(ValidationError) as exc:
            ImportMapping(profile="NOPE")
        assert exc.value.errors()[0]["loc"] == ("profile",)

    def test_adding_a_bank_is_one_profile_and_one_registry_line(self, monkeypatch):
        newbank = dataclasses.replace(registry.GENERIC, code="NEWBANK", provider="NEWBANK",
                                      signatures=("ngan hang moi", "sao ke gia lap"))
        monkeypatch.setattr(registry, "PROFILES", registry.PROFILES + (newbank,))
        monkeypatch.setattr(registry, "ALL_PROFILES", registry.PROFILES + (registry.GENERIC,))
        assert ImportMapping(profile="NEWBANK").profile == "NEWBANK"           # schema: no edit needed
        grid = [["NGÂN HÀNG MỚI"], ["Sao kê giả lập"]] + generic_grid([Txn("01/01/2026 10:00:00", credit=5_000)])[1:]
        assert detect_profile(grid).code == "NEWBANK"                           # engine: no edit needed

    def test_column_and_date_format_errors_name_their_own_field(self):
        for payload, field in (({"columns": {"zzz": "a"}}, "columns"), ({"date_formats": ["x"]}, "date_formats")):
            with pytest.raises(ValidationError) as exc:
                ImportMapping(**payload)
            assert exc.value.errors()[0]["loc"][0] == field


class TestEnumsInsteadOfStrings:
    def test_balance_check_is_an_enum_and_results_use_it(self):
        assert {b.value for b in BalanceCheck} == {"PASSED", "SKIPPED"}
        result = analyze(to_xlsx(mb_grid()), FAKE_ACCOUNT_MB)
        assert result.integrity.balance_check is BalanceCheck.PASSED
        assert result.warnings == []

    def test_skipped_adds_the_warning_enum(self):
        txns = [Txn("01/01/2026 10:00:00", credit=5_000, ref="R1")]
        result = analyze(to_csv(generic_grid(txns, with_balance=False)), None)
        assert result.integrity.balance_check is BalanceCheck.SKIPPED
        assert PreviewWarning.BALANCE_CHECK_SKIPPED in result.warnings
        assert PreviewWarning.ACCOUNT_NUMBER_NOT_IN_FILE in result.warnings

    def test_direction_is_a_txn_type(self):
        rows = analyze(to_xlsx(mb_grid()), FAKE_ACCOUNT_MB).rows
        assert {r.txn.transaction_type for r in rows} == {TxnType.CREDIT, TxnType.DEBIT}
        assert all(isinstance(r.money.txn_type, TxnType) for r in rows)

    def test_issues_are_row_issue_members_and_compare_as_strings(self):
        grid = mb_grid()
        grid[10][1] = "bad"
        issues = [i for r in analyze(to_xlsx(grid), FAKE_ACCOUNT_MB).rows for i in r.issues]
        assert issues == [RowIssue.DATE_INVALID] and issues[0] == "DATE_INVALID"


class TestAmountModeTable:
    def test_every_mode_is_in_the_table(self):
        assert set(AMOUNT_MODES) == set(AmountMode)

    def test_money_fields_never_include_the_direction_column(self):
        assert AMOUNT_MODES[AmountMode.AMOUNT_WITH_DIRECTION].header_fields == (Field.AMOUNT, Field.DIRECTION)
        assert AMOUNT_MODES[AmountMode.AMOUNT_WITH_DIRECTION].money_fields == (Field.AMOUNT,)
        assert AMOUNT_MODES[AmountMode.DEBIT_CREDIT_COLUMNS].money_fields == (Field.DEBIT, Field.CREDIT)
        assert AMOUNT_MODES[AmountMode.SIGNED].money_fields == (Field.AMOUNT,)

    def test_money_issue_set_covers_the_amount_codes(self):
        assert {RowIssue.AMOUNT_INVALID, RowIssue.DECIMAL_AMOUNT, RowIssue.NEGATIVE_AMOUNT, RowIssue.BOTH_SIDES_SET,
                RowIssue.NO_AMOUNT, RowIssue.DIRECTION_INVALID, RowIssue.BALANCE_INVALID} == MONEY_ISSUES
        assert RowIssue.DATE_INVALID not in MONEY_ISSUES and RowIssue.TOO_LONG not in MONEY_ISSUES


class TestBuildPreviewIsPure:
    def _analysis(self):
        grid = mb_grid()
        grid[11][1] = "bad"                               # row 12 invalid
        return analyze(to_xlsx(grid), FAKE_ACCOUNT_MB)

    def test_counters(self):
        batch, account = uuid.uuid4(), uuid.uuid4()
        out = _build_preview(self._analysis(), batch_id=batch, account_id=account, stored_ids={"FT26000000000001"})
        assert (out.import_batch_id, out.account_id, out.dry_run) == (batch, account, True)
        assert (out.total_rows, out.credit_rows, out.debit_rows) == (4, 1, 2)
        assert [(r.row, r.reason) for r in out.invalid_rows] == [(12, "DATE_INVALID")]
        assert (out.duplicate_rows, out.new_rows) == (1, 2)
        assert out.total_rows == out.credit_rows + out.debit_rows + len(out.invalid_rows)
        assert out.balance_check is BalanceCheck.PASSED and out.expected_results is None and out.results is None

    def test_date_range_uses_valid_rows_only_and_can_be_empty(self):
        out = _build_preview(self._analysis(), batch_id=uuid.uuid4(), account_id=uuid.uuid4(), stored_ids=set())
        assert out.date_range.from_ == "2026-06-08" and out.date_range.to == "2026-06-10"
        empty = self._analysis()
        empty.rows = []
        out = _build_preview(empty, batch_id=uuid.uuid4(), account_id=uuid.uuid4(), stored_ids=set())
        assert (out.date_range.from_, out.date_range.to, out.total_rows) == (None, None, 0)

    def test_json_shape_serialises_enums_as_plain_strings(self):
        out = _build_preview(self._analysis(), batch_id=uuid.uuid4(), account_id=uuid.uuid4(), stored_ids=set())
        data = out.model_dump(mode="json", by_alias=True)
        assert data["balance_check"] == "PASSED" and data["invalid_rows"] == [{"row": 12, "reason": "DATE_INVALID"}]
        assert data["date_range"] == {"from": "2026-06-08", "to": "2026-06-10"}

    def test_the_module_has_no_db_in_the_builder_signature(self):
        import inspect
        assert "db" not in inspect.signature(importer._build_preview).parameters
