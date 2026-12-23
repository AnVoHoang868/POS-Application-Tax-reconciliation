"""Word output of the declarations on the state forms: the quarterly declaration 01/CNKD (Thông tư 50/2026/TT-BTC)
and the annual revenue notice 01/TKN-CNKD (Thông tư 89/2026/TT-BTC, Phụ lục I, which replaced the Thông tư 50 version).

Each form is a template shipped with the code (`app/modules/tax/forms/`, taken as published) and is filled in place, so
the layout, fonts and notes stay the ones of the form. Pure function of the stored declaration view
(`get_declaration`), the store header and the deduction limit: no query, no clock. Nothing is recomputed; the figures
are the ones the engine stored. The file is an aid for filling the filing on the tax portal, not a filing by itself.

01/CNKD (QUARTER declarations) fills:
- the check boxes of the PIT method, [01b] the quarter, [02]/[03] first or amended, [04] taxpayer, [05] tax code;
- table A, one row per industry group (a) to (e) of the head office: [11] revenue of the quarter, [12] and [13] zero
  (the system has no revenue outside VAT or at 0%), [14] VAT, [15] revenue, [16] deduction used in the quarter, [17] PIT;
  then [18] total, [19] exempted amount, [20] amount still payable;
- table D, the payments by tax and the due date; chapter, sub-item and authority stay empty on purpose, the section
  is "hỗ trợ tự động" (filled by the tax system);
- the closing line with the part of the 1 billion deduction that is still unused.

01/TKN-CNKD (ANNUAL_NOTICE declarations) fills the "doanh thu năm từ 01 tỷ đồng trở xuống" box, [01a] the year, [02]/[03],
[04], [05] and table A: one row per industry group in the head-office row [08] (group number of the notes in column
(1), revenue of the year in column (2)) and the total [13.1]. The tax columns stay empty: the notes of the form say a
household at or under 1 billion only notifies revenue. When the year already has tax paid by submitted quarterly
declarations (the revenue fell to 1 billion or less afterwards), the "đề nghị hoàn thuế" box at the top is ticked;
the surplus is written in section E under [49] (refund) or [50] (offset) and on the total row of table A in columns (9), (10), (15), (16); the refund account [51] is left to the household. [01b] and [01c] (6-month notices) stay blank: per Nghị định
68/2026/NĐ-CP Điều 9 they concern only households that started doing business within the year, which PosTax does not
model. Sections B to E stay as the form prints them, with the sample lines emptied.

Not filled in either form, because PosTax does not support them (M11 decision D6 and the "not in v1" list): sections B
(special consumption tax) and C (resources, environment), more than one business location, e-commerce platform revenue and
invoices issued by occurrence. Their sections stay in the form, as the state publishes it, with the sample lines emptied
so the printed form has no placeholder text; the headings of sections II and III of table A stay too.

[NHÁP] The 30% PIT reduction (Nghị định 398) is not a line of 01/CNKD; it is shown in row V "Số thuế được miễn" under
[17], because the notes of the form define that row as tax "được miễn theo mức quy định của Chính phủ". Confirm with
the tax office before filing. The reduction has its own form, Mẫu số 01 of the Phụ lục of Nghị định 398/2026/NĐ-CP
(`pit_reduction_form`), exported for the quarters that have a reduction. For households on the profit method the PIT columns of the industry rows stay empty and
the quarter's provisional PIT is shown only in rows IV to VI.
"""
from __future__ import annotations

import calendar
import copy
import io
import re
from datetime import date
from pathlib import Path
from typing import Any

from app.core.errors import validation_error
from app.db.enum import DeclarationStatus
from app.modules.tax.books.codes import OverpaidAction
from app.modules.tax.books.common import money_text
from app.modules.tax.collector.books_types import StoreHeader
from app.modules.tax.engine.codes import PeriodType, PitMethod

