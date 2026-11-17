"""Router of the e-invoice endpoints `/tax/einvoices` (ADR 7.3), mounted on the `/tax` router by `modules/tax/__init__`.

Reads need `tax.view` or `tax.manage`; writes need `tax.manage` and a writable store (expired subscriptions get 403
SUBSCRIPTION_READ_ONLY). The background worker is not affected by the subscription.
"""
from __future__ import annotations

import uuid
from datetime import date, timedelta
from typing import Annotated, Optional

from fastapi import APIRouter, Depends, Header, Query

from app.core.db_snapshot import begin_snapshot
from app.core.errors import AppError, validation_error
from app.core.pagination import MAX_LIMIT
from app.db.enum import EinvoiceKind, EinvoiceStatus
from app.modules.tax.api.deps import DbSession, TaxManager, TaxViewer, WritableStore
from app.modules.tax.api.einvoice_schemas import (
    EinvoiceDetailOut, EinvoicePage, MissingOut, ReconciliationOut, RegistrationOut, RetryOut,
)
from app.modules.tax.einvoice import queries, service
from app.modules.tax.einvoice.factory import get_provider
from app.modules.tax.einvoice.provider import EinvoiceProvider
from app.modules.tax.einvoice.reconciliation import reconcile
from app.modules.tax.service.inputs import check_tax_year
from app.services.ledger import utcnow, vn_date

router = APIRouter(prefix="/einvoices", tags=["Hóa đơn điện tử (M11)"])
DeviceId = Annotated[Optional[str], Header(alias="X-Device-Id", max_length=100)]
Provider = Annotated[Optional[EinvoiceProvider], Depends(get_provider)]
MAX_MISSING_DAYS = 366


@router.get("", response_model=EinvoicePage, summary="Danh sách hóa đơn điện tử")
async def list_einvoices(
    user: TaxViewer, db: DbSession, status: Optional[EinvoiceStatus] = None, kind: Optional[EinvoiceKind] = None,
    limit: int = Query(50, ge=1, le=MAX_LIMIT), cursor: Optional[str] = None,
):
    store_id = user.store_id
    await begin_snapshot(db)
    return await queries.list_einvoices(db, store_id, status=status.value if status else None,
                                        kind=kind.value if kind else None, limit=limit, cursor=cursor, now=utcnow())


@router.get("/missing", response_model=MissingOut, summary="Hóa đơn bán chưa có hóa đơn điện tử đã phát hành")
async def get_missing(
    user: TaxViewer, db: DbSession, from_: Annotated[Optional[date], Query(alias="from")] = None,
    to: Optional[date] = None,
):
    store_id, now = user.store_id, utcnow()
    today = vn_date(now)
    start, end = from_ or date(today.year, 1, 1), to or today
    if end < start:
        raise validation_error("to", "to phải không trước from")
    if (end - start) > timedelta(days=MAX_MISSING_DAYS):
        raise validation_error("to", f"Khoảng thời gian tối đa {MAX_MISSING_DAYS} ngày")
    await begin_snapshot(db)
    return await queries.list_missing(db, store_id, start, end, today, now)


@router.get("/registration", response_model=RegistrationOut, summary="Trạng thái đăng ký hóa đơn điện tử")
async def get_registration(user: TaxViewer, db: DbSession):
    store_id = user.store_id
    await begin_snapshot(db)
    return await queries.registration_view(db, store_id, vn_date(utcnow()))


@router.post("/registration", response_model=RegistrationOut, summary="Đăng ký hóa đơn điện tử với nhà cung cấp")
async def post_registration(
    user: TaxManager, _writable: WritableStore, db: DbSession, provider: Provider, device_id: DeviceId = None,
):
    store_id, now = user.store_id, utcnow()
    await service.register_store(db, user, provider, device_id, now)
    return await queries.registration_view(db, store_id, vn_date(now))


@router.get("/reconciliation", response_model=ReconciliationOut,
            summary="Đối chiếu doanh thu POS với hóa đơn điện tử đã phát hành trong quý")
async def get_reconciliation(
    user: TaxViewer, db: DbSession, provider: Provider, tax_year: int = Query(...), quarter: int = Query(..., ge=1, le=4),
):
    store_id = user.store_id
    check_tax_year(tax_year)
    # reconcile opens its own snapshot AFTER the provider call (no transaction is held across HTTP)
    return await reconcile(db, store_id, provider, tax_year, quarter, utcnow())


@router.get("/{einvoice_id}", response_model=EinvoiceDetailOut, summary="Chi tiết một hóa đơn điện tử")
async def get_einvoice(einvoice_id: uuid.UUID, user: TaxViewer, db: DbSession):
    store_id = user.store_id
    await begin_snapshot(db)
    return await queries.get_einvoice(db, store_id, einvoice_id, utcnow())


@router.post("/{einvoice_id}/retry", response_model=RetryOut, summary="Gửi lại hóa đơn điện tử")
async def retry_einvoice(
    einvoice_id: uuid.UUID, user: TaxManager, _writable: WritableStore, db: DbSession, device_id: DeviceId = None,
):
    return await service.retry_einvoice(db, user, einvoice_id, device_id, utcnow())
