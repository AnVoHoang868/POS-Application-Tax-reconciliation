"""M10 round D: R3-01 (parts found through rels / Overrides), R3-02 (encoding-proof streaming count),
R3-03 (smaller caps for non-sheet parts), R3-10 (XML_PART_SIZE reason).

All fixtures are invented; the real-structure files only mimic the part layout of the two bank exports.
"""
from __future__ import annotations

import io
import os
import re
import time
import tracemalloc
import zipfile

import openpyxl
import pytest

from app.core.errors import AppError
from app.modules.reconciliation.statement import reader
from app.modules.reconciliation.statement.analysis import analyze

from statement_builders import FAKE_ACCOUNT_MB, FAKE_ACCOUNT_VTB, mb_grid, to_xlsx, vtb_grid

MAIN_NS = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
REL_TYPE = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
SST_CT = "application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml"


def _zip(entries: dict[str, bytes]) -> bytes:
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w", zipfile.ZIP_DEFLATED) as z:
        for name, data in entries.items():
            z.writestr(name, data)
    return buf.getvalue()


def _entries(data: bytes) -> dict[str, bytes]:
    with zipfile.ZipFile(io.BytesIO(data)) as z:
        return {n: z.read(n) for n in z.namelist()}


def _reason(data: bytes) -> str:
    with pytest.raises(AppError) as exc:
        reader._vet_zip(data)
    return exc.value.details["reason"]


def _noisy_sheet(rows: int, cells: int, *, decl: str = '<?xml version="1.0" encoding="UTF-8"?>') -> str:
    def row(i: int) -> str:
        return f'<row r="{i}">' + "".join(
            f'<c t="inlineStr"><is><t>{os.urandom(8).hex()}</t></is></c>' for _ in range(cells)) + "</row>"
    body = "".join(row(i) for i in range(1, rows + 1))
    return f'{decl}<worksheet xmlns="{MAIN_NS}"><sheetData>{body}</sheetData></worksheet>'


def _valid_sheet(entries: dict[str, bytes]) -> bytes:
    return entries["xl/worksheets/sheet1.xml"]


def _sheet_elsewhere(name: str, xml: bytes, target: str | None = None, *, keep_override: bool = False) -> dict[str, bytes]:
    """Move the sheet part to `name`; only the workbook relationship (Target) says where it is."""
    entries = _entries(to_xlsx(mb_grid()))
    del entries["xl/worksheets/sheet1.xml"]
    entries[name] = xml
    rels = entries["xl/_rels/workbook.xml.rels"].decode().replace(
        'Target="/xl/worksheets/sheet1.xml"', f'Target="{target or "/" + name}"')
    entries["xl/_rels/workbook.xml.rels"] = rels.encode()
    ct = entries["[Content_Types].xml"].decode()
    marker = '<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml" />'
    assert marker in ct
    ct = ct.replace(marker, "" if not keep_override else marker.replace("/xl/worksheets/sheet1.xml", "/" + name))
    entries["[Content_Types].xml"] = ct.encode()
    return entries


def _strings_elsewhere(name: str, xml: bytes) -> dict[str, bytes]:
    """A sharedStrings part at an odd name known only through a [Content_Types].xml Override."""
    entries = _entries(to_xlsx(mb_grid()))
    entries[name] = xml
    ct = entries["[Content_Types].xml"].decode()
    ct = re.sub(r'<Override PartName="/xl/sharedStrings.xml"[^>]*/>', "", ct)      # the odd one is the only one
    ct = ct.replace("</Types>", f'<Override PartName="/{name}" ContentType="{SST_CT}" /></Types>')
    entries["[Content_Types].xml"] = ct.encode()
    return entries