FORMS = Path(__file__).resolve().parent.parent / "forms"
TEMPLATE = FORMS / "01-CNKD.docx"
NOTICE_TEMPLATE = FORMS / "01-TKN-CNKD.docx"
REDUCTION_TEMPLATE = FORMS / "01-GIAM-THUE-TNCN.docx"   # Mẫu số 01, Phụ lục Nghị định 398/2026/NĐ-CP
NO_PIT_REDUCTION = "Kỳ này không có số thuế TNCN được giảm 30% nên không có Mẫu số 01 để xuất"
DRAFT_LABEL = "BẢN NHÁP - chưa chốt, số liệu còn có thể thay đổi"
UNSUPPORTED = "Chỉ xuất được tờ khai quý (mẫu 01/CNKD) và thông báo doanh thu năm (mẫu 01/TKN-CNKD) sang Word"
CHECKED, BLANK_BOX = "☑", "□"

# Row of table A (index in the template) of each industry group (a) to (e) at the head office.
INDUSTRY_ROW = {"DISTRIBUTION": 5, "SERVICE_NO_MATERIAL": 6, "LEASING": 7, "MANUFACTURING": 8, "DIGITAL_CONTENT": 9,
                "OTHER": 10}
ROW_TOTAL, ROW_EXEMPT, ROW_PAYABLE = 24, 25, 26
# 01/TKN-CNKD: group numbers (1) to (6) of the notes of the form, and the rows of table A.
NOTICE_GROUP = {"DISTRIBUTION": 1, "SERVICE_NO_MATERIAL": 2, "LEASING": 3, "MANUFACTURING": 4, "DIGITAL_CONTENT": 5,
                "OTHER": 6}
NOTICE_ROW_HEAD_OFFICE, NOTICE_ROW_TOTAL = 4, 9   # rows [08] and [13]
NOTICE_COL_GROUP, NOTICE_COL_REVENUE = 3, 4       # columns (1) and (2)
# Columns (9) and (10) (amount the household paid straight into the budget) and (15) and (16) (tax paid in excess), VAT then PIT.
NOTICE_COL_PAID, NOTICE_COL_SURPLUS = (11, 12), (17, 18)
NOTICE_COL_OWED = (7, 10)   # columns (5) and (8): VAT and PIT of the whole year, filled only when the year is above the threshold
# Rows of table A that hold placeholder text of other locations, platforms and e-invoices: location block 2.x (11-13),
# platform sample rows (15-21) and the e-invoice sample row (23).
PLACEHOLDER_ROWS = (11, 12, 13, 15, 16, 17, 18, 19, 20, 21, 23)
COL_REVENUE, COL_VAT, COL_PIT_REVENUE, COL_DEDUCTED, COL_PIT = 3, 6, 7, 8, 9   # [11] [14] [15] [16] [17]
COL_NOT_VAT, COL_ZERO_RATE = 4, 5                                                # [12] [13]
_DOTS = re.compile(r"[.…]{2,}")   # the form writes some dotted lines as "…." (two characters)


REDUCTION_ACTIVITY = "Sản xuất, kinh doanh hàng hóa, cung cấp dịch vụ có địa điểm kinh doanh cố định"
REDUCTION_INDUSTRY = "Phân phối, cung cấp hàng hóa"


def _day(value: date) -> str:
    return f"{value.day:02d}/{value.month:02d}/{value.year}"


def _amount(value: int | None) -> str:
    return "" if value is None else money_text(value)


NUMBER_SIZE = 12   # points; the form uses 14 but a column is too narrow for "1.000.000.000" at that size


def _set_cell(cell, text: str, *, bold: bool = False, right: bool = False, like=None, size: float | None = None) -> None:
    """Write `text` into the first paragraph of a cell. An empty cell has no run to inherit the font from, so the
    properties of `like` (a run of the same table) are copied, then the size and weight are set."""
    from docx.enum.text import WD_ALIGN_PARAGRAPH   # python-docx is imported lazily: only this export needs it
    from docx.shared import Pt
    paragraph = cell.paragraphs[0]
    if paragraph.runs:
        paragraph.runs[0].text = text
        for run in paragraph.runs[1:]:
            run.text = ""
    else:
        run = paragraph.add_run(text)
        if like is not None and like._r.rPr is not None:
            run._r.insert(0, copy.deepcopy(like._r.rPr))
    for run in paragraph.runs:
        run.bold = bold
        if size is not None:
            run.font.size = Pt(size)
    if right:
        paragraph.alignment = WD_ALIGN_PARAGRAPH.RIGHT


