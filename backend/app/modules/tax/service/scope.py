"""M11 scope: PIT on revenue only while `TAX_PROFIT_METHOD_ENABLED` is False (owner decision, spec v2.8).

The PROFIT_BASED engine is untouched. This module only decides, at the service layer, what is out of scope:
- a stored PROFIT_BASED profile: readable, but no new compute / draft / finalize (`TAX_PROFIT_METHOD_UNSUPPORTED`);
- a year the law forces to PROFIT_BASED (prior-year revenue over 3 billion): never switched automatically, reported
  as out of scope (`TAX_OUT_OF_SCOPE`, reason `FORCED_OVER_3B`) and declarations are blocked.
"""
from __future__ import annotations

import uuid
from typing import Any, Optional

from sqlalchemy.ext.asyncio import AsyncSession

from app.core.config import settings
from app.core.errors import AppError
from app.db.models.tax import TaxProfile
from app.modules.tax.engine.codes import PitMethod
from app.modules.tax.engine.codes import PeriodType
from app.modules.tax.service.codes import TaxErrorCode
from app.modules.tax.service.inputs import TaxContext
from app.modules.tax.service.method_check import method_requirement
from app.modules.tax.service.method_policy import MethodDecision

IN_SCOPE = "IN_SCOPE"
OUT_OF_SCOPE = "OUT_OF_SCOPE"
STORED_PROFIT_BASED = "STORED_PROFIT_BASED"

PROFIT_UNSUPPORTED_MESSAGE = ("Phương pháp tính thuế TNCN theo lợi nhuận hiện chưa được hỗ trợ; "
                              "hệ thống chỉ tính theo doanh thu")


def profit_method_enabled() -> bool:
    return settings.TAX_PROFIT_METHOD_ENABLED


def profit_unsupported(year: int) -> AppError:
    return AppError(TaxErrorCode.TAX_PROFIT_METHOD_UNSUPPORTED, PROFIT_UNSUPPORTED_MESSAGE, 422,
                    {"tax_year": year, "supported_method": PitMethod.REVENUE_PERCENT.value})


def effective_required(required: Optional[MethodDecision]) -> Optional[MethodDecision]:
    """The required method that still binds: a forced or locked PROFIT_BASED does not bind while it is switched off."""
    if required is not None and required.method == PitMethod.PROFIT_BASED and not profit_method_enabled():
        return None
    return required


def _types(out_of_scope: bool) -> list[str]:
    """Declaration types a client may offer; the annual settlement (02/CNKD-TNCN-QTT) needs PROFIT_BASED."""
    if out_of_scope:
        return []
    types = [PeriodType.QUARTER.value, PeriodType.ANNUAL_NOTICE.value]
    return [*types, PeriodType.ANNUAL_SETTLEMENT.value] if profit_method_enabled() else types


def scope_of(row: Optional[TaxProfile], required: Optional[MethodDecision]) -> dict[str, Any]:
    """`scope_status` and `scope_reason` for the profile and summary views."""
    if profit_method_enabled():
        return {"scope_status": IN_SCOPE, "scope_reason": None, "available_types": _types(False)}
    if required is not None and required.method == PitMethod.PROFIT_BASED:
        reason = required.reason.value if required.reason else STORED_PROFIT_BASED
        return {"scope_status": OUT_OF_SCOPE, "scope_reason": reason, "available_types": []}
    if row is not None and row.pit_method == PitMethod.PROFIT_BASED:
        return {"scope_status": OUT_OF_SCOPE, "scope_reason": STORED_PROFIT_BASED, "available_types": []}
    return {"scope_status": IN_SCOPE, "scope_reason": None, "available_types": _types(False)}


async def ensure_supported(db: AsyncSession, store_id: uuid.UUID, ctx: TaxContext) -> None:
    """Guard for compute / draft / finalize / amend. No-op when PROFIT_BASED is enabled."""
    if profit_method_enabled():
        return
    required = await method_requirement(db, store_id, ctx.tax_year, ctx.profile_row, ctx.prior.amount)
    row = ctx.profile_row
    if required is not None and required.method == PitMethod.PROFIT_BASED:
        if required.reason is not None and required.reason.value == "FORCED_OVER_3B":
            raise AppError(TaxErrorCode.TAX_OUT_OF_SCOPE,
                           "Doanh thu năm trước trên 3 tỷ đồng: bắt buộc tính theo lợi nhuận, ngoài phạm vi hỗ trợ",
                           422, {"reason": "FORCED_OVER_3B", "tax_year": ctx.tax_year})
        raise profit_unsupported(ctx.tax_year)
    if row is not None and row.pit_method == PitMethod.PROFIT_BASED:
        raise profit_unsupported(ctx.tax_year)
