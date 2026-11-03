"""M10 column mapping and amount modes (M10-R2, ADR D-02)."""
from __future__ import annotations

import json

import pytest

from app.core.errors import AppError
from app.modules.reconciliation.statement.analysis import analyze
from app.modules.reconciliation.statement.engine import MappingOverride
from app.modules.reconciliation.statement.profiles.base import AmountMode, Field

from statement_builders import FAKE_ACCOUNT_MB, mb_grid, to_xlsx


def code_of(exc: pytest.ExceptionInfo[AppError]) -> str:
    return exc.value.code


# ------------------------------------------------------------------ mapping (M10-R2)
class TestMapping:
    def _odd_grid(self):
        return [["Báo cáo"],
                ["Thời điểm", "Rút", "Nạp", "Diễn tả", "Số ref"],
                ["01/01/2026 10:00:00", None, "5,000", "nap tien", "R1"],
                ["02/01/2026 10:00:00", "1,000", None, "rut tien", "R2"]]

    def test_unrecognised_header_asks_for_mapping_with_labels_only(self):
        with pytest.raises(AppError) as exc:
            analyze(to_xlsx(self._odd_grid()), None)
        assert code_of(exc) == "IMPORT_MAPPING_REQUIRED" and exc.value.status_code == 422
        details = exc.value.details
        assert details["profile_code"] == "GENERIC"
        assert details["headers"] == ["Thời điểm", "Rút", "Nạp", "Diễn tả", "Số ref"]
        blob = json.dumps(details, ensure_ascii=False)
        assert "nap tien" not in blob and "5,000" not in blob and "R1" not in blob

    def test_mapping_by_header_label(self):
        override = MappingOverride(profile_code="GENERIC", columns={
            Field.DATE: "Thời điểm", Field.DEBIT: "Rút", Field.CREDIT: "Nạp", Field.CONTENT: "Diễn tả",
            Field.SOURCE_ID: "Số ref"})
        a = analyze(to_xlsx(self._odd_grid()), None, override)
        assert [(r.txn.amount, r.txn.transaction_type) for r in a.rows] == [(5_000, "CREDIT"), (1_000, "DEBIT")]
        assert a.rows[0].source_transaction_id == "R1"

    def test_signed_amount_mode(self):
        grid = [["Ngày giao dịch", "Số tiền", "Nội dung", "Mã giao dịch"],
                ["01/01/2026 10:00:00", "5,000", "in", "R1"], ["02/01/2026 10:00:00", "-1,000", "out", "R2"]]
        a = analyze(to_xlsx(grid), None, MappingOverride(profile_code="GENERIC", amount_mode=AmountMode.SIGNED))
        assert [(r.txn.amount, r.txn.transaction_type) for r in a.rows] == [(5_000, "CREDIT"), (1_000, "DEBIT")]

    def test_amount_with_direction_mode(self):
        grid = [["Ngày giao dịch", "Số tiền", "Thu/Chi", "Nội dung", "Mã giao dịch"],
                ["01/01/2026 10:00:00", "5,000", "Thu", "in", "R1"], ["02/01/2026 10:00:00", "1,000", "Chi", "out", "R2"]]
        override = MappingOverride(profile_code="GENERIC", amount_mode=AmountMode.AMOUNT_WITH_DIRECTION)
        a = analyze(to_xlsx(grid), None, override)
        assert [(r.txn.amount, r.txn.transaction_type) for r in a.rows] == [(5_000, "CREDIT"), (1_000, "DEBIT")]

    def test_unknown_direction_rejects_the_file(self):
        grid = [["Ngày giao dịch", "Số tiền", "Thu/Chi", "Nội dung", "Mã giao dịch"],
                ["01/01/2026 10:00:00", "5,000", "Thu", "in", "R1"], ["03/01/2026 10:00:00", "1,000", "???", "bad", "R3"]]
        override = MappingOverride(profile_code="GENERIC", amount_mode=AmountMode.AMOUNT_WITH_DIRECTION)
        with pytest.raises(AppError) as exc:
            analyze(to_xlsx(grid), None, override)
        assert exc.value.details["rows"] == [{"row": 3, "reason": "DIRECTION_INVALID"}]

    def test_negative_amount_in_direction_mode_rejects_the_file(self):
        grid = [["Ngày giao dịch", "Số tiền", "Thu/Chi", "Nội dung", "Mã giao dịch"],
                ["01/01/2026 10:00:00", "-5,000", "Chi", "in", "R1"]]
        override = MappingOverride(profile_code="GENERIC", amount_mode=AmountMode.AMOUNT_WITH_DIRECTION)
        with pytest.raises(AppError) as exc:
            analyze(to_xlsx(grid), None, override)
        assert exc.value.details["rows"] == [{"row": 2, "reason": "NEGATIVE_AMOUNT"}]

    def test_dot_thousand_separator(self):
        grid = [["Ngày giao dịch", "Ghi Nợ", "Ghi Có", "Nội dung", "Mã giao dịch"],
                ["01/01/2026 10:00:00", None, "1.234.567", "in", "R1"]]
        a = analyze(to_xlsx(grid), None, MappingOverride(profile_code="GENERIC", thousand_separator="."))
        assert a.rows[0].txn.amount == 1_234_567

    def test_explicit_profile_overrides_signature(self):
        a = analyze(to_xlsx(mb_grid()), FAKE_ACCOUNT_MB, MappingOverride(profile_code="GENERIC"))
        assert a.profile_code == "GENERIC"


class TestHeaderGuess:
    """M10-5: IMPORT_MAPPING_REQUIRED shows labels of the header candidate row only, never data-like strings."""

    def _headers(self, grid):
        with pytest.raises(AppError) as exc:
            analyze(to_xlsx(grid), None)
        assert code_of(exc) == "IMPORT_MAPPING_REQUIRED"
        return exc.value.details["headers"]

    def test_strings_with_six_or_more_digits_are_dropped_from_the_header_row(self):
        grid = [["Chủ tài khoản", "NGUYEN VAN A", "Cửa hàng gia lập", "Ghi chú"],
                ["Thời điểm", "Rút", "Nạp", "Diễn tả", "Số ref", "STK 123456789012", "SĐT 0900000000"],
                ["01/01/2026 10:00:00", None, "5,000", "nap tien", "R1"]]
        assert self._headers(grid) == ["Thời điểm", "Rút", "Nạp", "Diễn tả", "Số ref"]

    def test_only_one_row_is_used(self):
        grid = [["Tên", "Địa chỉ", "Điện thoại", "Ghi chú", "Khác"],      # a text-heavy row, but not the header
                ["Thời điểm", "Rút", "Nạp"],
                ["01/01/2026 10:00:00", None, "5,000", "nap tien", "R1"]]
        assert self._headers(grid) == ["Tên", "Địa chỉ", "Điện thoại", "Ghi chú", "Khác"]   # the widest candidate wins, alone

    def test_numbers_and_dates_are_never_labels(self):
        grid = [["Cột A", "5,000", "12/12/26", "Cột B", "Cột C"],
                ["01/01/2026 10:00:00", None, "5,000", "nap tien", "R1"]]
        assert self._headers(grid) == ["Cột A", "Cột B", "Cột C"]

    def test_fewer_than_three_labels_gives_no_hint(self):
        assert self._headers([["Họ tên", "NGUYEN VAN A"], ["x", "y"]]) == []