# ------------------------------------------------------------------ R3-01
class TestPartsFoundByReferenceNotByExtension:
    def test_positive_control_valid_sheet_at_odd_name_is_read_by_openpyxl(self):
        entries = _sheet_elsewhere("xl/worksheets/s.bin", _valid_sheet(_entries(to_xlsx(mb_grid()))))
        assert analyze(_zip(entries), FAKE_ACCOUNT_MB).integrity.balance_check == "PASSED"

    def test_sheet_in_bin_declared_by_workbook_rels_is_vetted(self):
        entries = _sheet_elsewhere("xl/worksheets/s.bin", _noisy_sheet(2, 1000).encode())
        assert _reason(_zip(entries)) == "ROW_CELLS"

    @pytest.mark.parametrize("name,target", [
        ("xl/worksheets/s.bin", "worksheets/s.bin"),                     # relative target
        ("xl/data/s.dat", "../xl/data/s.dat"),                           # ../ goes out and back in
        ("xl/we ird/ü ñ#s.q", "we ird/ü ñ#s.q"),                         # odd characters
        ("data.s", "/data.s"),                                           # outside xl/, no extension of note
    ])
    def test_odd_names_and_relative_targets(self, name, target):
        entries = _sheet_elsewhere(name, _noisy_sheet(2, 1000).encode(), target)
        assert _reason(_zip(entries)) == "ROW_CELLS"

    def test_unnormalised_target_is_refused_not_resolved(self):
        """Round E: an odd target ('.' segment) is not simulated, the whole file is refused."""
        entries = _sheet_elsewhere("xl/data/s3.dat", _noisy_sheet(2, 1000).encode(), "./x/../../xl/data/s3.dat")
        assert _reason(_zip(entries)) == "PACKAGE_INVALID"
        assert reader._resolve_internal("xl/_rels/workbook.xml.rels", "../xl/data/s3.dat") == "xl/data/s3.dat"

    def test_sheet_declared_by_override_only_is_not_read(self):
        """Only the workbook relationship names the sheet; an Override-only part is never given to openpyxl."""
        entries = _sheet_elsewhere("xl/zzz/s.bin", _noisy_sheet(2, 1000).encode(), keep_override=True)
        entries["xl/_rels/workbook.xml.rels"] = entries["xl/_rels/workbook.xml.rels"].replace(
            b"/xl/zzz/s.bin", b"/xl/zzz/missing.bin")
        assert _reason(_zip(entries)) == "NOT_XLSX"

    def test_shared_strings_at_dat_declared_by_override(self, monkeypatch):
        monkeypatch.setattr(reader, "MAX_SHARED_STRINGS_BYTES", 100)
        entries = _strings_elsewhere("xl/data/ss.dat", b"<sst>" + b"<si><t>x</t></si>" * 20 + b"</sst>")
        assert _reason(_zip(entries)) == "SHARED_STRINGS_SIZE"

    def test_shared_strings_at_dat_element_cap(self, monkeypatch):
        monkeypatch.setattr(reader, "MAX_SHEET_XML_ELEMENTS", 30)
        entries = _strings_elsewhere("xl/data/ss.dat", b"<sst>" + b"<si><t>x</t></si>" * 20 + b"</sst>")
        assert _reason(_zip(entries)) == "XML_ELEMENTS"

    def test_valid_shared_strings_at_dat_still_reads(self):
        entries = _strings_elsewhere("xl/data/ss.dat", b'<sst xmlns="%s"><si><t>x</t></si></sst>' % MAIN_NS.encode())
        assert analyze(_zip(entries), FAKE_ACCOUNT_MB).integrity.balance_check == "PASSED"

    @pytest.mark.parametrize("payload,reason", [
        (b"\x00\x01\x02not xml at all\xff\xfe", "XML_ENCODING"),            # NUL in the first bytes
        (b"just text, no markup", "XML_INVALID"),
        (b"<sst><si><t>unclosed</si></sst>", "XML_INVALID"),
        (b"<sst>\xff\xfe\xfd</sst>", "XML_INVALID"),                        # not UTF-8
    ])
    def test_referenced_part_that_is_not_utf8_xml_is_refused(self, payload, reason):
        assert _reason(_zip(_strings_elsewhere("xl/data/ss.dat", payload))) == reason
        assert _reason(_zip(_sheet_elsewhere("xl/worksheets/s.bin", payload))) == reason

    def test_workbook_relationship_to_a_binary_looking_type_is_not_a_sheet(self):
        """An 'image' label buys nothing: such a relationship is not a worksheet, so there is no sheet to read."""
        entries = _sheet_elsewhere("xl/worksheets/s.bin", _noisy_sheet(2, 1000).encode())
        rels = entries["xl/_rels/workbook.xml.rels"].decode().replace(f"{REL_TYPE}/worksheet", f"{REL_TYPE}/image")
        entries["xl/_rels/workbook.xml.rels"] = rels.encode()
        assert _reason(_zip(entries)) == "NOT_XLSX"

    def test_big_rels_element_cap_and_size_cap(self, monkeypatch):
        relationships = "".join(
            f'<Relationship Id="x{i}" Type="{REL_TYPE}/hyperlink" Target="https://e.test/{i}" TargetMode="External"/>'
            for i in range(100))
        xml = f'<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">{relationships}</Relationships>'
        entries = _entries(to_xlsx(mb_grid()))
        entries["xl/worksheets/_rels/sheet1.xml.rels"] = xml.encode()
        monkeypatch.setattr(reader, "MAX_OTHER_XML_ELEMENTS", 50)
        assert _reason(_zip(entries)) == "XML_ELEMENTS"
        monkeypatch.undo()
        monkeypatch.setattr(reader, "MAX_OTHER_XML_BYTES", 1000)
        assert _reason(_zip(entries)) == "XML_PART_SIZE"

    def test_real_sized_rels_over_2_mb(self, monkeypatch):
        monkeypatch.setattr(reader, "MAX_COMPRESSION_RATIO", 10 ** 9)
        relationships = "".join(
            f'<Relationship Id="r{i}" Type="{REL_TYPE}/hyperlink" Target="https://e.test/{i:08d}" TargetMode="External"/>'
            for i in range(25_000))
        xml = f'<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">{relationships}</Relationships>'
        assert len(xml) > reader.MAX_OTHER_XML_BYTES
        entries = _entries(to_xlsx(mb_grid()))
        entries["xl/_rels/workbook.xml.rels"] = entries["xl/_rels/workbook.xml.rels"].replace(
            b"</Relationships>", relationships.encode() + b"</Relationships>")
        assert _reason(_zip(entries)) == "XML_PART_SIZE"

    def test_rels_not_next_to_a_known_part_is_still_vetted(self):
        entries = _entries(to_xlsx(mb_grid()))
        rel = "".join(f"<Relationship Id='a{i}' Type='t' Target='b{i}'/>" for i in range(30))
        entries["zz/_rels/odd.rels"] = f"<Relationships>{rel}</Relationships>".encode()
        reader._vet_zip(_zip(entries))                     # fine
        entries["zz/_rels/odd.rels"] = b"\xff\xfe<\x00R\x00"
        assert _reason(_zip(entries)) == "XML_ENCODING"

    def test_million_cells_refused_before_any_dom_is_built(self, monkeypatch):
        def boom(*_a, **_k):
            raise AssertionError("openpyxl must not be reached")
        monkeypatch.setattr(openpyxl, "load_workbook", boom)
        monkeypatch.setattr(reader, "MAX_COMPRESSION_RATIO", 10 ** 9)
        wide = b'<worksheet><sheetData><row r="1">' + b"<c/>" * 1_000_000 + b"</row></sheetData></worksheet>"
        many_rows = b"<worksheet><sheetData>" + b'<row><c/></row>' * 600_000 + b"</sheetData></worksheet>"
        deep = b"<worksheet>" + b"<a/>" * 1_000_000 + b"</worksheet>"
        for xml, reason in ((wide, "ROW_CELLS"), (many_rows, "ROW_COUNT"), (deep, "XML_ELEMENTS")):
            data = _zip(_sheet_elsewhere("xl/worksheets/s.bin", xml))
            tracemalloc.start()
            try:
                with pytest.raises(AppError) as exc:
                    analyze(data, FAKE_ACCOUNT_MB)
                _, peak = tracemalloc.get_traced_memory()
            finally:
                tracemalloc.stop()
            assert exc.value.details["reason"] == reason
            assert peak < 8 * 1024 * 1024, f"{reason}: peak {peak} bytes"


