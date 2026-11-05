"""Safe reading of .xlsx / .csv into a grid of cells (ADR-M10-0001 section 5, BR-M10-01).

The caller has already enforced MAX_FILE_BYTES on the raw upload (before any parsing). Here: detect the format by
content, vet the ZIP container, read values only (never formulas, no macros, no external links), and cap rows and
columns while reading.

Strategy of round E (R4-01..R4-05): REFUSE WHEN ANYTHING IS UNUSUAL, and hand openpyxl ONLY WHAT WAS VETTED. Three
layers, none of which tries to imitate openpyxl's path resolution any more:

1. Refuse on anomaly. In [Content_Types].xml and every .rels only elements Default / Override / Relationship with the
   exact, un-prefixed, correctly-cased OPC attributes are accepted (Extension, ContentType, PartName, Id, Type, Target,
   TargetMode). A prefixed attribute, an unknown or differently-cased attribute, a TargetMode that is not exactly
   Internal / External, a PartName without a leading '/', a Target with '\\', an empty or '.' segment or one that
   climbs above the package root, an External target that names a zip entry, duplicate Ids / PartNames, and zip entry
   names that are absolute, contain '..', '\\', empty segments, or repeat (also differing only by case) all refuse the
   whole file with IMPORT_FILE_INVALID reason PACKAGE_INVALID. Nothing is skipped because of TargetMode.
2. Rebuild. After the vet a NEW zip is built in memory and only that is given to openpyxl. It holds exactly:
     [Content_Types].xml, _rels/.rels, xl/workbook.xml, xl/_rels/workbook.xml.rels   (generated here, not copied)
     xl/worksheets/sheet1.xml   the first worksheet of the original workbook (vetted bytes)
     xl/sharedStrings.xml       if the original has one (vetted bytes)
     xl/styles.xml              if the original has one (vetted bytes; openpyxl reads it to recognise date formats)
   Everything else (images, printerSettings, theme, docProps, drawings, comments, tables, other sheets, the original
   manifest and rels) is dropped: openpyxl does not need it to read cell values, and a part that is not in the new zip
   cannot be opened. The only dates-related workbook property kept is date1904 (copied into the generated
   workbook.xml). The names openpyxl can open are therefore a fixed, vetted set (`_REBUILT_NAMES`).
3. SAX. Every kept part is read once by a namespace-aware defusedxml SAX pass with forbid_dtd / forbid_entities /
   forbid_external (a DTD, an entity or a processing instruction is XML_FORBIDDEN), before openpyxl opens anything.
   It counts ALL children of <row> (cap 30), elements outside sheetData, elements inside sheetData, elements and
   characters of one cell / shared string, nesting depth, and a package-wide total across all parts.

Decompressed-size limits trust the ZIP header: `zipfile` stops reading an entry at its declared `file_size`, so a
lying header can truncate an entry but never inflate more than it declares.
"""
from __future__ import annotations

import csv
import io
import posixpath
import re
import zipfile
import zlib
from typing import Any
from xml.sax import SAXException
from xml.sax.handler import ContentHandler, feature_namespaces
from xml.sax.saxutils import quoteattr

import openpyxl
from defusedxml import DefusedXmlException
from defusedxml.expatreader import DefusedExpatParser
from openpyxl.xml import DEFUSEDXML

from app.core.errors import AppError
from app.modules.reconciliation.statement.errors import file_invalid, file_too_large
from app.modules.reconciliation.statement.profiles.base import fold
from app.modules.reconciliation.statement.values import is_blank

# XXE / entity-expansion protection depends on defusedxml being installed (ADR D-03). Refuse to start without it.
if not DEFUSEDXML:  # pragma: no cover - environment guard
    raise RuntimeError("defusedxml must be installed: xlsx import would otherwise be unsafe")

