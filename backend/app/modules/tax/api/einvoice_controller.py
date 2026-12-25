"""Router of the e-invoice endpoints `/tax/einvoices` (ADR 7.3), mounted on the `/tax` router by `modules/tax/__init__`.

Reads need `tax.view` or `tax.manage`; writes need `tax.manage` and a writable store (expired subscriptions get 403
SUBSCRIPTION_READ_ONLY). The background worker is not affected by the subscription, and neither are the registration
endpoints (credentials, provider accounts, POST registration: ADR-M11-0002 O-06).
"""
from __future__ import annotations

import uuid
from datetime import date, timedelta
from typing import Annotated, Optional

from fastapi import APIRouter, Depends, Header, Query, Request, Response

from app.core.config import settings
from app.core.db_snapshot import begin_snapshot
from app.core.errors import AppError, validation_error
from app.core.pagination import MAX_LIMIT
from app.db.enum import EinvoiceKind, EinvoiceStatus
from app.modules.tax.api.deps import DbSession, TaxManager, TaxViewer, WritableStore
from app.modules.tax.api.einvoice_schemas import (
    CredentialsIn, EinvoiceDetailOut, EinvoicePage, MissingOut, ProviderAccountsOut, ReconciliationOut, RegistrationIn,
    AdjustInfoIn, RegistrationOut, ReplaceIn, RetryOut, UsageOut,
)
from app.modules.tax.einvoice import files, queries, service, setup, usage
from app.modules.tax.einvoice.codes import EinvoiceError, SetupStatus
from app.modules.tax.einvoice.setup import Selection
from app.modules.tax.einvoice.factory import get_provider
from app.modules.tax.einvoice.provider import EinvoiceProvider
from app.modules.tax.einvoice.reconciliation import reconcile
from app.modules.tax.service.inputs import check_tax_year
from app.services.ledger import utcnow, vn_date

router = APIRouter(prefix="/einvoices", tags=["Hóa đơn điện tử (M11)"])
DeviceId = Annotated[Optional[str], Header(alias="X-Device-Id", max_length=100)]
Provider = Annotated[Optional[EinvoiceProvider], Depends(get_provider)]
MAX_MISSING_DAYS = 366


"""API: danh sách hóa đơn điện tử"""
@router.get("", response_model=EinvoicePage, summary="Danh sách hóa đơn điện tử")
async def list_einvoices(
    user: TaxViewer, db: DbSession, status: Optional[EinvoiceStatus] = None, kind: Optional[EinvoiceKind] = None,
    limit: int = Query(50, ge=1, le=MAX_LIMIT), cursor: Optional[str] = None,
):
    store_id = user.store_id
    await begin_snapshot(db)
    return await queries.list_einvoices(db, store_id, status=status.value if status else None,
                                        kind=kind.value if kind else None, limit=limit, cursor=cursor, now=utcnow())


"""API: đơn bán còn thiếu hóa đơn"""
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


"""API: trạng thái đăng ký hóa đơn điện tử"""
@router.get("/registration", response_model=RegistrationOut, summary="Trạng thái đăng ký hóa đơn điện tử")
async def get_registration(user: TaxViewer, db: DbSession):
    store_id = user.store_id
    await begin_snapshot(db)
    return await queries.registration_view(db, store_id, vn_date(utcnow()))


"""đổi danh sách tài khoản sang dạng trả về"""
def _accounts_out(snapshot) -> list[dict]:
    return [{"id": a.id, "provider": a.provider, "active": a.active, "tax_authority_approved_date": a.approved_date,
             "templates": [t._asdict() for t in a.templates]} for a in snapshot.accounts]


"""bắt buộc HTTPS khi gửi khóa trên môi trường thật"""
def require_https(request: Request) -> None:
    """Credentials travel only over HTTPS in production (the proxy sets X-Forwarded-Proto)."""
    if settings.ENVIRONMENT.lower() != "production":
        return
    proto = request.headers.get("x-forwarded-proto", request.url.scheme).split(",")[0].strip().lower()
    if proto != "https":
        raise AppError(EinvoiceError.EINVOICE_HTTPS_REQUIRED, "Khóa hóa đơn điện tử chỉ được gửi qua HTTPS", 400)


