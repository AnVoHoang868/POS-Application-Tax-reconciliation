"""Schema phản hồi M11 (snake_case; tiền là số nguyên)."""
from __future__ import annotations

from datetime import date
from decimal import Decimal
from typing import Any, Optional

from pydantic import BaseModel


class IndustryRateOut(BaseModel):
    industry_code: str
    name: str
    vat_rate: Optional[Decimal]
    pit_rate: Decimal
    vat_source_ref: Optional[str]
    pit_source_ref: Optional[str]
    verification: str
    supported_v1: bool


class RuleParameterOut(BaseModel):
    code: str
    value: int | Decimal
    unit: str
    source_ref: str
    verification: str


class ReductionProgramOut(BaseModel):
    code: str
    rate: Decimal
    valid_from: date
    valid_to: date
    enabled_default: bool
    conditions: dict[str, Any]
    source_ref: str
    verification: str


class RuleSetOut(BaseModel):
    code: str
    effective_from: date
    effective_to: Optional[date]
    status: str
    return_period_mode: str
    note: Optional[str]
    industries: list[IndustryRateOut]
    parameters: list[RuleParameterOut]
    reduction_programs: list[ReductionProgramOut]
