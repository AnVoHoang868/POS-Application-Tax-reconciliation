"""M11 scope: PIT on revenue only while `TAX_PROFIT_METHOD_ENABLED` is False (owner decision, spec v2.8).

The PROFIT_BASED engine is untouched. This module only decides, at the service layer, what is out of scope:
- a stored PROFIT_BASED profile: readable, but no new compute / draft / finalize (`TAX_PROFIT_METHOD_UNSUPPORTED`);
- a year the law forces to PROFIT_BASED (prior-year revenue over 3 billion): never switched automatically, reported
  as out of scope (`TAX_OUT_OF_SCOPE`, reason `FORCED_OVER_3B`) and declarations are blocked.

`decide_scope` is the single pure rule; the views (`scope_of`) and the guard (`ensure_supported`) both read it.
"""
from __future__ import annotations

import uuid
from typing import NamedTuple, Optional

from sqlalchemy.ext.asyncio import AsyncSession

from app.core.config import settings
from app.core.errors import AppError
from app.db.models.tax import TaxProfile
from app.modules.tax.engine.codes import PeriodType, PitMethod
from app.modules.tax.service.codes import ScopeReason, ScopeStatus, TaxErrorCode
from app.modules.tax.service.inputs import TaxContext
from app.modules.tax.service.method_check import method_requirement
from app.modules.tax.service.method_policy import LockReason, MethodDecision

PROFIT_UNSUPPORTED_MESSAGE = ("Phương pháp tính thuế TNCN theo lợi nhuận hiện chưa được hỗ trợ; "
                              "hệ thống chỉ tính theo doanh thu")
FORCED_OVER_3B_MESSAGE = "Doanh thu năm trước trên 3 tỷ đồng: bắt buộc tính theo lợi nhuận, ngoài phạm vi hỗ trợ"


class ScopeDecision(NamedTuple):
    status: ScopeStatus
    reason: Optional[ScopeReason]
    error_code: Optional[TaxErrorCode]  # the error a compute / draft / finalize must raise; None when in scope


_IN_SCOPE = ScopeDecision(ScopeStatus.IN_SCOPE, None, None)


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


def decide_scope(enabled: bool, row: Optional[TaxProfile], required: Optional[MethodDecision]) -> ScopeDecision:
    """Pure rule. Out of scope only while PROFIT_BASED is off AND the year needs it (required, or stored)."""
    if enabled:
        return _IN_SCOPE
    if required is not None and required.method == PitMethod.PROFIT_BASED:
        reason = ScopeReason(required.reason.value) if required.reason else ScopeReason.STORED_PROFIT_BASED
    elif row is not None and row.pit_method == PitMethod.PROFIT_BASED:
        reason = ScopeReason.STORED_PROFIT_BASED
    else:
        return _IN_SCOPE
    code = TaxErrorCode.TAX_OUT_OF_SCOPE if reason == ScopeReason.FORCED_OVER_3B \
        else TaxErrorCode.TAX_PROFIT_METHOD_UNSUPPORTED
    return ScopeDecision(ScopeStatus.OUT_OF_SCOPE, reason, code)


def _types() -> list[PeriodType]:
    """Declaration types a client may offer in scope; the annual settlement (02/CNKD-TNCN-QTT) needs PROFIT_BASED."""
    types = [PeriodType.QUARTER, PeriodType.ANNUAL_NOTICE]
    return [*types, PeriodType.ANNUAL_SETTLEMENT] if profit_method_enabled() else types


def scope_of(row: Optional[TaxProfile], required: Optional[MethodDecision]) -> dict[str, object]:
    """`scope_status`, `scope_reason` and `available_types` for the profile and summary views."""
    decision = decide_scope(profit_method_enabled(), row, required)
    in_scope = decision.status == ScopeStatus.IN_SCOPE
    return {"scope_status": decision.status, "scope_reason": decision.reason,
            "available_types": _types() if in_scope else []}


async def ensure_supported(db: AsyncSession, store_id: uuid.UUID, ctx: TaxContext) -> None:
    """Guard for compute / draft / finalize / amend. No-op when PROFIT_BASED is enabled."""
    if profit_method_enabled():
        return
    required = await method_requirement(db, store_id, ctx.tax_year, ctx.profile_row, ctx.prior.amount)
    decision = decide_scope(False, ctx.profile_row, required)
    if decision.error_code == TaxErrorCode.TAX_OUT_OF_SCOPE:
        raise AppError(TaxErrorCode.TAX_OUT_OF_SCOPE, FORCED_OVER_3B_MESSAGE, 422,
                       {"reason": LockReason.FORCED_OVER_3B.value, "tax_year": ctx.tax_year})
    if decision.error_code is not None:
        raise profit_unsupported(ctx.tax_year)
