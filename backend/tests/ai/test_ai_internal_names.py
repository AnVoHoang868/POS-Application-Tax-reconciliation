"""M13: an answer never shows the evidence's field names or codes ("[giá trị revenue_group là `UP_TO_EXEMPT`]").

Two layers: the data tools send Vietnamese meanings instead of codes, and the answer step drops any aside that still
names a field or a code.
"""
import re

import pytest

from app.db.enum import (
    BankDataSource, DeclarationStatus, EinvoiceRegistrationStatus, ProcessingStatus, ReconciliationResult,
)
from app.modules.ai.data_tools import CODE_LABELS, INTERNAL_CODES
from app.modules.ai.graph import strip_internal_names
from app.modules.tax.einvoice.codes import MissingReason, SetupStatus
from app.modules.tax.engine.codes import PitMethod
from app.modules.tax.service.codes import EinvoiceObligation, RevenueGroup, ScopeReason, ScopeStatus

TAX = {"revenue_group": "chưa vượt ngưỡng miễn thuế", "current_quarter": {"is_running": True}}
CHUNK = {"n": 1, "doc_number": "68/2026/NĐ-CP", "text": "Điều 8. Nguyên tắc khai thuế"}


@pytest.mark.parametrize("field, codes", [
    ("revenue_group", RevenueGroup), ("pit_method", PitMethod), ("scope_status", ScopeStatus),
    ("scope_reason", ScopeReason), ("einvoice_status", EinvoiceObligation), ("declaration_status", DeclarationStatus),
    ("registration_status", EinvoiceRegistrationStatus), ("setup_status", SetupStatus),
    ("missing_reason", MissingReason), ("result", ReconciliationResult), ("processing_status", ProcessingStatus),
    ("data_source", BankDataSource),
])
def test_every_code_a_tool_sends_has_a_meaning(field, codes):
    """A new enum member without a label would reach the model as a bare code."""
    assert set(codes) <= set(CODE_LABELS[field]), field
    assert not any(set(re.findall(r"\w+", label)) & INTERNAL_CODES for label in CODE_LABELS[field].values())


def test_an_aside_naming_a_field_or_code_is_dropped():
    answer = ("Cửa hàng thuộc nhóm chưa vượt ngưỡng miễn thuế [giá trị revenue_group là `UP_TO_EXEMPT`]. "
              "Quý này còn đang chạy (is_running = true) theo quy định [1].")
    assert strip_internal_names(answer, [TAX, CHUNK]) == (
        "Cửa hàng thuộc nhóm chưa vượt ngưỡng miễn thuế. Quý này còn đang chạy theo quy định [1].", [])


def test_ordinary_asides_and_citations_stay():
    answer = "Nộp Mẫu 01/TKN-CNKD (thông báo doanh thu năm) trước 31/01/2027 [1][2].\n(Số liệu tạm tính.)"
    assert strip_internal_names(answer, [TAX, CHUNK]) == (answer, [])


def test_a_bare_name_is_reported_not_rewritten():
    text, left = strip_internal_names("Nhóm `UP_TO_EXEMPT` của revenue_group.", [TAX])
    assert text == "Nhóm UP_TO_EXEMPT của revenue_group." and left == ["UP_TO_EXEMPT", "revenue_group"]


def test_a_stores_own_upper_case_name_is_data_not_a_code():
    answer = "Tiền đã về tài khoản (BANK_01) đủ số."
    assert strip_internal_names(answer, [TAX]) == (answer, [])


def test_a_tool_name_in_brackets_is_dropped():
    """Tool names are evidence values, not keys: the answer once ended a sentence with "[get_current_tax_preview]"."""
    answer = ("Doanh thu lũy kế là 1.216.701.000đ, thuộc nhóm đã vượt ngưỡng miễn thuế [get_current_tax_preview]. "
              "Thuế nộp thừa được bù trừ hoặc hoàn trả [3].")
    evidence = [{"tool": "get_current_tax_preview", "args": {}, "result": TAX}, CHUNK]
    assert strip_internal_names(answer, evidence) == (
        "Doanh thu lũy kế là 1.216.701.000đ, thuộc nhóm đã vượt ngưỡng miễn thuế. "
        "Thuế nộp thừa được bù trừ hoặc hoàn trả [3].", [])
