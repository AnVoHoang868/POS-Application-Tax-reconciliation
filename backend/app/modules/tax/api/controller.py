"""Router M11 `/tax` (ADR-M11-0001 7.3). Có `GET /tax/rule-sets/current` (S2) và `PUT /tax/expenses/{id}/document` (S3)."""
from __future__ import annotations

import uuid
from datetime import date
from typing import Annotated, Optional

from fastapi import APIRouter, Header, Query

from app.core.errors import AppError
from app.modules.expenses.schemas import ExpenseDetail, ExpenseTaxDocumentRequest
from app.modules.expenses.tax_service import set_tax_document
from app.modules.tax.api.deps import DbSession, TaxManager, TaxViewer, WritableStore
from app.modules.tax.api.presenters import to_rule_set_view
from app.modules.tax.api.schemas import RuleSetOut
from app.modules.tax.rules.repository import find_active_rule_set
from app.services.ledger import utcnow, vn_date

router = APIRouter(prefix="/tax", tags=["Thuế (M11)"])


@router.get("/rule-sets/current", response_model=RuleSetOut, summary="Bộ luật thuế đang hiệu lực")
async def get_current_rule_set(user: TaxViewer, db: DbSession, on_date: Optional[date] = Query(None, alias="date")):
    day = on_date or vn_date(utcnow())
    rule_set = await find_active_rule_set(db, day)
    if rule_set is None:
        raise AppError("TAX_RULE_SET_NOT_FOUND", "Không có bộ luật thuế hiệu lực cho ngày này", 404,
                       {"date": day.isoformat()})
    return to_rule_set_view(rule_set)


@router.put("/expenses/{expense_id}/document", response_model=ExpenseDetail,
            summary="Cập nhật chứng từ thuế và nhóm chi phí của phiếu chi")
async def put_expense_document(
    expense_id: uuid.UUID, data: ExpenseTaxDocumentRequest, user: TaxManager, _writable: WritableStore,
    db: DbSession, device_id: Annotated[Optional[str], Header(alias="X-Device-Id", max_length=100)] = None,
):
    return await set_tax_document(db, user, expense_id, data, device_id)
