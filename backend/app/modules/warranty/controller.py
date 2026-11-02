"""Router M6 Bảo hành và tra cứu serial (m6-spec mục 6). Ba endpoint GET, quyền `sale.create`.

Quyền là dependency FastAPI nên 403 luôn thắng 400 (RM 4.2). Không có route ghi: POST/PUT/PATCH/DELETE trả 405.
Không dùng `require_writable_store`: đây là API đọc, thuê bao hết hạn vẫn 200 (BR-SUB-03, mục 3.3).
`q`, `from`, `to`, `status` nhận dạng chuỗi rồi kiểm ở máy chủ để mọi sai lệch đều là 400 VALIDATION_FAILED.
"""
from __future__ import annotations

import uuid
from typing import Annotated, Optional

from fastapi import APIRouter, Depends, Query
from sqlalchemy.ext.asyncio import AsyncSession

from app.db.models.user import User
from app.dependencies.auth import require_permission
from app.dependencies.db import get_db
from app.modules.warranty.rules import DEFAULT_LIMIT, MAX_LIMIT
from app.modules.warranty.schemas import WarrantyItem, WarrantyPage, WarrantySearchPage
from app.modules.warranty.service import WarrantyService
from app.services.ledger import utcnow

router = APIRouter(prefix="/warranty", tags=["Bảo hành (M6)"])

DbSession = Annotated[AsyncSession, Depends(get_db)]
Reader = Annotated[User, Depends(require_permission("sale.create"))]
Limit = Annotated[int, Query(ge=1, le=MAX_LIMIT)]


@router.get("/search", response_model=WarrantySearchPage, summary="Tra cứu theo serial, số điện thoại hoặc mã hóa đơn")
async def search_warranty(user: Reader, db: DbSession, q: Optional[str] = None,
                          limit: Limit = DEFAULT_LIMIT, cursor: Optional[str] = None):
    return await WarrantyService.search(db, user, q=q, limit=limit, cursor=cursor, now=utcnow())


@router.get("", response_model=WarrantyPage, summary="Danh sách máy đã bán theo trạng thái bảo hành")
async def list_warranty(
    user: Reader, db: DbSession, status: Optional[str] = None,
    date_from: Optional[str] = Query(None, alias="from", description="YYYY-MM-DD, giờ Việt Nam, ngày bán"),
    date_to: Optional[str] = Query(None, alias="to", description="YYYY-MM-DD, giờ Việt Nam, ngày bán"),
    limit: Limit = DEFAULT_LIMIT, cursor: Optional[str] = None,
):
    return await WarrantyService.list_items(db, user, status=status, date_from=date_from, date_to=date_to,
                                      limit=limit, cursor=cursor, now=utcnow())


@router.get("/{invoice_detail_id}", response_model=WarrantyItem, summary="Chi tiết một thiết bị đã bán")
async def get_warranty(invoice_detail_id: uuid.UUID, user: Reader, db: DbSession):
    return await WarrantyService.get(db, user, invoice_detail_id, now=utcnow())