def _real_like(grid, *, account: str, big_styles: bool, printer: bool) -> bytes:
    """Invented file with the part layout of the real exports (sharedStrings, drawing, png, printerSettings .bin)."""
    entries = _entries(to_xlsx(grid))
    entries["xl/sharedStrings.xml"] = (
        f'<sst xmlns="{MAIN_NS}" count="900" uniqueCount="900">' + "".join(
            f"<si><t>chuoi gia lap so {i:04d}</t></si>" for i in range(900)) + "</sst>").encode()
    entries["xl/drawings/drawing1.xml"] = b'<xdr:wsDr xmlns:xdr="http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing"/>'
    entries["xl/drawings/_rels/drawing1.xml.rels"] = (
        f'<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" '
        f'Type="{REL_TYPE}/image" Target="../media/image1.png"/></Relationships>').encode()
    entries["xl/media/image1.png"] = b"\x89PNG\r\n\x1a\n" + os.urandom(2000)
    sheet_rels = [f'<Relationship Id="rId1" Type="{REL_TYPE}/drawing" Target="../drawings/drawing1.xml"/>']
    if printer:
        entries["xl/printerSettings/printerSettings1.bin"] = os.urandom(3800)
        sheet_rels.append(f'<Relationship Id="rId2" Type="{REL_TYPE}/printerSettings" '
                          f'Target="../printerSettings/printerSettings1.bin"/>')
    entries["xl/worksheets/_rels/sheet1.xml.rels"] = (
        '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
        + "".join(sheet_rels) + "</Relationships>").encode()
    entries["xl/_rels/workbook.xml.rels"] = entries["xl/_rels/workbook.xml.rels"].replace(
        b"</Relationships>",
        f'<Relationship Type="{REL_TYPE}/sharedStrings" Target="sharedStrings.xml" Id="rId9"/></Relationships>'.encode())
    ct = entries["[Content_Types].xml"].decode().replace(
        "</Types>",
        f'<Default Extension="png" ContentType="image/png"/><Default Extension="bin" '
        f'ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.printerSettings"/>'
        f'<Override PartName="/xl/sharedStrings.xml" ContentType="{SST_CT}"/>'
        f'<Override PartName="/xl/drawings/drawing1.xml" ContentType="application/vnd.openxmlformats-officedocument.drawing+xml"/></Types>')
    entries["[Content_Types].xml"] = ct.encode()
    if big_styles:
        pad = "".join(f'<numFmt numFmtId="{200 + i}" formatCode="0.{"0" * (i % 5 + 1)}&quot;x{i}&quot;"/>' for i in range(6600))
        styles = entries["xl/styles.xml"].decode().replace('<numFmts count="0" />', f'<numFmts count="6600">{pad}</numFmts>')
        assert 380_000 < len(styles) < 500_000
        entries["xl/styles.xml"] = styles.encode()
    return _zip(entries)


