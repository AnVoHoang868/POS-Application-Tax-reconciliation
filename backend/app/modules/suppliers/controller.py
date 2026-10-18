from __future__ import annotations

from typing import Annotated, Optional
from fastapi import APIRouter, Depends, Path, Query, Response, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.limits import MAX_BIGINT_ID
from app.core.pagination import Page, clamp_limit, decode_cursor
from app.db.enum import SupplierStatus
from app.db.models.user import User
from app.dependencies.auth import require_any_permission, require_permission
from app.dependencies.db import get_db
from app.modules.suppliers.schemas import (
    SupplierCreate,
    SupplierUpdate,
    SupplierResponse,
    SupplierDetailResponse,
)
from app.modules.suppliers.service import SupplierService

router = APIRouter(prefix="/suppliers", tags=["Suppliers (Nhà cung cấp)"])

# Xem NCC: người lập phiếu nhập hoặc người trả nợ; ghi: chỉ người lập phiếu nhập (roadmap 6.3 mục 3)
SupplierReader = Annotated[User, Depends(require_any_permission("import.create", "debt.pay"))]
SupplierWriter = Annotated[User, Depends(require_permission("import.create"))]
DbSession = Annotated[AsyncSession, Depends(get_db)]
# Ngoài khoảng BIGINT thì asyncpg báo lỗi tràn (500) thay vì 404
SupplierId = Annotated[int, Path(ge=1, le=MAX_BIGINT_ID)]


@router.get("", response_model=Page[SupplierResponse], summary="Danh sách nhà cung cấp (kèm công nợ hiện tại)")
@router.get("/", response_model=Page[SupplierResponse], include_in_schema=False)
async def list_suppliers(
    current_user: SupplierReader,
    db: DbSession,
    q: Optional[str] = Query(None, description="Tìm theo tên hoặc số điện thoại"),
    supplier_status: Optional[SupplierStatus] = Query(None, alias="status"),
    has_debt: Optional[bool] = None,
    limit: int = Query(50, ge=1, le=200),
    cursor: Optional[str] = None,
):
    """
    Quyền: `import.create` hoặc `debt.pay`.
    Ô chọn NCC khi lập phiếu nhập dùng `?status=ACTIVE`.
    """
    return await SupplierService.list_suppliers(
        db,
        current_user,
        q=q,
        status_filter=supplier_status.value if supplier_status else None,
        has_debt=has_debt,
        limit=clamp_limit(limit),
        offset=decode_cursor(cursor),
    )


@router.post("", response_model=SupplierResponse, status_code=status.HTTP_201_CREATED, summary="Tạo nhà cung cấp")
@router.post("/", response_model=SupplierResponse, status_code=status.HTTP_201_CREATED, include_in_schema=False)
async def create_supplier(payload: SupplierCreate, current_user: SupplierWriter, db: DbSession):
    """Quyền: `import.create`."""
    return await SupplierService.create_supplier(db, current_user, payload)


@router.get("/{supplier_id}", response_model=SupplierDetailResponse, summary="Chi tiết nhà cung cấp, phiếu nhập gần đây và công nợ")
async def get_supplier(supplier_id: SupplierId, current_user: SupplierReader, db: DbSession):
    """Quyền: `import.create` hoặc `debt.pay`."""
    return await SupplierService.get_detail(db, current_user, supplier_id)


@router.patch("/{supplier_id}", response_model=SupplierResponse, summary="Cập nhật nhà cung cấp / chuyển trạng thái")
async def update_supplier(supplier_id: SupplierId, payload: SupplierUpdate, current_user: SupplierWriter, db: DbSession):
    """
    Quyền: `import.create`.
    Chuyển `INACTIVE` (ngừng hợp tác) được phép kể cả khi còn nợ; NCC INACTIVE không lập được phiếu nhập mới.
    """
    return await SupplierService.update_supplier(db, current_user, supplier_id, payload)


@router.delete("/{supplier_id}", status_code=status.HTTP_204_NO_CONTENT, summary="Xóa mềm nhà cung cấp")
async def delete_supplier(supplier_id: SupplierId, current_user: SupplierWriter, db: DbSession):
    """
    Quyền: `import.create`.
    Bị chặn khi NCC còn nợ (`SUPPLIER_HAS_DEBT`) hoặc đã có phiếu nhập hoàn tất (`SUPPLIER_HAS_RECEIPTS`).
    """
    await SupplierService.delete_supplier(db, current_user, supplier_id)
    return Response(status_code=status.HTTP_204_NO_CONTENT)
