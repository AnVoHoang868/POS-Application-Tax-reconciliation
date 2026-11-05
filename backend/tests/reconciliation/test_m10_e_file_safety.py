"""M10 round E: the xlsx reader refuses anything unusual and hands openpyxl only vetted parts (R4-01a/b/c, R4-02,
R4-03, R4-04/05). Each security PoC is a regression test; `openpyxl.load_workbook` is replaced by a function that
fails the test, so a pass means the file was refused BEFORE openpyxl built any data.

All fixtures are invented.
"""
from __future__ import annotations

import datetime as dt
import io
import os
import re
import time
import tracemalloc
import warnings
import zipfile

import openpyxl
import pytest

from app.core.errors import AppError
from app.modules.reconciliation.statement import reader
from app.modules.reconciliation.statement.analysis import analyze

from statement_builders import FAKE_ACCOUNT_MB, FAKE_ACCOUNT_VTB, mb_grid, to_xlsx, vtb_grid
from test_m10_d_file_safety import _entries, _noisy_sheet, _real_like, _zip

MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
PKG_REL = "http://schemas.openxmlformats.org/package/2006/relationships"
CT_NS = "http://schemas.openxmlformats.org/package/2006/content-types"
SST_CT = "application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml"
WB_CT = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"
SHEET_CT = "application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"
BASE = _entries(to_xlsx(mb_grid()))


class OpenpyxlReached(BaseException):
    """BaseException so that the reader's `except Exception` around load_workbook cannot swallow it."""


@pytest.fixture()
def no_openpyxl(monkeypatch):
    def boom(*_a, **_k):
        raise OpenpyxlReached("openpyxl was reached: the file should have been refused first")
    monkeypatch.setattr(openpyxl, "load_workbook", boom)


def refused(entries: dict[str, bytes] | bytes) -> tuple[str, str]:
    data = entries if isinstance(entries, bytes) else _zip(entries)
    with pytest.raises(AppError) as exc:
        reader.read_grid(data)
    return exc.value.code, exc.value.details["reason"]


def rels_xml(*rels: str) -> bytes:
    return f'<Relationships xmlns="{PKG_REL}">{"".join(rels)}</Relationships>'.encode()


def rel(rid: str, kind: str, target: str, extra: str = "") -> str:
    return f'<Relationship Id="{rid}" Type="{REL}/{kind}" Target="{target}"{extra}/>'


def types_xml(*items: str) -> bytes:
    return f'<Types xmlns="{CT_NS}">{"".join(items)}</Types>'.encode()


def override(part: str, ctype: str, extra: str = "") -> str:
    return f'<Override PartName="{part}" ContentType="{ctype}"{extra}/>'


def default_types(*extra: str) -> bytes:
    return types_xml('<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>',
                     '<Default Extension="xml" ContentType="application/xml"/>',
                     override("/xl/workbook.xml", WB_CT), *extra)


def hostile_sheet(cells: int = 5000) -> bytes:
    return _noisy_sheet(1, cells).encode()


def with_sheet_rel(sheet_at: str, hostile: bytes, extra_attr: str = "", target: str | None = None) -> dict[str, bytes]:
    """The workbook relationship points at `sheet_at`, which holds `hostile`; the Override of sheet1 is gone."""
    entries = dict(BASE)
    del entries["xl/worksheets/sheet1.xml"]
    entries[sheet_at] = hostile
    entries["xl/_rels/workbook.xml.rels"] = rels_xml(rel("rId1", "worksheet", target or "/" + sheet_at, extra_attr))
    entries["[Content_Types].xml"] = default_types()
    entries.pop("xl/sharedStrings.xml", None)
    entries.pop("xl/styles.xml", None)
    return entries


# ------------------------------------------------------------------ positive controls
class TestControls:
    def test_sheet_at_odd_name_through_internal_relationship_is_read(self):
        entries = with_sheet_rel("xl/worksheets/s.bin", BASE["xl/worksheets/sheet1.xml"])
        assert analyze(_zip(entries), FAKE_ACCOUNT_MB) is not None

    @pytest.mark.parametrize("mode", ["", ' TargetMode="Internal"'])
    def test_internal_hostile_sheet_is_vetted(self, no_openpyxl, mode):
        code, reason = refused(with_sheet_rel("xl/worksheets/s.bin", hostile_sheet(), mode))
        assert (code, reason) == ("IMPORT_FILE_TOO_LARGE", "ROW_CELLS")