MAX_FILE_BYTES = 5 * 1024 * 1024
MAX_DATA_ROWS = 5000
MAX_SCAN_ROWS = 5300           # data rows + header / footer rows
MAX_COLS = 30
MAX_CELL_CHARS = 2000
CSV_FIELD_SIZE_LIMIT = 10_000   # ADR section 5 step 6; a bigger field is a malformed file
MAX_ZIP_ENTRIES = 200
MAX_UNCOMPRESSED_BYTES = 50 * 1024 * 1024
MAX_SHEET_XML_BYTES = 15 * 1024 * 1024        # one worksheet part unpacked (M10-3)
MAX_SHARED_STRINGS_BYTES = 10 * 1024 * 1024   # sharedStrings part unpacked (M10-3)
# Any other XML part that is read (workbook, styles, rels, manifest). 2 MB: the largest real bank file seen
# (VietinBank styles.xml) is about 396 KB, so there is five times headroom.
MAX_OTHER_XML_BYTES = 2 * 1024 * 1024
# Element caps, counted in one streaming pass before openpyxl opens the file (R3-02, R3-03, R4-03, R4-04).
#  - inside sheetData (and a whole sharedStrings part): 5,300 rows x 30 cells x up to 3 elements = about 477k -> 500k.
#  - outside sheetData: cols, mergeCells, conditional formats, page setup ... a real sheet has hundreds; 10k.
#  - other parts: a real styles.xml of ~400 KB holds roughly 5-15k elements; 100k leaves several times headroom.
#  - one cell / shared string (c, si and all it contains): rich text with many runs stays far below 2,000.
#  - whole package: sum over every part that is read.
MAX_SHEET_XML_ELEMENTS = 500_000
MAX_SHEET_OUTSIDE_ELEMENTS = 10_000
MAX_OTHER_XML_ELEMENTS = 100_000
MAX_ITEM_ELEMENTS = 2_000
MAX_PACKAGE_ELEMENTS = 1_500_000
MAX_XML_DEPTH = 64
# Excel's own limit on the text of one cell. Longer is refused while the part is streamed; a text between 2,000 and
# this is still read and flagged TOO_LONG per row by the caller.
MAX_VALUE_CHARS = 32_767
MAX_COMPRESSION_RATIO = 100
BLANK_STREAK_END = 300          # this many empty rows in a row = end of the sheet (formatted-but-empty tail)
CSV_DELIMITER_SCAN_LINES = 120  # lines inspected to pick the CSV delimiter

Grid = list[list[Any]]

ZIP_MAGIC = b"PK\x03\x04"
OLE_MAGIC = b"\xd0\xcf\x11\xe0"   # legacy .xls or an encrypted .xlsx

csv.field_size_limit(CSV_FIELD_SIZE_LIMIT)


def read_grid(data: bytes) -> Grid:
    if len(data) > MAX_FILE_BYTES:
        raise file_too_large("FILE_SIZE", max_bytes=MAX_FILE_BYTES)
    if not data:
        raise file_invalid("EMPTY_FILE")
    if data.startswith(OLE_MAGIC):
        raise file_invalid("UNSUPPORTED_FORMAT")
    if data.startswith(ZIP_MAGIC):
        return _read_xlsx(data)
    return _read_csv(data)


# ---------------------------------------------------------------- xlsx
def _column_number(letters: bytes | str) -> int:
    if isinstance(letters, str):
        letters = letters.encode("ascii", errors="replace")
    number = 0
    for ch in letters.upper():
        number = number * 26 + (ch - 64)
    return number


MAX_CELLS_PER_PART = MAX_SCAN_ROWS * MAX_COLS
_HEAD_BYTES = 4096
_CHUNK_BYTES = 64 * 1024
_XML_DECL = re.compile(rb"""<\?xml\s[^>]*?encoding\s*=\s*["']([^"']*)["']""", re.IGNORECASE)
_ALLOWED_ENCODINGS = ("utf-8", "utf8", "us-ascii", "ascii")
_DIMENSION_REF = re.compile(r"\s*([A-Za-z]+)(\d+)(?::([A-Za-z]+)(\d+))?\s*")

# Names inside the rebuilt zip (the only entries openpyxl can open).
_CONTENT_TYPES = "[Content_Types].xml"
_PACKAGE_RELS = "_rels/.rels"
_WORKBOOK_PART = "xl/workbook.xml"
_WORKBOOK_RELS = "xl/_rels/workbook.xml.rels"
_SHEET_PART = "xl/worksheets/sheet1.xml"
_SST_PART = "xl/sharedStrings.xml"
_STYLES_PART = "xl/styles.xml"
_REBUILT_NAMES = frozenset({_CONTENT_TYPES, _PACKAGE_RELS, _WORKBOOK_PART, _WORKBOOK_RELS, _SHEET_PART, _SST_PART,
                            _STYLES_PART})

