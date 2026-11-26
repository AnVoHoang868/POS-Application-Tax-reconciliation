"""Dạng trả cho API từ model luật: kèm `source_ref`, `verification`; tiền và số ngày là số nguyên."""
from __future__ import annotations

from decimal import Decimal

from app.db.models.tax import TaxRuleSet
from app.modules.tax.rules.codes import ParamUnit

_RATE_STEP = Decimal("0.0001")


def _param_value(value: Decimal, unit: str) -> int | Decimal:
    return value.quantize(_RATE_STEP) if unit == ParamUnit.RATE else int(value)


def to_rule_set_view(rule_set: TaxRuleSet) -> dict:
    return {
        "code": rule_set.code,
        "effective_from": rule_set.effective_from,
        "effective_to": rule_set.effective_to,
        "status": rule_set.status,
        "return_period_mode": rule_set.return_period_mode,
        "note": rule_set.note,
        "industries": [
            {
                "industry_code": r.industry_code, "name": r.name, "vat_rate": r.vat_rate, "pit_rate": r.pit_rate,
                "vat_source_ref": r.vat_source_ref, "pit_source_ref": r.pit_source_ref,
                "verification": r.verification, "supported_v1": r.supported_v1,
            }
            for r in rule_set.industry_rates
        ],
        "parameters": [
            {
                "code": p.code, "value": _param_value(p.value, p.unit), "unit": p.unit,
                "source_ref": p.source_ref, "verification": p.verification,
            }
            for p in rule_set.parameters
        ],
        "reduction_programs": [
            {
                "code": g.code, "rate": g.rate, "valid_from": g.valid_from, "valid_to": g.valid_to,
                "enabled_default": g.enabled_default, "conditions": g.conditions_json,
                "source_ref": g.source_ref, "verification": g.verification,
            }
            for g in rule_set.reduction_programs
        ],
    }