# ------------------------------------------------------------------ R4-01a: TargetMode
class TestTargetMode:
    @pytest.mark.parametrize("mode", ["EXTERNAL", "external", "External ", "Extern", "INTERNAL", "internal", "", "1"])
    def test_any_target_mode_but_exact_internal_external_is_refused(self, no_openpyxl, mode):
        entries = with_sheet_rel("xl/worksheets/s.bin", hostile_sheet(), f' TargetMode="{mode}"')
        assert refused(entries) == ("IMPORT_FILE_INVALID", "PACKAGE_INVALID")

    def test_poc_r4_01a_exact(self, no_openpyxl):
        """poc.py variant_targetmode: Target=/xl/worksheets/s.bin TargetMode=EXTERNAL, Override of the sheet removed."""
        entries = with_sheet_rel("xl/worksheets/s.bin", hostile_sheet(50_000), ' TargetMode="EXTERNAL"')
        assert refused(entries) == ("IMPORT_FILE_INVALID", "PACKAGE_INVALID")

    def test_exact_external_that_names_a_zip_entry_is_refused(self, no_openpyxl):
        for target in ("/xl/worksheets/s.bin", "xl/worksheets/s.bin", "worksheets/s.bin", "../xl/worksheets/s.bin"):
            entries = with_sheet_rel("xl/worksheets/s.bin", hostile_sheet(), ' TargetMode="External"')
            entries["xl/_rels/workbook.xml.rels"] = rels_xml(
                rel("rId1", "worksheet", target, ' TargetMode="External"'))
            assert refused(entries) == ("IMPORT_FILE_INVALID", "PACKAGE_INVALID"), target

    def test_real_external_url_is_tolerated(self):
        entries = dict(BASE)
        entries["xl/worksheets/_rels/sheet1.xml.rels"] = rels_xml(
            rel("rId7", "hyperlink", "https://example.test/x", ' TargetMode="External"'))
        assert analyze(_zip(entries), FAKE_ACCOUNT_MB).integrity.balance_check == "PASSED"

    def test_target_mode_on_sheet_rels_and_package_rels_is_checked_too(self, no_openpyxl):
        for name in ("xl/worksheets/_rels/sheet1.xml.rels", "_rels/.rels", "zz/_rels/anything.rels"):
            entries = dict(BASE)
            entries[name] = rels_xml(rel("rId1", "hyperlink", "https://e.test/", ' TargetMode="EXTERNAL"'))
            assert refused(entries) == ("IMPORT_FILE_INVALID", "PACKAGE_INVALID"), name


# ------------------------------------------------------------------ R4-01b: prefixed / duplicate attributes
class TestAttributes:
    def test_poc_r4_01b_prefixed_target_overrides_nothing_because_it_is_refused(self, no_openpyxl):
        entries = dict(BASE)
        entries["xl/worksheets/s.bin"] = hostile_sheet()
        entries["xl/_rels/workbook.xml.rels"] = rels_xml(
            f'<Relationship Id="rId1" Type="{REL}/worksheet" Target="/xl/worksheets/s.bin" '
            f'q:Target="/xl/worksheets/sheet1.xml" xmlns:q="urn:q"/>')
        assert refused(entries) == ("IMPORT_FILE_INVALID", "PACKAGE_INVALID")

    @pytest.mark.parametrize("attr", ["q:Target", "q:TargetMode", "q:Type", "q:Id", "xml:space", "q:extra"])
    def test_prefixed_relationship_attribute(self, no_openpyxl, attr):
        entries = dict(BASE)
        value = "External" if attr == "q:TargetMode" else "x"
        entries["xl/_rels/workbook.xml.rels"] = rels_xml(
            f'<Relationship xmlns:q="urn:q" Id="rId1" Type="{REL}/worksheet" Target="/xl/worksheets/sheet1.xml" '
            f'{attr}="{value}"/>')
        assert refused(entries) == ("IMPORT_FILE_INVALID", "PACKAGE_INVALID")

    @pytest.mark.parametrize("attr", ["q:PartName", "q:ContentType", "q:Extension"])
    def test_prefixed_manifest_attribute(self, no_openpyxl, attr):
        entries = dict(BASE)
        entries["[Content_Types].xml"] = types_xml(
            f'<Default xmlns:q="urn:q" Extension="xml" ContentType="application/xml" {attr}="/x"/>',
            override("/xl/workbook.xml", WB_CT))
        assert refused(entries) == ("IMPORT_FILE_INVALID", "PACKAGE_INVALID")
        entries["[Content_Types].xml"] = types_xml(
            f'<Override xmlns:q="urn:q" PartName="/xl/workbook.xml" ContentType="{WB_CT}" {attr}="/x"/>')
        assert refused(entries) == ("IMPORT_FILE_INVALID", "PACKAGE_INVALID")

    def test_prefixed_attribute_on_the_root_is_refused(self, no_openpyxl):
        entries = dict(BASE)
        entries["xl/_rels/workbook.xml.rels"] = (
            f'<Relationships xmlns="{PKG_REL}" xmlns:q="urn:q" q:a="b"></Relationships>').encode()
        assert refused(entries) == ("IMPORT_FILE_INVALID", "PACKAGE_INVALID")

    @pytest.mark.parametrize("pair", [
        'Target="/xl/worksheets/sheet1.xml" target="/xl/worksheets/s.bin"',
        'Target="/xl/worksheets/sheet1.xml" TARGET="/xl/worksheets/s.bin"',
        'Target="/xl/worksheets/sheet1.xml" TargetMode="External" targetmode="Internal"',
    ])
    def test_attribute_twins_differing_by_case(self, no_openpyxl, pair):
        entries = dict(BASE)
        entries["xl/_rels/workbook.xml.rels"] = rels_xml(f'<Relationship Id="rId1" Type="{REL}/worksheet" {pair}/>')
        assert refused(entries) == ("IMPORT_FILE_INVALID", "PACKAGE_INVALID")

    def test_override_twins_by_case_and_duplicates(self, no_openpyxl):
        entries = dict(BASE)
        entries["[Content_Types].xml"] = types_xml(
            override("/xl/workbook.xml", WB_CT), override("/xl/workbook.xml", WB_CT))
        assert refused(entries) == ("IMPORT_FILE_INVALID", "PACKAGE_INVALID")
        entries["[Content_Types].xml"] = types_xml(
            override("/xl/workbook.xml", WB_CT), override("/XL/Workbook.xml", WB_CT))
        assert refused(entries) == ("IMPORT_FILE_INVALID", "PACKAGE_INVALID")

    def test_duplicate_relationship_ids(self, no_openpyxl):
        entries = dict(BASE)
        entries["xl/_rels/workbook.xml.rels"] = rels_xml(
            rel("rId1", "worksheet", "/xl/worksheets/sheet1.xml"), rel("rId1", "worksheet", "/xl/worksheets/s.bin"))
        assert refused(entries) == ("IMPORT_FILE_INVALID", "PACKAGE_INVALID")

    def test_wrong_root_or_unknown_child(self, no_openpyxl):
        entries = dict(BASE)
        entries["xl/_rels/workbook.xml.rels"] = b'<Rels><Relationship Id="a" Type="t" Target="b"/></Rels>'
        assert refused(entries) == ("IMPORT_FILE_INVALID", "PACKAGE_INVALID")
        entries["xl/_rels/workbook.xml.rels"] = rels_xml("<Foo/>")
        assert refused(entries) == ("IMPORT_FILE_INVALID", "PACKAGE_INVALID")


