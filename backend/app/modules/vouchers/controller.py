from __future__ import annotations

import uuid
from typing import Annotated, Optional

from fastapi import APIRouter, Depends, Query, Response, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.pagination import Page, build_page, clamp_limit, decode_cursor
from app.db.models.user import User
from app.dependencies.auth import require_permission
from app.dependencies.db import get_db
from app.modules.vouchers.schemas import (
    VoucherAvailable, VoucherCreate, VoucherUpdate, VoucherValidateRequest, VoucherValidateResponse,
    VoucherView,
)
from app.modules.vouchers.service import VoucherService, to_view

router = APIRouter(prefix="/vouchers", tags=["Vouchers"])

DbSession = Annotated[AsyncSession, Depends(get_db)]
VoucherManager = Annotated[User, Depends(require_permission("discount.manual"))]
SaleCreator = Annotated[User, Depends(require_permission("sale.create"))]


@router.get("", response_model=Page[VoucherView], summary="[discount.manual] Danh sách voucher")
@router.get("/", response_model=Page[VoucherView], include_in_schema=False)
async def list_vouchers(
    user: VoucherManager, db: DbSession,
    status_: Optional[str] = Query(None, alias="status", pattern="^(ACTIVE|INACTIVE|EXPIRED)$"),
    q: Optional[str] = Query(None, max_length=100),
    limit: int = Query(50, ge=1, le=200),
    cursor: Optional[str] = None,
):
    limit, offset = clamp_limit(limit), decode_cursor(cursor)
    rows, total = await VoucherService.list(db, user, status_, q, limit, offset)
    return build_page([to_view(v) for v in rows], limit, offset, total)


@router.post("", response_model=VoucherView, status_code=status.HTTP_201_CREATED,
             summary="[discount.manual] Tạo voucher")
@router.post("/", response_model=VoucherView, status_code=status.HTTP_201_CREATED, include_in_schema=False)
async def create_voucher(payload: VoucherCreate, user: VoucherManager, db: DbSession):
    return to_view(await VoucherService.create(db, user, payload))


# Declared before "/{voucher_id}" routes so the literal paths win.
@router.get("/available", response_model=list[VoucherAvailable],
            summary="[sale.create] Voucher đang hiệu lực cho giỏ hiện tại (kèm số giảm ước tính, không lộ thông tin quản trị)")
async def available_vouchers(
    user: SaleCreator, db: DbSession,
    order_amount: int = Query(..., ge=0, le=999_999_999_999, description="Tổng tiền hàng của giỏ (VNĐ)"),
    customer_id: Optional[uuid.UUID] = None,
):
    return await VoucherService.available(db, user, order_amount, customer_id)


@router.post("/validate", response_model=VoucherValidateResponse,
             summary="[sale.create] Kiểm tra voucher trước khi bán (chỉ tính, không tiêu thụ lượt)")
async def validate_voucher(payload: VoucherValidateRequest, user: SaleCreator, db: DbSession):
    return await VoucherService.validate(db, user, payload)


@router.get("/{voucher_id}", response_model=VoucherView, summary="[discount.manual] Chi tiết voucher")
async def get_voucher(voucher_id: uuid.UUID, user: VoucherManager, db: DbSession):
    return to_view(await VoucherService.get(db, user, voucher_id))


@router.patch("/{voucher_id}", response_model=VoucherView, summary="[discount.manual] Sửa / ngừng voucher")
async def update_voucher(voucher_id: uuid.UUID, payload: VoucherUpdate, user: VoucherManager, db: DbSession):
    return to_view(await VoucherService.update(db, user, voucher_id, payload))


@router.delete("/{voucher_id}", status_code=status.HTTP_204_NO_CONTENT,
               summary="[discount.manual] Xóa voucher chưa từng được dùng")
async def delete_voucher(voucher_id: uuid.UUID, user: VoucherManager, db: DbSession):
    await VoucherService.delete(db, user, voucher_id)
    return Response(status_code=status.HTTP_204_NO_CONTENT)
