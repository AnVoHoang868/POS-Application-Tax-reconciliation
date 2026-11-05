"""M10 safe file reading (M10-R1, BR-M10-01, AC-M10-18)."""
from __future__ import annotations

import io
import zipfile

import openpyxl
import pytest

from app.core.errors import AppError
from app.modules.reconciliation.statement import reader
from app.modules.reconciliation.statement.analysis import analyze

from statement_builders import FAKE_ACCOUNT_MB, big_csv, mb_grid, to_csv, to_xlsx


def code_of(exc: pytest.ExceptionInfo[AppError]) -> str:
    return exc.value.code


# ------------------------------------------------------------------ file safety (M10-R1, BR-M10-01, AC-M10-18)
def _zip(entries: dict[str, bytes]) -> bytes:
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w", zipfile.ZIP_DEFLATED) as z:
        for name, data in entries.items():
            z.writestr(name, data)
    return buf.getvalue()


class TestFileSafety:
    def test_empty(self):
        with pytest.raises(AppError) as exc:
            analyze(b"", None)
        assert code_of(exc) == "IMPORT_FILE_INVALID" and exc.value.details["reason"] == "EMPTY_FILE"

    def test_not_utf8_csv(self):
        with pytest.raises(AppError) as exc:
            analyze("Ngày giao dịch;Nội dung\n".encode("utf-16"), None)
        assert code_of(exc) == "IMPORT_FILE_INVALID"
        with pytest.raises(AppError) as exc:
            analyze(b"Ngay giao dich,Noi dung\n\xe0\xff\xfe\n", None)
        assert exc.value.details["reason"] == "ENCODING"

    def test_legacy_xls_is_unsupported(self):
        with pytest.raises(AppError) as exc:
            analyze(b"\xd0\xcf\x11\xe0\xa1\xb1\x1a\xe1" + b"\x00" * 100, None)
        assert exc.value.details["reason"] == "UNSUPPORTED_FORMAT" and exc.value.status_code == 422

    def test_zip_that_is_not_xlsx(self):
        with pytest.raises(AppError) as exc:
            analyze(_zip({"hello.txt": b"hi"}), None)
        assert exc.value.details["reason"] == "NOT_XLSX"

    def test_corrupt_zip(self):
        with pytest.raises(AppError) as exc:
            analyze(b"PK\x03\x04" + b"garbage" * 20, None)
        assert code_of(exc) == "IMPORT_FILE_INVALID"

    def test_macro_enabled_workbook_is_refused(self):
        good = to_xlsx(mb_grid())
        entries = {n: zipfile.ZipFile(io.BytesIO(good)).read(n) for n in zipfile.ZipFile(io.BytesIO(good)).namelist()}
        entries["xl/vbaProject.bin"] = b"\x00macro"
        with pytest.raises(AppError) as exc:
            analyze(_zip(entries), FAKE_ACCOUNT_MB)
        assert exc.value.details["reason"] == "MACRO_NOT_ALLOWED"

    def test_zip_bomb_by_compression_ratio(self):
        good = to_xlsx(mb_grid())
        entries = {n: zipfile.ZipFile(io.BytesIO(good)).read(n) for n in zipfile.ZipFile(io.BytesIO(good)).namelist()}
        entries["xl/padding.bin"] = b"\x00" * (20 * 1024 * 1024)       # a few KB compressed, 20 MB unpacked
        bomb = _zip(entries)
        assert len(bomb) < reader.MAX_FILE_BYTES
        with pytest.raises(AppError) as exc:
            analyze(bomb, FAKE_ACCOUNT_MB)
        assert code_of(exc) == "IMPORT_FILE_TOO_LARGE" and exc.value.status_code == 413
        assert exc.value.details["reason"] == "COMPRESSION_RATIO"

    def test_too_many_zip_entries(self):
        good = to_xlsx(mb_grid())
        entries = {n: zipfile.ZipFile(io.BytesIO(good)).read(n) for n in zipfile.ZipFile(io.BytesIO(good)).namelist()}
        for i in range(reader.MAX_ZIP_ENTRIES + 1):
            entries[f"xl/extra{i}.xml"] = b"<a/>"
        with pytest.raises(AppError) as exc:
            analyze(_zip(entries), FAKE_ACCOUNT_MB)
        assert exc.value.details["reason"] == "ZIP_ENTRIES"

    def test_size_boundary_5_mb(self):
        base = to_csv(mb_grid())
        exact = base + b"\n" * (reader.MAX_FILE_BYTES - len(base))
        assert len(exact) == 5 * 1024 * 1024
        assert analyze(exact, FAKE_ACCOUNT_MB).integrity.balance_check == "PASSED"      # exactly 5 MB is accepted
        with pytest.raises(AppError) as exc:
            analyze(exact + b"\n", FAKE_ACCOUNT_MB)
        assert code_of(exc) == "IMPORT_FILE_TOO_LARGE" and exc.value.details["max_bytes"] == 5242880

    def test_5000_rows_accepted_and_5001_rejected(self):
        ok = analyze(big_csv(5000), None)
        assert len(ok.rows) == 5000 and ok.integrity.balance_check == "PASSED"
        with pytest.raises(AppError) as exc:
            analyze(big_csv(5001), None)
        assert code_of(exc) == "IMPORT_FILE_TOO_LARGE" and exc.value.status_code == 413
        assert exc.value.details["max_rows"] == 5000

    def test_5000_rows_xlsx(self):
        grid = [["Ngày giao dịch", "Ghi Nợ", "Ghi Có", "Số dư", "Nội dung", "Mã giao dịch"]]
        balance = 0
        for i in range(5000):
            balance += 1000
            grid.append([f"01/01/2026 10:{i // 60 % 60:02d}:{i % 60:02d}", None, "1,000", f"{balance:,}", f"d{i}", f"R{i}"])
        a = analyze(to_xlsx(grid), None)
        assert len(a.rows) == 5000 and a.integrity.balance_check == "PASSED"
        grid.append(["01/01/2026 11:59:59", None, "1,000", f"{balance + 1000:,}", "extra", "RX"])
        with pytest.raises(AppError) as exc:
            analyze(to_xlsx(grid), None)
        assert exc.value.status_code == 413

    def test_huge_empty_tail_does_not_hang_or_fail(self):
        base = to_csv(mb_grid())
        a = analyze(base + b"\n" * 100_000, FAKE_ACCOUNT_MB)
        assert len(a.rows) == 4

    def test_delimiter_semicolon_and_tab(self):
        for delim in (";", "\t"):
            a = analyze(to_csv(mb_grid(), delimiter=delim), FAKE_ACCOUNT_MB)
            assert a.profile_code == "MB" and len(a.rows) == 4

    def test_utf8_bom_csv(self):
        a = analyze(b"\xef\xbb\xbf" + to_csv(mb_grid()), FAKE_ACCOUNT_MB)
        assert len(a.rows) == 4

    def test_binary_nul_csv(self):
        with pytest.raises(AppError) as exc:
            analyze(b"abc\x00def", None)
        assert exc.value.details["reason"] == "BINARY_CONTENT"

    def test_defusedxml_is_active(self):
        assert openpyxl.xml.DEFUSEDXML is True