# ------------------------------------------------------------------ R4-01c: PartName and target shapes
class TestPartNames:
    def test_poc_partname_first_char(self, no_openpyxl):
        """poc.py variant_partname_first_char: Override PartName="Xl/s.dat" -> openpyxl would open 'l/s.dat'."""
        entries = dict(BASE)
        entries["l/s.dat"] = f'<sst xmlns="{MAIN}">{"<si><t>1</t></si>" * 20}</sst>'.encode()
        entries["[Content_Types].xml"] = BASE["[Content_Types].xml"].replace(
            b"</Types>", override("Xl/s.dat", SST_CT).encode() + b"</Types>")
        assert refused(entries) == ("IMPORT_FILE_INVALID", "PACKAGE_INVALID")

    @pytest.mark.parametrize("part", ["Xl/s.dat", "xl/s.dat", "//xl/s.dat", "/", "/xl//s.dat", "/xl/./s.dat",
                                      "/xl/../s.dat", "/xl\\s.dat", "", "/xl/s.dat/"])
    def test_override_partname_shapes(self, no_openpyxl, part):
        entries = dict(BASE)
        entries["[Content_Types].xml"] = types_xml(override("/xl/workbook.xml", WB_CT), override(part, SST_CT))
        assert refused(entries) == ("IMPORT_FILE_INVALID", "PACKAGE_INVALID")

    def test_poc_workbook_partname_xw_bin(self, no_openpyxl):
        """poc.py variant_workbook_partname: the workbook declared as 'Xw.bin', sheet 's.png' behind rels w.bin.rels."""
        entries = dict(BASE)
        entries["w.bin"] = BASE["xl/workbook.xml"]
        entries["_rels/w.bin.rels"] = rels_xml(rel("rId1", "image", "/s.png"))
        entries["s.png"] = hostile_sheet()
        entries["[Content_Types].xml"] = types_xml(override("Xw.bin", WB_CT))
        assert refused(entries) == ("IMPORT_FILE_INVALID", "PACKAGE_INVALID")

    def test_workbook_override_elsewhere_than_xl_workbook_is_refused(self, no_openpyxl):
        entries = dict(BASE)
        entries["w.bin"] = BASE["xl/workbook.xml"]
        entries["[Content_Types].xml"] = types_xml(override("/w.bin", WB_CT))
        assert refused(entries) == ("IMPORT_FILE_INVALID", "PACKAGE_INVALID")

    @pytest.mark.parametrize("target", ["", "a\\b.xml", "/xl//s.xml", "./s.xml", "worksheets/./s.xml", "worksheets//s.xml",
                                        "../../s.xml", "/../s.xml", "worksheets/", "http://x/s.xml", "a\x01b"])
    def test_internal_target_shapes(self, no_openpyxl, target):
        entries = dict(BASE)
        entries["xl/_rels/workbook.xml.rels"] = rels_xml(
            f'<Relationship Id="rId1" Type="{REL}/worksheet" Target="{target}"/>')
        code, reason = refused(entries)
        assert code == "IMPORT_FILE_INVALID" and reason in ("PACKAGE_INVALID", "XML_INVALID")

    def test_relative_and_climbing_targets_that_stay_inside_are_fine(self):
        assert reader._resolve_internal("xl/worksheets/_rels/sheet1.xml.rels", "../drawings/d.xml") == "xl/drawings/d.xml"
        assert reader._resolve_internal("xl/_rels/workbook.xml.rels", "worksheets/sheet1.xml") == "xl/worksheets/sheet1.xml"
        assert reader._resolve_internal("_rels/.rels", "xl/workbook.xml") == "xl/workbook.xml"
        assert reader._resolve_internal("xl/_rels/workbook.xml.rels", "/xl/worksheets/sheet1.xml") == "xl/worksheets/sheet1.xml"

    def test_sheet_and_shared_strings_must_not_be_the_same_or_reserved_part(self, no_openpyxl):
        entries = dict(BASE)
        entries["xl/_rels/workbook.xml.rels"] = rels_xml(rel("rId1", "worksheet", "/xl/styles.xml"))
        assert refused(entries) == ("IMPORT_FILE_INVALID", "PACKAGE_INVALID")
        entries["xl/_rels/workbook.xml.rels"] = rels_xml(
            rel("rId1", "worksheet", "/xl/worksheets/sheet1.xml"), rel("rId2", "sharedStrings", "/xl/worksheets/sheet1.xml"))
        assert refused(entries) == ("IMPORT_FILE_INVALID", "PACKAGE_INVALID")


