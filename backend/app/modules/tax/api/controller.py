"""Router M11 `/tax` (ADR-M11-0001 7.3): bộ luật (S2), chứng từ chi phí (S3), tổng quan năm và hồ sơ thuế (S4)."""
from __future__ import annotations

import uuid
from datetime import date
from typing import Annotated, Optional

from fastapi import APIRouter, Header, Query, Response, status

from app.core.db_snapshot import begin_snapshot
from app.core.errors import AppError
from app.core.pagination import MAX_LIMIT
from app.modules.expenses.schemas import ExpenseTaxDocumentRequest
from app.modules.tax.api.books_schemas import ExpenseDocumentOut
from app.modules.tax.api.deps import CostViewer, DbSession, TaxManager, TaxViewer, WritableStore
from app.modules.tax.api.opening_inventory_schemas import OpeningInventoryOut, OpeningInventoryRequest
from app.modules.tax.api.presenters import to_rule_set_view
from app.db.enum import DeclarationStatus
from app.modules.tax.api.schemas import (
    DeclarationOut, DeclarationPage, DeclarationRequest, FinalizeRequest, ProfileOut, ProfileUpdateRequest,
    RuleSetOut, SubmittedRequest, SummaryOut,
)
from app.modules.tax.engine.codes import PeriodType
from app.modules.tax.service.declaration_queries import get_declaration, list_declarations, preview
from app.modules.tax.service.declarations import (
    Submission, WriteContext, amend, finalize, mark_submitted, save_draft,
)
from app.modules.tax.rules.repository import find_active_rule_set
from app.modules.tax.service.document import update_expense_document
from app.modules.tax.service.opening_inventory import (
    OpeningItem, get_opening_inventory, replace_opening_inventory,
)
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


@router.put("/expenses/{expense_id}/document", response_model=ExpenseDocumentOut,
            summary="Cập nhật chứng từ thuế và nhóm chi phí của phiếu chi")
async def put_expense_document(
    expense_id: uuid.UUID, data: ExpenseTaxDocumentRequest, user: TaxManager, _writable: WritableStore,
    db: DbSession, device_id: DeviceId = None,
):
    detail, warnings = await update_expense_document(db, user, expense_id, data, device_id)
    return ExpenseDocumentOut(**detail.model_dump(), warnings=warnings)


# ---------------------------------------------------------------------------
# S5: declarations. Reads run in begin_snapshot; every write is one service transaction, then a snapshot read.
# ---------------------------------------------------------------------------
async def _read_declaration(db, store_id: uuid.UUID, declaration_id: uuid.UUID) -> dict:
    await begin_snapshot(db)
    return await get_declaration(db, store_id, declaration_id, _today())


@router.post("/declarations/preview", response_model=DeclarationOut, summary="Tính nháp tờ khai (không lưu)")
async def preview_declaration(data: DeclarationRequest, user: TaxViewer, db: DbSession):
    spec, store_id = data.to_spec(), user.store_id
    await begin_snapshot(db)
    return await preview(db, store_id, spec, _today())


@router.post("/declarations", response_model=DeclarationOut, status_code=status.HTTP_201_CREATED,
             summary="Tạo bản nháp tờ khai (201) hoặc tính lại bản nháp đang có (200)")
async def create_declaration(
    data: DeclarationRequest, response: Response, user: TaxManager, _writable: WritableStore, db: DbSession,
    device_id: DeviceId = None,
):
    spec, store_id = data.to_spec(), user.store_id
    declaration_id, created = await save_draft(db, WriteContext(user, utcnow(), device_id), spec)
    if not created:
        response.status_code = status.HTTP_200_OK
    return await _read_declaration(db, store_id, declaration_id)


@router.get("/declarations", response_model=DeclarationPage, summary="Danh sách tờ khai")
async def list_tax_declarations(
    user: TaxViewer, db: DbSession, tax_year: Optional[int] = Query(None), period_type: Optional[PeriodType] = None,
    status_: Optional[DeclarationStatus] = Query(None, alias="status"),
    limit: int = Query(50, ge=1, le=MAX_LIMIT), cursor: Optional[str] = None,
):
    store_id = user.store_id
    await begin_snapshot(db)
    return await list_declarations(db, store_id, _today(), tax_year=tax_year, period_type=period_type, status=status_,
                                   limit=limit, cursor=cursor)


@router.get("/declarations/{declaration_id}", response_model=DeclarationOut, summary="Chi tiết tờ khai")
async def get_tax_declaration(declaration_id: uuid.UUID, user: TaxViewer, db: DbSession):
    return await _read_declaration(db, user.store_id, declaration_id)


@router.post("/declarations/{declaration_id}/finalize", response_model=DeclarationOut, summary="Chốt tờ khai")
async def finalize_declaration(
    declaration_id: uuid.UUID, data: FinalizeRequest, user: TaxManager, _writable: WritableStore, db: DbSession,
    device_id: DeviceId = None,
):
    store_id = user.store_id
    await finalize(db, WriteContext(user, utcnow(), device_id), declaration_id, data.inputs_hash)
    return await _read_declaration(db, store_id, declaration_id)


@router.post("/declarations/{declaration_id}/amend", response_model=DeclarationOut,
             status_code=status.HTTP_201_CREATED, summary="Lập tờ khai bổ sung (bản nháp amendment_no + 1)")
async def amend_declaration(
    declaration_id: uuid.UUID, user: TaxManager, _writable: WritableStore, db: DbSession,
    device_id: DeviceId = None,
):
    store_id = user.store_id
    new_id = await amend(db, WriteContext(user, utcnow(), device_id), declaration_id)
    return await _read_declaration(db, store_id, new_id)


@router.post("/declarations/{declaration_id}/submitted", response_model=DeclarationOut,
             summary="Ghi nhận đã nộp tờ khai trên cổng thuế")
async def submit_declaration(
    declaration_id: uuid.UUID, data: SubmittedRequest, user: TaxManager, _writable: WritableStore, db: DbSession,
    device_id: DeviceId = None,
):
    store_id = user.store_id
    await mark_submitted(db, WriteContext(user, utcnow(), device_id), declaration_id,
                         Submission(data.submitted_at, data.submission_ref))
    return await _read_declaration(db, store_id, declaration_id)


# ---------------------------------------------------------------------------
# Opening inventory of the 01/BK-HTK form: GET needs tax.view|manage AND product.write (it holds stock cost);
# PUT needs tax.manage and replaces the whole list of the day.
# ---------------------------------------------------------------------------
@router.get("/opening-inventory/{as_of_date}", response_model=OpeningInventoryOut,
            summary="Tồn kho, máy móc đầu kỳ của một ngày chốt")
async def get_opening_inventory_of_day(as_of_date: date, user: CostViewer, db: DbSession):
    store_id = user.store_id
    await begin_snapshot(db)
    return await get_opening_inventory(db, store_id, as_of_date)


@router.put("/opening-inventory/{as_of_date}", response_model=OpeningInventoryOut,
            summary="Thay toàn bộ danh sách tồn kho, máy móc đầu kỳ của một ngày chốt")
async def put_opening_inventory_of_day(
    as_of_date: date, data: OpeningInventoryRequest, user: TaxManager, _writable: WritableStore, db: DbSession,
    device_id: DeviceId = None,
):
    items = [OpeningItem(i.id, i.item_name, i.unit, i.quantity, i.unit_value, i.type) for i in data.items]
    return await replace_opening_inventory(db, WriteContext(user, utcnow(), device_id), as_of_date, items)
