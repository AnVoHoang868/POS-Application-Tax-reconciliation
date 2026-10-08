from uuid import UUID
from typing import List, Optional
from fastapi import APIRouter, Depends, HTTPException, Query, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.dependencies.db import get_db
from app.core.responses import ApiResponse, ok
from app.modules.orders.schemas import OrderCreate, OrderResponse, VietQRResponse
from app.modules.orders.service import OrderService

router = APIRouter(prefix="/orders", tags=["Orders & POS"])


@router.post("/", response_model=ApiResponse[OrderResponse], status_code=status.HTTP_201_CREATED)
async def create_order(
    payload: OrderCreate,
    db: AsyncSession = Depends(get_db),
):
    return ok(await OrderService.create_order(db, payload), message="Tạo đơn hàng thành công.")


@router.get("/", response_model=ApiResponse[List[OrderResponse]])
async def list_orders(
    status_filter: Optional[str] = Query(None, alias="status"),
    limit: int = Query(50, ge=1, le=200),
    offset: int = Query(0, ge=0),
    db: AsyncSession = Depends(get_db),
):
    return ok(await OrderService.list_orders(db, status_filter, limit, offset))


@router.get("/{order_id}", response_model=ApiResponse[OrderResponse])
async def get_order(
    order_id: UUID,
    db: AsyncSession = Depends(get_db),
):
    order = await OrderService.get_by_id(db, order_id)
    if not order:
        raise HTTPException(status_code=404, detail="Không tìm thấy đơn hàng.")
    return ok(order)


@router.get("/{order_id}/vietqr", response_model=ApiResponse[VietQRResponse])
async def get_order_vietqr(
    order_id: UUID,
    db: AsyncSession = Depends(get_db),
):
    return ok(await OrderService.get_vietqr(db, order_id))
