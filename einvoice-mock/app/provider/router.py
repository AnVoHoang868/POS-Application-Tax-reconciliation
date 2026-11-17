"""HTTP interface (spec 8A.2). Every route but /v1/health needs the X-Api-Key header."""
from __future__ import annotations

import hmac
from typing import Annotated, Any, Optional

from fastapi import APIRouter, Depends, Header, Query, Request
from fastapi.responses import JSONResponse
from sqlalchemy import select

from .. import faults
from ..db import utc_iso
from ..errors import MockError
from ..models import Invoice, Registration
from ..runtime import Runtime
from . import service
from .validation import parse_moment
from .views import LABEL, full_view


def get_runtime(request: Request) -> Runtime:
    return request.app.state.runtime


async def require_api_key(request: Request, x_api_key: Annotated[Optional[str], Header()] = None) -> Runtime:
    rt: Runtime = request.app.state.runtime
    if not x_api_key or not hmac.compare_digest(x_api_key.encode(), rt.api_key.encode()):
        raise MockError(401, "UNAUTHORIZED", "Thiếu hoặc sai X-Api-Key")
    await rt.db.ensure_created()
    return rt


Auth = Annotated[Runtime, Depends(require_api_key)]
router = APIRouter(prefix="/v1")
health_router = APIRouter(prefix="/v1")


async def _json_body(request: Request) -> Any:
    try:
        return await request.json()
    except ValueError:
        raise service.invalid_content(["body"]) from None


@health_router.get("/health")
async def health() -> dict:
    return {"status": "ok", "label": LABEL}


@router.post("/registrations")
async def register(request: Request, rt: Auth) -> JSONResponse:
    body = await _json_body(request)
    if not isinstance(body, dict):
        raise service.invalid_content(["body"])
    code = body.get("store_tax_code")
    async with rt.db.write_lock, rt.db.session_factory() as session:
        existing = await session.get(Registration, code) if isinstance(code, str) else None
        if existing is not None and existing.status == "ACCEPTED":
            return JSONResponse(_registration_view(existing), status_code=200)
        problems = [] if service.valid_tax_code(code) else ["store_tax_code"]
        problems += [f for f in ("name", "address") if not (isinstance(body.get(f), str) and body[f].strip())]
        if not isinstance(code, str):
            raise service.invalid_content(problems)
        accepted = not problems
        reg = existing or Registration(store_tax_code=code, data={})
        reg.status = "ACCEPTED" if accepted else "REJECTED"
        reg.registered_at = rt.now_iso()
        reg.registration_ref = f"MOCK-DK-{rt.new_ref()[5:17].upper()}" if accepted else None
        reg.message = "Tiếp nhận đăng ký (MÔ PHỎNG)" if accepted else f"Không tiếp nhận: sai {', '.join(problems)}"
        reg.data = {"name": body.get("name"), "address": body.get("address")}
        session.add(reg)
        await session.commit()
        return JSONResponse(_registration_view(reg), status_code=201)


def _registration_view(reg: Registration) -> dict:
    return {"store_tax_code": reg.store_tax_code, "status": reg.status, "registration_ref": reg.registration_ref,
            "registered_at": reg.registered_at, "message": reg.message, "label": LABEL}


@router.get("/registrations/{store_tax_code}")
async def registration_status(store_tax_code: str, rt: Auth) -> dict:
    async with rt.db.session_factory() as session:
        reg = await session.get(Registration, store_tax_code)
        if reg is None:
            raise MockError(404, "REGISTRATION_NOT_FOUND", "Cửa hàng chưa đăng ký")
        return _registration_view(reg)


async def _write(request: Request, rt: Runtime, operation: str, ref: Optional[str], key: Optional[str]) -> JSONResponse:
    if not key or not key.strip():
        raise MockError(400, "IDEMPOTENCY_KEY_REQUIRED", "Thiếu header Idempotency-Key")
    status, response = await service.execute_write(rt, key.strip(), operation, ref, await _json_body(request))
    return JSONResponse(response, status_code=status)


IdemKey = Annotated[Optional[str], Header(alias="Idempotency-Key")]


@router.post("/invoices")
async def issue_invoice(request: Request, rt: Auth, idempotency_key: IdemKey = None) -> JSONResponse:
    return await _write(request, rt, "issue", None, idempotency_key)


@router.post("/invoices/{provider_ref}/adjust")
async def adjust_invoice(provider_ref: str, request: Request, rt: Auth, idempotency_key: IdemKey = None):
    return await _write(request, rt, "adjust", provider_ref, idempotency_key)


@router.post("/invoices/{provider_ref}/replace")
async def replace_invoice(provider_ref: str, request: Request, rt: Auth, idempotency_key: IdemKey = None):
    return await _write(request, rt, "replace", provider_ref, idempotency_key)


@router.post("/invoices/{provider_ref}/error-notice")
async def error_notice(provider_ref: str, request: Request, rt: Auth, idempotency_key: IdemKey = None):
    return await _write(request, rt, "error-notice", provider_ref, idempotency_key)


@router.get("/invoices/{provider_ref}")
async def get_invoice(provider_ref: str, rt: Auth) -> dict:
    async with rt.db.session_factory() as session:
        return full_view(await service.get_invoice(session, provider_ref))


@router.get("/invoices")
async def list_invoices(
    rt: Auth, store_tax_code: Optional[str] = None, from_: Annotated[Optional[str], Query(alias="from")] = None,
    to: Optional[str] = None, status: Optional[str] = None, limit: int = Query(1000, ge=1, le=5000),
) -> dict:
    """Filters on the sale time (`sold_at`, half-open [from, to)); `status` may list several, comma separated."""
    stmt = select(Invoice).order_by(Invoice.sold_at, Invoice.provider_ref).limit(limit)
    if store_tax_code:
        stmt = stmt.where(Invoice.store_tax_code == store_tax_code)
    for bound, op in ((from_, "ge"), (to, "lt")):
        if bound is not None:
            moment = parse_moment(bound)
            if moment is None:
                raise MockError(422, "INVALID_QUERY", "from/to phải là thời điểm ISO 8601")
            stmt = stmt.where(Invoice.sold_at >= utc_iso(moment) if op == "ge" else Invoice.sold_at < utc_iso(moment))
    if status:
        stmt = stmt.where(Invoice.status.in_([s.strip() for s in status.split(",")]))
    async with rt.db.session_factory() as session:
        items = [full_view(i) for i in (await session.scalars(stmt)).all()]
    return {"items": items, "count": len(items), "label": LABEL}


@router.post("/batches/close-day")
async def close_day(request: Request, rt: Auth) -> dict:
    raw = await request.body()
    body = await _json_body(request) if raw else {}
    store = body.get("store_tax_code") if isinstance(body, dict) else None
    return await service.close_day(rt, store)


@router.get("/admin/fault-profile")
async def get_fault_profile(rt: Auth) -> dict:
    async with rt.db.session_factory() as session:
        return await faults.load_profile(session)


@router.put("/admin/fault-profile")
async def put_fault_profile(request: Request, rt: Auth) -> dict:
    body = await _json_body(request)
    if not isinstance(body, dict):
        raise MockError(422, "INVALID_FAULT_PROFILE", "Thân request phải là object")
    profile = faults.normalize_profile(body)
    async with rt.db.session_factory() as session:
        await faults.save_profile(session, profile)
    return profile