# ------------------------------------------------------------------ M10-3: per-part limits, dimension, cells per row
def _entries(data: bytes) -> dict[str, bytes]:
    with zipfile.ZipFile(io.BytesIO(data)) as z:
        return {n: z.read(n) for n in z.namelist()}


def _sheet_xml(rows: int, cells_per_row: int, dimension: str | None) -> bytes:
    dim = f'<dimension ref="{dimension}"/>' if dimension else ""
    cell = '<c t="inlineStr"><is><t>x</t></is></c>'
    body = "".join(f'<row r="{i}">{cell * cells_per_row}</row>' for i in range(1, rows + 1))
    return (f'<?xml version="1.0" encoding="UTF-8"?><worksheet xmlns="http://schemas.openxmlformats.org/'
            f'spreadsheetml/2006/main">{dim}<sheetData>{body}</sheetData></worksheet>').encode()


def _with_sheet(xml: bytes) -> bytes:
    entries = _entries(to_xlsx(mb_grid()))
    entries["xl/worksheets/sheet1.xml"] = xml
    return _zip(entries)


class TestPartLimits:
    def test_limits_are_the_proposed_ones(self):
        assert reader.MAX_SHEET_XML_BYTES == 15 * 1024 * 1024
        assert reader.MAX_SHARED_STRINGS_BYTES == 10 * 1024 * 1024

    def test_sheet_xml_over_its_limit(self, monkeypatch):
        monkeypatch.setattr(reader, "MAX_SHEET_XML_BYTES", 500)
        with pytest.raises(AppError) as exc:
            analyze(to_xlsx(mb_grid()), FAKE_ACCOUNT_MB)
        assert code_of(exc) == "IMPORT_FILE_TOO_LARGE" and exc.value.details["reason"] == "SHEET_SIZE"

    def test_shared_strings_over_its_limit(self, monkeypatch):
        monkeypatch.setattr(reader, "MAX_SHARED_STRINGS_BYTES", 100)
        entries = _entries(to_xlsx(mb_grid()))
        entries["xl/sharedStrings.xml"] = b"<sst>" + b"<si><t>x</t></si>" * 20 + b"</sst>"     # 345 bytes
        with pytest.raises(AppError) as exc:
            analyze(_zip(entries), FAKE_ACCOUNT_MB)
        assert code_of(exc) == "IMPORT_FILE_TOO_LARGE" and exc.value.details["reason"] == "SHARED_STRINGS_SIZE"

    def test_a_real_16_mb_sheet_part_is_refused(self):
        import os
        filler = b"".join(bytes([b]) + bytes(63) for b in os.urandom(256 * 1024))   # 16 MB, ratio well under 100
        xml = b"<?xml version=\"1.0\"?><worksheet><!--" + filler + b"--></worksheet>"
        assert len(xml) > reader.MAX_SHEET_XML_BYTES
        with pytest.raises(AppError) as exc:
            analyze(_with_sheet(xml), FAKE_ACCOUNT_MB)
        assert exc.value.details["reason"] in ("SHEET_SIZE", "COMPRESSION_RATIO")
        if exc.value.details["reason"] == "COMPRESSION_RATIO":      # pragma: no cover - environment dependent
            pytest.skip("filler compressed more than 100:1 on this zlib")

    def test_a_normal_statement_is_under_every_limit(self):
        assert analyze(to_xlsx(mb_grid()), FAKE_ACCOUNT_MB).integrity.balance_check == "PASSED"


