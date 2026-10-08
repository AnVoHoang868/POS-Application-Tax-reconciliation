from __future__ import annotations

from typing import List, Optional
from fastapi import APIRouter, Depends, Query, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.dependencies.db import get_db
from app.core.responses import ApiResponse, ok
from app.dependencies.auth import CurrentAdmin, CurrentManagerOrAdmin
from app.modules.accounts.schemas import (
    AccountCreateRequest,
    AccountUpdateRequest,
    AccountAdjustBalanceRequest,
    AccountResponse,
    AccountSummaryResponse,
    AccountDeleteResponse,
)
from app.modules.accounts.service import AccountService

router = APIRouter(prefix="/accounts", tags=["Accounts & Cashbook (Sổ quỹ)"])


@router.get(
    "/",
    response_model=ApiResponse[List[AccountResponse]],
    summary="Danh sách két tiền mặt và tài khoản ngân hàng",
)
async def list_accounts(
    account_type: Optional[str] = Query(
        None,
        description="Lọc theo loại tài khoản: CASH, BANK, E_WALLET",
    ),
    account_status: Optional[str] = Query(
        None,
        alias="status",
        description="Lọc theo trạng thái: ACTIVE, INACTIVE, CLOSED",
    ),
    current_user: CurrentManagerOrAdmin = None,
    db: AsyncSession = Depends(get_db),
):
    """
    Quyền: ADMIN hoặc MANAGER.
    STAFF bị chặn truy cập (HTTP 403) theo chuẩn phân quyền Roadmap Module 1.
    Trả về danh sách tất cả két tiền mặt, tài khoản ngân hàng và ví điện tử của cửa hàng.
    """
    result = await AccountService.list_accounts(
        db=db,
        current_user=current_user,
        account_type=account_type,
        status_filter=account_status,
    )
    return ok(result)


@router.post(
    "/",
    response_model=ApiResponse[AccountResponse],
    status_code=status.HTTP_201_CREATED,
    summary="Tạo mới tài khoản (CASH, BANK, E_WALLET) kèm số dư ban đầu",
)
async def create_account(
    payload: AccountCreateRequest,
    current_admin: CurrentAdmin,
    db: AsyncSession = Depends(get_db),
):
    """
    Quyền: ADMIN.
    Khai báo két tiền mặt mới hoặc tài khoản ngân hàng nhận tiền từ khách hàng.
    Khởi tạo số dư ban đầu (initial_balance) và gán mặc định cho phương thức thanh toán tương ứng.
    """
    result = await AccountService.create_account(
        db=db,
        current_user=current_admin,
        payload=payload,
    )
    return ok(result, message="Tạo tài khoản thành công.")


@router.get(
    "/summary",
    response_model=ApiResponse[AccountSummaryResponse],
    summary="Tổng hợp số dư các nguồn tiền (Sổ quỹ tiền mặt & Tài khoản ngân hàng)",
)
async def get_accounts_summary(
    current_user: CurrentManagerOrAdmin,
    db: AsyncSession = Depends(get_db),
):
    """
    Quyền: ADMIN hoặc MANAGER.
    Báo cáo tổng số dư hiện có trong két tiền mặt, tài khoản ngân hàng và ví điện tử.
    """
    return ok(await AccountService.get_summary(db=db, current_user=current_user))


@router.get(
    "/{account_id}",
    response_model=ApiResponse[AccountResponse],
    summary="Chi tiết tài khoản sổ quỹ",
)
async def get_account(
    account_id: int,
    current_user: CurrentManagerOrAdmin,
    db: AsyncSession = Depends(get_db),
):
    """
    Quyền: ADMIN hoặc MANAGER.
    Xem thông tin chi tiết một tài khoản sổ quỹ theo ID.
    """
    result = await AccountService.get_account_by_id(
        db=db,
        current_user=current_user,
        account_id=account_id,
    )
    return ok(result)


@router.put(
    "/{account_id}",
    response_model=ApiResponse[AccountResponse],
    summary="Cập nhật toàn bộ thông tin tài khoản sổ quỹ",
)
@router.patch(
    "/{account_id}",
    response_model=ApiResponse[AccountResponse],
    summary="Cập nhật từng phần thông tin tài khoản sổ quỹ",
)
async def update_account(
    account_id: int,
    payload: AccountUpdateRequest,
    current_admin: CurrentAdmin,
    db: AsyncSession = Depends(get_db),
):
    """
    Quyền: ADMIN.
    Cập nhật tên gọi, số tài khoản, tên ngân hàng, chi nhánh hoặc trạng thái tài khoản.
    """
    result = await AccountService.update_account(
        db=db,
        current_user=current_admin,
        account_id=account_id,
        payload=payload,
    )
    return ok(result, message="Cập nhật tài khoản thành công.")


@router.post(
    "/{account_id}/adjust",
    response_model=ApiResponse[AccountResponse],
    summary="Điều chỉnh số dư sổ quỹ (Kiểm kê quỹ / Đối soát thực tế)",
)
async def adjust_account_balance(
    account_id: int,
    payload: AccountAdjustBalanceRequest,
    current_admin: CurrentAdmin,
    db: AsyncSession = Depends(get_db),
):
    """
    Quyền: ADMIN.
    Cân đối lại số dư thực tế trong két hoặc tài khoản ngân hàng sau khi kiểm kê.
    Lưu nhật ký kiểm kê và chênh lệch vào Audit Log.
    """
    result = await AccountService.adjust_balance(
        db=db,
        current_user=current_admin,
        account_id=account_id,
        payload=payload,
    )
    return ok(result, message="Điều chỉnh số dư thành công.")


@router.delete(
    "/{account_id}",
    response_model=ApiResponse[AccountDeleteResponse],
    summary="Đóng / Khóa tài khoản sổ quỹ",
)
async def close_account(
    account_id: int,
    current_admin: CurrentAdmin,
    db: AsyncSession = Depends(get_db),
):
    """
    Quyền: ADMIN.
    Chuyển trạng thái tài khoản sang CLOSED nhằm đảm bảo toàn vẹn dữ liệu cho sổ sách kế toán.
    """
    account = await AccountService.close_account(
        db=db,
        current_user=current_admin,
        account_id=account_id,
    )
    return ok(AccountDeleteResponse(
        message=f"Đã đóng tài khoản '{account.name}' thành công.",
        account_id=account.id,
        status=account.status,
    ), message=f"Đã đóng tài khoản '{account.name}' thành công.")
