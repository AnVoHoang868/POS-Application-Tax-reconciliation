"""Helpers for the S7 book tests: the 7-invoice dataset (case B style), book requests and xlsx reading."""
from __future__ import annotations

import io

from openpyxl import load_workbook

from tests.tax.source_helpers import make_product, return_at, sell_at, shop_with_cash, vn

BOOKS = "/api/v1/tax/books/{}"
UNIT = 100_000_000  # price of one unit, so every revenue figure is a multiple of it
MIL = 1_000_000


async def get_book(client, headers: dict, code: str, start: str | None = None, end: str | None = None, **query):
    params = {k: v for k, v in {"from": start, "to": end, **query}.items() if v is not None}
    return await client.get(BOOKS.format(code), headers=headers, params=params)


def rows_of(res, row_type: str | None = None) -> list[dict]:
    rows = res.json()["rows"]
    return rows if row_type is None else [r for r in rows if r["row_type"] == row_type]


def total_of(res) -> int:
    (total,) = [r["amount"] for r in rows_of(res, "TOTAL")][-1:]
    return total


def sheet_cells(res) -> list:
    """Every non-empty cell of the first sheet of an xlsx response, row by row."""
    workbook = load_workbook(io.BytesIO(res.content))
    return [cell for row in workbook.worksheets[0].iter_rows(values_only=True) for cell in row if cell is not None]


async def seed_seven_invoices(client) -> tuple[dict, dict]:
    """Seven real invoices of one 100M product (VN time) and one return of the August sale.

    Q1: 10/02 x4 (400M), 31/03 23:59:59 x1 (100M)       -> 500M
    Q2: 01/04 00:00:00 x1, 05/05 x2, 20/05 x2, 30/06 x1 -> 600M
    Q3: 08/08 x6 (600M), return of 1 unit on 20/08      -> 500M
    """
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=UNIT, stock="40")
    plan = ((vn(2, 10), "4"), (vn(3, 31, 23, 59, 59), "1"), (vn(4, 1, 0, 0, 0), "1"), (vn(5, 5), "2"),
            (vn(5, 20), "2"), (vn(6, 30), "1"), (vn(8, 8), "6"))
    invoices = [await sell_at(client, shop, product, when, quantity=quantity) for when, quantity in plan]
    await return_at(client, shop, invoices[-1], vn(8, 20), quantity="1")
    return shop, product
