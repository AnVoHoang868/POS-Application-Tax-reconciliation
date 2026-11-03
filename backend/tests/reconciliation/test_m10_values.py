"""M10 statement values: money, date-times (Vietnam time), account masking (BR-M10-06, 07; no I/O)."""
from __future__ import annotations

from datetime import datetime, timezone

import pytest

from app.modules.reconciliation.statement.values import (
    MoneyError, mask_account, parse_datetime, parse_money, vn_date,
)


class TestValues:
    def test_money_text_with_thousands(self):
        assert parse_money("1,409,651") == 1_409_651
        assert parse_money(" 1,409,651 VND ") == 1_409_651
        assert parse_money("1,409,651.00") == 1_409_651
        assert parse_money("-120,000") == -120_000
        assert parse_money("(5,000)") == -5_000
        assert parse_money("0") == 0

    def test_money_dot_style(self):
        assert parse_money("1.409.651", ".") == 1_409_651
        assert parse_money("1.409.651,00", ".") == 1_409_651

    def test_money_numeric_cells(self):
        assert parse_money(1409651) == 1_409_651
        assert parse_money(1409651.0) == 1_409_651

    @pytest.mark.parametrize("cell", [None, "", "  ", "-"])
    def test_money_empty(self, cell):
        assert parse_money(cell) is None

    @pytest.mark.parametrize("cell,code", [
        ("1,409,651.50", "DECIMAL_AMOUNT"), (12.5, "DECIMAL_AMOUNT"),
        ("abc", "AMOUNT_INVALID"), ("1,23,4", "AMOUNT_INVALID"), ("12 34 x", "AMOUNT_INVALID"),
        (True, "AMOUNT_INVALID"), ("99,999,999,999,999", "AMOUNT_INVALID"), (float("nan"), "AMOUNT_INVALID"),
    ])
    def test_money_errors(self, cell, code):
        with pytest.raises(MoneyError) as exc:
            parse_money(cell)
        assert exc.value.code == code

    def test_datetime_mb_is_day_first_and_vietnam_time(self):
        got = parse_datetime("08/06/2026 09:30:00", ("dd/MM/yyyy HH:mm:ss",))
        assert got == datetime(2026, 6, 8, 2, 30, 0, tzinfo=timezone.utc)   # 8 June (not 6 August), 09:30 +07
        assert vn_date(got).isoformat() == "2026-06-08"

    def test_datetime_vietinbank_dashes(self):
        got = parse_datetime("30-09-2026 23:59:59", ("dd-MM-yyyy HH:mm:ss",))
        assert got == datetime(2026, 9, 30, 16, 59, 59, tzinfo=timezone.utc)
        assert vn_date(got).isoformat() == "2026-09-30"

    @pytest.mark.parametrize("text", ["13/13/2026 10:00:00", "31/02/2026 10:00:00", "08-06-2026 09:30:00",
                                      "8/6/2026 9:30:00", "2026-06-08 09:30:00", "", "ngay", "08/06/2026"])
    def test_datetime_strict_per_format(self, text):
        assert parse_datetime(text, ("dd/MM/yyyy HH:mm:ss",)) is None

    def test_datetime_excel_date_cell(self):
        got = parse_datetime(datetime(2026, 6, 8, 9, 30, 0), ("dd/MM/yyyy HH:mm:ss",))
        assert got == datetime(2026, 6, 8, 2, 30, 0, tzinfo=timezone.utc)

    def test_datetime_number_is_rejected(self):
        assert parse_datetime(46181.4, ("dd/MM/yyyy HH:mm:ss",)) is None

    def test_mask_account_keeps_last_four(self):
        assert mask_account("1234567890123") == "******0123"
        assert mask_account("12 34-56") == "******3456"
        assert mask_account("123") == "****123"
        assert mask_account("abc") is None
        assert mask_account(None) is None

