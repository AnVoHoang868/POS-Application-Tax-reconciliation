"""POST /reconciliation/imports (SPEC M10 7.1, 7.6.1): preview (`dry_run=true`) and write (`dry_run=false`)."""
from __future__ import annotations

import json
from datetime import date
import uuid
from typing import Annotated, Optional

from fastapi import APIRouter, Depends, File, Form, Query, Response, UploadFile
from pydantic import ValidationError
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import validation_error
from app.core.pagination import MAX_LIMIT
from app.db.models.user import User
from app.dependencies.auth import require_permission, require_writable_store
from app.dependencies.db import get_db
from app.modules.reconciliation.importer import ImportRequest, StatementImportService
from app.modules.reconciliation import mapping as mapping_store, queries
from app.modules.reconciliation.manual import ManualTransactionService
from app.modules.reconciliation.mapping import MappingPutRequest
from app.modules.reconciliation.rematch import RematchService
from app.modules.reconciliation.resolution import ResolutionService
from app.modules.reconciliation.schemas import (
    MAX_MAPPING_JSON_BYTES, BankTxnPage, Dashboard, ImportMapping, ImportPreviewResponse, ManualTxnRequest,
    ManualTxnResponse, ReconDetail, ReconPage, RematchRequest, RematchResponse, ResolveRequest, SavedMapping,
    UnverifiedPage,
)
from app.modules.reconciliation.statement.engine import MappingOverride
from app.modules.reconciliation.statement.errors import file_too_large
from app.modules.reconciliation.statement.reader import MAX_FILE_BYTES
from app.services.ledger import utcnow
from app.services.subscription import BANK_RECONCILIATION, ensure_feature

router = APIRouter(prefix="/reconciliation", tags=["Đối soát ngân hàng (nhập sao kê)"])

Reconciler = Annotated[User, Depends(require_permission("reconciliation.manage"))]
WritableStore = Annotated[User, Depends(require_writable_store)]  # declared AFTER the permission guard


async def _entitled(user: Reconciler, db: Annotated[AsyncSession, Depends(get_db)]) -> User:
    """Plan check AFTER the permission guard (ROADMAP 4.2: 401 -> must-change-password -> 403 PERMISSION_DENIED ->
    403 ENTITLEMENT_REQUIRED -> 403 SUBSCRIPTION_READ_ONLY (writes) -> 400 -> business). Applies to every M10 endpoint,
    reads included; an expired subscription keeps the feature (reads stay open, writes are stopped by `WritableStore`)."""
    await ensure_feature(db, user.store_id, BANK_RECONCILIATION)
    return user


Entitled = Annotated[User, Depends(_entitled)]
DbSession = Annotated[AsyncSession, Depends(get_db)]


def _parse_mapping(raw: Optional[str]) -> tuple[Optional[MappingOverride], Optional[dict]]:
    """`mapping` form field -> (override, the JSON as sent). Each invalid part is named (`mapping.columns`, ...)."""
    if raw is None or not raw.strip():
        return None, None
    if len(raw.encode("utf-8")) > MAX_MAPPING_JSON_BYTES:
        raise validation_error("mapping", "Cấu hình cột quá lớn")
    try:
        payload = json.loads(raw)
    except ValueError:
        raise validation_error("mapping", "Cấu hình cột không phải JSON hợp lệ") from None
    try:
        return ImportMapping.model_validate(payload).to_override(), payload
    except ValidationError as exc:
        first = exc.errors()[0]
        loc = ".".join(str(p) for p in first.get("loc", ()))
        raise validation_error(f"mapping.{loc}" if loc else "mapping", "Cấu hình cột không hợp lệ") from None