NOTICE_REVENUE_BUDGET = 40.0   # points of text width in the 1.5 cm "Tổng doanh thu" column once its margins are zero


def _fit_revenue(cell, text: str, budget: float = NOTICE_REVENUE_BUDGET) -> float:
    """Zero the side margins of a narrow amount cell and return the font size at which `text` fits on one line.

    A digit is about half an em wide and a dot a quarter, so the text is `0.5 * digits + 0.25 * dots` em long."""
    from docx.oxml import OxmlElement
    from docx.oxml.ns import qn
    tc_pr = cell._tc.get_or_add_tcPr()
    for old in tc_pr.findall(qn("w:tcMar")):
        tc_pr.remove(old)
    margins = OxmlElement("w:tcMar")
    for side in ("left", "right"):
        edge = OxmlElement(f"w:{side}")
        edge.set(qn("w:w"), "0")
        edge.set(qn("w:type"), "dxa")
        margins.append(edge)
    tc_pr.append(margins)
    ems = 0.5 * sum(ch.isdigit() for ch in text) + 0.25 * sum(ch in ".," for ch in text)
    return min(NUMBER_SIZE, int(budget / max(ems, 1) * 2) / 2)


def _fill_dots(paragraph, value: str) -> None:
    """Replace the last dotted line of a paragraph with the value (the form leaves dots to write on). The dots can be
    spread over several runs, so the match is made on the joined text and each run keeps its own part."""
    runs = paragraph.runs
    matches = list(_DOTS.finditer("".join(run.text for run in runs)))
    if not matches:
        return
    found, position = matches[-1], 0
    for run in runs:
        start, end = position, position + len(run.text)
        position = end
        if end <= found.start() or start >= found.end():
            continue
        before = run.text[:max(found.start() - start, 0)]
        after = run.text[min(found.end() - start, len(run.text)):]
        text = value if start <= found.start() < end else ""
        if text and before and not before[-1].isspace():   # "trừ…. đồng" has no space before the dots
            text = " " + text
        run.text = before + text + after


def _tick(paragraph) -> None:
    for run in paragraph.runs:
        if BLANK_BOX in run.text:
            run.text = run.text.replace(BLANK_BOX, CHECKED, 1)
            return


def _find_paragraph(document, prefix: str):
    return next(p for p in document.paragraphs if p.text.strip().startswith(prefix))


def _find_table(document, marker: str):
    return next(t for t in document.tables if marker in t.rows[0]._tr.xml)


def _industry_figures(declaration: dict[str, Any], percent: bool) -> dict[str, dict[str, int | None]]:
    """Per industry code: revenue of the quarter, VAT, PIT revenue, deduction used and PIT of the quarter."""
    quarters = declaration["result"]["quarters"]
    previous = {line["industry_code"]: line for line in (quarters[-2]["lines"] if len(quarters) > 1 else [])
                if not line["is_vat_reduced_20"]}
    out: dict[str, dict[str, int | None]] = {}
    for line in declaration["lines"]:
        if line["line_kind"] != "INDUSTRY":
            continue
        item = out.setdefault(line["industry_code"], {"revenue": 0, "vat": 0, "pit": 0, "taxable": 0})
        item["revenue"] += line["revenue_period"]
        item["vat"] = None if item["vat"] is None or line["vat_period"] is None else item["vat"] + line["vat_period"]
        if not percent or line["pit_taxable_revenue"] is None:
            item["pit"] = item["taxable"] = None
        elif item["pit"] is not None and not line["is_vat_reduced_20"]:   # the reduced row carries no PIT figures
            old = previous.get(line["industry_code"]) or {}
            item["taxable"] += line["pit_taxable_revenue"] - (old.get("pit_taxable_revenue") or 0)
            item["pit"] += line["pit_period"] or 0
    return out


def unused_deduction(declaration: dict[str, Any], limit: int | None) -> int | None:
    """Part of the 1 billion deduction still unused after this quarter; None when it cannot be told."""
    if limit is None or declaration["pit_method"] != PitMethod.REVENUE_PERCENT:
        return None
    lines = [line for line in declaration["lines"] if line["line_kind"] == "INDUSTRY"]
    if any(line["pit_taxable_revenue"] is None for line in lines):
        return None
    used = sum(line["revenue_cum"] - line["pit_taxable_revenue"] for line in lines)
    return max(0, limit - used)


