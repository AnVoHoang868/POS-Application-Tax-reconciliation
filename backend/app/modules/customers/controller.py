from __future__ import annotations

import uuid
from typing import Annotated, Optional

from fastapi import APIRouter, Depends, Query, Response, status
from fastapi.encoders import jsonable_encoder
from fastapi.responses import JSONResponse
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.pagination import Page, build_page, clamp_limit, decode_cursor
from app.db.models.user import User
from app.dependencies.auth import CurrentUser, require_permission
from app.dependencies.db import get_db
from app.modules.customers import history
from app.modules.customers.schemas import (
    CustomerCreate, CustomerDetail, CustomerInvoice, CustomerUpdate, CustomerView,
)
from app.modules.customers.service import CustomerService

router = APIRouter(prefix="/customers", tags=["Customers"])

DbSession = Annotated[AsyncSession, Depends(get_db)]
SaleCreator = Annotated[User, Depends(require_permission("sale.create"))]
CustomerManager = Annotated[User, Depends(require_permission("customer.manage"))]


@router.get("", response_model=Page[CustomerView], summary="Danh sách khách hàng (tìm theo tên, SĐT)")
@router.get("/", response_model=Page[CustomerView], include_in_schema=False)
async def list_customers(
    user: CurrentUser, db: DbSession,
    q: Optional[str] = Query(None, max_length=100, description="Tên hoặc một phần số điện thoại"),
    status_: Optional[str] = Query(None, alias="status", pattern="^(ACTIVE|INACTIVE)$"),
    limit: int = Query(50, ge=1, le=200),
    cursor: Optional[str] = None,
):
    limit, offset = clamp_limit(limit), decode_cursor(cursor)
    rows, total = await CustomerService.list(db, user, q, status_, limit, offset)
    return build_page([CustomerView.model_validate(r) for r in rows], limit, offset, total)


@router.post("", response_model=CustomerView, status_code=status.HTTP_201_CREATED,
             summary="[sale.create] Thêm khách hàng (nhập nhanh tại quầy)")
@router.post("/", response_model=CustomerView, status_code=status.HTTP_201_CREATED, include_in_schema=False)
async def create_customer(payload: CustomerCreate, user: SaleCreator, db: DbSession):
    """Gửi lại cùng `id` và cùng nội dung trả 200 với khách đã tạo; khác nội dung trả 409 `DUPLICATE_REQUEST`."""
    customer, created = await CustomerService.create(db, user, payload)
    return JSONResponse(jsonable_encoder(CustomerView.model_validate(customer)), 201 if created else 200)


@router.get("/{customer_id}", response_model=CustomerDetail, summary="Chi tiết khách: điểm, số đơn, tổng đã mua")
async def get_customer(customer_id: uuid.UUID, user: CurrentUser, db: DbSession):
    customer = await CustomerService.get(db, user, customer_id)
    count, total = await history.purchase_stats(db, user.store_id, customer.id)
    return CustomerDetail(**CustomerView.model_validate(customer).model_dump(), order_count=count, total_spent=total)


@router.patch("/{customer_id}", response_model=CustomerView, summary="[sale.create] Sửa khách hàng")
async def update_customer(customer_id: uuid.UUID, payload: CustomerUpdate, user: SaleCreator, db: DbSession):
    return await CustomerService.update(db, user, customer_id, payload)


@router.delete("/{customer_id}", status_code=status.HTTP_204_NO_CONTENT,
               summary="[customer.manage] Xóa mềm khách hàng")
async def delete_customer(customer_id: uuid.UUID, user: CustomerManager, db: DbSession):
    await CustomerService.delete(db, user, customer_id)
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@router.get("/{customer_id}/invoices", response_model=Page[CustomerInvoice], summary="Hóa đơn của khách")
async def customer_invoices(customer_id: uuid.UUID, user: CurrentUser, db: DbSession,
                            limit: int = Query(50, ge=1, le=200), cursor: Optional[str] = None):
    customer = await CustomerService.get(db, user, customer_id)
    limit, offset = clamp_limit(limit), decode_cursor(cursor)
    rows, total = await history.list_invoices(db, user.store_id, customer.id, limit, offset)
    items = [CustomerInvoice(id=i.id, code=i.invoice_code, total_amount=i.payment_amount, status=i.status,
                             created_at=i.created_time, completed_at=i.completed_at) for i in rows]
    return build_page(items, limit, offset, total)
