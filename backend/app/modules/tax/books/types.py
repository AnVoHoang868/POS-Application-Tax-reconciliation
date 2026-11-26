"""Shared shape of every book (S7, spec 7): a flat table with typed columns and typed rows.

A row is a dict keyed by `Column.key` plus `row_type` (see `RowType`). Money cells are ints (VND), quantities are
Decimal. `column_source` tells the reader how trustworthy the layout is: "spec" columns follow the form text in
`m11-forms.md` (still OCR, to be checked against the PDF), "assumed" columns were chosen by the developer.
"""
from __future__ import annotations

from dataclasses import dataclass
from datetime import date
from typing import Any

from app.modules.tax.books.codes import RowType
from app.modules.tax.collector.books_types import StoreHeader

DATA, SECTION, SUBTOTAL, TOTAL = RowType.DATA, RowType.SECTION, RowType.SUBTOTAL, RowType.TOTAL
COLUMN_SPEC, COLUMN_ASSUMED = "spec", "assumed"
KIND_TEXT, KIND_MONEY, KIND_QTY = "text", "money", "qty"

Row = dict[str, Any]


@dataclass(frozen=True, slots=True)
class Column:
    key: str
    label: str
    ref: str = ""  # form column code, for example "A", "1", "[04]"
    kind: str = KIND_TEXT
    source: str = COLUMN_SPEC


@dataclass(frozen=True, slots=True)
class BookContext:
    store: StoreHeader
    period_from: date | None
    period_to: date | None
    limit: int


@dataclass(frozen=True, slots=True)
class Book:
    code: str
    title: str
    form_ref: str
    columns: tuple[Column, ...]
    rows: list[Row]
    context: BookContext
    notes: tuple[str, ...] = ()
    truncated: bool = False

    @property
    def column_source(self) -> str:
        return COLUMN_ASSUMED if any(c.source == COLUMN_ASSUMED for c in self.columns) else COLUMN_SPEC


def row(row_type: RowType, **cells: Any) -> Row:
    return {"row_type": row_type, **cells}
