from uuid import UUID
from typing import List, Optional
from fastapi import APIRouter, Depends, Query
from sqlalchemy.ext.asyncio import AsyncSession

from app.dependencies.db import get_db
from app.core.responses import ApiResponse, ok
from app.modules.reconciliation.schemas import (
    SettlementLedgerResponse,
    ReconciliationExceptionResponse,
    ExceptionResolveRequest,
)
from app.modules.reconciliation.service import ReconciliationService

router = APIRouter(prefix="/reconciliation", tags=["Reconciliation"])


@router.get("/ledgers", response_model=ApiResponse[List[SettlementLedgerResponse]])
async def list_settlement_ledgers(
    is_reconciled: Optional[bool] = Query(None),
    limit: int = Query(50, ge=1, le=200),
    offset: int = Query(0, ge=0),
    db: AsyncSession = Depends(get_db),
):
    return ok(await ReconciliationService.list_ledgers(db, is_reconciled, limit, offset))


@router.get("/exceptions", response_model=ApiResponse[List[ReconciliationExceptionResponse]])
async def list_reconciliation_exceptions(
    status_filter: Optional[str] = Query(None, alias="status"),
    limit: int = Query(50, ge=1, le=200),
    offset: int = Query(0, ge=0),
    db: AsyncSession = Depends(get_db),
):
    return ok(await ReconciliationService.list_exceptions(db, status_filter, limit, offset))


@router.post("/exceptions/{exception_id}/resolve", response_model=ApiResponse[ReconciliationExceptionResponse])
async def resolve_exception(
    exception_id: UUID,
    payload: ExceptionResolveRequest,
    db: AsyncSession = Depends(get_db),
):
    return ok(await ReconciliationService.resolve_exception(
        db, exception_id, payload.status, payload.note
    ))
