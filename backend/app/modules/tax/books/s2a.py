"""S2a-HKD (VAT and PIT by percentage) and S2b-HKD (revenue book of a household taxed on profit), m11-forms 4.2, 4.3.

Both list the documents per industry; S2a adds the PIT line, S2b has the VAT line only. v1 supports one industry
(DISTRIBUTION); another industry still gets its block so the totals equal the declaration revenue. The tax lines come
from the declaration engine (`PeriodTax`). When no rule set covers the period (`rules` is None) the blocks have no tax
lines and a note says so; when the engine cannot price the period (`tax` is None) the lines have no amount.
"""
from __future__ import annotations

from typing import Optional

from app.modules.tax.books.codes import BookCode
from app.modules.tax.books.common import NO_RULES_NOTE, SIGNATURE_NOTE
from app.modules.tax.books.period_tax import PeriodTax
from app.modules.tax.books.revenue_blocks import ENGINE_TAX_NOTE, NO_TAX_NOTE, revenue_blocks
from app.modules.tax.books.types import KIND_MONEY, Book, BookContext, Column
from app.modules.tax.collector.books_types import RevenueRows
from app.modules.tax.engine.types import RuleSetIn

COLUMNS = (
    Column("doc", "Chứng từ: số hiệu", "A"),
    Column("date", "Chứng từ: ngày, tháng", "B"),
    Column("description", "Diễn giải", "C"),
    Column("amount", "Số tiền", "1", KIND_MONEY),
)


def _build(code: BookCode, title: str, form_ref: str, ctx: BookContext, data: RevenueRows,
           rules: RuleSetIn | None, tax: Optional[PeriodTax]) -> Book:
    tax_note = NO_RULES_NOTE if rules is None else (NO_TAX_NOTE if tax is None else ENGINE_TAX_NOTE)
    notes = (tax_note, SIGNATURE_NOTE)
    return Book(code=code, title=title, form_ref=form_ref, columns=COLUMNS, context=ctx, notes=notes,
                rows=revenue_blocks(data, rules, with_pit=code == BookCode.S2A, tax=tax), truncated=data.truncated)


def build_s2a(ctx: BookContext, data: RevenueRows, rules: RuleSetIn | None,
              tax: Optional[PeriodTax] = None) -> Book:
    return _build(BookCode.S2A, "Sổ doanh thu bán hàng hóa, dịch vụ (S2a-HKD)", "S2a-HKD", ctx, data, rules, tax)


def build_s2b(ctx: BookContext, data: RevenueRows, rules: RuleSetIn | None,
              tax: Optional[PeriodTax] = None) -> Book:
    return _build(BookCode.S2B, "Sổ doanh thu bán hàng hóa, dịch vụ (S2b-HKD)", "S2b-HKD", ctx, data, rules, tax)
