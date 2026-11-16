"""Khóa kỳ thuế (L-1 của security): không sửa chứng từ chi phí của kỳ đã có tờ khai chốt.

Kỳ của một phiếu chi là quý (giờ VN) của `expense_time`. Quý bị khóa khi bản MỚI NHẤT (`amendment_no` lớn nhất)
của tờ khai quý đó, hoặc của tờ khai năm (thông báo, quyết toán) của năm đó, đang FINALIZED hoặc SUBMITTED. Bản
khai bổ sung đang DRAFT mở lại kỳ, vì khai bổ sung tồn tại để sửa số liệu.
"""
from __future__ import annotations

import uuid
from datetime import datetime

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError
from app.db.enum import DeclarationStatus
from app.db.models.tax import TaxDeclaration, TaxProfile

from app.modules.tax.engine.codes import PeriodType
from app.modules.tax.engine.periods import VN_TZ, quarter_of
from app.modules.tax.service.codes import TaxErrorCode

_LOCKING = (DeclarationStatus.FINALIZED.value, DeclarationStatus.SUBMITTED.value)


async def is_quarter_locked(db: AsyncSession, store_id: uuid.UUID, year: int, quarter: int) -> bool:
    stmt = (
        select(TaxDeclaration.period_type, TaxDeclaration.period_no, TaxDeclaration.amendment_no,
               TaxDeclaration.status)
        .where(TaxDeclaration.store_id == store_id, TaxDeclaration.tax_year == year)
        .order_by(TaxDeclaration.amendment_no)
    )
    latest: dict[tuple[str, int], str] = {}
    for period_type, period_no, _amendment_no, status in (await db.execute(stmt)).all():
        covers_quarter = period_type != PeriodType.QUARTER or period_no == quarter
        if covers_quarter:
            latest[(period_type, period_no)] = status  # sắp theo amendment_no tăng dần: bản cuối thắng
    return any(status in _LOCKING for status in latest.values())


async def ensure_quarter_open(db: AsyncSession, store_id: uuid.UUID, expense_time: datetime) -> None:
    """409 TAX_PERIOD_FINALIZED khi quý của `expense_time` đã khóa. Giữ khóa chia sẻ (FOR SHARE) dòng hồ sơ thuế
    của năm đó trước khi kiểm, để finalize (khóa `tax_profiles` FOR UPDATE trước) không chốt xen vào giữa."""
    local = expense_time.astimezone(VN_TZ)
    year, quarter = local.year, quarter_of(local.date())
    await db.execute(select(TaxProfile.id).where(TaxProfile.store_id == store_id, TaxProfile.tax_year == year)
                     .with_for_update(read=True))
    if await is_quarter_locked(db, store_id, year, quarter):
        raise AppError(TaxErrorCode.TAX_PERIOD_FINALIZED, "Kỳ thuế đã chốt, không sửa được chứng từ chi phí", 409,
                       {"tax_year": year, "quarter": quarter})
