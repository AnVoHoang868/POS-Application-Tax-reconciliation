"""S1a-HKD: revenue book of a household up to 1 billion (TT152 Dieu 4; m11-forms 4.1).

One line per COMPLETED invoice (on its completion day, VN time), one negative line per COMPLETED return (on the
return day) and one line per other-income voucher whose category has a tax group (on its voucher day). The closing
total is the net revenue of the period, equal to the declaration `revenue_total`.
"""
from __future__ import annotations

from app.modules.tax.books.common import SIGNATURE_NOTE, day_text
from app.modules.tax.books.types import (
    DATA, KIND_MONEY, TOTAL, Book, BookContext, Column, row,
)
from app.modules.tax.collector.books_types import RevenueKind, RevenueRows

COLUMNS = (
    Column("date", "Ngày, tháng", "A"),
    Column("description", "Diễn giải", "B"),
    Column("amount", "Số tiền", "1", KIND_MONEY),
)


def build_s1a(ctx: BookContext, data: RevenueRows) -> Book:
    merged: dict[tuple[RevenueKind, object], dict] = {}
    for item in data.rows:
        key = (item.kind, item.doc_id)
        line = merged.get(key)
        if line is None:
            if item.kind == RevenueKind.SALE:
                text = f"Bán hàng theo hóa đơn {item.doc_code}"
            elif item.kind == RevenueKind.RETURN:
                text = f"Hàng trả {item.doc_code} (hóa đơn {item.ref_code})"
            else:
                text = f"Thu khác {item.doc_code} ({item.ref_code})"
            merged[key] = row(DATA, date=day_text(item.moment), description=text, amount=item.amount)
        else:
            line["amount"] += item.amount
    rows = [*merged.values(), row(TOTAL, description="Tổng cộng", amount=data.total)]
    return Book(code="S1A", title="Sổ doanh thu bán hàng hóa, dịch vụ (S1a-HKD)", form_ref="S1a-HKD",
                columns=COLUMNS, rows=rows, context=ctx, truncated=data.truncated,
                notes=("Hàng trả được trừ vào ngày trả, không sửa ngày bán.", SIGNATURE_NOTE))