_NS_MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
_NS_REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
_NS_PKG_REL = "http://schemas.openxmlformats.org/package/2006/relationships"
_NS_CT = "http://schemas.openxmlformats.org/package/2006/content-types"
_CT_WORKBOOK_TYPES = frozenset({  # the four types openpyxl looks for (XLTM, XLTX, XLSM, XLSX)
    "application/vnd.openxmlformats-officedocument.spreadsheetml.template.main+xml",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml",
    "application/vnd.ms-excel.sheet.macroEnabled.main+xml",
    "application/vnd.ms-excel.template.macroEnabled.main+xml",
})
_CT_SST = "application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml"
_CT_SHEET = "application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"
_CT_STYLES = "application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"
_CT_WORKBOOK = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"
_CT_RELS = "application/vnd.openxmlformats-package.relationships+xml"

_ATTRS = {
    "Default": frozenset({"Extension", "ContentType"}),
    "Override": frozenset({"PartName", "ContentType"}),
    "Relationship": frozenset({"Id", "Type", "Target", "TargetMode"}),
}


def _package_invalid() -> AppError:
    return file_invalid("PACKAGE_INVALID")


def _check_encoding(head: bytes) -> None:
    """OOXML parts are UTF-8 (ASCII is a subset). Anything else is refused: UTF-16/32 or a Latin-1 declaration would
    otherwise be read by expat while a byte-level look at the part saw nothing."""
    if head.startswith((b"\xff\xfe", b"\xfe\xff", b"\x00\x00\xfe\xff")):
        raise file_invalid("XML_ENCODING")
    body = head[3:] if head.startswith(b"\xef\xbb\xbf") else head
    if b"\x00" in body[:4]:
        raise file_invalid("XML_ENCODING")
    match = _XML_DECL.match(body[:512])
    if match and match.group(1).decode("ascii", errors="replace").strip().lower() not in _ALLOWED_ENCODINGS:
        raise file_invalid("XML_ENCODING")


def _control_chars(text: str) -> bool:
    return any(ord(ch) < 32 or ord(ch) == 127 for ch in text)


def _check_part_name(name: str) -> list[str]:
    """Segments of an OPC part name given WITHOUT the leading '/'; refuses anything unusual."""
    segments = name.split("/")
    if not name or "\\" in name or _control_chars(name) or any(s in ("", ".", "..") for s in segments):
        raise _package_invalid()
    return segments


def _resolve_internal(rels_name: str, target: str) -> str:
    """Part name an Internal relationship target points to. Refuses a target that is empty, has '\\', an empty or '.'
    segment, or climbs above the package root."""
    if not target or "\\" in target or _control_chars(target):
        raise _package_invalid()
    absolute = target.startswith("/")
    segments = (target[1:] if absolute else target).split("/")
    if any(s in ("", ".") for s in segments):
        raise _package_invalid()
    if absolute:
        if ".." in segments:
            raise _package_invalid()
        return "/".join(segments)
    base = posixpath.split(posixpath.dirname(rels_name))[0]
    parts = base.split("/") if base else []
    for segment in segments:
        if segment == "..":
            if not parts:
                raise _package_invalid()
            parts.pop()
        else:
            parts.append(segment)
    return "/".join(parts)


class _Budget:
    """Package-wide element budget shared by every part (R4-04)."""

    def __init__(self) -> None:
        self.left = MAX_PACKAGE_ELEMENTS


