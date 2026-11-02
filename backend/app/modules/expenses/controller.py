"""Router M9 Thu chi và sổ quỹ (ADR-M9-0001 mục 6, 9.3).

Quyền và gói là dependency FastAPI, nên 403 luôn thắng 400 (RM 4.2). Gọi phương thức không có route
(DELETE danh mục, PATCH/PUT/DELETE phiếu) trả HTTP 405.
"""
from __future__ import annotations

import uuid
from datetime import date
from typing import Annotated, Optional

from fastapi import APIRouter, Depends, Header, Query, Response, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.db.enum import ExpenseCategoryStatus, ExpenseStatus, ExpenseType
from app.db.models.user import User
from app.dependencies.auth import (
    require_balance_viewer, require_category_manager, require_permission, require_writable_store,
)
from app.dependencies.db import get_db
from app.modules.accounts.schemas import AccountOption
from app.modules.accounts.service import AccountService
from app.modules.expenses.categories import CategoryService
from app.modules.expenses.report import ReportService
from app.modules.expenses.schemas import (
    CashbookReport, CategoryCreateRequest, CategoryOut, CategoryPage, CategoryUpdateRequest,
    ExpenseCreateRequest, ExpenseDetail, ExpensePage, ExpenseVoidRequest,
)
from app.modules.expenses.service import ExpenseService
from app.services.ledger import utcnow

categories_router = APIRouter(prefix="/expense-categories", tags=["Thu chi (M9)"])
expenses_router = APIRouter(prefix="/expenses", tags=["Thu chi (M9)"])
cashbook_router = APIRouter(prefix="/cashbook", tags=["Thu chi (M9)"])

DbSession = Annotated[AsyncSession, Depends(get_db)]
Writer = Annotated[User, Depends(require_permission("cashbook.write"))]
CategoryManager = Annotated[User, Depends(require_category_manager)]  # ADMIN, hoặc MANAGER có cashbook.write
Voider = Annotated[User, Depends(require_permission("account.manage"))]
# Báo cáo: cashbook.write VÀ can_view_balances. STAFF được cấp cashbook.write nhận 403 thật ở máy chủ (P-6).
ReportViewer = Annotated[User, Depends(require_balance_viewer)]
_NeedWriter = Depends(require_permission("cashbook.write"))
# Gói chỉ đọc: tham số khai báo SAU `user` (dependency quyền) vì dependencies=[...] của route chạy TRƯỚC tham số
WritableStore = Annotated[User, Depends(require_writable_store)]
DeviceId = Annotated[Optional[str], Header(alias="X-Device-Id", max_length=100)]
Limit = Annotated[int, Query(ge=1, le=200)]


# ----------------------------------------------------------------------------- danh mục
@categories_router.get("", response_model=CategoryPage, summary="Danh sách danh mục thu chi")
async def list_categories(
    user: Writer, db: DbSession, type_: Optional[ExpenseType] = Query(None, alias="type"),
    status_filter: Optional[ExpenseCategoryStatus] = Query(None, alias="status"),
    limit: Limit = 50, cursor: Optional[str] = None,
):
    return await CategoryService.list(db, user, type_=type_, status=status_filter, limit=limit, cursor=cursor)


@categories_router.post("", response_model=CategoryOut, status_code=status.HTTP_201_CREATED,
                        summary="Tạo danh mục thu chi")
async def create_category(data: CategoryCreateRequest, user: CategoryManager, _writable: WritableStore, db: DbSession,
                          device_id: DeviceId = None):
    return await CategoryService.create(db, user, data, device_id)


@categories_router.patch("/{category_id}", response_model=CategoryOut,
                         summary="Sửa tên, cờ trừ thuế, trạng thái danh mục")
async def update_category(category_id: uuid.UUID, data: CategoryUpdateRequest, user: CategoryManager,
                          _writable: WritableStore, db: DbSession,
                          device_id: DeviceId = None):
    return await CategoryService.update(db, user, category_id, data, device_id)


# ----------------------------------------------------------------------------- tài khoản để chọn
@cashbook_router.get("/account-options", response_model=list[AccountOption],
                     summary="Tài khoản để chọn, không có số dư")
async def account_options(user: Writer, db: DbSession, include_inactive: bool = False):
    return await AccountService.options(db, user.store_id, include_inactive)


# ----------------------------------------------------------------------------- phiếu
@expenses_router.post("", response_model=ExpenseDetail, status_code=status.HTTP_201_CREATED,
                      summary="Lập phiếu chi / phiếu thu khác")
async def create_expense(data: ExpenseCreateRequest, response: Response, user: Writer, _writable: WritableStore,
                         db: DbSession,
                         device_id: DeviceId = None):
    """201 lập mới; 200 gửi lại cùng `id` và cùng nội dung; 409 DUPLICATE_REQUEST nếu khác nội dung."""
    received_at = utcnow()  # một lần, ở đầu handler
    result, created = await ExpenseService.create(db, user, data, received_at=received_at, device_id=device_id)
    if not created:
        response.status_code = status.HTTP_200_OK
    return result


@expenses_router.get("", response_model=ExpensePage, summary="Danh sách phiếu thu chi")
async def list_expenses(
    user: Writer, db: DbSession,
    date_from: Optional[date] = Query(None, alias="from", description="YYYY-MM-DD, giờ Việt Nam"),
    date_to: Optional[date] = Query(None, alias="to", description="YYYY-MM-DD, giờ Việt Nam"),
    category_id: Optional[uuid.UUID] = None, account_id: Optional[uuid.UUID] = None,
    type_: Optional[ExpenseType] = Query(None, alias="type"),
    status_filter: Optional[ExpenseStatus] = Query(None, alias="status"),
    limit: Limit = 50, cursor: Optional[str] = None,
):
    return await ExpenseService.list(
        db, user, date_from=date_from, date_to=date_to, category_id=category_id, account_id=account_id,
        type_=type_, status=status_filter, limit=limit, cursor=cursor)


@expenses_router.get("/{expense_id}", response_model=ExpenseDetail, summary="Chi tiết phiếu")
async def get_expense(expense_id: uuid.UUID, user: Writer, db: DbSession):
    return await ExpenseService.get(db, user, expense_id)


@expenses_router.post("/{expense_id}/void", response_model=ExpenseDetail,
                      summary="Hủy phiếu (chỉ ADMIN)")
async def void_expense(expense_id: uuid.UUID, data: ExpenseVoidRequest, user: Voider, _writable: WritableStore,
                       db: DbSession,
                       device_id: DeviceId = None):
    return await ExpenseService.void(db, user, expense_id, data.reason, device_id)


# ----------------------------------------------------------------------------- báo cáo
@cashbook_router.get("/report", response_model=CashbookReport, response_model_by_alias=True,
                     dependencies=[_NeedWriter], summary="Báo cáo sổ quỹ (chỉ người xem được số dư)")
async def cashbook_report(
    user: ReportViewer, db: DbSession,
    date_from: date = Query(..., alias="from", description="YYYY-MM-DD, giờ Việt Nam"),
    date_to: date = Query(..., alias="to", description="YYYY-MM-DD, giờ Việt Nam"),
    account_id: Optional[uuid.UUID] = None, limit: Limit = 50, cursor: Optional[str] = None,
):
    return await ReportService.report(db, user, date_from=date_from, date_to=date_to, account_id=account_id,
                                      limit=limit, cursor=cursor, now=utcnow())