@router.post("/imports", response_model=ImportPreviewResponse, summary="Nhập sao kê (xem trước hoặc ghi và đối soát)")
async def import_statement(
    user: Entitled, _writable: WritableStore, db: DbSession,
    file: UploadFile = File(..., description=".xlsx hoặc .csv UTF-8, tối đa 5 MB và 5.000 dòng"),
    account_id: uuid.UUID = Form(...),
    import_batch_id: Optional[uuid.UUID] = Form(None),
    dry_run: bool = Form(True),
    mapping: Optional[str] = Form(None),
):
    """
    Quyền: `reconciliation.manage` (chỉ ADMIN), rồi gói `BANK_RECONCILIATION` (`403 ENTITLEMENT_REQUIRED`). `store_id` lấy từ
    token; `account_id` phải là tài khoản BANK của cửa hàng (cửa hàng khác: 404). Cả xem trước lẫn ghi đều bị chặn khi
    thuê bao chỉ đọc (Q-M10-16). Thứ tự chọn cột (ADR D-02): `mapping` gửi kèm > nhận diện chữ ký > cấu hình đã lưu của
    tài khoản (`PUT /reconciliation/import-mapping`) > `422 IMPORT_MAPPING_REQUIRED`.

    `dry_run=true` (mặc định): không ghi bản ghi nào, trả `expected_results` thật (cùng thuật toán khớp với lúc ghi).
    `dry_run=false`: `import_batch_id` bắt buộc (400 nếu thiếu); một giao dịch dữ liệu cho cả lần nhập; khóa theo tài
    khoản (đang có lần nhập khác: `409 IMPORT_IN_PROGRESS`); gửi lại cùng `import_batch_id` và cùng nội dung trả kết quả
    cũ với `replayed=true`, khác nội dung `409 DUPLICATE_REQUEST`. Trả `results` (số đã ghi thật).

    Kích thước thân yêu cầu bị chặn trước khi phân tích multipart (`upload_limit.ImportUploadLimitMiddleware`, 413).
    Dòng có số tiền không đọc được (`AMOUNT_INVALID`, `BOTH_SIDES_SET`, `NO_AMOUNT`, ...) làm từ chối cả tệp
    (`422 IMPORT_FILE_INVALID`, `reason = ROW_MONEY_UNREADABLE`, `details.rows = [{row, reason}]`).
    """
    override, mapping_payload = _parse_mapping(mapping)

    async def load() -> bytes:
        if file.size is not None and file.size > MAX_FILE_BYTES:
            raise file_too_large("FILE_SIZE", max_bytes=MAX_FILE_BYTES)
        data = await file.read(MAX_FILE_BYTES + 1)
        if len(data) > MAX_FILE_BYTES:
            raise file_too_large("FILE_SIZE", max_bytes=MAX_FILE_BYTES)
        return data

    try:
        return await StatementImportService.preview(db, user, ImportRequest(
            account_id=account_id, data_loader=load, import_batch_id=import_batch_id,
            override=override, dry_run=dry_run, mapping_payload=mapping_payload))
    finally:
        await file.close()


# ---------------------------------------------------------------------------------------------------------------------
# Round B2a: resolve and read APIs (SPEC M10 7.6.3 - 7.6.9). All GET: `reconciliation.manage` (ADMIN only), no side
# effect, store from the token. Static paths are declared BEFORE `/{recon_id}` so they are never read as an id.
# ---------------------------------------------------------------------------------------------------------------------
bank_transactions_router = APIRouter(prefix="/bank-transactions", tags=["Đối soát ngân hàng (nhập sao kê)"])

LimitQuery = Annotated[int, Query(ge=1, le=MAX_LIMIT, description="1..200, mặc định 50")]
CursorQuery = Annotated[Optional[str], Query(description="Con trỏ mờ của trang trước")]


@bank_transactions_router.get("", response_model=BankTxnPage, summary="Giao dịch ngân hàng đã nhập")
async def list_bank_transactions(
    user: Entitled, db: DbSession,
    account_id: Optional[uuid.UUID] = None, status: Optional[str] = None, transaction_type: Optional[str] = None,
    from_: Annotated[Optional[date], Query(alias="from")] = None, to: Optional[date] = None,
    import_batch_id: Optional[uuid.UUID] = None,
    q: Annotated[Optional[str], Query(description="1..100 ký tự; tìm trong nội dung và tên đối tác; không ghi log")] = None,
    limit: LimitQuery = 50, cursor: CursorQuery = None,
):
    """`status` = kết quả đối soát hiện hành (`MATCHED`, `UNDERPAID`, `OVERPAID`, `UNMATCHED`, `MANUAL_CONFIRMED`) hoặc
    `NOT_APPLICABLE` (tiền ra). Sắp theo `transaction_time` giảm dần rồi `id`. Số tài khoản đối tác chỉ ở dạng che."""
    return await queries.list_bank_transactions(
        db, user.store_id, account_id=account_id, status=status, transaction_type=transaction_type,
        date_from=from_, date_to=to, import_batch_id=import_batch_id, q=q, limit=limit, cursor=cursor)


@router.get("", response_model=ReconPage, summary="Danh sách kết quả đối soát")
async def list_reconciliations(
    user: Entitled, db: DbSession,
    result: Annotated[Optional[str], Query(description="Một hoặc nhiều giá trị, phân cách bằng dấu phẩy")] = None,
    processing_status: Annotated[Optional[str], Query(description="UNHANDLED, RESOLVED, IGNORED (dấu phẩy)")] = None,
    from_: Annotated[Optional[date], Query(alias="from")] = None, to: Optional[date] = None,
    limit: LimitQuery = 50, cursor: CursorQuery = None,
):
    return await queries.list_reconciliations(
        db, user.store_id, results=queries.parse_csv(result, queries.RESULTS, "result"),
        statuses=queries.parse_csv(processing_status, queries.STATUSES, "processing_status"),
        date_from=from_, date_to=to, limit=limit, cursor=cursor)


@router.get("/unverified-payments", response_model=UnverifiedPage,
            summary="Khoản xác nhận tay quá hạn chưa thấy tiền về")
