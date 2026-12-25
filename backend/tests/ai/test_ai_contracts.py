"""
Shared AI assistant contracts the real parts (P2/R2/P3) will plug into: reporting periods, param schemas,
tool whitelist, anonymization before sending to the model.
"""
import json
import re
from datetime import date
from pathlib import Path
from typing import get_args

import pytest
from pydantic import ValidationError

from app.core.config import Settings
from app.modules.ai import pii
from app.modules.ai.fakes import FAKE_TOOL_RUNNERS
from app.modules.ai.app_guide import APP_GUIDES, ETAX_NOTICE_GUIDE
from app.modules.ai.llm import PlanArgs, to_messages
from app.modules.ai.prompts import plan_system_prompt
from app.modules.ai.planning import parse_plan
from app.modules.ai.tools import (
    TOOL_NAMES, TOOL_SPECS, AppGuideParams, BreakdownParams, PeriodParams, ReconciliationIssuesParams, ToolRegistry,
    TopProductsParams, period_label,
    previous_range, range_label, resolve_period,
)

EVAL_DIR = Path(__file__).resolve().parents[2] / "evals" / "ai"


@pytest.mark.parametrize("period, month, today, expected", [
    ("today", None, date(2026, 10, 28), (date(2026, 10, 28), date(2026, 10, 28))),
    ("yesterday", None, date(2026, 1, 1), (date(2025, 12, 31), date(2025, 12, 31))),
    ("this_week", None, date(2026, 10, 28), (date(2026, 10, 26), date(2026, 11, 1))),   # Wednesday → week from Monday
    ("last_week", None, date(2026, 10, 26), (date(2026, 10, 19), date(2026, 10, 25))),
    ("this_month", None, date(2028, 2, 10), (date(2028, 2, 1), date(2028, 2, 29))),      # leap year
    ("last_month", None, date(2026, 1, 15), (date(2025, 12, 1), date(2025, 12, 31))),
    ("this_year", None, date(2026, 10, 28), (date(2026, 1, 1), date(2026, 12, 31))),
    ("last_year", None, date(2026, 10, 28), (date(2025, 1, 1), date(2025, 12, 31))),
    ("month", "2025-12", date(2026, 10, 28), (date(2025, 12, 1), date(2025, 12, 31))),
])
def test_resolve_period(period, month, today, expected):
    assert resolve_period(PeriodParams(period=period, month=month), today) == expected


@pytest.mark.parametrize("args, today, expected", [
    ({"period": "this_quarter"}, date(2026, 11, 12), (date(2026, 10, 1), date(2026, 12, 31))),
    ({"period": "last_quarter"}, date(2026, 2, 10), (date(2025, 10, 1), date(2025, 12, 31))),   # wraps the year
    ({"period": "quarter", "quarter": "2026-Q1"}, date(2026, 11, 12), (date(2026, 1, 1), date(2026, 3, 31))),
    ({"period": "custom", "date_from": "2026-11-07", "date_to": "2026-11-08"}, date(2026, 11, 12),
     (date(2026, 11, 7), date(2026, 11, 8))),
])
def test_resolve_quarter_and_custom_periods(args, today, expected):
    assert resolve_period(PeriodParams.model_validate(args), today) == expected


@pytest.mark.parametrize("d_from, d_to, compare_to, expected", [
    (date(2026, 11, 1), date(2026, 11, 30), "previous_period", (date(2026, 10, 1), date(2026, 10, 31))),
    (date(2026, 1, 1), date(2026, 3, 31), "previous_period", (date(2025, 10, 1), date(2025, 12, 31))),   # quarter
    (date(2026, 1, 1), date(2026, 12, 31), "previous_period", (date(2025, 1, 1), date(2025, 12, 31))),
    (date(2026, 11, 9), date(2026, 11, 15), "previous_period", (date(2026, 11, 2), date(2026, 11, 8))),  # week
    (date(2026, 11, 12), date(2026, 11, 12), "previous_period", (date(2026, 11, 11), date(2026, 11, 11))),
    (date(2026, 11, 1), date(2026, 11, 30), "same_period_last_year", (date(2025, 11, 1), date(2025, 11, 30))),
    (date(2028, 2, 1), date(2028, 2, 29), "same_period_last_year", (date(2027, 2, 1), date(2027, 2, 28))),  # leap day
])
def test_previous_range(d_from, d_to, compare_to, expected):
    assert previous_range(d_from, d_to, compare_to) == expected


