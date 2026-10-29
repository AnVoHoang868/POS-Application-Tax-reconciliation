from __future__ import annotations

import uuid
from datetime import date
from typing import Annotated, Optional
from fastapi import APIRouter, Depends, Query, Response, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.pagination import Page, build_page, clamp_limit, decode_cursor
from app.db.enum import ImportReceiptStatus
from app.db.models.user import User
from app.dependencies.auth import require_any_permission, require_permission
from app.dependencies.db import get_db
from app.modules.accounts.schemas import AccountOption
from app.modules.accounts.service import AccountService
from app.modules.import_receipts.schemas import (
    ImportReceiptCreate,
    ImportReceiptCancelRequest,
    ImportReceiptResponse,
    ImportReceiptDetailResponse,
)
from app.modules.import_receipts.service import ImportReceiptService

router = APIRouter(prefix="/import-receipts", tags=["Import Receipts (Phiếu nhập kho)"])

# Xem phiếu nhập: người lập phiếu hoặc người trả nợ NCC; lập/hủy: chỉ `import.create` (roadmap 6.3 mục 3)
ReceiptReader = Annotated[User, Depends(require_any_permission("import.create", "debt.pay"))]
ReceiptWriter = Annotated[User, Depends(require_permission("import.create"))]
DbSession = Annotated[AsyncSession, Depends(get_db)]


@router.get("", response_model=Page[ImportReceiptResponse], summary="Danh sách phiếu nhập kho")
@router.get("/", response_model=Page[ImportReceiptResponse], include_in_schema=False)
async def list_import_receipts(
    current_user: ReceiptReader,
    db: DbSession,
    supplier_id: Optional[uuid.UUID] = Query(None),
    receipt_status: Optional[ImportReceiptStatus] = Query(None, alias="status"),
    from_date: Optional[date] = Query(None, alias="from", description="Từ ngày nhập (YYYY-MM-DD, giờ Việt Nam)"),
    to_date: Optional[date] = Query(None, alias="to", description="Đến ngày nhập (YYYY-MM-DD, giờ Việt Nam)"),
    q: Optional[str] = Query(None, description="Tìm theo mã phiếu"),
    limit: int = Query(50, ge=1, le=200),
    cursor: Optional[str] = None,
):
    """Quyền: `import.create` hoặc `debt.pay`. Sắp theo ngày nhập mới nhất trước."""
    limit = clamp_limit(limit)
    offset = decode_cursor(cursor)
    rows, total = await ImportReceiptService.list_receipts(
        db,
        current_user,
        supplier_id=supplier_id,
        status_filter=receipt_status.value if receipt_status else None,
        from_date=from_date,
        to_date=to_date,
        q=q,
        limit=limit + 1,
        offset=offset,
    )
    return build_page([ImportReceiptService.to_response(r) for r in rows], limit, offset, total)



@router.get("/payment-accounts", response_model=list[AccountOption],
            summary="Tài khoản để chọn khi trả ngay phiếu nhập (không kèm số dư)")
async def payment_accounts(current_user: ReceiptWriter, db: DbSession):
    """Quyền: `import.create`. Chỉ tài khoản đang hoạt động của cửa hàng; không trả số dư (người lập phiếu chưa chắc được xem số dư)."""
    return await AccountService.options(db, current_user.store_id, include_inactive=False)

@router.post(
    "",
    response_model=ImportReceiptResponse,
    status_code=status.HTTP_201_CREATED,
    summary="Lập phiếu nhập kho (tăng tồn, giá vốn bình quân, lô, trả ngay, ghi nợ NCC)",
)
@router.post("/", response_model=ImportReceiptResponse, status_code=status.HTTP_201_CREATED, include_in_schema=False)
async def create_import_receipt(
    payload: ImportReceiptCreate,
    response: Response,
    current_user: ReceiptWriter,
    db: DbSession,
):
    """
    Quyền: `import.create` (ADMIN, MANAGER; STAFF khi được ủy quyền).
    - Lần đầu: HTTP 201.
    - Gửi lại cùng `id` và cùng nội dung (mạng chập chờn): HTTP 200, trả phiếu cũ, không nhập lần hai.
    - Cùng `id` khác nội dung: 409 `DUPLICATE_REQUEST`.
    """
    receipt, created = await ImportReceiptService.create_receipt(db, current_user, payload)
    if not created:
        response.status_code = status.HTTP_200_OK
    return ImportReceiptService.to_response(receipt)


@router.get("/{receipt_id}", response_model=ImportReceiptDetailResponse, summary="Chi tiết phiếu nhập (dòng hàng, lô, khoản nợ)")
async def get_import_receipt(receipt_id: uuid.UUID, current_user: ReceiptReader, db: DbSession):
    """Quyền: `import.create` hoặc `debt.pay`."""
    receipt = await ImportReceiptService.get_receipt(db, current_user.store_id, receipt_id)
    return ImportReceiptService.to_detail_response(receipt)


@router.post("/{receipt_id}/cancel", response_model=ImportReceiptResponse, summary="Hủy phiếu nhập kho")
async def cancel_import_receipt(
    receipt_id: uuid.UUID,
    payload: ImportReceiptCancelRequest,
    current_user: ReceiptWriter,
    db: DbSession,
):
    """
    Quyền: `import.create`.
    Chỉ hủy được khi khoản nợ chưa trả đợt nào và hàng của phiếu chưa có xuất kho nào kể từ lúc nhập.
    Bị từ chối: 422 `IMPORT_CANNOT_CANCEL` (`details.reason`: `DEBT_PAID`, `STOCK_CONSUMED`, `ACCOUNT_CLOSED`,
    `TRACK_EXPIRY_CHANGED`);
    phiếu đã hủy: 409 `STATE_CONFLICT`.
    """
    receipt = await ImportReceiptService.cancel_receipt(db, current_user, receipt_id, payload.reason)
    return ImportReceiptService.to_response(receipt)