def quarter_end(year: int, quarter: int) -> date:
    month = quarter * 3
    return date(year, month, calendar.monthrange(year, month)[1])


def _fill_table_a(table, declaration: dict[str, Any], percent: bool) -> None:
    figures = _industry_figures(declaration, percent)
    rows = table.rows
    sums = {"revenue": 0, "vat": 0, "pit": 0, "taxable": 0}
    for code, item in figures.items():
        row = rows[INDUSTRY_ROW.get(code, INDUSTRY_ROW["OTHER"])]
        deducted = None if item["taxable"] is None else item["revenue"] - item["taxable"]
        values = {COL_REVENUE: item["revenue"], COL_NOT_VAT: 0, COL_ZERO_RATE: 0, COL_VAT: item["vat"],
                  COL_PIT_REVENUE: item["revenue"] if item["pit"] is not None else None,
                  COL_DEDUCTED: deducted, COL_PIT: item["pit"]}
        like = row.cells[1].paragraphs[0].runs[0]
        for column, value in values.items():
            _set_cell(row.cells[column], _amount(value), right=True, like=like, size=NUMBER_SIZE)
        for key in sums:
            sums[key] = None if sums[key] is None or item[key] is None else sums[key] + item[key]
    deducted_sum = None if sums["taxable"] is None else sums["revenue"] - sums["taxable"]
    total = {COL_REVENUE: sums["revenue"], COL_NOT_VAT: 0, COL_ZERO_RATE: 0, COL_VAT: sums["vat"],
             COL_PIT_REVENUE: sums["revenue"] if sums["pit"] is not None else None, COL_DEDUCTED: deducted_sum,
             COL_PIT: sums["pit"] if percent else declaration["pit_payable"] + declaration["pit_reduction_amount"]}
    exempt = {COL_VAT: 0, COL_PIT: declaration["pit_reduction_amount"]}
    payable = {COL_VAT: declaration["vat_payable"], COL_PIT: declaration["pit_payable"]}
    for index, values in ((ROW_TOTAL, total), (ROW_EXEMPT, exempt), (ROW_PAYABLE, payable)):
        like = rows[index].cells[1].paragraphs[0].runs[0]
        for column, value in values.items():
            _set_cell(rows[index].cells[column], _amount(value), bold=True, right=True, like=like, size=NUMBER_SIZE)
    for index in sorted(PLACEHOLDER_ROWS, reverse=True):
        table._tbl.remove(rows[index]._tr)


def _fill_table_d(table, declaration: dict[str, Any], location_code: str | None = None) -> None:
    """Section D: one line per tax to pay. [38] carries the business location code of the tax profile when the
    household has entered one (left empty otherwise: no text makes the code mandatory); the columns of the state budget
    codes (chapter, sub-item, area, collecting and tax office) stay empty, PosTax has no such codes."""
    rows = table.rows
    payments = [(name, amount) for name, amount in (("Thuế giá trị gia tăng", declaration["vat_payable"]),
                                                    ("Thuế thu nhập cá nhân", declaration["pit_payable"])) if amount > 0]
    # Only amounts to pay are listed: a negative quarter (returns after tax was paid) is not a payment, so it shows no
    # line and the total [47] is 0; the negative figure stays in section A as the basis for a refund or offset.
    due = _day(date.fromisoformat(str(declaration["due_date"])))
    like = rows[4].cells[0].paragraphs[0].runs[0]   # the bold "Tổng cộng" run: font of the table, weight reset by _set_cell
    for number, (name, amount) in enumerate(payments, start=1):
        row = rows[1 + number]                       # rows 2 and 3 of the template are the free rows
        cells = [(0, str(number)), (2, name), (3, money_text(amount)), (9, due)]
        if location_code:
            cells.append((1, location_code))
        for column, text in cells:
            _set_cell(row.cells[column], text, right=column == 3, like=like, size=NUMBER_SIZE)
    total_cell = rows[4].cells[3]
    for run in total_cell.paragraphs[0].runs:
        run.text = f"[47] {money_text(sum(amount for _, amount in payments))}"
    if len(payments) < 2:                            # drop the second free row; the first stays as the empty line
        table._tbl.remove(rows[3]._tr)


