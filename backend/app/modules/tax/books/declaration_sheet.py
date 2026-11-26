"""Excel reconciliation sheet of a stored declaration (S7, spec 5.3 `GET /tax/declarations/{id}/export`).

Pure function of the declaration view (`get_declaration`) and the store header: no query, no clock. Figures are
the ones already stored in `result_json`; nothing is recomputed. The sheet is a reconciliation aid, NOT a filing form,
and says so; a DRAFT is marked as a draft. Warnings print a Vietnamese label followed by the raw code.
"""
from __future__ import annotations

from decimal import Decimal
from typing import Any

from app.db.enum import DeclarationStatus, PitExpenseGroup
from app.modules.tax.books.common import industry_label, percent_text
from app.modules.tax.books.warning_labels import WARNING_LABELS
from app.modules.tax.books.xlsx import SheetSpec
from app.modules.tax.collector.books_types import StoreHeader
from app.modules.tax.engine.codes import PeriodType

NOT_A_FORM = "Bảng đối chiếu, không phải mẫu nộp thuế"
DRAFT_LABEL = "BẢN NHÁP - chưa chốt, số liệu còn có thể thay đổi"
_MONEY = "#,##0"
GROUP_CODES = {
    PitExpenseGroup.A: "[10a]", PitExpenseGroup.B: "[10b]", PitExpenseGroup.C: "[10c]", PitExpenseGroup.D: "[10d]",
    PitExpenseGroup.DD: "[10đ]", PitExpenseGroup.E: "[10e]",
}
STATUS_TEXT = {
    DeclarationStatus.DRAFT: "Bản nháp", DeclarationStatus.FINALIZED: "Đã chốt", DeclarationStatus.SUBMITTED: "Đã nộp",
}
_SETTLEMENT_LINES = (
    ("[09]", "Doanh thu bán hàng hóa, dịch vụ", "l09", ""),
    ("[10]", "Các khoản chi được trừ", "l10", ""),
    ("[11]", "Thu nhập tính thuế", "l11", "[09] - [10]"),
    ("[12]", "Thuế suất", "l12", ""),
    ("[13]", "Số thuế TNCN phát sinh", "l13", "Bằng 0 khi chi phí lớn hơn doanh thu"),
    ("[13a]", "Giảm thuế TNCN 30%", "l13a", "Chỉ tiêu nội bộ, mẫu chính thức không có dòng này"),
    ("[14]", "Số thuế đã khấu trừ", "l14", ""),
    ("[15]", "Số thuế đã tạm nộp trong năm", "l15", "Chưa nhập thì để trống"),
    ("[16]", "Số thuế được giảm do thiên tai, dịch bệnh", "l16", ""),
    ("[17]", "Tổng số thuế còn phải nộp", "l17", ""),
    ("[18]", "Số thuế được miễn (từ 50.000 đồng trở xuống)", "l18", ""),
    ("[19]", "Số thuế còn phải nộp sau miễn", "l19", ""),
    ("[20]", "Số thuế nộp thừa", "l20", ""),
)
_LINE_FIELDS = (("revenue_cum", "Doanh thu lũy kế"), ("revenue_period", "Doanh thu trong quý"),
                ("vat_cum", "Thuế GTGT lũy kế"), ("vat_period", "Thuế GTGT trong quý"),
                ("pit_cum", "Thuế TNCN lũy kế"), ("pit_period", "Thuế TNCN trong quý"))
_QUARTER_FIELDS = _LINE_FIELDS + (
    ("pit_after_reduction_cum", "Thuế TNCN lũy kế sau giảm"),
    ("pit_after_reduction_period", "Thuế TNCN trong quý sau giảm"),
)
_BOLD_SETTLEMENT = ("[09]", "[10]", "[17]")


def _warning_text(warning: dict[str, Any]) -> str:
    code = str(warning["code"])
    quarter = f" quý {warning['quarter']}" if warning.get("quarter") else ""
    params = ", ".join(f"{key}={value}" for key, value in sorted(warning.get("params", {}).items()))
    label = WARNING_LABELS.get(code, "Cảnh báo")
    return f"Cảnh báo: {label} [{code}] ({warning['severity']}){quarter}" + (f": {params}" if params else "")


def _quarter_rows(declaration: dict[str, Any]) -> list[tuple[list[Any], bool]]:
    rows: list[tuple[list[Any], bool]] = []
    for quarter in declaration["result"]["quarters"]:
        rows.append(([f"Q{quarter['quarter']}", "Quý " + str(quarter["quarter"]), None, ""], True))
        rows += [([f"Q{quarter['quarter']}.{key}", label, quarter.get(key), ""], False) for key, label in _QUARTER_FIELDS]
    return rows


def _line_rows(declaration: dict[str, Any]) -> list[tuple[list[Any], bool]]:
    rows: list[tuple[list[Any], bool]] = []
    for line in declaration["lines"]:
        if line["line_kind"] != "INDUSTRY":
            continue
        name = industry_label(line["industry_code"]) + (" (giảm VAT 20%)" if line["is_vat_reduced_20"] else "")
        rows.append(([line["industry_code"], f"Ngành: {name}", None, ""], True))
        rows += [([f"{line['industry_code']}.{key}", label, line.get(key), ""], False) for key, label in _LINE_FIELDS]
    return rows


def _settlement_rows(declaration: dict[str, Any]) -> list[tuple[list[Any], bool]]:
    settlement = declaration["result"]["settlement"] or {}
    rows: list[tuple[list[Any], bool]] = []
    for code, label, key, note in _SETTLEMENT_LINES:
        value = settlement.get(key)
        if key == "l12" and value is not None:
            value = percent_text(Decimal(value))
        rows.append(([code, label, value, note], code in _BOLD_SETTLEMENT))
        if key == "l10":
            rows += [([GROUP_CODES[PitExpenseGroup(group)], f"Chi phí nhóm {group}", amount, ""], False)
                     for group, amount in (settlement.get("l10_groups") or {}).items()]
    return rows


def declaration_sheet(declaration: dict[str, Any], store: StoreHeader) -> SheetSpec:
    status = declaration["status"]
    period = ("Quý " + str(declaration["period_no"]) if declaration["period_type"] == PeriodType.QUARTER
              else "Năm")
    header = [f"Bảng đối chiếu tờ khai {declaration['form_code']}", NOT_A_FORM,
              f"Hộ kinh doanh: {store.name}", f"Mã số thuế: {store.tax_code or ''}",
              f"Kỳ: {period} {declaration['tax_year']}",
              f"Trạng thái: {STATUS_TEXT.get(status, status)} (bổ sung lần {declaration['amendment_no']})",
              f"inputs_hash: {declaration['inputs_hash']}", f"engine_version: {declaration['engine_version']}",
              f"Bộ luật: {declaration['rule_set_code']}", f"Hạn nộp: {declaration['due_date']}"]
    if status == DeclarationStatus.DRAFT:
        header.insert(2, DRAFT_LABEL)
    body = (_settlement_rows(declaration) if declaration["period_type"] == PeriodType.ANNUAL_SETTLEMENT
            else _quarter_rows(declaration) + _line_rows(declaration))
    footer = [_warning_text(w) for w in declaration["warnings"]] or ["Không có cảnh báo."]
    return SheetSpec("DoiChieu", header, ["Mã chỉ tiêu", "Chỉ tiêu", "Giá trị", "Ghi chú"],
                     [None, None, _MONEY, None], body, footer)
