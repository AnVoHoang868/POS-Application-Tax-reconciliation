"""Update the tax document of an expense, with the tax-period lock check (L-1), in ONE transaction.

Lock order is fixed: `tax_profiles` (FOR SHARE) first, then `expenses` (FOR UPDATE, inside `set_tax_document`). The S5
finalize locks `tax_profiles` FOR UPDATE first, so the two flows never take the locks in opposite order. A document
value equal to the current one goes straight to `set_tax_document` (a 200 no-op: no write, no audit) WITHOUT the
period check.

Returns (expense detail, warnings). After the write, when the expense group is A, the response carries the
`DEDUCTION_OVERLAP_COGS` warning if the expense's tax year has both deductible group A expenses and a positive cost
of goods sold (informational only: same HTTP status, nothing is blocked).

Decision recorded for the BA (to add to the spec): the warning condition is exactly "group A deductible total > 0 and
cost of goods sold of the year > 0". It does not try to tell whether the group A expense really buys the goods that
were sold, because the data cannot say.
"""
from __future__ import annotations

import uuid
from datetime import date, datetime
from typing import Optional

from sqlalchemy.ext.asyncio import AsyncSession

from app.db.enum import PitExpenseGroup
from app.db.models.user import User
from app.modules.expenses.schemas import ExpenseDetail, ExpenseTaxDocumentRequest
from app.modules.expenses.tax_service import set_tax_document
from app.modules.tax.collector import collect_cogs, collect_group_a_total, get_expense_document
from app.modules.tax.rules.codes import ServiceParamCode
from app.modules.tax.rules.repository import find_active_rule_set, to_rule_set_in
from app.modules.tax.service.period_lock import ensure_quarter_open
from app.modules.tax.service.warnings import overlap_warning, warning_view
from app.services.ledger import vn_date


async def _overlap_warnings(db: AsyncSession, store_id: uuid.UUID, expense_time: datetime) -> list[dict]:
    """Warnings for the tax year of the expense; none when no rule set covers that year (nothing to evaluate)."""
    year = vn_date(expense_time).year
    rule_set = await find_active_rule_set(db, date(year, 12, 31))
    if rule_set is None:
        return []
    noncash_min = to_rule_set_in(rule_set).params[ServiceParamCode.NONCASH_PAYMENT_MIN]
    group_a = await collect_group_a_total(db, store_id, year, noncash_min)
    warning = overlap_warning(group_a, await collect_cogs(db, store_id, year))
    return [warning_view(warning)] if warning else []


async def update_expense_document(
    db: AsyncSession, user: User, expense_id: uuid.UUID, payload: ExpenseTaxDocumentRequest,
    device_id: Optional[str] = None,
) -> tuple[ExpenseDetail, list[dict]]:
    store_id = user.store_id
    current = await get_expense_document(db, store_id, expense_id)
    unchanged = current is not None and (current.document_type, current.document_ref, current.pit_expense_group) == (
        payload.document_type.value, payload.document_ref, payload.pit_expense_group.value)
    if current is not None and not unchanged:
        await ensure_quarter_open(db, store_id, current.expense_time)
    detail = await set_tax_document(db, user, expense_id, payload, device_id)
    if current is None or payload.pit_expense_group != PitExpenseGroup.A:
        return detail, []
    return detail, await _overlap_warnings(db, store_id, current.expense_time)