# Sample lines the state forms print in sections B to E ("Hàng hóa, dịch vụ A", "Tài nguyên C..", dotted lines and the
# "[23.1]" hints). They are blanked so a printed form has no placeholder text; headings, codes and totals stay.
_SAMPLE_CELL = re.compile(
    r"^(Hàng hóa, dịch vụ [AB]|Tài nguyên [CD]\.*|Hàng hóa [EG]\.*|Khoáng sản [A-Z]\.*|[.…]+|\[\d+\.\d+\])$")
_SAMPLE_TABLES = ("Hàng hóa, dịch vụ chịu thuế", "Tài nguyên, hàng hóa, sản phẩm")


def _blank_sample_cells(document) -> None:
    """Sections B and C (and the notice's D) stay in the form as the state publishes it, with the samples emptied."""
    for table in document.tables:
        if not any(marker in table.rows[0]._tr.xml for marker in _SAMPLE_TABLES):
            continue
        for row in table.rows[2:]:                    # rows 0 and 1 are the column titles and their numbering
            for cell in row.cells:                    # a merged cell is met more than once; blanking it twice is harmless
                if _SAMPLE_CELL.match(cell.text.strip()):
                    _blank_cell(cell)


def _add_draft_label(document, title_prefix: str = "TỜ KHAI THUẾ ĐỐI VỚI HỘ KINH DOANH") -> None:
    title = _find_paragraph(document, title_prefix)
    from docx.shared import Pt, RGBColor
    from docx.text.paragraph import Paragraph
    label = copy.deepcopy(title._p)
    title._p.addprevious(label)
    paragraph = Paragraph(label, title._parent)
    for run in paragraph.runs[1:]:
        run.text = ""
    paragraph.runs[0].text = DRAFT_LABEL
    paragraph.runs[0].font.color.rgb = RGBColor(0xC0, 0x00, 0x00)
    paragraph.runs[0].font.size = Pt(12)


def _make_landscape(document) -> None:
    """A4 landscape with narrow side margins: seven money columns do not fit in the 16.5 cm of the portrait page."""
    from docx.enum.section import WD_ORIENT
    from docx.shared import Cm
    section = document.sections[0]
    section.orientation = WD_ORIENT.LANDSCAPE
    section.page_width, section.page_height = section.page_height, section.page_width
    section.left_margin = section.right_margin = Cm(1.5)


def _keep_table_head(document, table, heading: str, rows: int) -> None:
    """Keep a section heading, its unit line and the header rows of its table on the page of the first data row."""
    heading_paragraph = _find_paragraph(document, heading)
    heading_paragraph.paragraph_format.keep_with_next = True
    unit_line = heading_paragraph._p.getnext()          # "Đơn vị tiền: Đồng Việt Nam"
    if unit_line is not None and unit_line.tag.endswith("}p"):
        from docx.text.paragraph import Paragraph
        Paragraph(unit_line, heading_paragraph._parent).paragraph_format.keep_with_next = True
    for row in list(table.rows)[:rows]:
        for cell in row.cells:
            for paragraph in cell.paragraphs:
                paragraph.paragraph_format.keep_with_next = True


