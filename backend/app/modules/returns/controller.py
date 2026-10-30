from __future__ import annotations

import uuid
from datetime import date
from typing import Annotated, Optional

from fastapi import APIRouter, Depends, Query, Response, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.pagination import Page, build_page, clamp_limit, decode_cursor
from app.db.enum import ReturnStatus
from app.db.models.user import User
from app.dependencies.auth import require_permission
from app.dependencies.db import get_db
from app.modules.accounts.schemas import AccountOption
from app.modules.accounts.service import AccountService
from app.modules.pos.actor import Actor
from app.modules.returns import mappers
from app.modules.returns.schemas import (
    CreateReturnRequest, LookupInvoiceResponse, RejectReturnRequest, ReturnResponse, ReturnSummaryResponse,
)
from app.modules.returns.service import ReturnService

router = APIRouter(prefix="/returns", tags=["Đổi trả hàng (M8)"])

Returner = Annotated[User, Depends(require_permission("return.create"))]
Approver = Annotated[User, Depends(require_permission("return.approve"))]
DbSession = Annotated[AsyncSession, Depends(get_db)]


@router.get("/lookup", response_model=list[LookupInvoiceResponse],
            summary="Tra hóa đơn đủ điều kiện trả (mã hóa đơn, SĐT khách, serial)")
async def lookup(user: Returner, db: DbSession, q: str = Query(..., min_length=1, max_length=100),
                 limit: int = Query(20, ge=1, le=50)):
    """Quyền: `return.create`. Chỉ hóa đơn `COMPLETED` còn dòng trả được; mọi vai trò tra được hóa đơn của cửa hàng."""
    return await ReturnService.lookup(db, Actor.from_user(user), q, limit)


@router.post("", response_model=ReturnResponse, status_code=status.HTTP_201_CREATED,
             summary="Lập phiếu trả hàng (hoàn tiền, nhập lại kho hoặc ghi hủy hỏng)")
async def create_return(payload: CreateReturnRequest, response: Response, user: Returner, db: DbSession):
    """
    Quyền: `return.create`.
    - Lần đầu: HTTP 201. Gửi lại cùng `id` và cùng nội dung: HTTP 200, trả phiếu cũ. Cùng `id` khác nội dung: 409.
    - Số tiền hoàn vượt `refund_approval_threshold` (> 0): phiếu `PENDING_APPROVAL`, chưa ghi kho và quỹ.
    - Hóa đơn có voucher: bắt buộc trả hết (`RETURN_FULL_REQUIRED`).
    """
    order, created = await ReturnService.create(db, Actor.from_user(user), payload)
    if not created:
        response.status_code = status.HTTP_200_OK
    return mappers.to_response(order)


@router.get("", response_model=Page[ReturnSummaryResponse], summary="Danh sách phiếu trả")
async def list_returns(
    user: Returner, db: DbSession,
    return_status: Optional[ReturnStatus] = Query(None, alias="status"),
    invoice_id: Optional[uuid.UUID] = None,
    from_date: Optional[date] = Query(None, alias="from", description="Từ ngày (YYYY-MM-DD, giờ Việt Nam)"),
    to_date: Optional[date] = Query(None, alias="to", description="Đến ngày (YYYY-MM-DD, giờ Việt Nam)"),
    limit: int = Query(50, ge=1, le=200),
    cursor: Optional[str] = None,
):
    limit = clamp_limit(limit)
    offset = decode_cursor(cursor)
    rows, total = await ReturnService.list(
        db, Actor.from_user(user), status=return_status.value if return_status else None, invoice_id=invoice_id,
        from_date=from_date, to_date=to_date, limit=limit + 1, offset=offset)
    return build_page([mappers.to_summary(r) for r in rows], limit, offset, total)



@router.get("/refund-accounts", response_model=list[AccountOption],
            summary="Tài khoản để chọn khi hoàn tiền (không kèm số dư)")
async def refund_accounts(user: Returner, db: DbSession):
    """Quyền: `return.create`. Chỉ tài khoản đang hoạt động của cửa hàng; không trả số dư."""
    return await AccountService.options(db, user.store_id, include_inactive=False)

@router.get("/{return_id}", response_model=ReturnResponse, summary="Chi tiết phiếu trả")
async def get_return(return_id: uuid.UUID, user: Returner, db: DbSession):
    return mappers.to_response(await ReturnService.get(db, Actor.from_user(user), return_id))


@router.post("/{return_id}/approve", response_model=ReturnResponse, summary="Duyệt phiếu trả chờ duyệt")
async def approve_return(return_id: uuid.UUID, user: Approver, db: DbSession):
    """Quyền: `return.approve`. Người lập phiếu không tự duyệt (403 `RETURN_SELF_APPROVAL`). Duyệt xong ghi kho và quỹ."""
    return mappers.to_response(await ReturnService.approve(db, Actor.from_user(user), return_id))


@router.post("/{return_id}/reject", response_model=ReturnResponse, summary="Từ chối phiếu trả chờ duyệt")
async def reject_return(return_id: uuid.UUID, payload: RejectReturnRequest, user: Approver, db: DbSession):
    """Quyền: `return.approve`. Phiếu chuyển `REJECTED`, kho và quỹ không đổi."""
    return mappers.to_response(await ReturnService.reject(db, Actor.from_user(user), return_id, payload.reason))
