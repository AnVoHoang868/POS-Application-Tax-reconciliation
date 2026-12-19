"""Closed sets of the books: book codes, response formats, row types."""
from __future__ import annotations

from enum import StrEnum


class BookCode(StrEnum):
    S1A = "S1A"
    S2A = "S2A"
    S2B = "S2B"
    S2C = "S2C"
    S2D = "S2D"
    S2E = "S2E"
    BK_STK = "BK_STK"
    BK_HTK = "BK_HTK"


class BookFormat(StrEnum):
    JSON = "json"
    XLSX = "xlsx"


class DeclarationFormat(StrEnum):
    XLSX = "xlsx"
    DOCX = "docx"
    DOCX_PIT_REDUCTION = "docx_pit_reduction"


class OverpaidAction(StrEnum):
    """What the household asks the tax office to do with a surplus: REFUND fills [49], OFFSET fills [50] of 01/TKN-CNKD."""

    REFUND = "refund"
    OFFSET = "offset"


class RowType(StrEnum):
    """DATA is a document line, SECTION a block heading, SUBTOTAL a block figure, TOTAL a closing figure."""

    DATA = "DATA"
    SECTION = "SECTION"
    SUBTOTAL = "SUBTOTAL"
    TOTAL = "TOTAL"