class _Scan(ContentHandler):
    """One streaming, namespace-aware pass over an XML part (no tree is built). `kind` selects the checks:
    manifest / rels (strict OPC attributes), workbook (first sheets), sheet, sst, styles (counting only)."""

    def __init__(self, kind: str, budget: _Budget) -> None:
        super().__init__()
        self.kind = kind
        self.budget = budget
        self.elements = 0
        self.outside = 0               # sheet: elements not inside sheetData
        self.rows = 0
        self.cells = 0
        self.max_elements = MAX_OTHER_XML_ELEMENTS if kind in ("manifest", "rels", "workbook", "styles") \
            else MAX_SHEET_XML_ELEMENTS
        self._names: list[str] = []
        self._row_children: list[int] = []
        self._sheetdata = 0            # open sheetData elements
        self._item_level = -1          # depth of the open cell / shared string, -1 when none
        self._item_elements = 0
        self._item_chars = 0
        # manifest / rels / workbook results
        self.overrides: list[tuple[str, str]] = []
        self.content_types: list[str] = []
        self.relationships: list[tuple[str, str, str, str | None]] = []   # (Id, Type, Target, TargetMode)
        self.sheet_ids: list[str] = []
        self.date1904 = False
        self._seen: set[str] = set()

    # -- SAX API
    def processingInstruction(self, target, data):   # noqa: N802
        raise file_invalid("XML_FORBIDDEN")

    def startElementNS(self, name, qname, attrs):   # noqa: N802
        local = name[1]
        self.elements += 1
        self.budget.left -= 1
        if self.budget.left < 0:
            raise file_too_large("PACKAGE_ELEMENTS", max_elements=MAX_PACKAGE_ELEMENTS)
        if self.elements > self.max_elements and self.kind != "sheet":
            raise file_too_large("XML_ELEMENTS", max_elements=self.max_elements)
        depth = len(self._names)
        if depth >= MAX_XML_DEPTH:
            raise file_too_large("XML_ELEMENTS", max_elements=self.max_elements)
        kind = self.kind
        if kind in ("manifest", "rels"):
            self._package_element(local, depth, attrs)
        elif kind == "workbook":
            self._workbook_element(local, depth, attrs)
        elif kind in ("sheet", "sst"):
            self._data_element(local, depth, attrs)
        self._names.append(local)
        self._row_children.append(0)

    def endElementNS(self, name, qname):   # noqa: N802
        if not self._names:
            return
        local = self._names.pop()
        self._row_children.pop()
        if local == "sheetData" and self._sheetdata:
            self._sheetdata -= 1
        if self._item_level == len(self._names):
            self._item_level = -1

    def characters(self, content):
        if self._item_level >= 0:
            self._item_chars += len(content)
            if self._item_chars > MAX_VALUE_CHARS:
                raise file_too_large("CELL_CHARS", max_chars=MAX_VALUE_CHARS)

    # -- strict OPC (R4-01)
    def _package_element(self, local: str, depth: int, attrs) -> None:
        root, child = ("Types", ("Default", "Override")) if self.kind == "manifest" else ("Relationships", ("Relationship",))
        if depth == 0:
            if local != root or any(key[0] is not None for key in attrs.keys()):
                raise _package_invalid()
            return
        if depth != 1 or local not in child:
            raise _package_invalid()
        allowed = _ATTRS[local]
        values: dict[str, str] = {}
        for (uri, attr), value in attrs.items():
            if uri is not None or attr not in allowed:
                raise _package_invalid()
            values[attr] = value
        if local == "Relationship":
            self._relationship(values)
        else:
            ctype = values.get("ContentType")
            if not ctype:
                raise _package_invalid()
            self.content_types.append(ctype)
            if local == "Override":
                part = values.get("PartName", "")
                if not part.startswith("/"):
                    raise _package_invalid()
                _check_part_name(part[1:])
                self._unique("O" + part.casefold())
                self.overrides.append((part, ctype))
            else:
                extension = values.get("Extension")
                if not extension or "/" in extension or "\\" in extension:
                    raise _package_invalid()
                self._unique("D" + extension.casefold())

    def _relationship(self, values: dict[str, str]) -> None:
        rel_id, rel_type, target = values.get("Id"), values.get("Type"), values.get("Target")
        mode = values.get("TargetMode")
        if not rel_id or not rel_type or not target or mode not in (None, "Internal", "External"):
            raise _package_invalid()
        self._unique("R" + rel_id)          # openpyxl keeps the LAST of two equal Ids: refuse the ambiguity
        self.relationships.append((rel_id, rel_type, target, mode))

    def _unique(self, key: str) -> None:
        if key in self._seen:
            raise _package_invalid()
        self._seen.add(key)

    # -- workbook: only date1904 and the ordered sheet r:id are used
    def _workbook_element(self, local: str, depth: int, attrs) -> None:
        if local == "workbookPr" and depth == 1:
            self.date1904 = str(attrs.get((None, "date1904"), "")).strip().lower() in ("1", "true")
        elif local == "sheet" and depth == 2 and self._names[1] == "sheets":
            rid = ""
            for (uri, attr), value in attrs.items():
                if uri is not None and attr == "id" and uri.endswith("/relationships"):
                    rid = value
                    break
            self.sheet_ids.append(rid)

    # -- sheet / sharedStrings counting (R4-03)
    def _data_element(self, local: str, depth: int, attrs) -> None:
        if self.kind == "sheet":
            inside = self._sheetdata > 0
            if inside:
                if self.elements - self.outside > self.max_elements:
                    raise file_too_large("XML_ELEMENTS", max_elements=self.max_elements)
            else:
                self.outside += 1
                if self.outside > MAX_SHEET_OUTSIDE_ELEMENTS:
                    raise file_too_large("XML_ELEMENTS", max_elements=MAX_SHEET_OUTSIDE_ELEMENTS)
            if local == "sheetData":
                self._sheetdata += 1
            elif local == "dimension":
                self._check_dimension(attrs.get((None, "ref")))
            if local == "row":
                self.rows += 1
                if self.rows > MAX_SCAN_ROWS:
                    raise file_too_large("ROW_COUNT", max_rows=MAX_DATA_ROWS)
            if self._names and self._names[-1] == "row":
                # openpyxl runs parse_cell for EVERY child of <row>, so every child counts, whatever its name
                self._row_children[-1] += 1
                self.cells += 1
                if self._row_children[-1] > MAX_COLS:
                    raise file_too_large("ROW_CELLS", max_cols=MAX_COLS)
                if self.cells > MAX_CELLS_PER_PART:
                    raise file_too_large("SHEET_DIMENSION", max_rows=MAX_DATA_ROWS, max_cols=MAX_COLS)
                self._start_item(depth)
                return
        elif depth == 1 and local == "si":
            self._start_item(depth)
            return
        if self._item_level >= 0:
            self._item_elements += 1
            if self._item_elements > MAX_ITEM_ELEMENTS:
                raise file_too_large("XML_ELEMENTS", max_elements=MAX_ITEM_ELEMENTS)

    def _start_item(self, depth: int) -> None:
        if self._item_level < 0:
            self._item_level = depth
            self._item_elements = 1
            self._item_chars = 0
        else:
            self._item_elements += 1
            if self._item_elements > MAX_ITEM_ELEMENTS:
                raise file_too_large("XML_ELEMENTS", max_elements=MAX_ITEM_ELEMENTS)

    @staticmethod
    def _check_dimension(ref: str | None) -> None:
        match = _DIMENSION_REF.fullmatch(ref) if ref else None
        if not match:
            return
        letters = match.group(3) or match.group(1)
        digits = match.group(4) or match.group(2)
        if len(digits) > 7 or len(letters) > 3 or int(digits) > MAX_SCAN_ROWS or _column_number(letters) > MAX_COLS:
            raise file_too_large("SHEET_DIMENSION", max_rows=MAX_DATA_ROWS, max_cols=MAX_COLS)


