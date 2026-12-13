"""M10 - đọc tệp sao kê (M10-R1..R4): không cần cơ sở dữ liệu."""
import io
from datetime import datetime, timezone

import pytest
from openpyxl import Workbook

from app.core.errors import AppError
from app.modules.reconciliation import statement
from app.modules.reconciliation.service import transfer_code_candidates

HEADER = ["Ngày giao dịch", "Số tham chiếu", "Ghi nợ", "Ghi có", "Số dư", "Nội dung"]


def grid_of(*rows: list) -> statement.Grid:
    return [(n, list(cells)) for n, cells in enumerate([["SAO KÊ TÀI KHOẢN từ ngày 01/09"], HEADER, *rows], 1)]


@pytest.mark.parametrize("cell, expected", [
    (279000, 279000), (279000.0, 279000), ("279.000", 279000), ("1,234,567", 1234567), ("1.234.567,00", 1234567),
    ("-200.000 VND", -200000), ("+50,000.00", 50000), ("", None), (None, None), ("-", None),
])
def test_money_cells(cell, expected):
    assert statement._parse_money(cell) == expected


@pytest.mark.parametrize("cell", ["12.50", "abc", "1.2.3", 10.5])
def test_money_cells_that_are_not_whole_vnd(cell):
    with pytest.raises(ValueError):
        statement._parse_money(cell)


def test_detects_vietnamese_headers_and_reads_rows_oldest_first():
    grid = grid_of(
        ["02/09/2026 10:00:00", "FT2", "", "300.000", "1.300.000", "Khach B chuyen khoan"],
        ["01/09/2026 09:30:00", "FT1", "50.000", "", "1.000.000", "Phi dich vu"],
        ["", "", "50.000", "300.000", "", "Tổng cộng"],  # no date: not a transaction
        ["32/13/2026", "FT3", "", "10.000", "", "ngày sai"],
    )
    mapping = statement.detect_mapping(grid)
    assert (mapping.header_row, mapping.date, mapping.reference, mapping.debit, mapping.credit, mapping.balance,
            mapping.description) == (2, 0, 1, 2, 3, 4, 5)

    rows, invalid = statement.parse_rows(grid, mapping)
    assert invalid == [{"row": 6, "reason": "DATE_INVALID"}]
    assert [(r.transaction_type, r.amount, r.balance, r.source_transaction_id) for r in rows] == [
        ("DEBIT", 50_000, 1_000_000, "R:FT1"), ("CREDIT", 300_000, 1_300_000, "R:FT2")]  # file was newest first
    assert rows[0].transaction_time == datetime(2026, 9, 1, 2, 30, tzinfo=timezone.utc)  # 09:30 Vietnam time


def test_identical_lines_without_reference_are_all_kept():
    same = ["01/09/2026", "", "", "20.000", "", "ck"]
    rows, _ = statement.parse_rows(grid_of(same, same), statement.detect_mapping(grid_of(same)))
    first, second = (r.source_transaction_id for r in rows)
    assert first.startswith("H:") and second == f"{first}#2"


def test_signed_amount_column():
    grid = [(1, ["Date", "Amount", "Description"]), (2, ["2026-09-01", "-15000", "fee"]),
            (3, ["2026-09-02", "40000", "in"])]
    rows, _ = statement.parse_rows(grid, statement.detect_mapping(grid))
    assert [(r.transaction_type, r.amount) for r in rows] == [("DEBIT", 15_000), ("CREDIT", 40_000)]


def test_reads_xlsx_with_real_date_cells():
    book = Workbook()
    sheet = book.active
    sheet.append(HEADER)
    sheet.append([datetime(2026, 9, 1, 8, 0), "FT9", None, 279000, 500000, "PT2345ABCD"])
    buffer = io.BytesIO()
    book.save(buffer)

    grid = statement.read_table(buffer.getvalue(), "SaoKe.XLSX")
    rows, invalid = statement.parse_rows(grid, statement.detect_mapping(grid))
    assert not invalid and (rows[0].amount, rows[0].balance, rows[0].reference) == (279_000, 500_000, "FT9")


def test_unknown_columns_and_bad_files():
    assert statement.detect_mapping([(1, ["A", "B", "C"]), (2, ["x", "y", "z"])]) is None
    for content, name in ((b"%PDF-1.4", "saoke.pdf"), (b"not a zip", "saoke.xlsx"), (b"\xff\xfe\x00", "saoke.csv")):
        with pytest.raises(AppError) as error:
            statement.read_table(content, name)
        assert error.value.code == "IMPORT_FILE_INVALID"


def test_transfer_code_is_found_whatever_the_bank_does_to_the_content():
    assert transfer_code_candidates("MBVCB.123.pt 2345 abcd.Nguyễn Văn A chuyển tiền") == ["PT2345ABCD"]
    assert transfer_code_candidates("chuyen tien an trua") == []


def test_english_row_number_column_is_not_the_debit_column():
    """`No.` (row number) folds to the same letters as `Nợ`; only the Vietnamese word with its diacritic is a debit column."""
    english = [(1, ["No.", "Transaction Date", "Description", "Debit", "Credit", "Balance"]),
               (2, ["1", "01/09/2026", "PT7K2M9XQA khach ck", "", "279,000", "1,000,000"]),
               (3, ["2", "01/09/2026", "Phi SMS", "11,000", "", "989,000"])]
    mapping = statement.detect_mapping(english)
    assert (mapping.date, mapping.description, mapping.debit, mapping.credit, mapping.balance) == (1, 2, 3, 4, 5)
    rows, invalid = statement.parse_rows(english, mapping)
    assert invalid == [] and [(r.transaction_type, r.amount) for r in rows] == [("CREDIT", 279_000), ("DEBIT", 11_000)]

    vietnamese = [(1, ["STT", "Ngày", "Nợ", "Có", "Nội dung"]), (2, ["1", "01/09/2026", "", "279.000", "ck"])]
    mapping = statement.detect_mapping(vietnamese)
    assert (mapping.debit, mapping.credit, mapping.date) == (2, 3, 1)
