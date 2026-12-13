"""Industry blocks shared by S2a (VAT and PIT) and S2b (VAT only), m11-forms 4.2 and 4.3.

Block lines are the documents of one industry, then "Tong cong (n)" and the tax lines. The tax comes from the same
engine as the declarations (`period_tax`), so it already applies the 1 billion exemption and deduction and the 30% PIT
cut. Without a `PeriodTax` the lines stay but have no amount.
"""
from __future__ import annotations

from collections import defaultdict
from typing import Optional

from app.modules.tax.books.common import day_text, industry_label, percent_text
from app.modules.tax.books.period_tax import PeriodTax
from app.modules.tax.books.types import DATA, SECTION, SUBTOTAL, TOTAL, Row, row
from app.modules.tax.collector.books_types import RevenueKind, RevenueRow, RevenueRows
from app.modules.tax.engine.types import RuleSetIn

REFERENCE_SUFFIX = "(tham khảo, chưa xét ngưỡng miễn thuế 1 tỷ, khoản trừ và giảm thuế)"
VAT_LINE = "Thuế GTGT tính như tờ khai"
PIT_LINE = "Thuế TNCN tính như tờ khai, trước giảm thuế"
PIT_REDUCTION_LINE = "Thuế TNCN được giảm 30%"
VAT_TOTAL_LINE = "Tổng thuế GTGT phải nộp tính như tờ khai"
PIT_TOTAL_LINE = "Tổng thuế TNCN phải nộp tính như tờ khai"
ENGINE_TAX_NOTE = ("Thuế lấy từ cùng bộ tính với tờ khai: thuế lũy kế đến hết kỳ trừ thuế lũy kế đến trước kỳ, đã xét "
                   "ngưỡng miễn thuế 1 tỷ, khoản trừ 1 tỷ và giảm thuế. Doanh thu cả năm chưa vượt 1 tỷ thì thuế bằng 0.")
NO_TAX_NOTE = ("Chưa tính được thuế cho kỳ này (kỳ nằm trong hai năm, hồ sơ thuế theo lợi nhuận hoặc vượt phạm vi "
               "tính thuế theo doanh thu): xem số trên tờ khai.")
TAX_NOTE = ("Các dòng thuế là doanh thu của kỳ chọn nhân tỷ lệ %, chỉ để tham khảo; số thuế chính thức là số trên "
            "tờ khai (đã xét ngưỡng miễn thuế 1 tỷ, khoản trừ 1 tỷ và giảm thuế).")


def document_row(item: RevenueRow) -> Row:
    if item.kind == RevenueKind.SALE:
        text = f"Doanh thu bán hàng {item.doc_code}"
    elif item.kind == RevenueKind.RETURN:
        text = f"Hàng trả (hóa đơn {item.ref_code})"
    else:
        text = f"Thu khác ({item.ref_code})"
    return row(DATA, doc=item.doc_code, date=day_text(item.moment), description=text, amount=item.amount)


def revenue_blocks(data: RevenueRows, rules: RuleSetIn | None, *, with_pit: bool,
                   tax: Optional[PeriodTax] = None) -> list[Row]:
    by_industry: dict[str, list[RevenueRow]] = defaultdict(list)
    for item in data.rows:
        by_industry[item.industry_code].append(item)
    out: list[Row] = []
    for number, code in enumerate(sorted(set(data.totals) | set(by_industry)), start=1):
        rate = rules.rates.get(code) if rules else None
        heading = f"{number}. Ngành nghề: {industry_label(code)} (GTGT {percent_text(rate.vat_rate if rate else None)}"
        heading += f", TNCN {percent_text(rate.pit_rate if rate else None)})" if with_pit else ")"
        out.append(row(SECTION, description=heading))
        out.extend(document_row(item) for item in by_industry[code])
        out += [row(SUBTOTAL, description=f"Tổng cộng ({number})", amount=data.totals.get(code, 0)),
                row(SUBTOTAL, description=VAT_LINE, amount=None if tax is None else tax.vat.get(code, 0))]
        if with_pit:
            out.append(row(SUBTOTAL, description=PIT_LINE, amount=None if tax is None else tax.pit.get(code)))
    if rules is not None:
        out.append(row(TOTAL, description=VAT_TOTAL_LINE, amount=None if tax is None else tax.vat_total))
        if with_pit:
            if tax is not None and tax.pit_reduction:
                out.append(row(SUBTOTAL, description=PIT_REDUCTION_LINE, amount=tax.pit_reduction))
            out.append(row(TOTAL, description=PIT_TOTAL_LINE, amount=None if tax is None else tax.pit_total))
    return out