def _scan_part(archive: zipfile.ZipFile, info: zipfile.ZipInfo, kind: str, budget: _Budget) -> tuple[_Scan, bytes]:
    """Read one part ONCE and stream the bytes through expat via defusedxml (DTD, entities, external references and
    processing instructions are refused). Returns the handler and the exact bytes that were vetted."""
    _size_limits(info, kind)
    handler = _Scan(kind, budget)
    parser = DefusedExpatParser(forbid_dtd=True, forbid_entities=True, forbid_external=True)
    parser.setFeature(feature_namespaces, True)
    parser.setContentHandler(handler)
    try:
        raw = bytearray()
        with archive.open(info) as stream:
            first = True
            while True:
                chunk = stream.read(_HEAD_BYTES if first else _CHUNK_BYTES)
                if first:
                    _check_encoding(chunk)
                    first = False
                if not chunk:
                    break
                raw += chunk
                parser.feed(chunk)       # refuses early: the rest of a hostile part is never inflated
        parser.close()
    except AppError:
        raise
    except (DefusedXmlException, SAXException) as exc:
        reason = "XML_FORBIDDEN" if isinstance(exc, DefusedXmlException) else "XML_INVALID"
        raise file_invalid(reason) from exc
    except (zipfile.BadZipFile, zlib.error, EOFError, RuntimeError, NotImplementedError, UnicodeError) as exc:
        raise file_invalid("NOT_XLSX") from exc
    return handler, bytes(raw)


