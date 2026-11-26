"""Phương pháp TNCN bắt buộc của một năm so với hồ sơ đã lưu (dùng chung cho GET hồ sơ, summary và PUT)."""
from __future__ import annotations

import uuid
from decimal import Decimal
from typing import Optional

from sqlalchemy.ext.asyncio import AsyncSession

from app.db.models.tax import TaxProfile
from app.modules.tax.engine.types import Severity, TaxWarning
from app.modules.tax.service.codes import ServiceWarningCode
from app.modules.tax.service.inputs import find_profile, pct_max_for
from app.modules.tax.service.method_policy import MethodDecision, required_method


async def method_requirement(
    db: AsyncSession, store_id: uuid.UUID, year: int, row: Optional[TaxProfile], prior_revenue: Decimal | None,
) -> Optional[MethodDecision]:
    """Phương pháp bắt buộc năm `year` (None nếu chọn tự do), theo hồ sơ năm trước và doanh thu năm trước."""
    previous = await find_profile(db, store_id, year - 1)
    return required_method(year, row, previous, prior_revenue, await pct_max_for(db, year))


def method_conflict_warnings(row: Optional[TaxProfile], required: Optional[MethodDecision]) -> list[TaxWarning]:
    """Hồ sơ đã lưu khác phương pháp bắt buộc (ví dụ doanh thu năm trước tăng vượt 3 tỷ sau khi lưu): chỉ cảnh báo,
    không tự sửa hồ sơ."""
    if row is None or required is None or row.pit_method == required.method:
        return []
    params = {"stored_method": row.pit_method, "required_method": required.method.value,
              "reason": required.reason.value if required.reason else ""}
    return [TaxWarning(code=ServiceWarningCode.METHOD_CONFLICT, severity=Severity.WARNING, quarter=None,
                       params=params)]
