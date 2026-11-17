"""Excel output of the books and of the declaration reconciliation sheet (S7).

`render` is a blocking, CPU-bound function: the controller runs it in a worker thread. It uses openpyxl write-only
mode, which streams every sheet into a temporary file in the OS temp directory (removed when the workbook is saved);
the result is returned as bytes. The temp file holds the same data as the response, so it needs the same care as the
response itself. No other file is read or written.

Text cells are cleaned with `safe_text` (characters XML forbids are dropped, or openpyxl raises). Spreadsheet formula
injection: a text cell that starts with `=`, `+`, `-`, `@`, TAB or CR keeps its value but is stored as a string
(data type "s") with the quote-prefix style, so Excel shows it as text and never evaluates it. Numbers are written as
numbers and never go through this check.
"""
from __future__ import annotations

import io
import re
from dataclasses import dataclass, field
from decimal import Decimal
from typing import Any

from openpyxl import Workbook
from openpyxl.cell import WriteOnlyCell
from openpyxl.cell.cell import ILLEGAL_CHARACTERS_RE
from openpyxl.styles import Font

from app.modules.tax.books.codes import RowType
from app.modules.tax.books.types import COLUMN_ASSUMED, KIND_MONEY, KIND_QTY, Book

_NOT_XML_RE = re.compile("[\ufffe\uffff\ud800-\udfff]")  # not allowed in XML either; includes lone surrogates
_DANGEROUS_PREFIXES = ("=", "+", "-", "@", "\t", "\r")
_MONEY_FORMAT, _QTY_FORMAT = "#,##0", "#,##0.000"
_BOLD = Font(bold=True)
_FORBIDDEN_TITLE_CHARS = set("[]:*?/\\")


def safe_text(value: Any) -> Any:
    """Drop the characters an xlsx cannot hold (control characters, U+FFFE, U+FFFF, lone surrogates); non-text values stay."""
    if not isinstance(value, str):
        return value
    return _NOT_XML_RE.sub("", ILLEGAL_CHARACTERS_RE.sub("", value))


def looks_like_formula(value: Any) -> bool:
    """True for text a spreadsheet could take for a formula or a command."""
    return isinstance(value, str) and value.startswith(_DANGEROUS_PREFIXES)


@dataclass(frozen=True, slots=True)
class SheetSpec:
    """One sheet: title lines, a header row, body rows (cells, bold) and closing lines."""

    title: str
    header_lines: list[str]
    column_labels: list[str]
    column_formats: list[str | None]
    rows: list[tuple[list[Any], bool]] = field(default_factory=list)
    footer_lines: list[str] = field(default_factory=list)


def _cell(sheet, value: Any, *, bold: bool = False, number_format: str | None = None) -> WriteOnlyCell:
    text = safe_text(value)
    cell = WriteOnlyCell(sheet, value=text)
    if looks_like_formula(text):
        cell.data_type = "s"
        cell.quotePrefix = True
    if bold:
        cell.font = _BOLD
    if number_format and isinstance(text, (int, Decimal)) and not isinstance(text, bool):
        cell.number_format = number_format
    return cell


def render(spec: SheetSpec) -> bytes:
    workbook = Workbook(write_only=True)
    title = "".join(c for c in safe_text(spec.title) if c not in _FORBIDDEN_TITLE_CHARS)[:31]
    sheet = workbook.create_sheet(title=title)
    for index, line in enumerate(spec.header_lines):
        sheet.append([_cell(sheet, line, bold=index == 0)])
    sheet.append([])
    sheet.append([_cell(sheet, label, bold=True) for label in spec.column_labels])
    for cells, bold in spec.rows:
        sheet.append([_cell(sheet, value, bold=bold, number_format=fmt)
                      for value, fmt in zip(cells, spec.column_formats)])
    if spec.footer_lines:
        sheet.append([])
        for line in spec.footer_lines:
            sheet.append([_cell(sheet, line)])
    buffer = io.BytesIO()
    workbook.save(buffer)
    return buffer.getvalue()


def book_sheet(book: Book) -> SheetSpec:
    ctx, store = book.context, book.context.store
    header = [book.title, f"Hộ kinh doanh: {store.name}", f"Mã số thuế: {store.tax_code or ''}",
              f"Địa chỉ: {store.address or ''}"]
    if ctx.period_from and ctx.period_to:
        header.append(f"Kỳ: từ {ctx.period_from.isoformat()} đến {ctx.period_to.isoformat()}")
    header.append("Đơn vị tính: đồng")
    if book.column_source == COLUMN_ASSUMED:
        header.append("Cột chưa đối chiếu với mẫu gốc (column_source = assumed).")
    keys = [c.key for c in book.columns]
    formats = [_MONEY_FORMAT if c.kind == KIND_MONEY else _QTY_FORMAT if c.kind == KIND_QTY else None
               for c in book.columns]
    labels = [f"{c.ref} {c.label}".strip() for c in book.columns]
    rows = [([r.get(key) for key in keys], r["row_type"] != RowType.DATA) for r in book.rows]
    footer = list(book.notes)
    if book.truncated:
        footer.insert(0, "DỮ LIỆU BỊ CẮT: sổ có nhiều dòng hơn giới hạn; các dòng tổng vẫn tính trên toàn kỳ.")
    return SheetSpec(book.code, header, labels, formats, rows, footer)


__all__ = ["SheetSpec", "book_sheet", "looks_like_formula", "render", "safe_text"]