class TestRealStructureStillReads:
    def test_mb_like_with_drawing_and_png(self):
        data = _real_like(mb_grid(), account=FAKE_ACCOUNT_MB, big_styles=False, printer=False)
        assert analyze(data, FAKE_ACCOUNT_MB).integrity.balance_check == "PASSED"

    def test_vietinbank_like_with_bin_png_and_400kb_styles(self):
        data = _real_like(vtb_grid(), account=FAKE_ACCOUNT_VTB, big_styles=True, printer=True)
        names = zipfile.ZipFile(io.BytesIO(data)).namelist()
        assert "xl/printerSettings/printerSettings1.bin" in names and "xl/media/image1.png" in names
        assert analyze(data, FAKE_ACCOUNT_VTB).integrity.balance_check == "PASSED"

    def test_non_xml_binary_parts_are_not_parsed_but_still_counted(self):
        entries = _entries(_real_like(mb_grid(), account=FAKE_ACCOUNT_MB, big_styles=False, printer=True))
        entries["xl/printerSettings/printerSettings1.bin"] = b"\x00" * (20 * 1024 * 1024)
        assert _reason(_zip(entries)) == "COMPRESSION_RATIO"         # ratio limit still applies to a .bin
        entries["xl/printerSettings/printerSettings1.bin"] = os.urandom(900)
        for i in range(reader.MAX_ZIP_ENTRIES):                       # entry-count limit still applies
            entries[f"xl/pad/{i}.bin"] = b"x"
        assert _reason(_zip(entries)) == "ZIP_ENTRIES"

    def test_total_uncompressed_limit_still_applies_to_bin(self, monkeypatch):
        monkeypatch.setattr(reader, "MAX_UNCOMPRESSED_BYTES", 5000)
        entries = _entries(_real_like(mb_grid(), account=FAKE_ACCOUNT_MB, big_styles=False, printer=True))
        assert _reason(_zip(entries)) == "UNCOMPRESSED_SIZE"


# ------------------------------------------------------------------ R3-02
def _put_sheet(xml: bytes) -> bytes:
    return _zip(_sheet_elsewhere("xl/worksheets/sheet1.xml", xml, "/xl/worksheets/sheet1.xml"))