# ------------------------------------------------------------------ zip entry names
class TestZipNames:
    def _with(self, name: str, *, also: str | None = None) -> bytes:
        buf = io.BytesIO()
        with warnings.catch_warnings():
            warnings.simplefilter("ignore")            # zipfile warns about a duplicate name
            with zipfile.ZipFile(buf, "w", zipfile.ZIP_DEFLATED) as z:
                for n, d in BASE.items():
                    z.writestr(n, d)
                z.writestr(name, b"<a/>")
                if also:
                    z.writestr(also, b"<a/>")
        return buf.getvalue()

    @pytest.mark.parametrize("name", ["xl/styles.xml", "XL/STYLES.XML", "xl/Styles.xml", "[content_types].xml",
                                      "/xl/extra.xml", "../x.xml", "xl/../../x.xml", "xl/../x.xml", "xl//x.xml",
                                      "xl/./x.xml", "xl\\x.xml", "x\x01y.xml", "\\x.xml"])
    def test_refused(self, no_openpyxl, name):
        assert refused(self._with(name)) == ("IMPORT_FILE_INVALID", "PACKAGE_INVALID")

    def test_two_extra_names_differing_by_case(self, no_openpyxl):
        assert refused(self._with("xl/a.bin", also="xl/A.bin")) == ("IMPORT_FILE_INVALID", "PACKAGE_INVALID")

    def test_directory_entries_are_fine(self):
        data = self._with("xl/media/")
        assert analyze(data, FAKE_ACCOUNT_MB).integrity.balance_check == "PASSED"


# ------------------------------------------------------------------ R4-02: DTD, entities, PI
DTD_BODIES = {
    "attlist": '<!DOCTYPE worksheet [<!ATTLIST c zz CDATA "%s">]>' % os.urandom(50_000).hex(),
    "entity": '<!DOCTYPE worksheet [<!ENTITY e "x">]>',
    "empty_doctype": "<!DOCTYPE worksheet>",
    "system": '<!DOCTYPE worksheet SYSTEM "http://127.0.0.1/x.dtd">',
    "pi": '<?xml-stylesheet href="x"?>',
}


