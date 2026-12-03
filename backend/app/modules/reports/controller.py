"""Router M11 Báo cáo quản trị (roadmap 6.11). Chỉ đọc: cờ `report.view` (ADMIN) và tính năng gói `REPORTS`.

Không dùng `require_writable_store`: thuê bao hết hạn vẫn xem được báo cáo (BR-SUB-03). Thứ tự kiểm: token, cờ quyền,
gói, rồi tham số (403 thắng 400).
"""
from __future__ import annotations

import uuid
from datetime import date, datetime
from typing import Annotated, Literal, Optional

from fastapi import APIRouter, Depends, Query
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError
from app.db.enum import PaymentMethod
from app.db.models.user import User
from app.dependencies.auth import permissions_of, require_permission
from app.dependencies.db import get_db
from app.modules.reports.schemas import (
    Cashflow, GroupBy, InventoryValuation, Overview, ProfitLoss, RevenueReport, TopBy, TopProducts,
)
from app.modules.reports.service import ReportService, resolve_range
from app.services.entitlements import ensure_feature
from app.services.ledger import VN_TZ

REPORTS_FEATURE = "REPORTS"
router = APIRouter(prefix="/reports", tags=["Báo cáo quản trị (M11)"])
DbSession = Annotated[AsyncSession, Depends(get_db)]


async def _report_viewer(user: Annotated[User, Depends(require_permission("report.view"))], db: DbSession) -> User:
    """`report.view` first (403 PERMISSION_DENIED), then the plan feature (403 ENTITLEMENT_REQUIRED)."""
    await ensure_feature(db, user.store_id, REPORTS_FEATURE)
    return user


Viewer = Annotated[User, Depends(_report_viewer)]
FromDate = Annotated[Optional[date], Query(alias="from", description="YYYY-MM-DD, giờ Việt Nam, gồm cả ngày này")]
ToDate = Annotated[Optional[date], Query(alias="to", description="YYYY-MM-DD, giờ Việt Nam, gồm cả ngày này")]


def _today() -> date:
    return datetime.now(VN_TZ).date()


@router.get("/overview", response_model=Overview, response_model_by_alias=True,
            summary="Tổng quan: doanh thu, lãi gộp, dòng tiền, cảnh báo")
async def overview(user: Viewer, db: DbSession, from_: FromDate = None, to: ToDate = None):
    """Mặc định hôm nay. Các số cảnh báo là trạng thái hiện tại, không theo khoảng from..to."""
    today = _today()
    d_from, d_to = resolve_range(from_, to, today)
    return await ReportService.overview(db, user.store_id, d_from, d_to, today)


@router.get("/revenue", response_model=RevenueReport, response_model_by_alias=True,
            summary="Doanh thu theo ngày, tuần (thứ Hai) hoặc tháng")
async def revenue(user: Viewer, db: DbSession, from_: FromDate = None, to: ToDate = None,
                  group_by: GroupBy = "day", payment_method: Optional[PaymentMethod] = None,
                  created_by: Optional[uuid.UUID] = None):
    d_from, d_to = resolve_range(from_, to, _today())
    return await ReportService.revenue(
        db, user.store_id, d_from, d_to, group_by,
        payment_method=payment_method.value if payment_method else None, created_by=created_by)


@router.get("/top-products", response_model=TopProducts, summary="Sản phẩm bán chạy")
async def top_products(user: Viewer, db: DbSession, from_: FromDate = None, to: ToDate = None,
                       limit: Annotated[int, Query(ge=1, le=50)] = 10, by: TopBy = "quantity"):
    """`profit` chỉ có khi người gọi có quyền xem giá vốn (`product.write`); xếp theo `profit` cần quyền này."""
    can_see_cost = "product.write" in permissions_of(user)
    if by == "profit" and not can_see_cost:
        raise AppError("PERMISSION_DENIED", "Bạn không có quyền xem giá vốn", 403, {"required": ["product.write"]})
    d_from, d_to = resolve_range(from_, to, _today())
    return await ReportService.top_products(db, user.store_id, d_from, d_to, limit=limit, by=by,
                                            with_profit=can_see_cost)


@router.get("/profit-loss", response_model=ProfitLoss, response_model_by_alias=True, summary="Lãi lỗ quản trị")
async def profit_loss(user: Viewer, db: DbSession, from_: FromDate = None, to: ToDate = None):
    d_from, d_to = resolve_range(from_, to, _today())
    return await ReportService.profit_loss(db, user.store_id, d_from, d_to)


@router.get("/cashflow", response_model=Cashflow, response_model_by_alias=True,
            summary="Dòng tiền thực nhận theo ngày và phương thức")
async def cashflow(user: Viewer, db: DbSession, from_: FromDate = None, to: ToDate = None):
    d_from, d_to = resolve_range(from_, to, _today())
    return await ReportService.cashflow(db, user.store_id, d_from, d_to)


@router.get("/inventory-valuation", response_model=InventoryValuation, summary="Giá trị tồn kho theo giá vốn bình quân")
async def inventory_valuation(user: Viewer, db: DbSession, limit: Annotated[int, Query(ge=1, le=200)] = 50,
                              cursor: Optional[str] = None, include_zero: bool = False,
                              stock_filter: Literal["all", "low", "out"] = "all",
                              search: Annotated[Optional[str], Query(max_length=100)] = None):
    return await ReportService.inventory_valuation(db, user.store_id, limit=limit, cursor=cursor,
                                                   include_zero=include_zero, stock_filter=stock_filter, search=search)