def _size_limits(info: zipfile.ZipInfo, kind: str) -> None:
    """Check the unpacked size of an XML part against the cap of its class."""
    if kind == "sst":
        if info.file_size > MAX_SHARED_STRINGS_BYTES:
            raise file_too_large("SHARED_STRINGS_SIZE", max_bytes=MAX_SHARED_STRINGS_BYTES)
    elif kind == "sheet":
        if info.file_size > MAX_SHEET_XML_BYTES:
            raise file_too_large("SHEET_SIZE", max_bytes=MAX_SHEET_XML_BYTES)
    elif info.file_size > MAX_OTHER_XML_BYTES:
        raise file_too_large("XML_PART_SIZE", max_bytes=MAX_OTHER_XML_BYTES)


def _check_names(infos: list[zipfile.ZipInfo]) -> None:
    """Refuse duplicate (also by case), absolute, '..', '\\', empty-segment or control-character entry names."""
    seen: set[str] = set()
    for info in infos:
        name = info.filename
        folded = name.casefold()
        if folded in seen or name.startswith("/"):
            raise _package_invalid()
        seen.add(folded)
        _check_part_name(name[:-1] if name.endswith("/") else name)


def _find_workbook_part(overrides: list[tuple[str, str]]) -> None:
    """Every workbook-type Override must be /xl/workbook.xml; the vet never follows a workbook elsewhere."""
    for part, ctype in overrides:
        if ctype in _CT_WORKBOOK_TYPES and part != "/" + _WORKBOOK_PART:
            raise _package_invalid()


def _sole_rels(rels: _Scan, rels_name: str, names: set[str], lowered: set[str]) -> dict[str, tuple[str, str]]:
    """Validate every relationship of one .rels; map Id -> (Type, resolved internal part name). Internal targets are
    always resolved (never skipped); External ones are accepted only when they do not name a zip entry."""
    internal: dict[str, tuple[str, str]] = {}
    for rel_id, rel_type, target, mode in rels.relationships:
        if mode == "External":
            candidates = {target.casefold(), target.lstrip("/").casefold()}
            try:
                candidates.add(_resolve_internal(rels_name, target).casefold())
            except AppError:
                pass
            if candidates & lowered:
                raise _package_invalid()
            continue
        resolved = _resolve_internal(rels_name, target)
        internal[rel_id] = (rel_type, resolved)
    return internal