def declaration_form(
    declaration: dict[str, Any], store: StoreHeader, deduction_limit: int | None, refund_requested: bool = False,
    overpaid: tuple[int, int] = (0, 0), overpaid_action: OverpaidAction | None = None,
    paid: tuple[int, int] | None = None,
) -> bytes:
    """Bytes of the .docx of a QUARTER declaration (form 01/CNKD) or an ANNUAL_NOTICE (form 01/TKN-CNKD).

    The last three only matter for the annual notice: `refund_requested` ticks the "đề nghị hoàn thuế" box, and
    `overpaid` (VAT, PIT surplus) is written in section E under [49] (refund) or [50] (offset) as `overpaid_action` says."""
    if declaration["period_type"] == PeriodType.ANNUAL_NOTICE:
        return _notice_form(declaration, store, refund_requested, overpaid, overpaid_action, paid)
    if declaration["period_type"] != PeriodType.QUARTER:
        raise validation_error("format", UNSUPPORTED)
    from docx import Document
    document = Document(str(TEMPLATE))
    percent = declaration["pit_method"] == PitMethod.REVENUE_PERCENT

    _tick(_find_paragraph(document, "□ Hộ kinh doanh, cá nhân kinh doanh thuộc đối tượng nộp thuế TNCN trên "
                                    + ("doanh thu" if percent else "thu nhập")))
    header = document.tables[1]
    quarter_cell = header.rows[0].cells[1]
    _set_quarter(quarter_cell, declaration["period_no"], declaration["tax_year"])
    first, amended = header.rows[1].cells
    if declaration["amendment_no"] == 0:
        _tick(first.paragraphs[0])
    else:
        _fill_dots(amended.paragraphs[0], str(declaration["amendment_no"]))
        _tick(amended.paragraphs[0])
    _fill_dots(_find_paragraph(document, "[04]"), store.name)
    _fill_dots(_find_paragraph(document, "[05]"), store.tax_code or "")

    table_a = _find_table(document, "Nhóm ngành nghề")
    _fill_table_a(table_a, declaration, percent)
    _keep_table_head(document, table_a, "A. KÊ KHAI THUẾ GTGT", 5)
    _make_landscape(document)
    table_d = _find_table(document, "Nội dung các khoản nộp NSNN")
    _fill_table_d(table_d, declaration, store.location_code)
    _keep_table_head(document, table_d, "D. HỖ TRỢ TỰ ĐỘNG", 3)
    _blank_sample_cells(document)

    remaining = unused_deduction(declaration, deduction_limit)
    closing = _find_paragraph(document, "Bạn còn được tiếp tục trừ")
    if remaining is None:
        closing._p.getparent().remove(closing._p)
    else:
        _fill_dots(closing, money_text(remaining))
    if declaration["status"] == DeclarationStatus.DRAFT:
        _add_draft_label(document)
    buffer = io.BytesIO()
    document.save(buffer)
    return buffer.getvalue()


def _fill_tab(paragraph, value: str) -> None:
    """Write `value` in place of the last run of a line that ends with a dotted tab leader (the form leaves it to write on)."""
    paragraph.runs[-1].text = value


def _blank_cell(cell) -> None:
    for paragraph in cell.paragraphs:
        for run in paragraph.runs:
            run.text = ""


def _notice_groups(declaration: dict[str, Any]) -> list[tuple[int, int]]:
    """(group number of the notes, revenue of the year) per industry group, ordered by group number."""
    revenue: dict[int, int] = {}
    for line in declaration["lines"]:
        if line["line_kind"] == "INDUSTRY":
            group = NOTICE_GROUP.get(line["industry_code"], NOTICE_GROUP["OTHER"])
            revenue[group] = revenue.get(group, 0) + line["revenue_cum"]
    return sorted(revenue.items())


