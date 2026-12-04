"""ExecutionPlan: the plan the LLM produces in the `plan` node, validated by code before running (kinden `planning/execution_plan.py`).

LLM output is untrusted data. `parse_plan` only accepts known routes, whitelisted tools, at most
`max_steps` calls, and params matching each tool's fixed schema. Any violation → `PlanInvalid`.
"""
from __future__ import annotations

from dataclasses import dataclass
from typing import Any, Optional

from pydantic import BaseModel, ValidationError

from app.modules.ai.tools import ToolRegistry

ROUTES = ("data", "docs", "casual", "action", "personal", "out_of_scope")


class PlanInvalid(ValueError):
    pass


@dataclass(frozen=True)
class PlannedCall:
    tool: str
    params: BaseModel  # validated against the tool's schema

    def args(self) -> dict[str, Any]:
        return self.params.model_dump(mode="json", exclude_none=True)  # dates as ISO strings: args go to the audit log


MAX_SEARCH_QUERIES = 3  # one legal topic per query (D-M13-20); more would flood the answer prompt


@dataclass(frozen=True)
class ExecutionPlan:
    route: str
    calls: tuple[PlannedCall, ...] = ()
    # docs route: what to search, one query per legal topic; data route: also look up the regulation (D-M13-14)
    search_queries: tuple[str, ...] = ()

    @property
    def search_query(self) -> Optional[str]:
        return self.search_queries[0] if self.search_queries else None


def _search_queries(raw: dict) -> tuple[str, ...]:
    """Accepts `search_queries` (list) and the older single `search_query`; blanks and repeats dropped."""
    found = raw.get("search_queries")
    items = list(found) if isinstance(found, list) else []
    if isinstance(raw.get("search_query"), str):
        items.append(raw["search_query"])
    clean = dict.fromkeys(q.strip() for q in items if isinstance(q, str) and q.strip())
    return tuple(clean)[:MAX_SEARCH_QUERIES]


def parse_plan(raw: Any, tools: ToolRegistry, max_steps: int) -> ExecutionPlan:
    if not isinstance(raw, dict) or raw.get("route") not in ROUTES:
        raise PlanInvalid("route không hợp lệ")
    route = raw["route"]

    if route == "data":
        steps = raw.get("steps") or []
        if not isinstance(steps, list) or not steps:
            raise PlanInvalid("nhánh data cần ít nhất một công cụ")
        if len(steps) > max_steps:
            raise PlanInvalid(f"quá {max_steps} lời gọi công cụ")
        calls: list[PlannedCall] = []
        for step in steps:
            spec = tools.get(step.get("tool") if isinstance(step, dict) else None)
            if spec is None:
                raise PlanInvalid("công cụ ngoài danh sách cho phép")
            args = step.get("args") or {}
            if not isinstance(args, dict):
                raise PlanInvalid("args phải là object")
            # The LLM output schema merges all params (null if unused); drop nulls, then validate per tool
            args = {k: v for k, v in args.items() if v is not None}
            try:
                params = spec.params.model_validate(args)
            except ValidationError as exc:
                raise PlanInvalid(f"tham số sai cho {spec.name}") from exc
            call = PlannedCall(spec.name, params)
            if call not in calls:  # drop duplicate calls
                calls.append(call)
        return ExecutionPlan("data", tuple(calls), _search_queries(raw))

    if route == "docs":
        return ExecutionPlan("docs", search_queries=_search_queries(raw))  # empty → search with the question itself

    return ExecutionPlan(route)