# O-06 (ADR-M11-0002 14): the registration endpoints do NOT require a writable store. Invoices are a legal duty from sales
# made before the subscription expired, so an expired store can still enter or fix its key (the worker ignores it too).
"""API: đăng ký hoặc đồng bộ với nhà cung cấp"""
@router.post("/registration", response_model=RegistrationOut, summary="Đăng ký hoặc đồng bộ hóa đơn điện tử với nhà cung cấp")
async def post_registration(
    user: TaxManager, db: DbSession, provider: Provider, body: Optional[RegistrationIn] = None, device_id: DeviceId = None,
):
    """Mock: registers as before (the body is ignored). SePay: re-reads the account with the saved key and applies the
    optional choice of account, template and series."""
    store_id, now = user.store_id, utcnow()
    capabilities = getattr(provider, "capabilities", None)  # the legacy mock client has none: it registers synchronously
    if capabilities is not None and not capabilities.sync_registration:
        choice = body or RegistrationIn()
        await setup.sync_registration(db, user, provider, Selection(
            choice.provider_account_id, choice.template_code, choice.invoice_series, choice.seller_store_xid), device_id, now)
    else:
        await service.register_store(db, user, provider, device_id, now)
    return await queries.registration_view(db, store_id, vn_date(now))


"""API: lưu khóa SePay"""
@router.put("/registration/credentials", response_model=RegistrationOut,
            summary="Nhập khóa SePay của cửa hàng (kiểm tra với SePay trước khi lưu)")
async def put_credentials(
    body: CredentialsIn, request: Request, user: TaxManager, db: DbSession, provider: Provider, device_id: DeviceId = None,
):
    require_https(request)
    store_id, now = user.store_id, utcnow()
    snapshot, decision = await setup.connect_credentials(db, user, provider, body.client_id, body.client_secret, device_id, now)
    view = await queries.registration_view(db, store_id, vn_date(now))
    if decision.status == SetupStatus.NEEDS_SELECTION:
        view["accounts"] = _accounts_out(snapshot)
    return view


"""API: xóa khóa SePay"""
@router.delete("/registration/credentials", response_model=RegistrationOut, summary="Xóa khóa SePay của cửa hàng")
async def delete_credentials(user: TaxManager, db: DbSession, provider: Provider, device_id: DeviceId = None):
    store_id, now = user.store_id, utcnow()
    await setup.delete_credentials(db, user, provider, device_id, now)
    return await queries.registration_view(db, store_id, vn_date(now))


"""API: danh sách tài khoản SePay"""
@router.get("/registration/provider-accounts", response_model=ProviderAccountsOut,
            summary="Tài khoản, mẫu và ký hiệu hóa đơn SePay của cửa hàng")
async def get_provider_accounts(user: TaxManager, db: DbSession, provider: Provider):
    snapshot = await setup.list_accounts(db, user.store_id, provider, utcnow())
    return {"accounts": _accounts_out(snapshot), "quota_remaining": snapshot.quota_remaining}


"""API: đối soát theo năm thuế"""
@router.get("/reconciliation", response_model=ReconciliationOut,
            summary="Đối chiếu doanh thu POS với hóa đơn điện tử đã phát hành trong quý")
async def get_reconciliation(
    user: TaxViewer, db: DbSession, provider: Provider, tax_year: int = Query(...), quarter: int = Query(..., ge=1, le=4),
):
    store_id = user.store_id
    check_tax_year(tax_year)
    # reconcile opens its own snapshot AFTER the provider call (no transaction is held across HTTP)
    return await reconcile(db, store_id, provider, tax_year, quarter, utcnow())