class TestEncodingProofCount:
    def test_utf16_with_bom_wide_row(self):
        xml = _noisy_sheet(1, 2000).encode("utf-16")                     # BOM + UTF-16LE
        assert _reason(_put_sheet(xml)) == "XML_ENCODING"
        assert _reason(_put_sheet(_noisy_sheet(1, 2000).encode("utf-16-be"))) == "XML_ENCODING"

    def test_utf16_without_bom_with_declaration(self):
        xml = _noisy_sheet(1, 2000, decl='<?xml version="1.0" encoding="UTF-16"?>').encode("utf-16-le")
        assert not xml.startswith(b"\xff\xfe")
        assert _reason(_put_sheet(xml)) == "XML_ENCODING"
        assert _reason(_put_sheet(_noisy_sheet(1, 2000, decl="").encode("utf-16-le"))) == "XML_ENCODING"   # no declaration

    def test_utf32(self):
        assert _reason(_put_sheet(_noisy_sheet(1, 2000).encode("utf-32"))) == "XML_ENCODING"
        assert _reason(_put_sheet(_noisy_sheet(1, 2000).encode("utf-32-le"))) == "XML_ENCODING"
        assert _reason(_put_sheet(_noisy_sheet(1, 2000).encode("utf-32-be"))) == "XML_ENCODING"

    def test_declared_latin1(self):
        xml = _noisy_sheet(1, 5, decl='<?xml version="1.0" encoding="ISO-8859-1"?>').encode("latin-1")
        assert _reason(_put_sheet(xml)) == "XML_ENCODING"
        xml = _noisy_sheet(1, 5, decl="<?xml version='1.0' encoding = 'windows-1252' ?>").encode()
        assert _reason(_put_sheet(xml)) == "XML_ENCODING"

    def test_every_part_not_only_sheets(self):
        entries = _entries(to_xlsx(mb_grid()))
        for name in ("xl/styles.xml", "xl/workbook.xml", "xl/_rels/workbook.xml.rels", "[Content_Types].xml"):
            bad = dict(entries)
            bad[name] = '<?xml version="1.0" encoding="UTF-16"?><a/>'.encode("utf-16")
            assert _reason(_zip(bad)) == "XML_ENCODING", name

    def test_entity_bomb_is_blocked(self):
        bomb = (b'<?xml version="1.0"?><!DOCTYPE lolz [<!ENTITY lol "lol"><!ENTITY lol2 "&lol;&lol;&lol;&lol;&lol;&lol;">'
                b'<!ENTITY lol3 "&lol2;&lol2;&lol2;&lol2;&lol2;&lol2;">]><worksheet>&lol3;</worksheet>')
        assert _reason(_put_sheet(bomb)) == "XML_FORBIDDEN"
        external = b'<?xml version="1.0"?><!DOCTYPE a [<!ENTITY x SYSTEM "file:///etc/passwd">]><a>&x;</a>'
        assert _reason(_put_sheet(external)) == "XML_FORBIDDEN"

    def test_valid_utf8_sheet_with_bom_and_accents(self):
        xml = b"\xef\xbb\xbf" + _noisy_sheet(3, 5).replace("</sheetData>", "<!-- ghi chú tiếng Việt --></sheetData>").encode()
        reader._vet_zip(_put_sheet(xml))

    def test_cells_counted_wherever_they_are(self):
        # a prefixed namespace, a late <row>, attributes spanning lines: counted all the same
        cells = "".join(f'<x:c\n t="n"><x:v>{i}</x:v></x:c>' for i in range(31))
        xml = (f'<x:worksheet xmlns:x="{MAIN_NS}"><x:sheetData><x:row\nr="1">{cells}</x:row></x:sheetData></x:worksheet>').encode()
        assert _reason(_put_sheet(xml)) == "ROW_CELLS"

    def test_dimension_anywhere_not_only_in_the_head(self):
        filler = "<!--" + os.urandom(10000).hex() + "-->"
        xml = f'<worksheet>{filler}<dimension ref="A1:K9999"/><sheetData/></worksheet>'.encode()
        assert _reason(_put_sheet(xml)) == "SHEET_DIMENSION"
        xml = b'<worksheet><x:dimension xmlns:x="u" ref="A1:AE3"/><sheetData/></worksheet>'
        assert _reason(_put_sheet(xml)) == "SHEET_DIMENSION"

    def test_dimension_with_absurd_digits_is_refused_not_crashed(self):
        xml = ('<worksheet><dimension ref="A1:%s1"/><sheetData/></worksheet>' % ("A" * 5000)).encode()
        assert _reason(_put_sheet(xml)) == "SHEET_DIMENSION"
        xml = ('<worksheet><dimension ref="A1:B%s"/><sheetData/></worksheet>' % ("9" * 5000)).encode()
        assert _reason(_put_sheet(xml)) == "SHEET_DIMENSION"

    def test_row_count_cap(self):
        xml = b"<worksheet><sheetData>" + b"".join(b'<row r="%d"/>' % i for i in range(1, reader.MAX_SCAN_ROWS + 2)) + b"</sheetData></worksheet>"
        assert _reason(_put_sheet(xml)) == "ROW_COUNT"
        ok = b"<worksheet><sheetData>" + b"".join(b'<row r="%d"/>' % i for i in range(1, reader.MAX_SCAN_ROWS + 1)) + b"</sheetData></worksheet>"
        reader._vet_zip(_put_sheet(ok))

    def test_5000_row_valid_file_is_fast_enough(self):
        grid = [["Ngày giao dịch", "Ghi Nợ", "Ghi Có", "Số dư", "Nội dung", "Mã giao dịch"]]
        balance = 0
        for i in range(5000):
            balance += 1000
            grid.append([f"01/01/2026 10:{i // 60 % 60:02d}:{i % 60:02d}", None, "1,000", f"{balance:,}", f"d{i}", f"R{i}"])
        data = to_xlsx(grid)
        started = time.perf_counter()
        reader._vet_zip(data)
        elapsed = time.perf_counter() - started
        assert elapsed < 5.0, elapsed