def _fill_notice_table(table, groups: list[tuple[int, int]], overpaid: tuple[int, int] = (0, 0),
                       owed: tuple[int, int] = (0, 0), paid: tuple[int, int] | None = None) -> None:
    """Row [08] with one line per industry group ("mỗi ngành nghề trên 01 dòng") and the total [13.1]; the tax columns
    stay empty, except the total row when `overpaid` (VAT, PIT) is set: the tax of the submitted quarters is the amount
    paid, (9) and (10), and, since this notice owes no tax, the same amount is the surplus, (15) and (16) (the form has no
    rule joining section A to section E; the owed columns (5) and (8) stay empty as the notes of the form ask).
    Rows are cloned before filling so each clone keeps the font of its own cells."""
    from docx.table import _Row
    head_office, total = table.rows[NOTICE_ROW_HEAD_OFFICE], table.rows[NOTICE_ROW_TOTAL]
    rows = [head_office]
    for _ in groups[1:]:
        clone = copy.deepcopy(rows[-1]._tr)
        rows[-1]._tr.addnext(clone)
        row = _Row(clone, table)
        for cell in row.cells[:3]:                  # STT, label and code belong to the first line only
            _blank_cell(cell)
        rows.append(row)
    for row, (group, revenue) in zip(rows, groups):
        like = row.cells[1].paragraphs[0].runs[0]
        _set_cell(row.cells[NOTICE_COL_GROUP], str(group), like=like, size=NUMBER_SIZE)
        text = _amount(revenue)
        _set_cell(row.cells[NOTICE_COL_REVENUE], text, right=True, like=like,
                  size=_fit_revenue(row.cells[NOTICE_COL_REVENUE], text))
    like = total.cells[1].paragraphs[0].runs[0]
    text = _amount(sum(revenue for _, revenue in groups))
    _set_cell(total.cells[NOTICE_COL_REVENUE], text, bold=True, right=True, like=like,
              size=_fit_revenue(total.cells[NOTICE_COL_REVENUE], text))
    for cell in total.cells[NOTICE_COL_REVENUE + 1:]:    # [13.2] .. [13.15] are hints for cells this notice leaves empty
        _set_cell(cell, "", like=like, size=NUMBER_SIZE)
    cells = [(total.cells[column], _amount(value)) for column, value in zip(NOTICE_COL_OWED, owed) if value > 0]
    if sum(overpaid) > 0:
        # Paid is what the submitted quarters paid; for a year within the threshold that is all surplus.
        paid = paid if paid is not None else overpaid
        cells += [(total.cells[column], _amount(value)) for column, value in zip(NOTICE_COL_PAID, paid)]
        cells += [(total.cells[column], _amount(value)) for column, value in zip(NOTICE_COL_SURPLUS, overpaid)]
    if cells:
        # The columns have different widths (the last one is 1 cm): one font size for all, the smallest that fits (15% spare: Word measures wider than the estimate).
        size = min(_fit_revenue(cell, text, NOTICE_REVENUE_BUDGET * 0.85 * cell.width / total.cells[NOTICE_COL_REVENUE].width)
                   for cell, text in cells)
        for cell, text in cells:
            _set_cell(cell, text, bold=True, right=True, like=like, size=size)


REFUND_BOX = "□ Hộ kinh doanh, cá nhân kinh doanh nộp thuế TNCN theo phương pháp thuế suất nhân với doanh thu tính thuế đề nghị"


def _fill_overpaid(document, overpaid: tuple[int, int], action: OverpaidAction) -> None:
    """Section E of 01/TKN-CNKD: the surplus goes under [49.x] for a refund or [50.x] for an offset against what falls due
    later. All PosTax tax is business income, so the PIT goes on [x.2]; the rental line [x.3], the other block and the
    refund account [51] stay for the household."""
    vat, pit = overpaid
    prefix = "[49" if action == OverpaidAction.REFUND else "[50"
    for suffix, value in ((".1]", vat), (".2]", pit), (".4]", vat + pit)):
        _fill_tab(_find_paragraph(document, prefix + suffix), money_text(value))


def _notice_form(
    declaration: dict[str, Any], store: StoreHeader, refund_requested: bool = False,
    overpaid: tuple[int, int] = (0, 0), overpaid_action: OverpaidAction | None = None,
    paid: tuple[int, int] | None = None,
) -> bytes:
    from docx import Document
    document = Document(str(NOTICE_TEMPLATE))

    owed = (declaration.get("vat_payable") or 0, declaration.get("pit_payable") or 0)
    if sum(owed) == 0:      # a year that owes tax is above the threshold: the "01 tỷ đồng trở xuống" box stays empty
        box = "kinh doanh mới ra kinh doanh có doanh thu" if declaration.get("new_business") else "kinh doanh có doanh thu"
        _tick(_find_paragraph(document, f"□ Hộ kinh doanh, cá nhân {box} năm từ 01 tỷ đồng trở xuống"))
    if refund_requested:
        _tick(_find_paragraph(document, REFUND_BOX))
    header = document.tables[0]
    half = declaration.get("half_year")
    if half is None:
        period = next(p for p in header.rows[0].cells[1].paragraphs if p.text.strip().startswith("[01a]"))
        period.runs[0].text = f"[01a] Năm {declaration['tax_year']}"
    else:       # a household that started business in the year notifies each half on its own: [01b] first, [01c] last
        code, label = ("[01b]", "6 tháng đầu năm") if half == 1 else ("[01c]", "6 tháng cuối năm")
        period = next(p for p in header.rows[0].cells[1].paragraphs if p.text.strip().startswith(code))
        period.runs[0].text = f"{code} {label} {declaration['tax_year']}"
    for run in period.runs[1:]:
        run.text = ""
    first, amended = header.rows[1].cells
    if declaration["amendment_no"] == 0:
        _tick(first.paragraphs[0])
    else:
        _fill_dots(amended.paragraphs[0], str(declaration["amendment_no"]))
    _fill_tab(_find_paragraph(document, "[04]"), store.name)
    _fill_tab(_find_paragraph(document, "[05]"), store.tax_code or "")

    if overpaid_action is not None and sum(overpaid) > 0:
        _fill_overpaid(document, overpaid, overpaid_action)

    table_a = _find_table(document, "Nhóm ngành nghề")
    surplus = overpaid if overpaid_action is not None else (0, 0)
    _fill_notice_table(table_a, _notice_groups(declaration), surplus, owed, paid)
    _keep_table_head(document, table_a, "A. XÁC ĐỊNH NGHĨA VỤ THUẾ GTGT, TNCN", 3)
    _blank_sample_cells(document)
    if declaration["status"] == DeclarationStatus.DRAFT:
        _add_draft_label(document, "THÔNG BÁO DOANH THU/TỜ KHAI THUẾ NĂM")
    buffer = io.BytesIO()
    document.save(buffer)
    return buffer.getvalue()


