from __future__ import annotations

import uuid
from datetime import date
from typing import Annotated, Optional
from fastapi import APIRouter, Depends, Query, Response, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.pagination import Page, build_page, clamp_limit, decode_cursor
from app.db.enum import SupplierDebtStatus
from app.db.models.user import User
from app.dependencies.auth import require_permission
from app.dependencies.db import get_db
from app.modules.supplier_debts.schemas import (
    DebtPaymentAccountResponse,
    SupplierDebtDetailResponse,
    SupplierDebtPaymentCreate,
    SupplierDebtPaymentResult,
    SupplierDebtResponse,
    SupplierDebtSummaryResponse,
)
from app.modules.supplier_debts.service import SupplierDebtService, today_vn

router = APIRouter(prefix="/supplier-debts", tags=["Supplier Debts (Nợ nhà cung cấp)"])

# Xem và trả nợ NCC: `debt.pay` (ADMIN, MANAGER); STAFF không truy cập (roadmap 6.7 mục 3)
DebtPayer = Annotated[User, Depends(require_permission("debt.pay"))]
DbSession = Annotated[AsyncSession, Depends(get_db)]


@router.get("", response_model=Page[SupplierDebtResponse], summary="Danh sách khoản nợ nhà cung cấp")
@router.get("/", response_model=Page[SupplierDebtResponse], include_in_schema=False)
async def list_supplier_debts(
    current_user: DebtPayer,
    db: DbSession,
    supplier_id: Optional[uuid.UUID] = Query(None),
    debt_status: Optional[SupplierDebtStatus] = Query(None, alias="status"),
    overdue: Optional[bool] = Query(None, description="true: chỉ khoản quá hạn; false: bỏ khoản quá hạn"),
    due_from: Optional[date] = Query(None, description="Hạn trả từ ngày (YYYY-MM-DD)"),
    due_to: Optional[date] = Query(None, description="Hạn trả đến ngày (YYYY-MM-DD)"),
    limit: int = Query(50, ge=1, le=200),
    cursor: Optional[str] = None,
):
    """
    Quyền: `debt.pay`.
    Mặc định không gồm khoản nợ `CANCELLED` (phiếu nhập đã hủy). Khoản quá hạn đứng đầu danh sách,
    sau đó tới khoản còn nợ, cuối cùng là khoản đã trả.
    """
    limit = clamp_limit(limit)
    offset = decode_cursor(cursor)
    today = today_vn()
    rows, total = await SupplierDebtService.list_debts(
        db,
        current_user,
        today,
        supplier_id=supplier_id,
        status_filter=debt_status.value if debt_status else None,
        overdue=overdue,
        due_from=due_from,
        due_to=due_to,
        limit=limit + 1,
        offset=offset,
    )
    return build_page([SupplierDebtService.to_response(d, today) for d in rows], limit, offset, total)


@router.get("/summary", response_model=SupplierDebtSummaryResponse, summary="Tổng hợp nợ nhà cung cấp")
async def supplier_debt_summary(current_user: DebtPayer, db: DbSession):
    """Quyền: `debt.pay`. Tổng nợ, nợ quá hạn, số nhà cung cấp đang nợ và 5 nhà cung cấp nợ nhiều nhất."""
    return await SupplierDebtService.summary(db, current_user)


@router.get(
    "/payment-accounts",
    response_model=list[DebtPaymentAccountResponse],
    summary="Tài khoản chi trả nợ (không kèm số dư)",
)
async def list_payment_accounts(current_user: DebtPayer, db: DbSession):
    """Quyền: `debt.pay`. Chỉ tài khoản đang hoạt động; không trả số dư. Dùng cho ô chọn tài khoản khi trả nợ."""
    return await SupplierDebtService.payment_accounts(db, current_user.store_id)


@router.get("/{debt_id}", response_model=SupplierDebtDetailResponse, summary="Chi tiết khoản nợ và lịch sử trả")
async def get_supplier_debt(debt_id: uuid.UUID, current_user: DebtPayer, db: DbSession):
    """Quyền: `debt.pay`."""
    debt = await SupplierDebtService.get_debt(db, current_user.store_id, debt_id)
    return SupplierDebtService.to_detail_response(debt)


@router.post(
    "/{debt_id}/payments",
    response_model=SupplierDebtPaymentResult,
    status_code=status.HTTP_201_CREATED,
    summary="Trả nợ nhà cung cấp (một đợt)",
)
async def pay_supplier_debt(
    debt_id: uuid.UUID,
    payload: SupplierDebtPaymentCreate,
    response: Response,
    current_user: DebtPayer,
    db: DbSession,
):
    """
    Quyền: `debt.pay`.
    - Lần đầu: HTTP 201, trả đợt trả và khoản nợ sau cập nhật.
    - Gửi lại cùng `id` và cùng nội dung: HTTP 200, không trừ tiền lần hai.
    - Cùng `id` khác nội dung: 409 `DUPLICATE_REQUEST`.

    Bị từ chối: 422 `DEBT_PAYMENT_EXCEEDS_REMAIN`, 409 `DEBT_ALREADY_PAID`, 409 `STATE_CONFLICT`
    (khoản nợ đã hủy cùng phiếu nhập), 422 `ACCOUNT_CLOSED`, 422 `ACCOUNT_BALANCE_INSUFFICIENT`.
    """
    result, created = await SupplierDebtService.pay(db, current_user, debt_id, payload)
    if not created:
        response.status_code = status.HTTP_200_OK
    return result
