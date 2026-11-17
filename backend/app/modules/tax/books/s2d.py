"""S2d-HKD: detail book of materials, tools, products and goods from the stock ledger (TT152 Dieu 6; m11-forms 4.3).

Layout: ONE summary line per product (opening, receipts, issues, closing), not the per-movement lines of the form,
so every column here is "assumed" except the numbered ones.

Issue price is the SYSTEM moving average (the cost the sale stored and the stock ledger carries), not the period
average of the form text. Reason: with a period average the closing of one period would differ from the opening of the
next and from the stock ledger. With the ledger cost, the value of stock is additive over movements, so the closing of
period N equals the opening of period N+1 and the stock value ties to the stock ledger.

Rounding: opening, receipts and closing are rounded half up once from exact sums; the issue value is
opening + receipts - closing of those rounded cells, so every line balances and continuity holds (the issue value can
differ from the exact sum by a rounding unit). Totals add the rounded lines of ALL products; only the listed rows are
cut by the limit.
"""
from __future__ import annotations

from decimal import Decimal

from app.modules.tax.books.codes import BookCode
from app.modules.tax.books.common import SIGNATURE_NOTE
from app.modules.tax.books.types import (
    COLUMN_ASSUMED, DATA, KIND_MONEY, KIND_QTY, TOTAL, Book, BookContext, Column, Row, row,
)
from app.modules.tax.collector.books_types import StockBook, StockLine
from app.modules.tax.engine.rounding import round_half_up

COLUMNS = (
    Column("sku", "Mã hàng", "A", source=COLUMN_ASSUMED),
    Column("description", "Tên vật liệu, dụng cụ, sản phẩm, hàng hóa", "C"),
    Column("unit", "Đơn vị tính", "D"),
    Column("opening_qty", "Tồn đầu kỳ: số lượng", "", KIND_QTY, COLUMN_ASSUMED),
    Column("opening_value", "Tồn đầu kỳ: thành tiền", "", KIND_MONEY, COLUMN_ASSUMED),
    Column("unit_price", "Đơn giá xuất bình quân", "1", KIND_MONEY),
    Column("in_qty", "Nhập: số lượng", "2", KIND_QTY),
    Column("in_value", "Nhập: thành tiền", "3", KIND_MONEY),
    Column("out_qty", "Xuất: số lượng", "4", KIND_QTY),
    Column("out_value", "Xuất: thành tiền", "5", KIND_MONEY),
    Column("close_qty", "Tồn cuối kỳ: số lượng", "6", KIND_QTY),
    Column("close_value", "Tồn cuối kỳ: thành tiền", "7", KIND_MONEY),
)
NOTES = (
    "Đơn giá xuất kho là bình quân gia quyền di động của hệ thống (đúng giá vốn dùng khi bán hàng và ở sổ kho), không "
    "phải bình quân cả kỳ; nhờ vậy tồn cuối kỳ này bằng tồn đầu kỳ sau và khớp sổ kho.",
    "Cột Đơn giá là giá trị xuất chia số lượng xuất của kỳ; kỳ không xuất hàng thì là giá bình quân của tồn cuối kỳ.",
    "Cột Xuất gồm cả hàng hủy và điều chỉnh giảm nên có thể lớn hơn giá vốn hàng bán [10a] của tờ khai quyết toán.",
    "Phiếu hủy bán hàng, hoàn tồn và điều chỉnh tăng được tính vào cột Nhập; xuất hủy, điều chỉnh giảm vào cột Xuất.",
    "Mỗi ô làm tròn một lần; cột Xuất lấy bằng tồn đầu + nhập - tồn cuối để dòng cân đối (có thể lệch vài đồng).",
    SIGNATURE_NOTE,
)
_MONEY_KEYS = ("opening_value", "in_value", "out_value", "close_value")


def _unit_price(item: StockLine, close_qty: Decimal, close_exact: Decimal) -> int:
    if item.out_qty > 0:
        return round_half_up(item.out_value / item.out_qty)
    return round_half_up(close_exact / close_qty) if close_qty > 0 else 0


def _line(item: StockLine) -> Row:
    close_qty = item.opening_qty + item.in_qty - item.out_qty
    close_exact = item.opening_value + item.in_value - item.out_value
    opening, received = round_half_up(item.opening_value), round_half_up(item.in_value)
    closing = round_half_up(close_exact)
    return row(DATA, sku=item.sku, description=item.name, unit=item.unit, opening_qty=item.opening_qty,
               opening_value=opening, unit_price=_unit_price(item, close_qty, close_exact), in_qty=item.in_qty,
               in_value=received, out_qty=item.out_qty, out_value=opening + received - closing,
               close_qty=close_qty, close_value=closing)


def build_s2d(ctx: BookContext, data: StockBook) -> Book:
    lines = [_line(item) for item in data.lines]
    totals = {key: sum(line[key] for line in lines) for key in _MONEY_KEYS}
    rows: list[Row] = [*lines[:ctx.limit], row(TOTAL, description="Cộng", **totals)]
    return Book(code=BookCode.S2D, title="Sổ chi tiết vật liệu, dụng cụ, sản phẩm, hàng hóa (S2d-HKD)",
                form_ref="S2d-HKD", columns=COLUMNS, rows=rows, context=ctx, notes=NOTES,
                truncated=len(lines) > ctx.limit)
