"""Industry blocks shared by S2a (VAT and PIT) and S2b (VAT only), m11-forms 4.2 and 4.3.

Block lines are the documents of one industry, then "Tong cong (n)" and the reference tax lines. Tax here is the flat
percentage of the period revenue, rounded once. It does NOT apply the 1 billion exemption, the 1 billion deduction or
the PIT reduction, so the lines are labelled as reference figures: the official figure is the one on the declaration.
"""
from __future__ import annotations

from collections import defaultdict

from app.modules.tax.books.common import day_text, estimate, industry_label, percent_text
from app.modules.tax.books.types import DATA, SECTION, SUBTOTAL, TOTAL, Row, row
from app.modules.tax.collector.books_types import RevenueKind, RevenueRow, RevenueRows
from app.modules.tax.engine.types import RuleSetIn

REFERENCE_SUFFIX = "(tham khảo, chưa xét ngưỡng miễn thuế 1 tỷ, khoản trừ và giảm thuế)"
VAT_LINE = f"Thuế GTGT tính theo tỷ lệ {REFERENCE_SUFFIX}"
PIT_LINE = f"Thuế TNCN tính theo tỷ lệ {REFERENCE_SUFFIX}"
VAT_TOTAL_LINE = f"Tổng thuế GTGT tính theo tỷ lệ {REFERENCE_SUFFIX}"
PIT_TOTAL_LINE = f"Tổng thuế TNCN tính theo tỷ lệ {REFERENCE_SUFFIX}"
TAX_NOTE = ("Các dòng thuế là doanh thu của kỳ chọn nhân tỷ lệ %, chỉ để tham khảo; số thuế chính thức là số trên "
            "tờ khai (đã xét ngưỡng miễn thuế 1 tỷ, khoản trừ 1 tỷ và giảm thuế).")


def document_row(item: RevenueRow) -> Row:
    text = (f"Doanh thu bán hàng {item.doc_code}" if item.kind == RevenueKind.SALE
            else f"Hàng trả (hóa đơn {item.ref_code})")
    return row(DATA, doc=item.doc_code, date=day_text(item.moment), description=text, amount=item.amount)


def revenue_blocks(data: RevenueRows, rules: RuleSetIn | None, *, with_pit: bool) -> list[Row]:
    by_industry: dict[str, list[RevenueRow]] = defaultdict(list)
    for item in data.rows:
        by_industry[item.industry_code].append(item)
    out: list[Row] = []
    vat_sum = pit_sum = 0
    for number, code in enumerate(sorted(set(data.totals) | set(by_industry)), start=1):
        rate = rules.rates.get(code) if rules else None
        vat_rate = rate.vat_rate if rate else None
        pit_rate = rate.pit_rate if rate else None
        heading = f"{number}. Ngành nghề: {industry_label(code)} (GTGT {percent_text(vat_rate)}"
        heading += f", TNCN {percent_text(pit_rate)})" if with_pit else ")"
        out.append(row(SECTION, description=heading))
        out.extend(document_row(item) for item in by_industry[code])
        total = data.totals.get(code, 0)
        vat = estimate(total, vat_rate)
        out += [row(SUBTOTAL, description=f"Tổng cộng ({number})", amount=total),
                row(SUBTOTAL, description=VAT_LINE, amount=vat)]
        vat_sum += vat or 0
        if with_pit:
            pit = estimate(total, pit_rate)
            out.append(row(SUBTOTAL, description=PIT_LINE, amount=pit))
            pit_sum += pit or 0
    if rules is not None:
        out.append(row(TOTAL, description=VAT_TOTAL_LINE, amount=vat_sum))
        if with_pit:
            out.append(row(TOTAL, description=PIT_TOTAL_LINE, amount=pit_sum))
    return out
