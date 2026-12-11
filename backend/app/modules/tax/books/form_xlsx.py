"""Excel output of S1a-HKD and S2a-HKD laid out like the state forms (Thông tư 152/2025/TT-BTC, Công báo số 51).

The generic `xlsx.render` writes a plain table; these two books are filed with the tax office, so they follow the form:
the identity block with the form number, the title, location and period lines, the unit line, the boxed table with the
column header and the column-code row (A, B, C, 1), a closing line, and the signature block.

Like `xlsx.render` this is a blocking function (the controller runs it in a worker thread) and uses openpyxl
write-only mode, so a book of 50,000 rows still streams to a temporary file. Merged cells, column widths and row
heights work in write-only mode; cell styles are shared objects. Text cells go through `safe_text` and the
formula-injection guard of `xlsx`. Only the Excel layout changes: the JSON of these books is untouched, and dates are
written as dd/mm/yyyy here only.

Differences from the paper form, on purpose:
- Tax lines of S2a print the form's labels ("Thuế GTGT", "Tổng số thuế GTGT phải nộp"); the warning that they are
  reference figures stays in the notes printed under the table.
- The signature caption follows the Gazette text, "Ký, ghi rõ họ tên, đóng dấu (nếu có)" (the stamp is optional).
"""
from __future__ import annotations

import io
import re
from datetime import date
from typing import Any

from openpyxl import Workbook
from openpyxl.cell import WriteOnlyCell
from openpyxl.styles import Alignment, Border, Font, Side
from openpyxl.worksheet.cell_range import CellRange
from openpyxl.worksheet.properties import PageSetupProperties

from app.modules.tax.books.codes import BookCode, RowType
from app.modules.tax.books.common import SIGNATURE_NOTE
from app.modules.tax.books.revenue_blocks import PIT_LINE, PIT_TOTAL_LINE, VAT_LINE, VAT_TOTAL_LINE
from app.modules.tax.books.types import Book, Row
from app.modules.tax.books.xlsx import looks_like_formula, safe_text

FORM_BOOKS = frozenset({BookCode.S1A, BookCode.S2A})
LEGAL_BASIS = "(Kèm theo Thông tư số 152/2025/TT-BTC ngày 31 tháng 12 năm 2025 của Bộ trưởng Bộ Tài chính)"
SIGNATURE_LINES = ("Ngày ... tháng ... năm ...", "NGƯỜI ĐẠI DIỆN HỘ KINH DOANH/", "CÁ NHÂN KINH DOANH",
                   "(Ký, ghi rõ họ tên, đóng dấu (nếu có))")
S2A_TAX_LABELS = {VAT_LINE: "Thuế GTGT", PIT_LINE: "Thuế TNCN", VAT_TOTAL_LINE: "Tổng số thuế GTGT phải nộp",
                  PIT_TOTAL_LINE: "Tổng số thuế TNCN phải nộp"}
TRUNCATED_NOTE = "DỮ LIỆU BỊ CẮT: sổ có nhiều dòng hơn giới hạn; các dòng tổng vẫn tính trên toàn kỳ."

_MONEY_FORMAT = "#,##0"
_LINE_HEIGHT = 21      # points for one line of 14 pt text; write-only sheets do not auto-fit rows
_SECTION_HEIGHT = 40   # an industry heading is long enough to wrap to two lines in the "Diễn giải" column
_LAST_COLUMN_WIDTH = 46  # wide enough for "NGƯỜI ĐẠI DIỆN HỘ KINH DOANH/" in bold 14 pt on one line
_FONT_NAME, _FONT_SIZE = "Times New Roman", 14
_REGULAR = Font(name=_FONT_NAME, size=_FONT_SIZE)
_BOLD = Font(name=_FONT_NAME, size=_FONT_SIZE, bold=True)
_ITALIC = Font(name=_FONT_NAME, size=_FONT_SIZE, italic=True)
_NOTE = Font(name=_FONT_NAME, size=12, italic=True)
_CENTER = Alignment(horizontal="center", vertical="center", wrap_text=True)
_LEFT = Alignment(horizontal="left", vertical="center", wrap_text=True)
_RIGHT = Alignment(horizontal="right", vertical="center")
_PLAIN = Alignment(vertical="center")
_CENTER_ONE_LINE = Alignment(horizontal="center", vertical="center")   # signature lines: one line each, never wrapped
_THIN = Side(style="thin")
_BOX = Border(left=_THIN, right=_THIN, top=_THIN, bottom=_THIN)
_ISO_DAY = re.compile(r"^(\d{4})-(\d{2})-(\d{2})$")


