"""
Hợp đồng dùng chung của trợ lý AI mà phần thật (P2/R2/P3) sẽ cắm vào: kỳ báo cáo, lược đồ tham số,
whitelist công cụ, ẩn danh trước khi gửi mô hình.
"""
from datetime import date

import pytest
from pydantic import ValidationError

from app.modules.ai import pii
from app.modules.ai.fakes import FAKE_TOOL_RUNNERS
from app.modules.ai.llm import to_messages
from app.modules.ai.tools import TOOL_NAMES, PeriodParams, ToolRegistry, TopProductsParams, period_label, resolve_period


@pytest.mark.parametrize("period, month, today, expected", [
    ("today", None, date(2026, 10, 28), (date(2026, 10, 28), date(2026, 10, 28))),
    ("yesterday", None, date(2026, 1, 1), (date(2025, 12, 31), date(2025, 12, 31))),
    ("this_week", None, date(2026, 10, 28), (date(2026, 10, 26), date(2026, 11, 1))),   # thứ Tư → tuần từ thứ Hai
    ("last_week", None, date(2026, 10, 26), (date(2026, 10, 19), date(2026, 10, 25))),
    ("this_month", None, date(2028, 2, 10), (date(2028, 2, 1), date(2028, 2, 29))),      # năm nhuận
    ("last_month", None, date(2026, 1, 15), (date(2025, 12, 1), date(2025, 12, 31))),
    ("this_year", None, date(2026, 10, 28), (date(2026, 1, 1), date(2026, 12, 31))),
    ("last_year", None, date(2026, 10, 28), (date(2025, 1, 1), date(2025, 12, 31))),
    ("month", "2025-12", date(2026, 10, 28), (date(2025, 12, 1), date(2025, 12, 31))),
])
def test_resolve_period(period, month, today, expected):
    assert resolve_period(PeriodParams(period=period, month=month), today) == expected


def test_period_label():
    assert period_label(PeriodParams(period="month", month="2025-01")) == "tháng 1/2025"
    assert period_label(PeriodParams(period="last_month")) == "tháng trước"


@pytest.mark.parametrize("args", [
    {"period": "month"},
    {"period": "today", "month": "2026-10"},
    {"period": "month", "month": "2026-13"},
    {"period": "next_year"},
    {"period": "today", "store_id": "00000000-0000-0000-0000-000000000000"},
])
def test_period_params_reject_bad_input(args):
    with pytest.raises(ValidationError):
        PeriodParams.model_validate(args)


def test_top_products_limit_bounds():
    assert TopProductsParams(period="today").limit == 5
    with pytest.raises(ValidationError):
        TopProductsParams(period="today", limit=11)


def test_registry_must_cover_exactly_the_tool_specs():
    assert ToolRegistry(FAKE_TOOL_RUNNERS).get("get_supplier_debt") is not None
    assert len(TOOL_NAMES) == 8 and "get_expiring_warranties" not in TOOL_NAMES  # bảo hành hoãn sau V1
    missing = {k: v for k, v in FAKE_TOOL_RUNNERS.items() if k != "get_supplier_debt"}
    with pytest.raises(ValueError):
        ToolRegistry(missing)
    with pytest.raises(ValueError):
        ToolRegistry({**FAKE_TOOL_RUNNERS, "run_sql": FAKE_TOOL_RUNNERS["get_supplier_debt"]})


@pytest.mark.parametrize("text, expected", [
    ("Gọi 0912345678 nhé", "Gọi [sđt] nhé"),
    ("sđt +84 912 345 678", "sđt [sđt]"),
    ("số 0912.345.678", "số [sđt]"),
    ("mail an.vo+shop@gmail.com", "mail [email]"),
    ("STK 19036612345018 Techcombank", "STK [số] Techcombank"),
    ("Ngưỡng 1000000000đ một năm", "Ngưỡng 1000000000đ một năm"),
    ("Doanh thu 3.450.000đ tháng 10/2026", "Doanh thu 3.450.000đ tháng 10/2026"),
    ("Điều 5 Thông tư 40/2021/TT-BTC", "Điều 5 Thông tư 40/2021/TT-BTC"),
])
def test_mask_text(text, expected):
    assert pii.mask_text(text) == expected


def test_filter_evidence_drops_unknown_keys_and_masks_strings():
    evidence = [{"tool": "get_top_products", "args": {"period": "today"}, "result": {
        "items": [{"product_name": "Nước suối (gọi 0912345678)", "quantity": 3, "customer_name": "Nguyễn Văn A"}],
        "bank_account_number": "19036612345018",
    }}]
    assert pii.filter_evidence(evidence) == [{"tool": "get_top_products", "args": {"period": "today"}, "result": {
        "items": [{"product_name": "Nước suối (gọi [sđt])", "quantity": 3}],
    }}]


def test_to_messages_alternates_and_starts_with_user():
    history = [{"role": "assistant", "content": "Chào"}, {"role": "user", "content": "A"},
               {"role": "user", "content": "B"}, {"role": "assistant", "content": "C"}]
    assert to_messages(history, "D") == [
        {"role": "user", "content": "A\n\nB"}, {"role": "assistant", "content": "C"}, {"role": "user", "content": "D"},
    ]