def _vet_and_rebuild(data: bytes) -> tuple[bytes, frozenset[str]]:
    """Vet the package and return (new zip bytes, names of the entries in it)."""
    try:
        archive = zipfile.ZipFile(io.BytesIO(data))
    except zipfile.BadZipFile as exc:
        raise file_invalid("NOT_XLSX") from exc
    with archive:
        infos = archive.infolist()
        if len(infos) > MAX_ZIP_ENTRIES:
            raise file_too_large("ZIP_ENTRIES", max_entries=MAX_ZIP_ENTRIES)
        total = 0
        for info in infos:
            total += info.file_size
            if info.file_size > 0 and info.file_size / max(info.compress_size, 1) > MAX_COMPRESSION_RATIO:
                raise file_too_large("COMPRESSION_RATIO", max_ratio=MAX_COMPRESSION_RATIO)
            if info.filename.lower() == "xl/sharedstrings.xml" and info.file_size > MAX_SHARED_STRINGS_BYTES:
                raise file_too_large("SHARED_STRINGS_SIZE", max_bytes=MAX_SHARED_STRINGS_BYTES)
        if total > MAX_UNCOMPRESSED_BYTES:
            raise file_too_large("UNCOMPRESSED_SIZE", max_bytes=MAX_UNCOMPRESSED_BYTES)
        _check_names(infos)
        by_name = {i.filename: i for i in infos}
        names = set(by_name)
        lowered = {n.casefold() for n in names}
        if any(n.lower().endswith("vbaproject.bin") for n in names):
            raise file_invalid("MACRO_NOT_ALLOWED")
        if _CONTENT_TYPES not in names or _WORKBOOK_PART not in names or _WORKBOOK_RELS not in names:
            raise file_invalid("NOT_XLSX")

        budget = _Budget()
        manifest, _ = _scan_part(archive, by_name[_CONTENT_TYPES], "manifest", budget)
        if any("macroenabled" in c.lower() for c in manifest.content_types):
            raise file_invalid("MACRO_NOT_ALLOWED")
        _find_workbook_part(manifest.overrides)

        # every .rels of the package is vetted strictly, whether or not openpyxl would ever open it
        workbook_rels: dict[str, tuple[str, str]] = {}
        for info in infos:
            if not info.filename.lower().endswith(".rels"):
                continue
            rels, _ = _scan_part(archive, info, "rels", budget)
            internal = _sole_rels(rels, info.filename, names, lowered)
            if info.filename == _WORKBOOK_RELS:
                workbook_rels = internal

        workbook, _ = _scan_part(archive, by_name[_WORKBOOK_PART], "workbook", budget)
        sheet_name = ""
        for rid in workbook.sheet_ids:
            entry = workbook_rels.get(rid)
            if entry and entry[0].endswith("/worksheet"):
                sheet_name = entry[1]
                break
        if not sheet_name or sheet_name not in names:
            raise file_invalid("NO_SHEET" if not workbook.sheet_ids else "NOT_XLSX")

        sst_name = ""
        for part, ctype in manifest.overrides:
            if ctype == _CT_SST:
                sst_name = part[1:]
                break
        if not sst_name:
            for _rid, (rel_type, resolved) in workbook_rels.items():
                if rel_type.endswith("/sharedStrings"):
                    sst_name = resolved
                    break
        if sst_name and sst_name not in names:
            raise file_invalid("NOT_XLSX")
        roles = [n for n in (sheet_name, sst_name) if n]
        reserved = {_CONTENT_TYPES, _WORKBOOK_PART, _WORKBOOK_RELS, _STYLES_PART}
        if len(set(roles)) != len(roles) or reserved & set(roles) or any(n.lower().endswith(".rels") for n in roles):
            raise _package_invalid()

        _, sheet_bytes = _scan_part(archive, by_name[sheet_name], "sheet", budget)
        sst_bytes = _scan_part(archive, by_name[sst_name], "sst", budget)[1] if sst_name else None
        styles_bytes = _scan_part(archive, by_name[_STYLES_PART], "styles", budget)[1] \
            if _STYLES_PART in names else None

    parts: dict[str, bytes] = {
        _CONTENT_TYPES: _content_types_xml(sst_bytes is not None, styles_bytes is not None),
        _PACKAGE_RELS: _rels_xml([("rId1", f"{_NS_REL}/officeDocument", "/" + _WORKBOOK_PART)]),
        _WORKBOOK_PART: _workbook_xml(workbook.date1904),
        _WORKBOOK_RELS: _workbook_rels_xml(sst_bytes is not None, styles_bytes is not None),
        _SHEET_PART: sheet_bytes,
    }
    if sst_bytes is not None:
        parts[_SST_PART] = sst_bytes
    if styles_bytes is not None:
        parts[_STYLES_PART] = styles_bytes
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w", zipfile.ZIP_STORED) as out:
        for name, content in parts.items():
            out.writestr(name, content)
    return buffer.getvalue(), frozenset(parts)


def _vet_zip(data: bytes) -> bytes:
    """Vet only (kept as an entry point for callers that do not read the file); returns the rebuilt zip."""
    return _vet_and_rebuild(data)[0]


_XML_HEAD = '<?xml version="1.0" encoding="UTF-8"?>'


def _content_types_xml(sst: bool, styles: bool) -> bytes:
    overrides = [(_WORKBOOK_PART, _CT_WORKBOOK), (_SHEET_PART, _CT_SHEET)]
    if sst:
        overrides.append((_SST_PART, _CT_SST))
    if styles:
        overrides.append((_STYLES_PART, _CT_STYLES))
    body = "".join(f"<Override PartName={quoteattr('/' + p)} ContentType={quoteattr(c)}/>" for p, c in overrides)
    return (f'{_XML_HEAD}<Types xmlns="{_NS_CT}"><Default Extension="rels" ContentType="{_CT_RELS}"/>'
            f'<Default Extension="xml" ContentType="application/xml"/>{body}</Types>').encode()


def _rels_xml(rels: list[tuple[str, str, str]]) -> bytes:
    body = "".join(f"<Relationship Id={quoteattr(i)} Type={quoteattr(t)} Target={quoteattr(g)}/>" for i, t, g in rels)
    return f'{_XML_HEAD}<Relationships xmlns="{_NS_PKG_REL}">{body}</Relationships>'.encode()


def _workbook_rels_xml(sst: bool, styles: bool) -> bytes:
    rels = [("rId1", f"{_NS_REL}/worksheet", "worksheets/sheet1.xml")]
    if sst:
        rels.append(("rId2", f"{_NS_REL}/sharedStrings", "sharedStrings.xml"))
    if styles:
        rels.append(("rId3", f"{_NS_REL}/styles", "styles.xml"))
    return _rels_xml(rels)