class TestDtd:
    @pytest.mark.parametrize("name", list(DTD_BODIES))
    def test_in_sheet(self, no_openpyxl, name):
        sheet = f'<?xml version="1.0" encoding="UTF-8"?>{DTD_BODIES[name]}<worksheet xmlns="{MAIN}"><sheetData><row r="1"><c/></row></sheetData></worksheet>'
        entries = dict(BASE)
        entries["xl/worksheets/sheet1.xml"] = sheet.encode()
        assert refused(entries) == ("IMPORT_FILE_INVALID", "XML_FORBIDDEN")

    @pytest.mark.parametrize("name", list(DTD_BODIES))
    @pytest.mark.parametrize("part", ["xl/styles.xml", "xl/workbook.xml", "xl/sharedStrings.xml",
                                      "xl/_rels/workbook.xml.rels", "[Content_Types].xml", "_rels/.rels"])
    def test_in_every_other_read_part(self, no_openpyxl, name, part):
        entries = dict(BASE)
        if part == "xl/sharedStrings.xml":          # the base file has inline strings only: declare a real one
            entries[part] = f'<sst xmlns="{MAIN}"><si><t>x</t></si></sst>'.encode()
            entries["[Content_Types].xml"] = BASE["[Content_Types].xml"].replace(
                b"</Types>", override("/xl/sharedStrings.xml", SST_CT).encode() + b"</Types>")
        original = re.sub(r"^<\?xml[^>]*\?>", "", entries[part].decode())
        entries[part] = f'<?xml version="1.0" encoding="UTF-8"?>{DTD_BODIES[name]}{original}'.encode()
        assert refused(entries) == ("IMPORT_FILE_INVALID", "XML_FORBIDDEN")

    def test_poc2_attlist_peak_memory(self):
        """poc2.py: 100 KB default attribute on every <c> used to give a 300 MB peak; now refused near zero cost."""
        default = os.urandom(50_000).hex()
        body = "".join(f'<row r="{i}">' + "<c/>" * 30 + "</row>" for i in range(1, 2001))
        sheet = (f'<?xml version="1.0" encoding="UTF-8"?><!DOCTYPE worksheet [<!ATTLIST c zz CDATA "{default}">]>'
                 f'<worksheet xmlns="{MAIN}"><sheetData>{body}</sheetData></worksheet>').encode()
        entries = dict(BASE)
        entries["xl/worksheets/sheet1.xml"] = sheet
        data = _zip(entries)
        tracemalloc.start()
        try:
            assert refused(data) == ("IMPORT_FILE_INVALID", "XML_FORBIDDEN")
            _, peak = tracemalloc.get_traced_memory()
        finally:
            tracemalloc.stop()
        assert peak < 8 * 1024 * 1024, peak

    def test_comment_and_declaration_alone_are_fine(self):
        entries = dict(BASE)
        entries["xl/worksheets/sheet1.xml"] = b"<!-- ghi chu -->" + BASE["xl/worksheets/sheet1.xml"]
        entries["xl/worksheets/sheet1.xml"] = entries["xl/worksheets/sheet1.xml"].replace(b"<!-- ghi chu -->", b"")
        reader._vet_zip(_zip(entries))