def test_period_label():
    assert period_label(PeriodParams(period="month", month="2025-01")) == "tháng 1/2025"
    assert period_label(PeriodParams(period="last_month")) == "tháng trước"
    assert period_label(PeriodParams(period="quarter", quarter="2026-Q3")) == "quý 3/2026"
    assert period_label(PeriodParams(period="custom", date_from="2026-11-07", date_to="2026-11-08")) \
        == "từ 07/11/2026 đến 08/11/2026"
    assert range_label(date(2026, 10, 1), date(2026, 10, 31)) == "tháng 10/2026"
    assert range_label(date(2026, 4, 1), date(2026, 6, 30)) == "quý 2/2026"
    assert range_label(date(2025, 1, 1), date(2025, 12, 31)) == "năm 2025"
    assert range_label(date(2026, 11, 11), date(2026, 11, 11)) == "ngày 11/11/2026"


@pytest.mark.parametrize("args", [
    {"period": "month"},
    {"period": "today", "month": "2026-10"},
    {"period": "month", "month": "2026-13"},
    {"period": "next_year"},
    {"period": "quarter"},
    {"period": "quarter", "quarter": "2026-Q5"},
    {"period": "this_month", "date_from": "2026-11-01", "date_to": "2026-11-10"},   # dates only go with custom
    {"period": "custom", "date_from": "2026-11-10"},
    {"period": "custom", "date_from": "2026-11-10", "date_to": "2026-11-01"},
    {"period": "custom", "date_from": "2025-01-01", "date_to": "2026-06-30"},       # longer than a year
    {"period": "today", "store_id": "00000000-0000-0000-0000-000000000000"},
])
def test_period_params_reject_bad_input(args):
    with pytest.raises(ValidationError):
        PeriodParams.model_validate(args)


def test_top_products_limit_bounds():
    assert TopProductsParams(period="today").limit == 5
    with pytest.raises(ValidationError):
        TopProductsParams(period="today", limit=11)


@pytest.mark.parametrize("args, ok", [
    ({"period": "this_year", "group_by": "month"}, True),
    ({"period": "this_month", "group_by": "day"}, True),
    ({"period": "this_quarter", "group_by": "week"}, True),
    ({"period": "this_year", "group_by": "day"}, False),     # 366 rows would flood the prompt
    ({"period": "last_year", "group_by": "week"}, False),
    ({"period": "custom", "date_from": "2026-01-01", "date_to": "2026-03-15", "group_by": "day"}, False),
])
def test_breakdown_keeps_the_row_count_small(args, ok):
    if ok:
        BreakdownParams.model_validate(args)
    else:
        with pytest.raises(ValidationError):
            BreakdownParams.model_validate(args)


def test_plan_args_are_json_safe_for_the_audit_log():
    plan = parse_plan({"route": "data", "steps": [{"tool": "get_revenue_by_period", "args": {
        "period": "custom", "date_from": "2026-11-07", "date_to": "2026-11-08", "month": None}}]},
        ToolRegistry(FAKE_TOOL_RUNNERS), 4)
    args = plan.calls[0].args()
    assert args == {"period": "custom", "date_from": "2026-11-07", "date_to": "2026-11-08"}
    json.dumps(args)


def test_registry_must_cover_exactly_the_tool_specs():
    assert ToolRegistry(FAKE_TOOL_RUNNERS).get("get_supplier_debt") is not None
    assert len(TOOL_NAMES) == 18 and "get_expiring_warranties" not in TOOL_NAMES  # warranty deferred past V1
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
    ("Doanh thu 8450000000đ năm nay", "Doanh thu 8450000000đ năm nay"),  # starts with 84 but is an amount
    ("Doanh thu 8450000000 đồng", "Doanh thu 8450000000 đồng"),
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


def _norm(text: str) -> str:
    return " ".join(text.lower().strip(" ?.!").split())


def test_tool_specs_are_complete_and_examples_do_not_leak_into_eval():
    """Prompt examples matching eval questions inflate eval scores: the model just copies them."""
    eval_questions = {
        _norm(json.loads(line)["question"])
        for f in EVAL_DIR.glob("*.jsonl") for line in f.read_text(encoding="utf-8").splitlines() if line.strip()
    }
    assert len(eval_questions) >= 100
    for spec in TOOL_SPECS:
        assert spec.description and spec.use_when and spec.do_not_use_when and len(spec.examples) >= 2, spec.name
        for example in spec.examples:
            assert _norm(example) not in eval_questions, f"{spec.name}: ví dụ trùng câu eval: {example}"


