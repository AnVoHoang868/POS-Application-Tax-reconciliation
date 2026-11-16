"""Cảnh báo do service phát (ADR 5.4, dòng "service"): hồ sơ, hóa đơn điện tử, nguồn dữ liệu của collector.

Engine chỉ phát cảnh báo về ngưỡng và phạm vi. Ở đây ghép thêm các cảnh báo cần dữ liệu ngoài engine; tất cả
dùng chung kiểu `TaxWarning` của engine để API trả một danh sách.
"""
from __future__ import annotations

import uuid
from collections import Counter
from typing import Any

from sqlalchemy.ext.asyncio import AsyncSession

from app.modules.tax.collector import collect_expense_groups, count_snapshot_mismatches
from app.modules.tax.engine.types import Severity, TaxWarning
from app.modules.tax.rules.codes import ServiceParamCode
from app.modules.tax.service.codes import EinvoiceObligation, ServiceWarningCode
from app.modules.tax.service.inputs import TaxContext
from app.modules.tax.service.method_check import method_conflict_warnings, method_requirement
from app.modules.tax.service.obligations import Obligation


def _warning(code: ServiceWarningCode, severity: Severity, **params: str) -> TaxWarning:
    return TaxWarning(code=code, severity=severity, quarter=None, params=params)


def _is_new_business(ctx: TaxContext) -> bool:
    start = ctx.profile_row.business_start_date if ctx.profile_row else None
    return start is not None and start.year >= ctx.tax_year


def profile_warnings(ctx: TaxContext) -> list[TaxWarning]:
    found: list[TaxWarning] = []
    if ctx.profile_row is None:
        found.append(_warning(ServiceWarningCode.PROFILE_MISSING, Severity.WARNING))
    if ctx.prior.amount is None and not _is_new_business(ctx):
        found.append(_warning(ServiceWarningCode.PRIOR_YEAR_REVENUE_MISSING, Severity.WARNING))
    return found


def einvoice_warnings(obligation: Obligation) -> list[TaxWarning]:
    if obligation.status != EinvoiceObligation.REQUIRED_PENDING_REGISTRATION or obligation.deadline is None:
        return []
    code, severity = ((ServiceWarningCode.EINVOICE_REGISTRATION_OVERDUE, Severity.CRITICAL) if obligation.overdue
                      else (ServiceWarningCode.EINVOICE_REGISTRATION_REQUIRED, Severity.WARNING))
    return [_warning(code, severity, deadline=obligation.deadline.isoformat())]


async def source_warnings(db: AsyncSession, store_id: uuid.UUID, ctx: TaxContext) -> list[TaxWarning]:
    """Snapshot thuế suất lệch bảng luật, khoản chi bị loại, số chứng từ trùng (đều chỉ để báo, không đổi số thuế)."""
    found: list[TaxWarning] = []
    mismatched = await count_snapshot_mismatches(db, store_id, ctx.tax_year, ctx.through_quarter, ctx.rules)
    if mismatched:
        found.append(_warning(ServiceWarningCode.SNAPSHOT_RATE_MISMATCH, Severity.WARNING, count=str(mismatched)))
    expenses = await collect_expense_groups(
        db, store_id, ctx.tax_year, ctx.rules.params[ServiceParamCode.NONCASH_PAYMENT_MIN])
    if expenses.excluded:
        by_reason = Counter(item.reason.value for item in expenses.excluded)
        found.append(_warning(ServiceWarningCode.EXPENSES_EXCLUDED, Severity.INFO, count=str(len(expenses.excluded)),
                              **{reason: str(count) for reason, count in sorted(by_reason.items())}))
    for ref in expenses.duplicate_document_refs:
        found.append(_warning(
            ServiceWarningCode.DUPLICATE_DOCUMENT_REF, Severity.WARNING, document_type=ref.document_type,
            document_ref=ref.document_ref, count=str(len(ref.expense_ids)), total_amount=str(int(ref.total_amount))))
    return found


def warning_view(warning: TaxWarning) -> dict[str, Any]:
    return {"code": warning.code, "severity": warning.severity, "quarter": warning.quarter,
            "params": dict(warning.params)}


async def method_warnings(db: AsyncSession, store_id: uuid.UUID, ctx: TaxContext) -> list[TaxWarning]:
    """METHOD_CONFLICT: hồ sơ đã lưu khác phương pháp bắt buộc hiện tại (không tự sửa hồ sơ)."""
    required = await method_requirement(db, store_id, ctx.tax_year, ctx.profile_row, ctx.prior.amount)
    return method_conflict_warnings(ctx.profile_row, required)