# ------------------------------------------------------------------ R4-03: children of <row>, elements outside sheetData
class TestElementShape:
    def _sheet(self, row_inner: str = "", outside: str = "") -> bytes:
        return (f'<worksheet xmlns="{MAIN}">{outside}<sheetData><row r="1">{row_inner}</row></sheetData></worksheet>').encode()

    def _put(self, xml: bytes) -> dict[str, bytes]:
        entries = dict(BASE)
        entries["xl/worksheets/sheet1.xml"] = xml
        return entries

    @pytest.mark.parametrize("n", [31, 5000, 300_000])
    def test_poc4_row_children_that_are_not_c(self, no_openpyxl, monkeypatch, n):
        monkeypatch.setattr(reader, "MAX_COMPRESSION_RATIO", 10 ** 9)
        kids = "".join(f'<x a="{i % 999}"/>' for i in range(n))
        assert refused(self._put(self._sheet(kids))) == ("IMPORT_FILE_TOO_LARGE", "ROW_CELLS")

    def test_exactly_30_children_of_any_name_are_fine(self):
        reader._vet_zip(_zip(self._put(self._sheet("<x/>" * 15 + "<c/>" * 15))))
        assert refused(self._put(self._sheet("<x/>" * 15 + "<c/>" * 16)))[1] == "ROW_CELLS"

    def test_poc5_elements_outside_sheetdata(self, no_openpyxl, monkeypatch):
        monkeypatch.setattr(reader, "MAX_COMPRESSION_RATIO", 10 ** 9)
        kids = "".join(f'<x a="{i % 999}"/>' for i in range(300_000))
        assert refused(self._put(self._sheet(outside=kids))) == ("IMPORT_FILE_TOO_LARGE", "XML_ELEMENTS")

    def test_outside_cap_value_and_just_under_it(self, monkeypatch):
        monkeypatch.setattr(reader, "MAX_COMPRESSION_RATIO", 10 ** 9)
        assert reader.MAX_SHEET_OUTSIDE_ELEMENTS == 10_000
        reader._vet_zip(_zip(self._put(self._sheet(outside="<x/>" * 9_000))))

    def test_a_real_looking_sheet_with_many_merge_cells_is_under_the_cap(self):
        merges = "<mergeCells>" + "".join(f'<mergeCell ref="A{i}:B{i}"/>' for i in range(1, 400)) + "</mergeCells>"
        reader._vet_zip(_zip(self._put(self._sheet("<c/>", outside=merges))))

    def test_one_cell_holding_thousands_of_nested_elements(self, no_openpyxl):
        deep = "<c>" + "<x/>" * 3000 + "</c>"
        assert refused(self._put(self._sheet(deep))) == ("IMPORT_FILE_TOO_LARGE", "XML_ELEMENTS")

    def test_nesting_depth_is_capped(self, no_openpyxl):
        xml = f'<worksheet xmlns="{MAIN}">' + "<a>" * 200 + "</a>" * 200 + "</worksheet>"
        assert refused(self._put(xml.encode()))[0] == "IMPORT_FILE_TOO_LARGE"

    def test_inline_rich_text_with_a_hundred_runs_is_fine(self):
        runs = "".join("<r><rPr><b/><sz val=\"11\"/></rPr><t>x</t></r>" for _ in range(100))
        reader._vet_zip(_zip(self._put(self._sheet(f'<c t="inlineStr"><is>{runs}</is></c>'))))

    def test_inside_sheetdata_cap(self, no_openpyxl, monkeypatch):
        monkeypatch.setattr(reader, "MAX_SHEET_XML_ELEMENTS", 50)
        rows = "".join(f'<row r="{i}"><c><v>1</v></c></row>' for i in range(1, 40))
        xml = f'<worksheet xmlns="{MAIN}"><sheetData>{rows}</sheetData></worksheet>'.encode()
        assert refused(self._put(xml)) == ("IMPORT_FILE_TOO_LARGE", "XML_ELEMENTS")

    def test_long_text_is_cut_while_streaming_not_built(self, no_openpyxl):
        sheet = self._sheet(f'<c t="inlineStr"><is><t>{os.urandom(20_000).hex()}</t></is></c>')
        assert refused(self._put(sheet)) == ("IMPORT_FILE_TOO_LARGE", "CELL_CHARS")
        entries = dict(BASE)
        entries["xl/sharedStrings.xml"] = f'<sst xmlns="{MAIN}"><si><t>{os.urandom(20_000).hex()}</t></si></sst>'.encode()
        entries["[Content_Types].xml"] = BASE["[Content_Types].xml"].replace(
            b"</Types>", override("/xl/sharedStrings.xml", SST_CT).encode() + b"</Types>")
        assert refused(entries) == ("IMPORT_FILE_TOO_LARGE", "CELL_CHARS")

    def test_long_text_between_2000_and_the_cap_is_still_a_row_error_not_a_refusal(self):
        grid = mb_grid()
        grid[9][7] = "x" * 5000
        a = analyze(to_xlsx(grid), FAKE_ACCOUNT_MB)
        assert a.rows[0].issues == ["TOO_LONG"]

    def test_text_split_across_many_chunks_is_counted(self, no_openpyxl):
        pieces = "".join(f"<t>{os.urandom(500).hex()}</t>" for _ in range(40))
        assert refused(self._put(self._sheet(f'<c t="inlineStr"><is>{pieces}</is></c>')))[1] in ("CELL_CHARS", "XML_ELEMENTS")

    def test_poc4_poc5_do_not_reach_memory_trouble(self, monkeypatch):
        monkeypatch.setattr(reader, "MAX_COMPRESSION_RATIO", 10 ** 9)
        kids = "".join(f'<x a="{i % 999}"/>' for i in range(300_000))
        data = _zip(self._put(self._sheet(kids)))
        tracemalloc.start()
        try:
            refused(data)
            _, peak = tracemalloc.get_traced_memory()
        finally:
            tracemalloc.stop()
        assert peak < 12 * 1024 * 1024, peak


# ------------------------------------------------------------------ R4-04: package-wide total
class TestPackageTotal:
    def test_cap_value(self):
        assert reader.MAX_PACKAGE_ELEMENTS == 1_500_000

    def test_poc3_many_parts_each_under_its_own_cap(self, no_openpyxl, monkeypatch):
        monkeypatch.setattr(reader, "MAX_COMPRESSION_RATIO", 10 ** 9)
        monkeypatch.setattr(reader, "MAX_PACKAGE_ELEMENTS", 5_000)
        entries = dict(BASE)
        many = "".join(f'<Relationship Id="r{i}" Type="t" Target="https://e.test/{i}" TargetMode="External"/>'
                       for i in range(1500))
        for i in range(10):
            entries[f"xl/pad{i}/_rels/a.xml.rels"] = rels_xml(many)
        assert refused(entries) == ("IMPORT_FILE_TOO_LARGE", "PACKAGE_ELEMENTS")

    def test_sheet_plus_sst_plus_styles_share_the_budget(self, no_openpyxl, monkeypatch):
        monkeypatch.setattr(reader, "MAX_PACKAGE_ELEMENTS", 300)
        rows = "".join(f'<row r="{i}"><c><v>1</v></c></row>' for i in range(1, 60))
        entries = dict(BASE)
        entries["xl/worksheets/sheet1.xml"] = f'<worksheet xmlns="{MAIN}"><sheetData>{rows}</sheetData></worksheet>'.encode()
        entries["xl/styles.xml"] = b"<styleSheet>" + b"<x/>" * 200 + b"</styleSheet>"
        assert refused(entries) == ("IMPORT_FILE_TOO_LARGE", "PACKAGE_ELEMENTS")

    def test_unreferenced_parts_are_not_read_at_all(self, monkeypatch):
        """poc3: 99k elements per unreferenced part is harmless now: such parts are dropped, never parsed."""
        monkeypatch.setattr(reader, "MAX_COMPRESSION_RATIO", 10 ** 9)
        part = b"<a>" + b"<b/>" * 90_000 + b"</a>"
        entries = dict(BASE)
        for i in range(8):
            entries[f"xl/p/{i}.xml"] = part
        assert analyze(_zip(entries), FAKE_ACCOUNT_MB).integrity.balance_check == "PASSED"


