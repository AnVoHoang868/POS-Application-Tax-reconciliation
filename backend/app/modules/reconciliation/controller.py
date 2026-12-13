"""Router M10 Đối soát ngân hàng (roadmap 6.10). Mọi API cần cờ `reconciliation.manage` (chỉ ADMIN) và tính năng
`BANK_RECONCILIATION` của gói (M12, roadmap 6.10 mục 9)."""
from __future__ import annotations

import uuid
from datetime import date
from typing import Annotated, Optional

from fastapi import APIRouter, Depends, File, Form, Query, Response, UploadFile, status
from pydantic import ValidationError
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError, validation_error
from app.db.enum import BankTxnType, ProcessingStatus, ReconciliationResult
from app.db.models.user import User
from app.dependencies.auth import require_permission, require_writable_store
from app.dependencies.db import get_db
from app.modules.reconciliation.bridge import build_period_bridge
from app.modules.reconciliation.schemas import (
    BankTransactionPage, ColumnMapping, Dashboard, ImportMappingRequest, ImportSummary,
    ManualBankTransactionRequest, PeriodBridge, ReconciliationDetail, ResolveRequest, UnverifiedPaymentPage,
)
from app.modules.reconciliation.service import ReconciliationService
from app.services.ledger import utcnow
from app.modules.reconciliation.statement import MAX_FILE_BYTES
from app.services.entitlements import ensure_feature

TAGS = ["Đối soát ngân hàng (M10)"]
router = APIRouter(prefix="/reconciliation", tags=TAGS)
bank_transactions_router = APIRouter(prefix="/bank-transactions", tags=TAGS)

RECONCILIATION_FEATURE = "BANK_RECONCILIATION"
DbSession = Annotated[AsyncSession, Depends(get_db)]


async def _manager(user: Annotated[User, Depends(require_permission("reconciliation.manage"))],
                   db: DbSession) -> User:
    """`reconciliation.manage` first (403 PERMISSION_DENIED), then the plan feature (403 ENTITLEMENT_REQUIRED)."""
    await ensure_feature(db, user.store_id, RECONCILIATION_FEATURE)
    return user


Manager = Annotated[User, Depends(_manager)]
# Declared AFTER `user` so the permission check (403) wins over the read-only plan check
WritableStore = Annotated[User, Depends(require_writable_store)]
Limit = Annotated[int, Query(ge=1, le=200)]
FromDate = Annotated[Optional[date], Query(alias="from", description="YYYY-MM-DD, giờ Việt Nam")]
ToDate = Annotated[Optional[date], Query(alias="to", description="YYYY-MM-DD, giờ Việt Nam")]


# ----------------------------------------------------------------------------- nhập sao kê
@router.post("/imports", response_model=ImportSummary, summary="Nhập sao kê Excel/CSV (xem trước rồi ghi)")
async def import_statement(
    user: Manager, _writable: WritableStore, db: DbSession,
    file: UploadFile = File(...), import_batch_id: uuid.UUID = Form(...), account_id: uuid.UUID = Form(...),
    mapping: Optional[str] = Form(None, description="JSON của ColumnMapping; bỏ trống để dùng cấu hình đã lưu"),
    dry_run: bool = Form(True),
):
    """`dry_run=true` chỉ trả kết quả dự kiến, không ghi. Gửi lại cùng `import_batch_id` đã ghi trả kết quả cũ."""
    content = await file.read(MAX_FILE_BYTES + 1)
    if len(content) > MAX_FILE_BYTES:
        raise AppError("IMPORT_FILE_TOO_LARGE", "Tệp sao kê vượt quá 5 MB.", 413, {"max_bytes": MAX_FILE_BYTES})
    try:
        columns = ColumnMapping.model_validate_json(mapping) if mapping else None
    except ValidationError:
        raise validation_error("mapping", "invalid")
    return await ReconciliationService.import_statement(
        db, user, content=content, filename=file.filename or "", import_batch_id=import_batch_id,
        account_id=account_id, mapping=columns, dry_run=dry_run)


@router.get("/import-mapping", response_model=Optional[ColumnMapping], summary="Cấu hình cột sao kê đã lưu")
async def get_import_mapping(account_id: uuid.UUID, user: Manager, db: DbSession):
    return await ReconciliationService.get_mapping(db, user, account_id)


