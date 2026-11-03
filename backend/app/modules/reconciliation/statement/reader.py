"""Safe reading of .xlsx / .csv into a grid of cells (ADR-M10-0001 section 5, BR-M10-01).

The caller has already enforced MAX_FILE_BYTES on the raw upload (before any parsing). Here: detect the format by
content, vet the ZIP container before openpyxl unzips anything (entry count, total and per-part uncompressed size,
compression ratio, element counts, declared sheet dimension, cells per row), read values only (never formulas, no
macros, no external links), and cap rows and columns while reading.

Which parts are vetted (R3-01): openpyxl finds the sheets through the relationships of the workbook part and the
sharedStrings / workbook parts through the Overrides of [Content_Types].xml, never through the file extension, and it
builds a full DOM of every .rels it opens. So the vet resolves those references the same way openpyxl does and
applies the byte and element caps to every part openpyxl may parse, to every .xml and every .rels, whatever their
names. A part that is referenced but is not UTF-8 XML is refused. Parts that openpyxl never parses and that are not
.xml/.rels (printerSettings .bin, images) keep only the entry-count, total-size and compression-ratio limits.

Counting (R3-02): one streaming SAX pass (defusedxml, so DTD / entities / external references are refused) per part,
before openpyxl opens the file. It does not build a tree and does not depend on encoding, namespace prefix or the
position of elements. UTF-16/32 (BOM or not) and any declared encoding other than UTF-8/ASCII are refused first.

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
from xml.sax.handler import ContentHandler

import defusedxml.sax as defused_sax
import openpyxl
from defusedxml import DefusedXmlException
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
# Any XML part that is neither a worksheet nor sharedStrings (workbook, styles, theme, rels, docProps, drawings ...),
# wherever it sits (R2-01). 2 MB: the largest real bank file seen (VietinBank styles.xml) is about 396 KB, so there is
# five times headroom, while a hostile "small" part cannot make openpyxl build a huge DOM (R3-03).
MAX_OTHER_XML_BYTES = 2 * 1024 * 1024
# Element caps per part, counted in one streaming pass before openpyxl opens the file (R3-02, R3-03). Sheet and
# sharedStrings: a full sheet is 5,300 rows x 30 cells x up to 3 elements (c, is, t) = about 477k, rounded to 500k.
# Other parts: a real styles.xml of ~400 KB holds roughly 5-15k elements; 100k leaves several times headroom.
MAX_SHEET_XML_ELEMENTS = 500_000
MAX_OTHER_XML_ELEMENTS = 100_000
MAX_COMPRESSION_RATIO = 100
BLANK_STREAK_END = 300          # this many empty rows in a row = end of the sheet (formatted-but-empty tail)
CSV_DELIMITER_SCAN_LINES = 120  # lines inspected to pick the CSV delimiter

Grid = list[list[Any]]

ZIP_MAGIC = b"PK\x03\x04"
OLE_MAGIC = b"\xd0\xcf\x11\xe0"   # legacy .xls or an encrypted .xlsx

_SHEET_PART = re.compile(r"^xl/worksheets/.+\.xml$", re.IGNORECASE)
_SHARED_STRINGS_PART = "xl/sharedstrings.xml"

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
# Types of referenced parts that are legitimately not XML (openpyxl never parses them): the content is skipped, the
# part still counts against the entry, total-size and compression-ratio limits. NOT applied to workbook relationships
# (openpyxl follows any r:id of workbook.xml whatever the declared type).
_LENIENT_HINTS = ("image", "printersettings", "oleobject", "vmldrawing", "vbaproject", "activex", "octet-stream",
                  "thumbnail", "/package")
_WORKBOOK_PART = "xl/workbook.xml"


def _norm(name: str) -> str:
    return name.lstrip("/").lower()


def _is_lenient(kind: str) -> bool:
    kind = kind.lower()
    return any(h in kind for h in _LENIENT_HINTS)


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


class _Scan(ContentHandler):
    """One streaming pass over an XML part (no tree is built). Counts elements, rows, cells per row, checks every
    <dimension>, and collects Override / Default / Relationship entries."""

    def __init__(self, max_elements: int) -> None:
        super().__init__()
        self.max_elements = max_elements
        self.elements = 0
        self.rows = 0
        self.cells = 0
        self._names: list[str] = []
        self._counts: list[int] = []
        self.overrides: list[tuple[str, str]] = []
        self.content_types: list[str] = []
        self.relationships: list[tuple[str, str, str]] = []   # (Type, Target, TargetMode)

    def startElement(self, name, attrs):   # noqa: N802 - SAX API
        self.elements += 1
        if self.elements > self.max_elements:
            raise file_too_large("XML_ELEMENTS", max_elements=self.max_elements)
        local = name.rpartition(":")[2]
        if local == "c" and self._names and self._names[-1] == "row":
            self._counts[-1] += 1
            self.cells += 1
            if self._counts[-1] > MAX_COLS:
                raise file_too_large("ROW_CELLS", max_cols=MAX_COLS)
            if self.cells > MAX_CELLS_PER_PART:
                raise file_too_large("SHEET_DIMENSION", max_rows=MAX_DATA_ROWS, max_cols=MAX_COLS)
        elif local == "row":
            self.rows += 1
            if self.rows > MAX_SCAN_ROWS:
                raise file_too_large("ROW_COUNT", max_rows=MAX_DATA_ROWS)
        elif local == "dimension":
            self._check_dimension(attrs.get("ref"))
        else:
            lowered = local.lower()
            if lowered in ("override", "default", "relationship"):
                values = {k.rpartition(":")[2].lower(): v for k, v in attrs.items()}
                if lowered == "relationship":
                    self.relationships.append((values.get("type", ""), values.get("target", ""),
                                               values.get("targetmode", "")))
                else:
                    ctype = values.get("contenttype", "")
                    self.content_types.append(ctype)
                    if lowered == "override":
                        self.overrides.append((values.get("partname", ""), ctype))
        self._names.append(local)
        self._counts.append(0)

    def endElement(self, name):   # noqa: N802 - SAX API
        if self._names:
            self._names.pop()
            self._counts.pop()

    @staticmethod
    def _check_dimension(ref: str | None) -> None:
        match = _DIMENSION_REF.fullmatch(ref) if ref else None
        if not match:
            return
        letters = match.group(3) or match.group(1)
        digits = match.group(4) or match.group(2)
        if len(digits) > 7 or len(letters) > 3 or int(digits) > MAX_SCAN_ROWS or _column_number(letters) > MAX_COLS:
            raise file_too_large("SHEET_DIMENSION", max_rows=MAX_DATA_ROWS, max_cols=MAX_COLS)


def _scan_part(archive: zipfile.ZipFile, info: zipfile.ZipInfo, max_elements: int) -> _Scan:
    """Stream one part through expat via defusedxml (DTD, entities and external references are refused)."""
    handler = _Scan(max_elements)
    parser = defused_sax.make_parser()
    parser.setContentHandler(handler)
    try:
        with archive.open(info) as stream:
            first = True
            while True:
                chunk = stream.read(_HEAD_BYTES if first else _CHUNK_BYTES)
                if first:
                    _check_encoding(chunk)
                    first = False
                if not chunk:
                    break
                parser.feed(chunk)
            parser.close()
    except AppError:
        raise
    except (DefusedXmlException, SAXException) as exc:
        reason = "XML_FORBIDDEN" if isinstance(exc, DefusedXmlException) else "XML_INVALID"
        raise file_invalid(reason) from exc
    except (zipfile.BadZipFile, zlib.error, EOFError, RuntimeError, NotImplementedError, UnicodeError) as exc:
        raise file_invalid("NOT_XLSX") from exc
    return handler


def _size_limits(info: zipfile.ZipInfo, *, sheet: bool, strings: bool) -> int:
    """Check the unpacked size of an XML part against its class cap; return the element cap of that class."""
    if strings:
        if info.file_size > MAX_SHARED_STRINGS_BYTES:
            raise file_too_large("SHARED_STRINGS_SIZE", max_bytes=MAX_SHARED_STRINGS_BYTES)
        return MAX_SHEET_XML_ELEMENTS
    if sheet:
        if info.file_size > MAX_SHEET_XML_BYTES:
            raise file_too_large("SHEET_SIZE", max_bytes=MAX_SHEET_XML_BYTES)
        return MAX_SHEET_XML_ELEMENTS
    if info.file_size > MAX_OTHER_XML_BYTES:
        raise file_too_large("XML_PART_SIZE", max_bytes=MAX_OTHER_XML_BYTES)
    return MAX_OTHER_XML_ELEMENTS


def _resolve_target(rels_name: str, target: str) -> str:
    """Same path resolution as openpyxl.packaging.relationship.get_dependents."""
    if target.startswith("/"):
        return target[1:]
    parent = posixpath.split(posixpath.dirname(rels_name))[0]
    return posixpath.normpath(posixpath.join(parent, target))


def _rels_source(rels_name: str) -> str:
    folder, base = posixpath.split(rels_name)
    if posixpath.basename(folder) != "_rels" or not base.lower().endswith(".rels"):
        return ""
    return posixpath.join(posixpath.split(folder)[0], base[: -len(".rels")])


def _vet_zip(data: bytes) -> None:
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
            if info.filename.lower() == _SHARED_STRINGS_PART and info.file_size > MAX_SHARED_STRINGS_BYTES:
                raise file_too_large("SHARED_STRINGS_SIZE", max_bytes=MAX_SHARED_STRINGS_BYTES)
        if total > MAX_UNCOMPRESSED_BYTES:
            raise file_too_large("UNCOMPRESSED_SIZE", max_bytes=MAX_UNCOMPRESSED_BYTES)
        names = {i.filename for i in infos}
        if "[Content_Types].xml" not in names or _WORKBOOK_PART not in names:
            raise file_invalid("NOT_XLSX")
        if any(n.lower().endswith("vbaproject.bin") for n in names):
            raise file_invalid("MACRO_NOT_ALLOWED")

        content_info = archive.getinfo("[Content_Types].xml")
        manifest = _scan_part(archive, content_info, _size_limits(content_info, sheet=False, strings=False))
        if any("macroenabled" in c.lower() for c in manifest.content_types):
            raise file_invalid("MACRO_NOT_ALLOWED")
        sheets: set[str] = set()
        strings: set[str] = set()
        strict: set[str] = set()          # parts that must be well-formed UTF-8 XML, with caps
        workbook_parts = {_WORKBOOK_PART}
        for part, ctype in manifest.overrides:
            key, kind = _norm(part), ctype.lower()
            if "spreadsheetml" in kind and kind.endswith(".main+xml"):
                workbook_parts.add(key)
            if "worksheet" in kind or "chartsheet" in kind:
                sheets.add(key)
            elif "sharedstrings" in kind:
                strings.add(key)
            if not _is_lenient(kind):
                strict.add(key)

        scanned: set[int] = set()
        for index, info in enumerate(infos):
            if not info.filename.lower().endswith(".rels"):
                continue
            scanned.add(index)
            rels = _scan_part(archive, info, _size_limits(info, sheet=False, strings=False))
            from_workbook = _norm(_rels_source(info.filename)) in workbook_parts
            for rel_type, target, mode in rels.relationships:
                if mode.lower() == "external" or not target:
                    continue
                key = _norm(_resolve_target(info.filename, target))
                kind = rel_type.lower()
                if kind.endswith(("/worksheet", "/chartsheet", "/dialogsheet", "/macrosheet")):
                    sheets.add(key)
                elif kind.endswith("/sharedstrings"):
                    strings.add(key)
                if from_workbook or not _is_lenient(kind):
                    strict.add(key)

        for index, info in enumerate(infos):
            lowered = _norm(info.filename)
            if index in scanned or lowered == "[content_types].xml":
                continue
            if not (lowered.endswith(".xml") or lowered in strict):
                continue           # not parsed by openpyxl (printerSettings .bin, images ...): size limits only
            is_sheet = bool(_SHEET_PART.match(info.filename)) or lowered in sheets
            is_strings = lowered == _SHARED_STRINGS_PART or lowered in strings or "sharedstrings" in lowered
            _scan_part(archive, info, _size_limits(info, sheet=is_sheet, strings=is_strings))


def _read_xlsx(data: bytes) -> Grid:
    _vet_zip(data)
    try:
        workbook = openpyxl.load_workbook(
            io.BytesIO(data), read_only=True, data_only=True, keep_links=False, keep_vba=False)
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