async def unverified_payments(user: Entitled, db: DbSession, limit: LimitQuery = 50, cursor: CursorQuery = None):
    return await queries.list_unverified(db, user.store_id, limit=limit, cursor=cursor, now=utcnow())


@router.get("/dashboard", response_model=Dashboard, summary="Tổng quan đối soát")
async def reconciliation_dashboard(
    user: Entitled, db: DbSession,
    from_: Annotated[Optional[date], Query(alias="from")] = None, to: Optional[date] = None,
):
    return await queries.dashboard(db, user.store_id, date_from=from_, date_to=to, now=utcnow())


@router.get("/{recon_id:uuid}", response_model=ReconDetail, summary="Chi tiết kết quả đối soát")
async def reconciliation_detail(recon_id: uuid.UUID, user: Entitled, db: DbSession):
    """`{recon_id}` chỉ khớp UUID: chuỗi khác (ví dụ `ledgers`) không có route nên là `404 NOT_FOUND`, không phải 400
    (Q-M10-30). Của cửa hàng khác cũng `404`."""
    return await queries.get_detail(db, user.store_id, recon_id, utcnow())


@router.post("/{recon_id:uuid}/resolve", response_model=ReconDetail, summary="Xử lý sai lệch đối soát")
async def resolve_reconciliation(recon_id: uuid.UUID, body: ResolveRequest, user: Entitled, _writable: WritableStore,
                                 db: DbSession):
    """Mỗi kết quả xử lý một lần (lần hai: 409 `RECONCILIATION_ALREADY_RESOLVED`). `note` 5..500 ký tự sau khi cắt.
    Hành động ngoài bảng 5.5: 422 `RESOLUTION_NOT_ALLOWED`. Trả chi tiết sau xử lý."""
    return await ResolutionService.resolve(db, user, recon_id, body)


# ---------------------------------------------------------------------------------------------------------------------
# Round B2b: import-mapping (7.6.6), rematch (7.6.7), manual entry (7.6.2). Same guard order as above:
# permission -> plan (`Entitled`) -> read-only subscription (writes) -> input -> business.
# ---------------------------------------------------------------------------------------------------------------------
@router.get("/import-mapping", response_model=Optional[SavedMapping],
            summary="Cấu hình cột đã lưu của một tài khoản (hoặc null)")
async def get_import_mapping(user: Entitled, db: DbSession, account_id: uuid.UUID = Query(...)):
    """Chỉ trả cấu hình ĐÃ LƯU của `account_id` hoặc `null`; không có tệp thì không đoán profile (ADR 14.17). Tài khoản của
    cửa hàng khác: 404."""
    return await mapping_store.get_saved(db, user, account_id)


@router.put("/import-mapping", response_model=SavedMapping, summary="Lưu cấu hình cột cho một tài khoản")
async def put_import_mapping(body: MappingPutRequest, user: Entitled, _writable: WritableStore, db: DbSession):
    """Cấu trúc và giới hạn của `mapping` như `POST imports` (tối đa 8 KB; GENERIC phải đủ cột bắt buộc theo
    `amount_mode`). Ghi nguyên tử qua M1 `store_settings.set_nested` kèm một OperationHistory. Đây là đường DUY NHẤT ghi
    khóa `bank_import_mapping` (`PUT /store/settings` đã bỏ khóa này)."""
    return await mapping_store.save(db, user, body)


@router.post("/rematch", response_model=RematchResponse, summary="Khớp lại các giao dịch tiền vào chưa khớp")
async def rematch(user: Entitled, _writable: WritableStore, db: DbSession,
                  body: Optional[RematchRequest] = None):
    """Chỉ giao dịch CREDIT có kết quả `UNMATCHED` chưa xử lý (BR-M10-18); không chạm kết quả khác. Có `account_id`:
    tài khoản đang bị khóa -> `409 IMPORT_IN_PROGRESS`. Không có: mọi tài khoản BANK, tài khoản bị khóa nằm trong
    `skipped_accounts`. Một OperationHistory mỗi lần gọi."""
    return await RematchService.run(db, user, body.account_id if body else None)


@bank_transactions_router.post("", response_model=ManualTxnResponse, status_code=201,
                               summary="Nhập tay một giao dịch ngân hàng")
async def create_bank_transaction(body: ManualTxnRequest, response: Response, user: Entitled,
                                  _writable: WritableStore, db: DbSession):
    """`id` do máy khách sinh (idempotent: gửi lại cùng nội dung `200` + `replayed = true`; khác nội dung hoặc `id` của
    cửa hàng khác `409 DUPLICATE_REQUEST`). Tiền vào khớp ngay và xác nhận qua M5 trong cùng giao dịch, khóa theo tài khoản
    như nhập tệp (`409 IMPORT_IN_PROGRESS`); tiền ra chỉ lưu."""
    record, created = await ManualTransactionService.create(db, user, body)
    if not created:
        response.status_code = 200
    return record