class TestSheetShape:
    @pytest.mark.parametrize("dimension,reason", [
        ("A1:K5301", "SHEET_DIMENSION"),       # one row more than MAX_SCAN_ROWS
        ("A1:AE10", "SHEET_DIMENSION"),        # 31 columns
        ("A1:XFD1048576", "SHEET_DIMENSION"),
    ])
    def test_declared_dimension_over_5300_by_30(self, dimension, reason):
        with pytest.raises(AppError) as exc:
            analyze(_with_sheet(_sheet_xml(2, 3, dimension)), FAKE_ACCOUNT_MB)
        assert code_of(exc) == "IMPORT_FILE_TOO_LARGE" and exc.value.details["reason"] == reason

    def test_dimension_exactly_at_the_limit_is_fine(self):
        reader._vet_zip(_with_sheet(_sheet_xml(2, 3, "A1:AD5300")))        # 30 columns, 5300 rows: not refused

    def test_single_cell_dimension_is_understood(self):
        reader._vet_zip(_with_sheet(_sheet_xml(1, 1, "A1")))

    def test_more_than_30_cells_in_one_row_even_with_a_lying_dimension(self):
        for dimension in ("A1:C2", None):
            with pytest.raises(AppError) as exc:
                analyze(_with_sheet(_sheet_xml(2, 31, dimension)), FAKE_ACCOUNT_MB)
            assert exc.value.details["reason"] == "ROW_CELLS"

    def test_30_cells_per_row_are_fine(self):
        reader._vet_zip(_with_sheet(_sheet_xml(3, 30, None)))

    def test_real_openpyxl_sheet_with_a_far_away_cell(self):
        wb = openpyxl.Workbook()
        wb.active.cell(row=5301, column=1, value="x")
        buf = io.BytesIO()
        wb.save(buf)
        with pytest.raises(AppError) as exc:
            analyze(buf.getvalue(), None)
        assert exc.value.details["reason"] == "SHEET_DIMENSION"

    def test_column_letters_to_numbers(self):
        assert [reader._column_number(c) for c in (b"A", b"Z", b"AA", b"AD", b"AE", b"XFD")] == [1, 26, 27, 30, 31, 16384]


