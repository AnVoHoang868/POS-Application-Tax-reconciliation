"""Số liệu quyết toán năm cho engine: giá vốn [10a], chi phí [10b]..[10e], cộng số nhập tay [15], [16]."""
from __future__ import annotations

import uuid
from decimal import Decimal

from sqlalchemy.ext.asyncio import AsyncSession

from app.modules.tax.collector.costs import collect_cogs
from app.modules.tax.collector.expenses import collect_expense_groups
from app.modules.tax.collector.types import SettlementCollection, SettlementManual
from app.modules.tax.engine.types import SettlementIn


async def collect_settlement(
    db: AsyncSession, store_id: uuid.UUID, year: int, noncash_min: Decimal, manual: SettlementManual,
) -> SettlementCollection:
    expenses = await collect_expense_groups(db, store_id, year, noncash_min)
    settlement = SettlementIn(
        cogs=await collect_cogs(db, store_id, year), expense_groups=expenses.groups,
        pit_provisional_paid=manual.pit_provisional_paid, disaster_reduction=manual.disaster_reduction)
    return SettlementCollection(settlement=settlement, excluded_expenses=expenses.excluded,
                                duplicate_document_refs=expenses.duplicate_document_refs)