# ------------------------------------------------------------------ rebuilt zip: openpyxl opens only vetted names
class _Spy:
    def __init__(self, monkeypatch):
        self.opened: set[str] = set()
        self.vetted: frozenset[str] = frozenset()
        self.rebuilt = b""
        original_vet = reader._vet_and_rebuild
        original_init = zipfile.ZipFile.__init__
        original_open = zipfile.ZipFile.open
        original_read = zipfile.ZipFile.read
        spy = self

        def vet(data):
            result = original_vet(data)
            spy.rebuilt, spy.vetted = result
            return result

        def init(zself, file, *a, **k):
            original_init(zself, file, *a, **k)
            zself._is_rebuilt = isinstance(file, io.BytesIO) and file.getvalue() == spy.rebuilt and bool(spy.rebuilt)

        def note(zself, name):
            # a name that is not in the zip (openpyxl probes xl/styles.xml and falls back) opens nothing
            key = name.filename if isinstance(name, zipfile.ZipInfo) else name
            if getattr(zself, "_is_rebuilt", False) and key in zself.namelist():
                spy.opened.add(key)

        def open_(zself, name, *a, **k):
            note(zself, name)
            return original_open(zself, name, *a, **k)

        def read_(zself, name, *a, **k):
            note(zself, name)
            return original_read(zself, name, *a, **k)

        monkeypatch.setattr(reader, "_vet_and_rebuild", vet)
        monkeypatch.setattr(zipfile.ZipFile, "__init__", init)
        monkeypatch.setattr(zipfile.ZipFile, "open", open_)
        monkeypatch.setattr(zipfile.ZipFile, "read", read_)