def _set_quarter(cell, quarter: int, year: int) -> None:
    """[01b] line of the period cell: the quarter and the year; [01a] and [01c] stay blank."""
    paragraph = next(p for p in cell.paragraphs if p.text.strip().startswith("[01b]"))
    paragraph.runs[0].text = f"[01b] Quý {quarter} năm {year}"
    for run in paragraph.runs[1:]:
        run.text = ""


REDUCTION_SIZE = 11   # points; the narrow columns of the form hold a few words per line


def pit_reduction_form(declaration: dict[str, Any], store: StoreHeader) -> bytes:
    """Bytes of the .docx of Mẫu số 01 (Nghị định 398/2026/NĐ-CP, Phụ lục): the 30% PIT reduction that goes with the
    quarterly declaration. One row for the head office; [11] is the PIT of the quarter before the reduction, [12] the
    amount removed by it and [13], [14] their totals. Only the quarters that have a reduction can be exported."""
    if declaration["period_type"] != PeriodType.QUARTER or declaration["pit_reduction_amount"] <= 0:
        raise validation_error("format", NO_PIT_REDUCTION)
    from docx import Document
    document = Document(str(REDUCTION_TEMPLATE))
    reduction = declaration["pit_reduction_amount"]
    before = declaration["pit_payable"] + reduction

    period = _find_paragraph(document, "(Kèm theo Tờ khai thuế TNCN")
    period.runs[1].text = f"\nKỳ tính thuế: Quý {declaration['period_no']} năm {declaration['tax_year']})"
    _fill_tab(_find_paragraph(document, "[01]"), " " + store.name)      # the dotted leader of the form is replaced
    _fill_tab(_find_paragraph(document, "[02]"), " " + (store.tax_code or ""))

    table = document.tables[0]
    data_row, filler_row, total_row = table.rows[3], table.rows[4], table.rows[5]
    like = data_row.cells[0].paragraphs[0].runs[0]
    texts = (store.location_code or "", store.name, REDUCTION_ACTIVITY, REDUCTION_INDUSTRY)
    for cell, text in zip(data_row.cells[1:5], texts):
        _set_cell(cell, text, like=like, size=REDUCTION_SIZE)
    for cell, value in zip(data_row.cells[5:7], (before, reduction)):
        _set_cell(cell, _amount(value), right=True, like=like, size=REDUCTION_SIZE)
    filler_row._tr.getparent().remove(filler_row._tr)                    # the "…" row of the form
    for cell, value in zip(total_row.cells[5:7], (before, reduction)):
        _set_cell(cell, _amount(value), bold=True, right=True, like=like, size=REDUCTION_SIZE)

    if declaration["status"] == DeclarationStatus.DRAFT:
        _add_draft_label(document, "GIẢM THUẾ THU NHẬP CÁ NHÂN")
    buffer = io.BytesIO()
    document.save(buffer)
    return buffer.getvalue()


__all__ = ["declaration_form", "pit_reduction_form", "quarter_end", "unused_deduction"]