def vn_day(value: Any) -> str:
    """dd/mm/yyyy from an ISO day text; anything else is returned as it is."""
    match = _ISO_DAY.match(value) if isinstance(value, str) else None
    return f"{match[3]}/{match[2]}/{match[1]}" if match else ("" if value is None else str(value))


def _day(value: date) -> str:
    return f"{value.day:02d}/{value.month:02d}/{value.year}"


def _identity_text(book: Book) -> str:
    store = book.context.store
    return (f"HỘ, CÁ NHÂN KINH DOANH: {store.name}\nMã số thuế: {store.tax_code or ''}\n"
            f"Địa chỉ: {store.address or ''}")


def _period_text(book: Book) -> str:
    ctx = book.context
    if ctx.period_from and ctx.period_to:
        return f"Kỳ kê khai: từ ngày {_day(ctx.period_from)} đến ngày {_day(ctx.period_to)}"
    return "Kỳ kê khai: toàn bộ"


def _code(label: str):
    """Column code of the form: a number is written as a number, so Excel does not flag it as "number stored as text"."""
    return int(label) if label.isdigit() else label


def _cell(sheet, value: Any = None, *, font: Font = _REGULAR, align: Alignment = _PLAIN, boxed: bool = False,
          money: bool = False) -> WriteOnlyCell:
    text = safe_text(value)
    cell = WriteOnlyCell(sheet, value=text)
    if looks_like_formula(text):
        cell.data_type = "s"
        cell.quotePrefix = True
    cell.font, cell.alignment = font, align
    if boxed:
        cell.border = _BOX
    if money and isinstance(text, int) and not isinstance(text, bool):
        cell.number_format = _MONEY_FORMAT
    return cell


class _Sheet:
    """Write-only sheet that remembers the row number of the next row, for merges and row heights."""

    def __init__(self, workbook: Workbook, title: str, widths: dict[str, float], *, landscape: bool) -> None:
        self.ws = workbook.create_sheet(title=title)
        self.row = 1
        for letter, width in widths.items():
            self.ws.column_dimensions[letter].width = width
        self.ws.sheet_view.showGridLines = False
        self.ws.page_setup.orientation = "landscape" if landscape else "portrait"
        self.ws.page_setup.paperSize = 9  # A4
        self.ws.page_setup.fitToWidth, self.ws.page_setup.fitToHeight = 1, 0
        self.ws.sheet_properties.pageSetUpPr = PageSetupProperties(fitToPage=True)

    def add(self, cells: list[WriteOnlyCell | None], *, height: float | None = None, merge: str | None = None) -> None:
        """Append one row; `merge` is a column span such as "B:D" merged on this row."""
        if height is not None:
            self.ws.row_dimensions[self.row].height = height
        if merge:
            first, last = merge.split(":")
            self.ws.merged_cells.add(CellRange(f"{first}{self.row}:{last}{self.row}"))
        self.ws.append(cells)
        self.row += 1

    def blank(self, count: int = 1) -> None:
        for _ in range(count):
            self.add([])

    def merge_down(self, span: str, rows: int) -> None:
        """Merge a column span across `rows` rows that start at the NEXT row to be appended."""
        first, last = span.split(":")
        self.ws.merged_cells.add(CellRange(f"{first}{self.row}:{last}{self.row + rows - 1}"))

    def finish(self, title_rows: str) -> bytes:
        self.ws.print_title_rows = title_rows
        buffer = io.BytesIO()
        self.ws.parent.save(buffer)
        return buffer.getvalue()


