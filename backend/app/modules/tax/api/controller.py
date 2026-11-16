"""Router M11 `/tax` (ADR-M11-0001 7.3): bộ luật (S2), chứng từ chi phí (S3), tổng quan năm và hồ sơ thuế (S4)."""
from __future__ import annotations

import uuid
from datetime import date
from typing import Annotated, Optional

from fastapi import APIRouter, Header, Query

from app.core.db_snapshot import begin_snapshot
from app.core.errors import AppError
from app.modules.expenses.schemas import ExpenseDetail, ExpenseTaxDocumentRequest
from app.modules.tax.api.deps import DbSession, TaxManager, TaxViewer, WritableStore
from app.modules.tax.api.presenters import to_rule_set_view
from app.modules.tax.api.schemas import ProfileOut, ProfileUpdateRequest, RuleSetOut, SummaryOut
from app.modules.tax.rules.repository import find_active_rule_set
from app.modules.tax.service.document import update_expense_document
from app.modules.tax.service.profile import ProfileChange, get_profile, put_profile
from app.modules.tax.service.summary import build_summary
from app.services.ledger import utcnow, vn_date

router = APIRouter(prefix="/tax", tags=["Thuế (M11)"])
DeviceId = Annotated[Optional[str], Header(alias="X-Device-Id", max_length=100)]


def _today() -> date:
    return vn_date(utcnow())


@router.get("/rule-sets/current", response_model=RuleSetOut, summary="Bộ luật thuế đang hiệu lực")
async def get_current_rule_set(user: TaxViewer, db: DbSession, on_date: Optional[date] = Query(None, alias="date")):
    day = on_date or _today()
    rule_set = await find_active_rule_set(db, day)
    if rule_set is None:
        raise AppError("TAX_RULE_SET_NOT_FOUND", "Không có bộ luật thuế hiệu lực cho ngày này", 404,
                       {"date": day.isoformat()})
    return to_rule_set_view(rule_set)


@router.get("/summary", response_model=SummaryOut, summary="Tổng quan thuế của một năm")
async def get_summary(user: TaxViewer, db: DbSession, year: int = Query(...)):
    store_id = user.store_id  # đọc trước: begin_snapshot làm hết hiệu lực các đối tượng đã nạp
    await begin_snapshot(db)
    return await build_summary(db, store_id, year, _today())


@router.get("/profiles/{year}", response_model=ProfileOut, summary="Hồ sơ thuế của một năm")
async def get_tax_profile(year: int, user: TaxViewer, db: DbSession):
    store_id = user.store_id
    await begin_snapshot(db)
    return await get_profile(db, store_id, year, _today())


@router.put("/profiles/{year}", response_model=ProfileOut, summary="Thêm hoặc cập nhật hồ sơ thuế của một năm")
async def put_tax_profile(
    year: int, data: ProfileUpdateRequest, user: TaxManager, _writable: WritableStore, db: DbSession,
    device_id: DeviceId = None,
):
    store_id = user.store_id  # đọc trước: commit làm hết hiệu lực đối tượng `user`
    await put_profile(db, user, year, ProfileChange(**data.model_dump()), device_id)
    return await get_profile(db, store_id, year, _today())


@router.put("/expenses/{expense_id}/document", response_model=ExpenseDetail,
            summary="Cập nhật chứng từ thuế và nhóm chi phí của phiếu chi")
async def put_expense_document(
    expense_id: uuid.UUID, data: ExpenseTaxDocumentRequest, user: TaxManager, _writable: WritableStore,
    db: DbSession, device_id: DeviceId = None,
):
    return await update_expense_document(db, user, expense_id, data, device_id)
