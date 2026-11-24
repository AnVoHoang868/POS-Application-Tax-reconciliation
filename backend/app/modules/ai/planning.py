"""ExecutionPlan: the plan the LLM produces in the `plan` node, validated by code before running (kinden `planning/execution_plan.py`).

LLM output is untrusted data. `parse_plan` only accepts known routes, whitelisted tools, at most
`max_steps` calls, and params matching each tool's fixed schema. Any violation → `PlanInvalid`.
"""
from __future__ import annotations

from dataclasses import dataclass
from typing import Any, Optional

from pydantic import BaseModel, ValidationError

from app.modules.ai.tools import ToolRegistry

ROUTES = ("data", "docs", "casual", "personal", "out_of_scope")


class PlanInvalid(ValueError):
    pass


@dataclass(frozen=True)
class PlannedCall:
    tool: str
    params: BaseModel  # validated against the tool's schema

    def args(self) -> dict[str, Any]:
        return self.params.model_dump(mode="json", exclude_none=True)  # dates as ISO strings: args go to the audit log


@dataclass(frozen=True)
class ExecutionPlan:
    route: str
    calls: tuple[PlannedCall, ...] = ()
    search_query: Optional[str] = None  # docs route: what to search; data route: also look up the regulation (D-M13-14)


def _search_query(raw: dict) -> Optional[str]:
    query = raw.get("search_query")
    return (query.strip() or None) if isinstance(query, str) else None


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
        return ExecutionPlan("data", tuple(calls), _search_query(raw))

    if route == "docs":
        return ExecutionPlan("docs", search_query=_search_query(raw))  # None → search with the question itself

    return ExecutionPlan(route)
