"""ExecutionPlan: kế hoạch LLM sinh ở node `plan`, được code kiểm tra trước khi chạy (kinden `planning/execution_plan.py`).

Đầu ra của LLM là dữ liệu không tin cậy. `parse_plan` chỉ nhận nhánh đã biết, công cụ trong whitelist,
tối đa `max_steps` lời gọi, tham số đúng lược đồ cố định của từng công cụ. Sai bất kỳ điểm nào → `PlanInvalid`.
"""
from __future__ import annotations

from dataclasses import dataclass
from typing import Any, Optional

from pydantic import BaseModel, ValidationError

from app.modules.ai.tools import ToolRegistry

ROUTES = ("data", "docs", "personal", "out_of_scope")


class PlanInvalid(ValueError):
    pass


@dataclass(frozen=True)
class PlannedCall:
    tool: str
    params: BaseModel  # đã kiểm theo lược đồ của công cụ

    def args(self) -> dict[str, Any]:
        return self.params.model_dump(exclude_none=True)


@dataclass(frozen=True)
class ExecutionPlan:
    route: str
    calls: tuple[PlannedCall, ...] = ()
    search_query: Optional[str] = None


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
            # Lược đồ đầu ra của LLM gộp mọi tham số (null nếu không dùng); bỏ null rồi kiểm theo công cụ
            args = {k: v for k, v in args.items() if v is not None}
            try:
                params = spec.params.model_validate(args)
            except ValidationError as exc:
                raise PlanInvalid(f"tham số sai cho {spec.name}") from exc
            call = PlannedCall(spec.name, params)
            if call not in calls:  # bỏ lời gọi trùng
                calls.append(call)
        return ExecutionPlan("data", tuple(calls))

    if route == "docs":
        query = raw.get("search_query")
        query = query.strip() if isinstance(query, str) else ""
        return ExecutionPlan("docs", search_query=query or None)  # None → tìm bằng chính câu hỏi

    return ExecutionPlan(route)