class TestLabelCellCut:
    def test_cells_are_cut_before_folding(self):
        from app.modules.reconciliation.statement import engine
        assert len(engine._fold_cell("A" * 5000)) == engine.LABEL_CELL_CHARS == 200
        assert engine._fold_cell(None) == "" and engine._fold_cell(123) == "123"

    def test_long_cells_in_data_rows_are_still_read_in_full(self):
        grid = mb_grid()
        grid[9][7] = "mô tả " * 150                 # 900 characters: valid, nothing is cut from data cells
        a = analyze(to_xlsx(grid), FAKE_ACCOUNT_MB)
        assert a.rows[0].issues == [] and len(a.rows[0].txn.description) == 899
        grid[9][7] = "mô tả " * 300                 # 1,800 characters: a row error, the money still checks
        a = analyze(to_xlsx(grid), FAKE_ACCOUNT_MB)
        assert a.rows[0].issues == ["TOO_LONG"] and a.integrity.balance_check == "PASSED"


class TestCsvFieldLimit:
    def test_field_limit_is_10000(self):
        import csv
        assert reader.CSV_FIELD_SIZE_LIMIT == 10_000 and csv.field_size_limit() == 10_000

    def test_field_over_the_limit_is_a_malformed_file(self):
        grid = mb_grid()
        grid[9][7] = "x" * 10_001
        with pytest.raises(AppError) as exc:
            analyze(to_csv(grid), FAKE_ACCOUNT_MB)
        assert code_of(exc) == "IMPORT_FILE_INVALID" and exc.value.details["reason"] == "CSV_MALFORMED"

    def test_field_between_2000_and_10000_is_a_row_error(self):
        grid = mb_grid()
        grid[9][7] = "x" * 5000
        a = analyze(to_csv(grid), FAKE_ACCOUNT_MB)
        assert [(r.row_number, r.issues) for r in a.rows if r.issues] == [(10, ["TOO_LONG"])]


# ------------------------------------------------------------------ R2-01: limits do not depend on path or namespace prefix
def _noisy_sheet(rows: int, cells: int) -> bytes:
    """Cells with random text so deflate cannot hide the width behind the compression-ratio guard."""
    import os
    def row(i: int) -> str:
        return f'<row r="{i}">' + "".join(
            f'<c t="inlineStr"><is><t>{os.urandom(8).hex()}</t></is></c>' for _ in range(cells)) + "</row>"
    body = "".join(row(i) for i in range(1, rows + 1))
    return (f'<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>{body}'
            f'</sheetData></worksheet>').encode()


