"""Cảnh báo do service phát (ADR 5.4, dòng "service"): hồ sơ, hóa đơn điện tử, nguồn dữ liệu của collector.

Engine chỉ phát cảnh báo về ngưỡng và phạm vi. Ở đây ghép thêm các cảnh báo cần dữ liệu ngoài engine; tất cả
dùng chung kiểu `TaxWarning` của engine để API trả một danh sách.
"""
from __future__ import annotations

import uuid
from collections import Counter
from datetime import date, datetime, time, timedelta
from decimal import Decimal
from typing import Any, Optional

from sqlalchemy.ext.asyncio import AsyncSession

from app.modules.reconciliation.review import (
    ReviewCount, unclassified_other_income, unresolved_bank_lines, unverified_manual_payments,
)
from app.modules.tax.collector import collect_expense_groups, count_snapshot_mismatches
from app.modules.tax.collector.types import SettlementCollection
from app.modules.tax.collector.window import window_utc
from app.modules.tax.engine.periods import VN_TZ
from app.modules.tax.engine.codes import COGS_GROUP
from app.modules.tax.engine.rounding import round_half_up
from app.modules.tax.engine.types import Severity, TaxResult, TaxWarning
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


async def source_warnings(
    db: AsyncSession, store_id: uuid.UUID, ctx: TaxContext, *, with_expenses: bool = True,
    collected: Optional[SettlementCollection] = None,
) -> list[TaxWarning]:
    """Snapshot rate mismatch, excluded expenses, duplicate document numbers (reported only, never change the tax).

    Expense warnings are skipped with `with_expenses=False` (quarter and notice declarations do not use expenses) and
    reuse `collected` when the caller already collected the expenses, so they are read once."""
    found: list[TaxWarning] = []
    mismatched = await count_snapshot_mismatches(db, store_id, ctx.tax_year, ctx.through_quarter, ctx.rules)
    if mismatched:
        found.append(_warning(ServiceWarningCode.SNAPSHOT_RATE_MISMATCH, Severity.WARNING, count=str(mismatched)))
    if not with_expenses:
        return found
    if collected is not None:
        excluded, duplicates = collected.excluded_expenses, collected.duplicate_document_refs
    else:
        expenses = await collect_expense_groups(
            db, store_id, ctx.tax_year, ctx.rules.params[ServiceParamCode.NONCASH_PAYMENT_MIN])
        excluded, duplicates = expenses.excluded, expenses.duplicate_document_refs
    return found + _expense_warnings(excluded, duplicates)


def _expense_warnings(excluded, duplicates) -> list[TaxWarning]:
    found: list[TaxWarning] = []
    if excluded:
        by_reason = Counter(item.reason.value for item in excluded)
        found.append(_warning(ServiceWarningCode.EXPENSES_EXCLUDED, Severity.INFO, count=str(len(excluded)),
                              **{reason: str(count) for reason, count in sorted(by_reason.items())}))
    for ref in duplicates:
        found.append(_warning(
            ServiceWarningCode.DUPLICATE_DOCUMENT_REF, Severity.WARNING, document_type=ref.document_type,
            document_ref=ref.document_ref, count=str(len(ref.expense_ids)), total_amount=str(int(ref.total_amount))))
    return found


async def reconciliation_warnings(db: AsyncSession, store_id: uuid.UUID, ctx: TaxContext,
                                  today: date) -> list[TaxWarning]:
    """M10 data to review for Q1..`through_quarter` (BR-TAX-04, BR-REC-09): money-in lines nobody explained yet,
    transfers a cashier confirmed by hand that no statement proved, other-income vouchers with no tax group (so not in
    the revenue). Warnings only: the declared figures never change because of them."""
    start, end = window_utc(ctx.tax_year, ctx.through_quarter)
    end_of_today = datetime.combine(today + timedelta(days=1), time.min, VN_TZ)
    checks: list[tuple[ServiceWarningCode, ReviewCount]] = [
        (ServiceWarningCode.BANK_LINES_UNRESOLVED, await unresolved_bank_lines(db, store_id, start, end)),
        (ServiceWarningCode.MANUAL_PAYMENTS_UNVERIFIED,
         await unverified_manual_payments(db, store_id, start, end, now=end_of_today)),
        (ServiceWarningCode.OTHER_INCOME_UNCLASSIFIED, await unclassified_other_income(db, store_id, start, end)),
    ]
    return [_warning(code, Severity.WARNING, count=str(found.count), amount=str(found.amount))
            for code, found in checks if found.count]


def warning_view(warning: TaxWarning) -> dict[str, Any]:
    return {"code": warning.code, "severity": warning.severity, "quarter": warning.quarter,
            "params": dict(warning.params)}


async def method_warnings(db: AsyncSession, store_id: uuid.UUID, ctx: TaxContext) -> list[TaxWarning]:
    """METHOD_CONFLICT: hồ sơ đã lưu khác phương pháp bắt buộc hiện tại (không tự sửa hồ sơ)."""
    required = await method_requirement(db, store_id, ctx.tax_year, ctx.profile_row, ctx.prior.amount)
    return method_conflict_warnings(ctx.profile_row, required)


def overlap_warning(group_a_total: Decimal, cogs: Decimal) -> Optional[TaxWarning]:
    """DEDUCTION_OVERLAP_COGS (Q-I): group A expenses are deducted while the cost of goods sold of the same period is
    positive, so the purchase of goods may be deducted twice. Informational; the declared figures are not changed.

    Decision (owner, for the BA to add to the spec): the condition stays "deductible group A total > 0 and cost of
    goods sold > 0". The data cannot tell whether a group A expense buys the goods that were sold, so the warning asks
    the user to check instead of guessing."""
    if group_a_total <= 0 or cogs <= 0:
        return None
    return _warning(ServiceWarningCode.DEDUCTION_OVERLAP_COGS, Severity.WARNING,
                    expense_group_a=str(round_half_up(group_a_total)), cogs=str(round_half_up(cogs)))


def settlement_cross_warnings(result: TaxResult, collected: Optional[SettlementCollection]) -> list[TaxWarning]:
    """Q-I warnings of an annual settlement: EXPENSE_EXCEEDS_REVENUE ([10] > [09], [13] stays 0) and the group A overlap."""
    settlement = result.settlement
    if settlement is None or collected is None:
        return []
    found: list[TaxWarning] = []
    if settlement.l10 > settlement.l09:
        found.append(_warning(ServiceWarningCode.EXPENSE_EXCEEDS_REVENUE, Severity.WARNING,
                              revenue=str(settlement.l09), expenses=str(settlement.l10)))
    overlap = overlap_warning(collected.settlement.expense_groups.get(COGS_GROUP, Decimal(0)),
                              collected.settlement.cogs)
    return found + ([overlap] if overlap else [])