"""API: số hóa đơn còn lại"""
@router.get("/usage", response_model=UsageOut, summary="Hạn ngạch hóa đơn SePay còn lại của cửa hàng")
async def get_usage(user: TaxViewer, db: DbSession, provider: Provider):
    return await usage.read_usage(db, user.store_id, provider, utcnow())


"""API: tải file hóa đơn"""
@router.get("/{einvoice_id}/files/{kind}", response_class=Response,
            responses={200: {"content": {"application/pdf": {}, "application/xml": {}}}},
            summary="Tải PDF hoặc XML của hóa đơn điện tử đã phát hành (qua máy chủ)")
async def get_einvoice_file(einvoice_id: uuid.UUID, kind: files.FileKind, user: TaxViewer, db: DbSession, provider: Provider):
    store_id = user.store_id                       # read first: the service ends the transaction
    file, name = await files.fetch_file(db, store_id, einvoice_id, kind, provider, utcnow())
    return Response(content=file.content, media_type=file.content_type,
                    headers={"Content-Disposition": f'attachment; filename="{name}"', "Cache-Control": "no-store"})


"""API: chi tiết một hóa đơn"""
@router.get("/{einvoice_id}", response_model=EinvoiceDetailOut, summary="Chi tiết một hóa đơn điện tử")
async def get_einvoice(einvoice_id: uuid.UUID, user: TaxViewer, db: DbSession):
    store_id = user.store_id
    await begin_snapshot(db)
    return await queries.get_einvoice(db, store_id, einvoice_id, utcnow())


"""API: gửi lại hóa đơn"""
@router.post("/{einvoice_id}/retry", response_model=RetryOut, summary="Gửi lại hóa đơn điện tử")
async def retry_einvoice(
    einvoice_id: uuid.UUID, user: TaxManager, _writable: WritableStore, db: DbSession, provider: Provider,
    device_id: DeviceId = None,
):
    return await service.retry_einvoice(db, user, einvoice_id, device_id, utcnow(), provider)


"""API: điều chỉnh thông tin người mua"""
@router.post("/{einvoice_id}/adjust-info", response_model=EinvoiceDetailOut, status_code=201,
             summary="Lập hóa đơn điện tử điều chỉnh thông tin người mua (tax.manage)")
async def adjust_info_einvoice(
    einvoice_id: uuid.UUID, body: AdjustInfoIn, response: Response, user: TaxManager, _writable: WritableStore,
    db: DbSession, device_id: DeviceId = None,
):
    """Adjusts the buyer block of an ISSUED sale e-invoice without changing its amount. The original stays valid. Same `id`
    and content again: HTTP 200 with the same row."""
    store_id = user.store_id
    created = await service.adjust_info_einvoice(
        db, user, einvoice_id, body.id, body.buyer.model_dump(exclude_none=True), body.note, device_id, utcnow())
    if not created:
        response.status_code = 200
    await begin_snapshot(db)
    return await queries.get_einvoice(db, store_id, body.id, utcnow())


"""API: thay thế hóa đơn"""
@router.post("/{einvoice_id}/replace", response_model=EinvoiceDetailOut, status_code=201,
             summary="Lập hóa đơn điện tử thay thế (tax.manage)")
async def replace_einvoice(
    einvoice_id: uuid.UUID, body: ReplaceIn, response: Response, user: TaxManager, _writable: WritableStore,
    db: DbSession, device_id: DeviceId = None,
):
    """Replaces an ISSUED sale e-invoice with a new one carrying the full corrected content (optionally a corrected buyer).
    The original stays valid until the replacement is ISSUED. Same `id` and content again: HTTP 200 with the same row."""
    store_id = user.store_id
    buyer = body.buyer.model_dump(exclude_none=True) if body.buyer is not None else None
    created = await service.replace_einvoice(db, user, einvoice_id, body.id, buyer, device_id, utcnow())
    if not created:
        response.status_code = 200
    await begin_snapshot(db)
    return await queries.get_einvoice(db, store_id, body.id, utcnow())