def _workbook_xml(date1904: bool) -> bytes:
    pr = '<workbookPr date1904="1"/>' if date1904 else ""
    return (f'{_XML_HEAD}<workbook xmlns="{_NS_MAIN}" xmlns:r="{_NS_REL}">{pr}'
            f'<sheets><sheet name="Sheet1" sheetId="1" r:id="rId1"/></sheets></workbook>').encode()


def _read_xlsx(data: bytes) -> Grid:
    rebuilt, _ = _vet_and_rebuild(data)
    try:
        workbook = openpyxl.load_workbook(
            io.BytesIO(rebuilt), read_only=True, data_only=True, keep_links=False, keep_vba=False)
    except Exception as exc:
        raise file_invalid("NOT_XLSX") from exc
    try:
        if not workbook.worksheets:
            raise file_invalid("NO_SHEET")
        sheet = workbook.worksheets[0]
        rows: Grid = []
        blank_streak = 0
        try:
            for raw in sheet.iter_rows(max_col=MAX_COLS, values_only=True):
                if len(rows) >= MAX_SCAN_ROWS:
                    raise file_too_large("ROW_COUNT", max_rows=MAX_DATA_ROWS)
                cells = _trim([_cap(c) for c in raw])
                blank_streak = blank_streak + 1 if not cells else 0
                rows.append(cells)
                if blank_streak > BLANK_STREAK_END:
                    break
        except AppError:
            raise
        except Exception as exc:
            raise file_invalid("UNREADABLE") from exc
        return _strip_trailing_blank(rows)
    finally:
        workbook.close()


# ---------------------------------------------------------------- csv
def _read_csv(data: bytes) -> Grid:
    if b"\x00" in data:
        raise file_invalid("BINARY_CONTENT")
    try:
        text = data.decode("utf-8-sig")
    except UnicodeDecodeError as exc:
        raise file_invalid("ENCODING") from exc
    delimiter = _pick_delimiter(text)
    rows: Grid = []
    blank_streak = 0
    try:
        for raw in csv.reader(io.StringIO(text, newline=""), delimiter=delimiter):
            if len(rows) >= MAX_SCAN_ROWS:
                raise file_too_large("ROW_COUNT", max_rows=MAX_DATA_ROWS)
            cells = _trim([_cap(c) for c in raw[:MAX_COLS]])
            blank_streak = blank_streak + 1 if not cells else 0
            rows.append(cells)
            if blank_streak > BLANK_STREAK_END:
                break
    except csv.Error as exc:
        raise file_invalid("CSV_MALFORMED") from exc
    return _strip_trailing_blank(rows)


_HEADER_HINTS = ("ngay giao dich", "ghi no", "ghi co", "phat sinh", "so du", "noi dung", "debit", "credit", "date")


def _pick_delimiter(text: str) -> str:
    """Choose among , ; TAB by how many header-like labels the first rows yield (ADR section 5 step 6)."""
    head = "\n".join(text.splitlines()[:CSV_DELIMITER_SCAN_LINES])
    best, best_score = ",", 0
    for candidate in (",", ";", "\t"):
        score = 0
        try:
            for row in csv.reader(io.StringIO(head, newline=""), delimiter=candidate):
                for cell in row:
                    folded = fold(cell[:MAX_CELL_CHARS])
                    if folded and any(h in folded for h in _HEADER_HINTS):
                        score += 1
        except csv.Error:
            continue
        if score > best_score:
            best, best_score = candidate, score
    return best


# ---------------------------------------------------------------- helpers
def _cap(cell: Any) -> Any:
    """Bound memory: a text cell keeps at most MAX_CELL_CHARS + 1 characters so the caller can flag TOO_LONG."""
    if isinstance(cell, str):
        return cell[: MAX_CELL_CHARS + 1]
    return cell


def _trim(cells: list[Any]) -> list[Any]:
    """Drop trailing empty cells; an all-empty row becomes []."""
    end = len(cells)
    while end > 0 and is_blank(cells[end - 1]):
        end -= 1
    return cells[:end]


def _strip_trailing_blank(rows: Grid) -> Grid:
    while rows and not rows[-1]:
        rows.pop()
    return rows
