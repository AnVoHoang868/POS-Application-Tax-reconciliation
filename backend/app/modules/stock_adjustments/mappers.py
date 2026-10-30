from __future__ import annotations

from typing import Optional

from app.db.models.product import StockAdjustment, StockAdjustmentDetail
from app.modules.stock_adjustments.schemas import (
    AdjustmentLineResponse, AdjustmentResponse, AdjustmentSummaryResponse,
)


def to_line(d: StockAdjustmentDetail, show_system: bool, batch_codes: dict) -> AdjustmentLineResponse:
    return AdjustmentLineResponse(
        id=d.id, line_no=d.line_no, product_id=d.product_id, product_name=d.product.name, sku=d.product.sku or "",
        batch_id=d.batch_id, batch_code=batch_codes.get(d.batch_id) if d.batch_id else None,
        counted_at=d.counted_at, actual_quantity=d.actual_quantity,
        system_quantity=d.system_quantity if show_system else None,
        diff_quantity=d.diff_quantity if show_system else None,
        unit_cost=d.unit_cost if show_system else None,
    )


def _summary_fields(a: StockAdjustment, line_count: int) -> dict:
    return dict(
        id=a.id, adjustment_code=a.adjustment_code, adjustment_type=a.adjustment_type, status=a.status,
        reason=a.reason, created_by=a.created_by, created_by_name=getattr(a.creator, "full_name", None),
        adjustment_time=a.adjustment_time, approved_at=a.approved_at, line_count=line_count,
    )


def to_summary(a: StockAdjustment, line_count: int) -> AdjustmentSummaryResponse:
    return AdjustmentSummaryResponse(**_summary_fields(a, line_count))


def to_response(a: StockAdjustment, *, show_system: bool, batch_codes: Optional[dict] = None) -> AdjustmentResponse:
    codes = batch_codes or {}
    return AdjustmentResponse(
        **_summary_fields(a, len(a.details)), approved_by=a.approved_by, cancelled_by=a.cancelled_by,
        cancelled_at=a.cancelled_at, cancel_reason=a.cancel_reason,
        lines=[to_line(d, show_system, codes) for d in a.details],
    )