def test_do_not_use_when_points_to_existing_tools():
    for spec in TOOL_SPECS:
        for name in re.findall(r"\b(?:get|compare)_\w+", spec.do_not_use_when):
            assert name in TOOL_NAMES and name != spec.name, f"{spec.name} trỏ tới công cụ không hợp lệ: {name}"


def test_plan_prompt_lists_every_tool_with_its_guidance():
    prompt = plan_system_prompt(TOOL_SPECS)
    for spec in TOOL_SPECS:
        assert f"- {spec.name}: {spec.description}" in prompt
        assert spec.do_not_use_when in prompt and all(e in prompt for e in spec.examples)


@pytest.mark.parametrize("llm, retriever, ok", [
    ("gemini", "pgvector", True), ("fake", "pgvector", False), ("gemini", "fake", False), ("FAKE", "pgvector", False),
])
def test_production_refuses_fake_ai_parts(llm, retriever, ok):
    """A missing AI_* variable defaults to fake; in production that must stop the app instead of serving fake answers."""
    kwargs = {"ENVIRONMENT": "production", "AI_LLM_PROVIDER": llm, "AI_RETRIEVER": retriever,
              "JWT_SECRET_KEY": "x" * 40}  # production also refuses the dev JWT secret (BR-SEC-04)
    if ok:
        Settings(**kwargs)
    else:
        with pytest.raises(ValidationError):
            Settings(**kwargs)
    Settings(ENVIRONMENT="development", AI_LLM_PROVIDER="fake", AI_RETRIEVER="fake")  # still the dev default


def test_to_messages_alternates_and_starts_with_user():
    history = [{"role": "assistant", "content": "Chào"}, {"role": "user", "content": "A"},
               {"role": "user", "content": "B"}, {"role": "assistant", "content": "C"}]
    assert to_messages(history, "D") == [
        {"role": "user", "content": "A\n\nB"}, {"role": "assistant", "content": "C"}, {"role": "user", "content": "D"},
    ]


@pytest.mark.parametrize("raw, expected", [
    ({"search_queries": ["ngưỡng doanh thu", " ", "nộp thừa", "ngưỡng doanh thu", "hạn nộp", "thứ tư"]},
     ("ngưỡng doanh thu", "nộp thừa", "hạn nộp")),            # blanks and repeats dropped, capped at 3
    ({"search_query": "ngưỡng doanh thu"}, ("ngưỡng doanh thu",)),  # the older single-query key still works
    ({"search_queries": None}, ()),
])
def test_parse_plan_keeps_up_to_three_distinct_search_queries(raw, expected):
    plan = parse_plan({"route": "docs", "steps": [], **raw}, ToolRegistry(FAKE_TOOL_RUNNERS), 4)
    assert plan.search_queries == expected and plan.search_query == (expected[0] if expected else None)


def test_plan_schema_carries_every_tool_param():
    """The plan model can only fill PlanArgs fields: a tool param missing there could never be set."""
    for spec in TOOL_SPECS:
        assert set(spec.params.model_fields) <= set(PlanArgs.model_fields), spec.name


def test_every_guide_topic_has_written_steps():
    assert set(get_args(AppGuideParams.model_fields["topic"].annotation)) == set(APP_GUIDES)
    for topic, guide in [*APP_GUIDES.items(), ("etax_mobile (annual notice)", ETAX_NOTICE_GUIDE)]:
        assert guide["title"] and guide["steps"], topic
        for text in (guide["title"], *guide["steps"], *guide["notes"]):
            assert pii.mask_text(text) == text, topic  # a form code read as a phone or account number would be masked


def test_reconciliation_issues_period_is_optional_but_checked():
    assert ReconciliationIssuesParams().period is None  # every unhandled line, whatever its date
    week = ReconciliationIssuesParams(period="this_week", kind="unmatched")
    assert resolve_period(week, date(2026, 10, 28)) == (date(2026, 10, 26), date(2026, 11, 1))
    with pytest.raises(ValidationError):
        ReconciliationIssuesParams(period="month")  # a month code still needs its month


def test_every_tool_param_passes_the_pii_allowlist():
    """Evidence carries each call's args; a param missing from the allowlist is dropped without an error."""
    for spec in TOOL_SPECS:
        assert set(spec.params.model_fields) <= pii.ALLOWED_KEYS, spec.name
