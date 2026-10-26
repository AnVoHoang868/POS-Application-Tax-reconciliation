from __future__ import annotations

import uuid
from datetime import date
from typing import Annotated, Optional

from fastapi import APIRouter, Depends, Query, Response, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.pagination import Page, build_page, clamp_limit, decode_cursor
from app.db.enum import AdjustmentStatus
from app.db.models.product import StockAdjustment
from app.db.models.user import User
from app.dependencies.auth import require_permission
from app.dependencies.db import get_db
from app.modules.pos.actor import Actor
from app.modules.stock_adjustments import mappers
from app.modules.stock_adjustments.schemas import (
    AdjustmentResponse, AdjustmentSummaryResponse, CancelAdjustmentRequest, CreateAdjustmentRequest,
    UpdateAdjustmentRequest,
)
from app.modules.stock_adjustments.service import AdjustmentService, batch_codes_of

router = APIRouter(prefix="/stock-adjustments", tags=["Kiểm kê kho (M8)"])

Counter = Annotated[User, Depends(require_permission("stock.count"))]
Approver = Annotated[User, Depends(require_permission("stock.adjust.approve"))]
DbSession = Annotated[AsyncSession, Depends(get_db)]


async def _respond(db: AsyncSession, actor: Actor, adjustment: StockAdjustment) -> AdjustmentResponse:
    """Người không có quyền duyệt không thấy tồn hệ thống và chênh lệch (đếm không xem tồn)."""
    return mappers.to_response(
        adjustment, show_system=actor.can("stock.adjust.approve"), batch_codes=await batch_codes_of(db, adjustment))


@router.post("", response_model=AdjustmentResponse, status_code=status.HTTP_201_CREATED,
             summary="Lập phiếu kiểm kê nháp (đếm định kỳ hoặc nhập tồn đầu kỳ)")
async def create_adjustment(payload: CreateAdjustmentRequest, response: Response, user: Counter, db: DbSession):
    """Quyền: `stock.count`. Gửi lại cùng `id` và nội dung: HTTP 200, trả phiếu cũ; khác nội dung: 409."""
    actor = Actor.from_user(user)
    adjustment, created = await AdjustmentService.create(db, actor, payload)
    if not created:
        response.status_code = status.HTTP_200_OK
    return await _respond(db, actor, adjustment)


@router.get("", response_model=Page[AdjustmentSummaryResponse], summary="Danh sách phiếu kiểm kê")
async def list_adjustments(
    user: Counter, db: DbSession,
    adjustment_status: Optional[AdjustmentStatus] = Query(None, alias="status"),
    from_date: Optional[date] = Query(None, alias="from", description="Từ ngày (YYYY-MM-DD, giờ Việt Nam)"),
    to_date: Optional[date] = Query(None, alias="to", description="Đến ngày (YYYY-MM-DD, giờ Việt Nam)"),
    limit: int = Query(50, ge=1, le=200),
    cursor: Optional[str] = None,
):
    limit = clamp_limit(limit)
    offset = decode_cursor(cursor)
    rows, total = await AdjustmentService.list(
        db, Actor.from_user(user), status=adjustment_status.value if adjustment_status else None,
        from_date=from_date, to_date=to_date, limit=limit + 1, offset=offset)
    return build_page([mappers.to_summary(a, n) for a, n in rows], limit, offset, total)


@router.get("/{adjustment_id}", response_model=AdjustmentResponse, summary="Chi tiết phiếu kiểm kê")
async def get_adjustment(adjustment_id: uuid.UUID, user: Counter, db: DbSession):
    actor = Actor.from_user(user)
    return await _respond(db, actor, await AdjustmentService.get(db, actor, adjustment_id))


@router.patch("/{adjustment_id}", response_model=AdjustmentResponse, summary="Sửa phiếu kiểm kê nháp")
async def update_adjustment(adjustment_id: uuid.UUID, payload: UpdateAdjustmentRequest, user: Counter, db: DbSession):
    """Quyền: `stock.count` (người lập) hoặc `stock.adjust.approve`. Chỉ khi còn `DRAFT` (409 `ADJUSTMENT_NOT_DRAFT`)."""
    actor = Actor.from_user(user)
    return await _respond(db, actor, await AdjustmentService.update(db, actor, adjustment_id, payload))


@router.post("/{adjustment_id}/approve", response_model=AdjustmentResponse, summary="Duyệt phiếu kiểm kê")
async def approve_adjustment(adjustment_id: uuid.UUID, user: Approver, db: DbSession):
    """Quyền: `stock.adjust.approve`. Ghi `ADJUST_IN`/`ADJUST_OUT` theo chênh lệch tại thời điểm đếm, không ghi đè tồn."""
    actor = Actor.from_user(user)
    return await _respond(db, actor, await AdjustmentService.approve(db, actor, adjustment_id))


@router.post("/{adjustment_id}/cancel", response_model=AdjustmentResponse, summary="Hủy phiếu kiểm kê nháp")
async def cancel_adjustment(
    adjustment_id: uuid.UUID, user: Counter, db: DbSession, payload: Optional[CancelAdjustmentRequest] = None,
):
    """Quyền: `stock.count` (người lập) hoặc `stock.adjust.approve`."""
    actor = Actor.from_user(user)
    return await _respond(db, actor, await AdjustmentService.cancel(db, actor, adjustment_id, payload))