def _moved_sheet(path: str, xml: bytes) -> bytes:
    entries = _entries(to_xlsx(mb_grid()))
    del entries["xl/worksheets/sheet1.xml"]
    entries[path] = xml
    # round E: the sheet is found only through the workbook relationship, so point it at the new place
    rels = entries["xl/_rels/workbook.xml.rels"].decode().replace(
        'Target="/xl/worksheets/sheet1.xml"', f'Target="/{path}"')
    entries["xl/_rels/workbook.xml.rels"] = rels.encode()
    return _zip(entries)


class TestVetIsPathIndependent:
    @pytest.mark.parametrize("path", ["xl/data/s.xml", "xl/worksheets/sub/s.xml", "xl/Worksheets/SHEET1.XML", "docProps/x.xml"])
    def test_wide_row_refused_wherever_the_part_sits(self, path):
        with pytest.raises(AppError) as exc:
            analyze(_moved_sheet(path, _noisy_sheet(2, 1000)), FAKE_ACCOUNT_MB)
        assert exc.value.details["reason"] == "ROW_CELLS"

    def test_prefixed_cells_are_counted(self):
        import os
        cells = "".join(f"<x:c t=\"inlineStr\"><x:is><x:t>{os.urandom(8).hex()}</x:t></x:is></x:c>" for _ in range(1000))
        xml = (f'<x:worksheet xmlns:x="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><x:sheetData>'
               f'<x:row r="1">{cells}</x:row></x:sheetData></x:worksheet>').encode()
        with pytest.raises(AppError) as exc:
            analyze(_moved_sheet("xl/worksheets/sheet1.xml", xml), FAKE_ACCOUNT_MB)
        assert exc.value.details["reason"] == "ROW_CELLS"

    def test_single_line_thousand_cells(self):
        xml = _noisy_sheet(1, 4000)
        with pytest.raises(AppError) as exc:
            analyze(_with_sheet(xml), FAKE_ACCOUNT_MB)
        assert exc.value.details["reason"] == "ROW_CELLS"

    def test_dimension_at_odd_path_is_checked(self):
        with pytest.raises(AppError) as exc:
            analyze(_moved_sheet("xl/data/s.xml", _sheet_xml(1, 1, "A1:K9999")), FAKE_ACCOUNT_MB)
        assert exc.value.details["reason"] == "SHEET_DIMENSION"

    def test_large_shared_strings_at_odd_path(self, monkeypatch):
        monkeypatch.setattr(reader, "MAX_SHARED_STRINGS_BYTES", 100)
        entries = _entries(to_xlsx(mb_grid()))
        entries.pop("xl/sharedStrings.xml", None)
        ct = entries["[Content_Types].xml"].decode().replace(
            "</Types>", '<Override PartName="/xl/odd/strings.xml" ContentType='
            '"application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml"/></Types>')
        entries["[Content_Types].xml"] = ct.encode()
        entries["xl/odd/strings.xml"] = b"<sst>" + b"<si><t>x</t></si>" * 20 + b"</sst>"
        with pytest.raises(AppError) as exc:
            analyze(_zip(entries), FAKE_ACCOUNT_MB)
        assert exc.value.details["reason"] == "SHARED_STRINGS_SIZE"

    def test_non_sheet_xml_part_gets_its_own_reason(self, monkeypatch):
        monkeypatch.setattr(reader, "MAX_SHEET_XML_BYTES", 10 ** 9)
        monkeypatch.setattr(reader, "MAX_OTHER_XML_BYTES", 300)       # a non-sheet xml part is capped by this
        entries = _entries(to_xlsx(mb_grid()))
        entries["xl/other/big.xml"] = b"<a>" + b"<b/>" * 200 + b"</a>"
        with pytest.raises(AppError) as exc:
            analyze(_zip(entries), FAKE_ACCOUNT_MB)
        assert exc.value.details["reason"] == "XML_PART_SIZE" and exc.value.details["max_bytes"] == 300   # R3-10

    def test_valid_statement_still_reads(self):
        assert analyze(to_xlsx(mb_grid()), FAKE_ACCOUNT_MB).integrity.balance_check == "PASSED"
