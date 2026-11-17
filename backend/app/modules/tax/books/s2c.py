"""S2c-HKD: detail book of revenue and expenses (TT152 Dieu 6; m11-forms 4.3).

Line 1 revenue (documents, then the total), line 2 reasonable expenses in six groups a) to e) that follow the
settlement lines [10a]..[10e] (group a) holds the cost of goods sold plus the group A expenses, rounded once by the
engine function `expense_group_totals`), line 3 the difference, line 4 the PIT at the profit rate, as a reference figure
(it does not apply the 1 billion rule of the declaration). Only expenses that pass the settlement eligibility rule are
listed; the others are counted in a note. Group totals and the revenue total cover the whole period even when the
listed rows are cut by the limit.

Access decision (owner): S2C stays behind `tax.view` / `tax.manage` only. It shows the cost of goods sold for any date
range; that is accepted because the annual settlement declaration, also readable with `tax.view`, already shows the
cost of goods sold of the whole year.
"""
from __future__ import annotations

from decimal import Decimal

from app.modules.tax.books.codes import BookCode
from app.modules.tax.books.common import (
    EXPENSE_GROUP_LABELS, NO_RULES_NOTE, SIGNATURE_NOTE, day_text, estimate, money_text,
)
from app.modules.tax.books.revenue_blocks import REFERENCE_SUFFIX, TAX_NOTE, document_row
from app.modules.tax.books.types import DATA, KIND_MONEY, SECTION, SUBTOTAL, TOTAL, Book, BookContext, Column, Row, row
from app.modules.tax.collector.books_types import ExpenseBook, RevenueRows
from app.modules.tax.engine.codes import COGS_GROUP, EXPENSE_GROUPS, ParamCode
from app.modules.tax.engine.rounding import round_half_up
from app.modules.tax.engine.settlement import expense_group_totals
from app.modules.tax.engine.types import RuleSetIn

PIT_LINE = f"4. Thuế TNCN tính theo tỷ lệ (4) = (3) x thuế suất {REFERENCE_SUFFIX}"
COLUMNS = (
    Column("doc", "Chứng từ: số hiệu", "A"),
    Column("date", "Chứng từ: ngày, tháng", "B"),
    Column("description", "Diễn giải", "C"),
    Column("amount", "Số tiền", "1", KIND_MONEY),
)


def _expense_rows(expenses: ExpenseBook, cogs: Decimal) -> tuple[list[Row], int]:
    totals = expense_group_totals({group: Decimal(amount) for group, amount in expenses.group_totals.items()}, cogs)
    out: list[Row] = [row(SECTION, description="2. Chi phí hợp lý")]
    for group in EXPENSE_GROUPS:
        out.append(row(SUBTOTAL, description=EXPENSE_GROUP_LABELS[group], amount=totals[group]))
        if group == COGS_GROUP:
            out.append(row(DATA, doc="", date="", description="Giá vốn hàng bán (đã trừ giá vốn hàng trả)",
                           amount=round_half_up(cogs)))
        out.extend(row(DATA, doc=item.document_ref or item.expense_code, date=day_text(item.moment),
                       description=item.description or "Chi phí", amount=item.amount)
                   for item in expenses.rows if item.group == group)
    return out, sum(totals.values())


def _notes(expenses: ExpenseBook, rules: RuleSetIn | None) -> tuple[str, ...]:
    notes = [TAX_NOTE if rules else NO_RULES_NOTE, SIGNATURE_NOTE]
    if rules is None:
        notes.insert(1, "Chưa áp điều kiện thanh toán không dùng tiền mặt vì chưa có bộ luật cho kỳ này.")
    if expenses.excluded_count:
        notes.insert(0, f"{expenses.excluded_count} phiếu chi ({money_text(expenses.excluded_amount)} đồng) không đủ "
                        "điều kiện được trừ nên không có trong sổ.")
    return tuple(notes)


def build_s2c(
    ctx: BookContext, revenue: RevenueRows, expenses: ExpenseBook, cogs: Decimal, rules: RuleSetIn | None,
) -> Book:
    rows = [row(SECTION, description="1. Doanh thu bán hàng hóa, dịch vụ"),
            *(document_row(item) for item in revenue.rows),
            row(SUBTOTAL, description="Tổng doanh thu (1)", amount=revenue.total)]
    expense_rows, expense_total = _expense_rows(expenses, cogs)
    difference = revenue.total - expense_total
    rate = rules.params[ParamCode.PROFIT_PIT_RATE] if rules else None
    rows += [*expense_rows, row(SUBTOTAL, description="Tổng chi phí hợp lý (2)", amount=expense_total),
             row(TOTAL, description="3. Chênh lệch (3) = (1) - (2)", amount=difference)]
    if rate is not None:                                      # no rule set: the book has no tax line
        rows.append(row(TOTAL, description=PIT_LINE, amount=estimate(max(0, difference), rate)))
    return Book(code=BookCode.S2C, title="Sổ chi tiết doanh thu, chi phí (S2c-HKD)", form_ref="S2c-HKD",
                columns=COLUMNS, rows=rows, context=ctx, notes=_notes(expenses, rules),
                truncated=revenue.truncated or expenses.truncated)