def _identity_row(sheet: _Sheet, book: Book, *, left_span: str, spacer_count: int, form_height: float) -> None:
    """Row with the household identity on the left and the form number on the right; then spacer rows."""
    ws = sheet.ws
    form_ref = f"Mẫu số {book.form_ref}\n{LEGAL_BASIS}"
    cells = [None, _cell(ws, _identity_text(book), font=_BOLD, align=_LEFT)]
    cells += [_cell(ws) for _ in range(ord(left_span[-1]) - ord(left_span[0]))]   # cells under the merged identity
    cells.append(_cell(ws, form_ref, align=_CENTER))
    sheet.add(cells, height=form_height, merge=left_span)
    sheet.blank(spacer_count)


def _note_height(text: str, width: float) -> float:
    """Height in points of a 12 pt italic note wrapped inside `width` column units (about 0.9 characters per unit)."""
    return 17 * max(1, -(-len(text) // max(1, int(width * 0.9))))


def _closing(sheet: _Sheet, book: Book, *, last_letter: str, widths: dict[str, float]) -> None:
    """Notes under the table (merged across it and wrapped), then the signature block under the last column."""
    ws = sheet.ws
    notes = ([TRUNCATED_NOTE] if book.truncated else []) + [n for n in book.notes if n != SIGNATURE_NOTE]
    columns = ord(last_letter) - ord("A")
    span = f"B:{last_letter}"
    table_width = sum(width for letter, width in widths.items() if letter != "A")
    if notes:
        sheet.blank()
        for note in notes:
            cells = [None, _cell(ws, note, font=_NOTE, align=_LEFT)] + [_cell(ws) for _ in range(columns - 1)]
            sheet.add(cells, height=_note_height(note, table_width), merge=span)
    sheet.blank()
    for index, line in enumerate(SIGNATURE_LINES):
        font = _BOLD if index in (1, 2) else _REGULAR
        sheet.add([None] * columns + [_cell(ws, line, font=font, align=_CENTER_ONE_LINE)], height=_LINE_HEIGHT)


def _s1a(book: Book) -> bytes:
    workbook = Workbook(write_only=True)
    widths = {"A": 3, "B": 18, "C": 64, "D": _LAST_COLUMN_WIDTH}
    sheet = _Sheet(workbook, "Mẫu số S1a-HKD", widths, landscape=False)
    ws = sheet.ws
    sheet.blank()
    _identity_row(sheet, book, left_span="B:C", spacer_count=3, form_height=85.5)
    for text, font in (("SỔ CHI TIẾT DOANH THU BÁN HÀNG HÓA, DỊCH VỤ", _BOLD),
                       (f"Địa điểm kinh doanh: {book.context.store.address or ''}", _REGULAR),
                       (_period_text(book), _REGULAR)):
        sheet.add([None, _cell(ws, text, font=font, align=_CENTER), _cell(ws), _cell(ws)], merge="B:D")
    sheet.add([None, None, None, _cell(ws, "Đơn vị tính: đồng", font=_ITALIC, align=_RIGHT)])
    labels = ("Ngày tháng", "Giao dịch", "Số tiền")
    sheet.add([None] + [_cell(ws, t, font=_BOLD, align=_CENTER, boxed=True) for t in labels], height=26.25)
    sheet.add([None] + [_cell(ws, _code(t), font=_BOLD, align=_CENTER, boxed=True) for t in ("A", "B", "1")])
    for item in book.rows:
        total = item["row_type"] == RowType.TOTAL
        sheet.add([None, _cell(ws, None if total else vn_day(item.get("date")), align=_CENTER, boxed=True),
                   _cell(ws, item.get("description"), font=_BOLD if total else _REGULAR,
                         align=_CENTER if total else _LEFT, boxed=True),
                   _cell(ws, item.get("amount"), font=_BOLD if total else _REGULAR, align=_RIGHT, boxed=True,
                         money=True)], height=_LINE_HEIGHT if total else None)
    _closing(sheet, book, last_letter="D", widths=widths)
    return sheet.finish("10:11")


def _s2a_row(ws, item: Row) -> list[WriteOnlyCell | None]:
    kind = item["row_type"]
    text = S2A_TAX_LABELS.get(item.get("description"), item.get("description"))
    bold = kind in (RowType.SUBTOTAL, RowType.TOTAL) and text not in ("Thuế GTGT", "Thuế TNCN")
    return [None, _cell(ws, item.get("doc") or None, align=_CENTER, boxed=True),
            _cell(ws, vn_day(item.get("date")) or None, align=_CENTER, boxed=True),
            _cell(ws, text, font=_BOLD if bold else _REGULAR,
                  align=_LEFT if kind in (RowType.SECTION, RowType.DATA) else _CENTER, boxed=True),
            _cell(ws, item.get("amount"), font=_BOLD if bold else _REGULAR, align=_RIGHT, boxed=True, money=True)]


def _s2a(book: Book) -> bytes:
    workbook = Workbook(write_only=True)
    widths = {"A": 3, "B": 24, "C": 16, "D": 60, "E": _LAST_COLUMN_WIDTH}
    sheet = _Sheet(workbook, "Mẫu số S2a-HKD", widths, landscape=True)
    ws = sheet.ws
    sheet.blank()
    _identity_row(sheet, book, left_span="B:D", spacer_count=1, form_height=96)
    for text, font in (("SỔ DOANH THU BÁN HÀNG HÓA, DỊCH VỤ", _BOLD),
                       (f"Địa điểm kinh doanh: {book.context.store.address or ''}", _REGULAR),
                       (_period_text(book), _REGULAR)):
        sheet.add([None, _cell(ws, text, font=font, align=_CENTER)] + [_cell(ws) for _ in range(3)], merge="B:E")
    sheet.add([None, None, None, None, _cell(ws, "Đơn vị tính: đồng", font=_ITALIC, align=_RIGHT)])
    sheet.merge_down("D:D", 2)
    sheet.merge_down("E:E", 2)
    sheet.add([None, _cell(ws, "Chứng từ", font=_BOLD, align=_CENTER, boxed=True), _cell(ws, boxed=True),
               _cell(ws, "Diễn giải", font=_BOLD, align=_CENTER, boxed=True),
               _cell(ws, "Số tiền", font=_BOLD, align=_CENTER, boxed=True)], height=20.25, merge="B:C")
    sheet.add([None, _cell(ws, "Số hiệu", font=_BOLD, align=_CENTER, boxed=True),
               _cell(ws, "Ngày, tháng", font=_BOLD, align=_CENTER, boxed=True), _cell(ws, boxed=True),
               _cell(ws, boxed=True)], height=20.25)
    sheet.add([None] + [_cell(ws, _code(t), font=_ITALIC, align=_CENTER, boxed=True) for t in ("A", "B", "C", "1")])
    for item in book.rows:
        kind = item["row_type"]
        height = _SECTION_HEIGHT if kind == RowType.SECTION else (_LINE_HEIGHT if kind != RowType.DATA else None)
        sheet.add(_s2a_row(ws, item), height=height)
    _closing(sheet, book, last_letter="E", widths=widths)
    return sheet.finish("8:10")


def render_form(book: Book) -> bytes:
    """Excel bytes of S1a or S2a in the layout of the state form."""
    if book.code == BookCode.S1A:
        return _s1a(book)
    if book.code == BookCode.S2A:
        return _s2a(book)
    raise ValueError(f"no form layout for book {book.code}")


__all__ = ["FORM_BOOKS", "render_form", "vn_day"]