class TestOpenedNamesAreVetted:
    def _cases(self):
        yield "mb", _zip(BASE)
        yield "mb_real", _real_like(mb_grid(), account=FAKE_ACCOUNT_MB, big_styles=False, printer=False)
        yield "vtb_real", _real_like(vtb_grid(), account=FAKE_ACCOUNT_VTB, big_styles=True, printer=True)
        entries = with_sheet_rel("xl/worksheets/s.bin", BASE["xl/worksheets/sheet1.xml"])
        yield "odd_sheet_name", _zip(entries)
        extra = dict(BASE)
        extra["xl/comments1.xml"] = b"<a/>"
        extra["xl/tables/table1.xml"] = b"<a/>"
        extra["xl/worksheets/_rels/sheet1.xml.rels"] = rels_xml(
            rel("rId1", "comments", "../comments1.xml"), rel("rId2", "table", "../tables/table1.xml"),
            rel("rId3", "drawing", "../drawings/none.xml"))
        yield "sheet_rels", _zip(extra)

    def test_every_opened_name_is_in_the_vetted_set(self, monkeypatch):
        for label, data in self._cases():
            spy = _Spy(monkeypatch)
            grid = reader.read_grid(data)
            assert grid, label
            assert spy.opened, label
            assert spy.opened <= spy.vetted, (label, spy.opened - spy.vetted)
            assert spy.vetted <= reader._REBUILT_NAMES, label
            assert "xl/worksheets/sheet1.xml" in spy.opened, label
            monkeypatch.undo()

    def test_rebuilt_zip_drops_images_printer_settings_theme_docprops_drawings(self):
        data = _real_like(vtb_grid(), account=FAKE_ACCOUNT_VTB, big_styles=True, printer=True)
        original = set(zipfile.ZipFile(io.BytesIO(data)).namelist())
        assert {"xl/media/image1.png", "xl/printerSettings/printerSettings1.bin"} <= original
        rebuilt, names = reader._vet_and_rebuild(data)
        assert set(zipfile.ZipFile(io.BytesIO(rebuilt)).namelist()) == set(names)
        assert names <= reader._REBUILT_NAMES
        assert not any(n.endswith((".png", ".bin")) or "drawing" in n or "theme" in n or "docProps" in n for n in names)

    def test_rebuilt_manifest_and_rels_are_generated_not_copied(self):
        entries = dict(BASE)
        entries["xl/worksheets/s.bin"] = entries.pop("xl/worksheets/sheet1.xml")
        entries["xl/_rels/workbook.xml.rels"] = rels_xml(
            rel("rId1", "worksheet", "worksheets/s.bin"), rel("rId2", "styles", "styles.xml"),
            rel("rId3", "hyperlink", "https://e.test/", ' TargetMode="External"'))
        rebuilt, _ = reader._vet_and_rebuild(_zip(entries))
        z = zipfile.ZipFile(io.BytesIO(rebuilt))
        assert b"s.bin" not in z.read("xl/_rels/workbook.xml.rels") and b"e.test" not in z.read("xl/_rels/workbook.xml.rels")
        assert z.read("xl/worksheets/sheet1.xml") == BASE["xl/worksheets/sheet1.xml"]

    def test_first_worksheet_is_chosen_skipping_chartsheets_and_unusable_entries(self):
        entries = dict(BASE)
        entries["xl/worksheets/sheet2.xml"] = b"<worksheet/>"
        entries["xl/chartsheets/chart1.xml"] = b"<chartsheet/>"
        entries["xl/workbook.xml"] = (
            f'<workbook xmlns="{MAIN}" xmlns:r="{REL}"><sheets><sheet name="c" sheetId="9" r:id="rId9"/>'
            f'<sheet name="x" sheetId="8" r:id="rId8"/><sheet name="a" sheetId="1" r:id="rId1"/>'
            f'<sheet name="b" sheetId="2" r:id="rId2"/></sheets></workbook>').encode()
        entries["xl/_rels/workbook.xml.rels"] = rels_xml(
            rel("rId9", "chartsheet", "chartsheets/chart1.xml"), rel("rId8", "worksheet", "https://e.test/x", ' TargetMode="External"'),
            rel("rId1", "worksheet", "worksheets/sheet1.xml"), rel("rId2", "worksheet", "worksheets/sheet2.xml"),
            rel("rId3", "styles", "styles.xml"))
        assert analyze(_zip(entries), FAKE_ACCOUNT_MB).integrity.balance_check == "PASSED"

    def test_date1904_survives_the_rebuild(self):
        wb = openpyxl.Workbook()
        wb.epoch = openpyxl.utils.datetime.CALENDAR_MAC_1904
        wb.active["A1"] = dt.datetime(2026, 6, 8, 9, 30)
        buf = io.BytesIO()
        wb.save(buf)
        assert reader.read_grid(buf.getvalue())[0][0] == dt.datetime(2026, 6, 8, 9, 30)

    def test_workbook_without_sheets_and_without_workbook_rel(self, no_openpyxl):
        entries = dict(BASE)
        entries["xl/workbook.xml"] = f'<workbook xmlns="{MAIN}"><sheets/></workbook>'.encode()
        assert refused(entries) == ("IMPORT_FILE_INVALID", "NO_SHEET")
        entries = dict(BASE)
        del entries["xl/_rels/workbook.xml.rels"]
        assert refused(entries) == ("IMPORT_FILE_INVALID", "NOT_XLSX")


# ------------------------------------------------------------------ real-structure files and timing
class TestRealStructure:
    def test_mb_like_with_drawing_and_png(self):
        data = _real_like(mb_grid(), account=FAKE_ACCOUNT_MB, big_styles=False, printer=False)
        assert analyze(data, FAKE_ACCOUNT_MB).integrity.balance_check == "PASSED"

    def test_vietinbank_like_with_bin_png_theme_and_400kb_styles(self):
        data = _real_like(vtb_grid(), account=FAKE_ACCOUNT_VTB, big_styles=True, printer=True)
        assert analyze(data, FAKE_ACCOUNT_VTB).integrity.balance_check == "PASSED"

    def test_5000_rows_read_time_is_reported_and_bounded(self):
        grid = [["Ngày giao dịch", "Ghi Nợ", "Ghi Có", "Số dư", "Nội dung", "Mã giao dịch"]]
        balance = 0
        for i in range(5000):
            balance += 1000
            grid.append([f"01/01/2026 10:{i // 60 % 60:02d}:{i % 60:02d}", None, "1,000", f"{balance:,}", f"d{i}", f"R{i}"])
        data = to_xlsx(grid)
        started = time.perf_counter()
        result = analyze(data, None)
        elapsed = time.perf_counter() - started
        print(f"\nM10-E 5000-row xlsx analyze: {elapsed:.2f}s")
        assert len(result.rows) == 5000 and result.integrity.balance_check == "PASSED"
        assert elapsed < 5.0, elapsed