@router.put("/import-mapping", response_model=ColumnMapping, summary="Lưu cấu hình cột sao kê của tài khoản")
async def put_import_mapping(data: ImportMappingRequest, user: Manager, _writable: WritableStore, db: DbSession):
    return await ReconciliationService.put_mapping(db, user, data.account_id, data.mapping)


@bank_transactions_router.post("", response_model=ReconciliationDetail, status_code=status.HTTP_201_CREATED,
                               summary="Nhập tay một giao dịch ngân hàng")
async def create_bank_transaction(data: ManualBankTransactionRequest, response: Response, user: Manager,
                                  _writable: WritableStore, db: DbSession):
    """201 tạo mới; 200 gửi lại cùng `id` và cùng nội dung; 409 DUPLICATE_REQUEST nếu khác nội dung."""
    result, created = await ReconciliationService.create_manual(db, user, data)
    if not created:
        response.status_code = status.HTTP_200_OK
    return result


# ----------------------------------------------------------------------------- đọc
@bank_transactions_router.get("", response_model=BankTransactionPage, summary="Giao dịch ngân hàng đã nhập")
async def list_bank_transactions(
    user: Manager, db: DbSession, date_from: FromDate = None, date_to: ToDate = None,
    account_id: Optional[uuid.UUID] = None, transaction_type: Optional[BankTxnType] = None,
    import_batch_id: Optional[uuid.UUID] = None, q: Optional[str] = Query(None, max_length=100),
    limit: Limit = 50, cursor: Optional[str] = None,
):
    return await ReconciliationService.list_transactions(
        db, user, only_reconciled=False, account_id=account_id, transaction_type=transaction_type, result=None,
        processing_status=None, date_from=date_from, date_to=date_to, import_batch_id=import_batch_id, q=q,
        limit=limit, cursor=cursor)


@router.get("", response_model=BankTransactionPage, summary="Kết quả đối soát của các khoản tiền vào")
async def list_reconciliations(
    user: Manager, db: DbSession, date_from: FromDate = None, date_to: ToDate = None,
    account_id: Optional[uuid.UUID] = None, result: Optional[ReconciliationResult] = None,
    processing_status: Optional[ProcessingStatus] = None, limit: Limit = 50, cursor: Optional[str] = None,
):
    return await ReconciliationService.list_transactions(
        db, user, only_reconciled=True, account_id=account_id, transaction_type=None, result=result,
        processing_status=processing_status, date_from=date_from, date_to=date_to, import_batch_id=None, q=None,
        limit=limit, cursor=cursor)


@router.get("/unverified-payments", response_model=UnverifiedPaymentPage,
            summary="Khoản xác nhận thủ công quá hạn chưa thấy tiền về")
async def unverified_payments(user: Manager, db: DbSession, limit: Limit = 50, cursor: Optional[str] = None):
    return await ReconciliationService.unverified_payments(db, user, limit=limit, cursor=cursor)


@router.get("/dashboard", response_model=Dashboard, summary="Tổng quan đối soát")
async def dashboard(user: Manager, db: DbSession, date_from: FromDate = None, date_to: ToDate = None):
    return await ReconciliationService.dashboard(db, user, date_from=date_from, date_to=date_to)


@router.get("/period-bridge", response_model=PeriodBridge,
            summary="Bảng đối chiếu nguồn thu của một kỳ (tiền vào sao kê, chuyển khoản theo hóa đơn, độ phủ)")
async def period_bridge(user: Manager, db: DbSession,
                        period: str = Query(..., pattern=r"^\d{4}(-Q[1-4])?$", description="`2026` hoặc `2026-Q3`")):
    """Đọc, không ghi. `declared_revenue` lấy từ bộ thu thập doanh thu của M11 để so với tiền vào trên sao kê."""
    return await build_period_bridge(db, user.store_id, period, now=utcnow())


@router.get("/{reconciliation_id}", response_model=ReconciliationDetail, summary="Chi tiết và gợi ý khớp")
async def get_reconciliation(reconciliation_id: uuid.UUID, user: Manager, db: DbSession):
    return await ReconciliationService.get(db, user, reconciliation_id)


# ----------------------------------------------------------------------------- xử lý sai lệch
@router.post("/{reconciliation_id}/resolve", response_model=ReconciliationDetail, summary="Xử lý sai lệch")
async def resolve(reconciliation_id: uuid.UUID, data: ResolveRequest, user: Manager, _writable: WritableStore,
                  db: DbSession):
    return await ReconciliationService.resolve(db, user, reconciliation_id, data)