# ------------------------------------------------------------------ R3-03 / R3-10
class TestOtherPartCaps:
    def test_new_limits(self):
        assert reader.MAX_OTHER_XML_BYTES == 2 * 1024 * 1024
        assert reader.MAX_OTHER_XML_ELEMENTS == 100_000 and reader.MAX_SHEET_XML_ELEMENTS == 500_000

    def test_other_part_over_2_mb_reports_xml_part_size_with_its_own_max(self, monkeypatch):
        monkeypatch.setattr(reader, "MAX_COMPRESSION_RATIO", 10 ** 9)
        entries = _entries(to_xlsx(mb_grid()))
        entries["xl/styles.xml"] = b"<a>" + b"<b/>" * 600_000 + b"</a>"        # 2.4 MB, a part openpyxl would parse
        with pytest.raises(AppError) as exc:
            analyze(_zip(entries), FAKE_ACCOUNT_MB)
        assert exc.value.code == "IMPORT_FILE_TOO_LARGE" and exc.value.status_code == 413
        assert exc.value.details == {"reason": "XML_PART_SIZE", "max_bytes": 2 * 1024 * 1024}

    def test_sheet_size_reason_is_kept_for_sheets(self, monkeypatch):
        monkeypatch.setattr(reader, "MAX_SHEET_XML_BYTES", 500)
        with pytest.raises(AppError) as exc:
            analyze(to_xlsx(mb_grid()), FAKE_ACCOUNT_MB)
        assert exc.value.details["reason"] == "SHEET_SIZE"

    def test_elements_nested_in_cells_are_counted_for_other_parts(self, monkeypatch):
        monkeypatch.setattr(reader, "MAX_OTHER_XML_ELEMENTS", 100)
        entries = _entries(to_xlsx(mb_grid()))
        entries["xl/styles.xml"] = b"<row><c>" + b"<a/>" * 150 + b"</c></row>"
        with pytest.raises(AppError) as exc:
            reader._vet_zip(_zip(entries))
        assert exc.value.details == {"reason": "XML_ELEMENTS", "max_elements": 100}

    def test_workbook_and_styles_and_theme_are_capped(self, monkeypatch):
        monkeypatch.setattr(reader, "MAX_OTHER_XML_ELEMENTS", 20)
        for name in ("xl/styles.xml", "xl/theme/theme1.xml", "xl/workbook.xml"):
            entries = _entries(to_xlsx(mb_grid()))
            if name == "xl/workbook.xml":
                entries[name] = entries[name].replace(b"</workbook>", b"<x/>" * 30 + b"</workbook>")
            else:
                entries[name] = entries[name].replace(b"</", b"<x/>" * 30 + b"</", 1)
            assert _reason(_zip(entries)) == "XML_ELEMENTS", name

    def test_real_styles_of_400_kb_stay_under_the_caps(self):
        data = _real_like(vtb_grid(), account=FAKE_ACCOUNT_VTB, big_styles=True, printer=True)
        styles = zipfile.ZipFile(io.BytesIO(data)).read("xl/styles.xml")
        assert len(styles) < reader.MAX_OTHER_XML_BYTES / 4
        reader._vet_zip(data)
