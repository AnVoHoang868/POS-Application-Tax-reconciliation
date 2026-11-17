"""Closed tax period guard (L-1 of the security review): a quarter with a closed declaration takes no expense change.

Neutral module: the expenses module and the tax module both import it, so neither imports the other. It only reads
`db.models.tax` and uses `ledger.vn_date`. It must NOT import `app.modules.tax.engine`: that import runs the tax package
`__init__`, which imports the expenses module again (a cycle that depends on which module is imported first).

The period of an expense slip is the quarter (Vietnam time) of its `expense_time`. A quarter is locked when the LATEST
version (highest `amendment_no`) of the quarter declaration, or of an annual declaration (notice, settlement) of that
year, is FINALIZED or SUBMITTED. An amendment in DRAFT reopens the period, because amendments exist to fix the figures.

Year lock (opening inventory, BK-HTK): the whole year is locked when the latest version of ANY declaration of that year
(any quarter or annual) is FINALIZED or SUBMITTED.
"""
from __future__ import annotations

import uuid
from datetime import datetime
from typing import Optional

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError
from app.db.enum import DeclarationStatus
from app.db.models.tax import TaxDeclaration, TaxProfile
from app.services.ledger import vn_date

TAX_PERIOD_FINALIZED = "TAX_PERIOD_FINALIZED"
QUARTER = "QUARTER"  # value of the engine `PeriodType.QUARTER` (kept as text, see the module docstring)
_LOCKING = (DeclarationStatus.FINALIZED.value, DeclarationStatus.SUBMITTED.value)


async def _latest_statuses(
    db: AsyncSession, store_id: uuid.UUID, year: int, quarter: Optional[int],
) -> dict[tuple[str, int], str]:
    """Status of the latest version (highest `amendment_no`) per declaration period of `year`.

    `quarter` given: only that quarter's declaration plus the annual ones; `None`: every declaration of the year."""
    stmt = (
        select(TaxDeclaration.period_type, TaxDeclaration.period_no, TaxDeclaration.amendment_no,
               TaxDeclaration.status)
        .where(TaxDeclaration.store_id == store_id, TaxDeclaration.tax_year == year)
        .order_by(TaxDeclaration.amendment_no)
    )
    latest: dict[tuple[str, int], str] = {}
    for period_type, period_no, _amendment_no, status in (await db.execute(stmt)).all():
        if quarter is None or period_type != QUARTER or period_no == quarter:
            latest[(period_type, period_no)] = status  # ascending amendment_no: the last one wins
    return latest


async def is_quarter_locked(db: AsyncSession, store_id: uuid.UUID, year: int, quarter: int) -> bool:
    latest = await _latest_statuses(db, store_id, year, quarter)
    return any(status in _LOCKING for status in latest.values())


async def is_year_locked(db: AsyncSession, store_id: uuid.UUID, year: int) -> bool:
    latest = await _latest_statuses(db, store_id, year, None)
    return any(status in _LOCKING for status in latest.values())


async def ensure_year_open(db: AsyncSession, store_id: uuid.UUID, year: int, message: str) -> None:
    """409 TAX_PERIOD_FINALIZED (text `message`) when any declaration of `year` is closed. Takes the same shared lock
    (FOR SHARE) on the tax profile row as `ensure_quarter_open`, so a finalize cannot close the year between this check
    and the caller's write."""
    await db.execute(select(TaxProfile.id).where(TaxProfile.store_id == store_id, TaxProfile.tax_year == year)
                     .with_for_update(read=True))
    if await is_year_locked(db, store_id, year):
        raise AppError(TAX_PERIOD_FINALIZED, message, 409, {"tax_year": year})


async def ensure_quarter_open(db: AsyncSession, store_id: uuid.UUID, expense_time: datetime) -> None:
    """409 TAX_PERIOD_FINALIZED when the quarter of `expense_time` is closed. Takes a shared lock (FOR SHARE) on the tax
    profile row of that year first, so a finalize (which locks `tax_profiles` FOR UPDATE first) cannot close the
    quarter between this check and the caller's write."""
    local = vn_date(expense_time)
    year, quarter = local.year, (local.month - 1) // 3 + 1
    await db.execute(select(TaxProfile.id).where(TaxProfile.store_id == store_id, TaxProfile.tax_year == year)
                     .with_for_update(read=True))
    if await is_quarter_locked(db, store_id, year, quarter):
        raise AppError(TAX_PERIOD_FINALIZED, "Kỳ thuế đã chốt, không thêm, hủy hay sửa được chi phí của kỳ này", 409,
                       {"tax_year": year, "quarter": quarter})
