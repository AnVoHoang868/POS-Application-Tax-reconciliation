"""Write side of the e-invoice slice: registration (sync call) and retry (ADR 7.3, 9.4). `storeId` comes from the user.

Both write the audit log inside their transaction (`EINVOICE_REGISTER`, `EINVOICE_RETRY`).
Registration binds the store to the tax code the provider accepted (`registered_tax_code`); from then on every e-invoice
payload, the reconciliation and the retry use that value only, and `PATCH /store` cannot change the store tax code
(TAX_CODE_LOCKED). One tax code can be ACCEPTED for one store only (partial unique index, TAX_CODE_TAKEN).
"""
from __future__ import annotations

import uuid
from datetime import datetime, timedelta
from typing import Any, Optional

from sqlalchemy import func, select
from sqlalchemy.dialects.postgresql import insert as pg_insert
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError, is_unique_violation, not_found, validation_error
from app.core.ids import new_uuid7
from app.db.enum import (
    EinvoiceRegistrationStatus, EinvoiceStatus, OutboxState,
)
from app.db.models.audit import AuditLog
from app.db.models.einvoice import EinvoiceOutbox, EinvoiceProviderConfig, InvoiceEinvoice
from app.db.models.user import User
from app.modules.tax.collector import einvoice_source as source
from app.modules.tax.einvoice import documents
from app.modules.tax.einvoice.codes import LIVE_STATES, EinvoiceError, RetryAction
from app.modules.tax.einvoice.gateway import build_context
from app.modules.tax.einvoice.provider import (
    EinvoiceProvider, ProviderOk, ProviderRejected, ProviderTransient, RegistrationOk, RegistrationResult,
)
from app.services.audit import audit
from app.db.models.store import Store
from app.services.tax_code import TaxCodeError, is_registered, is_valid_tax_code, normalize_tax_code

PROVIDER_CODE = "MOCK"
RETRY_ACTION = "EINVOICE_RETRY"
MAX_RETRIES_PER_HOUR = 6  # effective retries of one e-invoice; more are answered with action NONE (backoff keeps going)


def _unavailable(message: str = "Không kết nối được nhà cung cấp hóa đơn điện tử") -> AppError:
    return AppError(EinvoiceError.EINVOICE_PROVIDER_UNAVAILABLE, message, 503)


def _taken() -> AppError:
    return AppError(TaxCodeError.TAX_CODE_TAKEN, "Mã số thuế này đã được một cửa hàng khác đăng ký hóa đơn điện tử", 409)


async def _tax_code_to_register(db: AsyncSession, store_id: uuid.UUID) -> tuple[str, source.Seller]:
    """Normalized tax code of the store (422 when empty, 400 when malformed) and the seller block."""
    seller = await source.load_seller(db, store_id)
    code = normalize_tax_code(seller.tax_code)
    if not code:
        raise AppError(EinvoiceError.TAX_CODE_REQUIRED, "Cần cập nhật mã số thuế của cửa hàng trước khi đăng ký hóa đơn điện tử",
                       422)
    if not is_valid_tax_code(code):
        raise validation_error("tax_code", "Mã số thuế phải có 10 số, 10 số-3 số hoặc 12 số")
    return code, seller


async def _ensure_not_taken(db: AsyncSession, store_id: uuid.UUID, code: str) -> None:
    other = await db.scalar(select(EinvoiceProviderConfig.store_id).where(
        EinvoiceProviderConfig.registered_tax_code == code, EinvoiceProviderConfig.store_id != store_id,
        EinvoiceProviderConfig.registration_status == EinvoiceRegistrationStatus.ACCEPTED.value))
    if other is not None:
        raise _taken()


def _apply_registration(cfg: EinvoiceProviderConfig, result: RegistrationResult, code: str, now: datetime) -> str:
    """Write the provider answer on the (locked) config row; returns the audit summary."""
    if isinstance(result, RegistrationOk):
        cfg.registration_status = EinvoiceRegistrationStatus.ACCEPTED.value
        cfg.registered_at, cfg.registration_ref, cfg.registered_tax_code = now, result.registration_ref[:100], code
        cfg.issuing_since = now
        cfg.config_json = {k: v for k, v in (cfg.config_json or {}).items() if k != "last_message"}
        return "Đăng ký hóa đơn điện tử được tiếp nhận"
    cfg.registration_status = EinvoiceRegistrationStatus.REJECTED.value
    cfg.registered_at = cfg.registration_ref = cfg.registered_tax_code = cfg.issuing_since = None
    cfg.config_json = {**(cfg.config_json or {}), "last_message": result.message[:500]}
    return "Đăng ký hóa đơn điện tử không được tiếp nhận"


async def _locked_config(db: AsyncSession, store_id: uuid.UUID, provider_code: str = PROVIDER_CODE) -> EinvoiceProviderConfig:
    """Config row of the store, created when missing (`ON CONFLICT DO NOTHING`), then locked FOR UPDATE."""
    await db.execute(pg_insert(EinvoiceProviderConfig).values(
        store_id=store_id, provider_code=provider_code, config_json={},
        registration_status=EinvoiceRegistrationStatus.NONE.value).on_conflict_do_nothing(index_elements=["store_id"]))
    return await db.get(EinvoiceProviderConfig, store_id, with_for_update=True, populate_existing=True)


async def register_store(
    db: AsyncSession, user: User, provider: Optional[EinvoiceProvider], device_id: Optional[str], now: datetime,
) -> None:
    """Register the store with the provider. Already ACCEPTED: nothing happens (idempotent, the provider is not
    called again). A provider rejection is stored as REJECTED and is not an HTTP error."""
    store_id, user_id = user.store_id, user.id  # read first: rollback below expires loaded objects
    cfg = await db.get(EinvoiceProviderConfig, store_id)
    if is_registered(cfg):
        return
    code, seller = await _tax_code_to_register(db, store_id)
    await _ensure_not_taken(db, store_id, code)  # before the provider: a taken code never reaches it
    if provider is None:
        raise _unavailable("Chưa cấu hình nhà cung cấp hóa đơn điện tử")
    await db.rollback()  # no transaction stays open while waiting for the provider
    result = await provider.register(code, {"name": seller.name, "address": seller.address})
    if not isinstance(result, (RegistrationOk, ProviderRejected)):
        raise _unavailable()

    # Lock order store (FOR SHARE) then config (FOR UPDATE), same as ensure_tax_code_unlocked (PATCH /store).
    current_code = await db.scalar(select(Store.tax_code).where(Store.id == store_id).with_for_update(read=True))
    if isinstance(result, RegistrationOk) and normalize_tax_code(current_code) != code:
        await db.rollback()  # the tax code was edited while the provider call was in flight: do not bind the old one
        raise AppError(TaxCodeError.TAX_CODE_LOCKED,
                       "Mã số thuế của cửa hàng đã thay đổi trong lúc đăng ký, vui lòng đăng ký lại", 409)
    cfg = await _locked_config(db, store_id)
    if is_registered(cfg):
        await db.rollback()
        return  # a concurrent request won
    summary = _apply_registration(cfg, result, code, now)
    audit(db, store_id=store_id, user_id=user_id, module="TAX", action="EINVOICE_REGISTER",
          entity="einvoice_provider_configs", entity_id=store_id, summary=summary,
          after={"registration_status": cfg.registration_status, "tax_code": code}, device_id=device_id)
    try:
        await db.commit()
    except IntegrityError as exc:
        await db.rollback()
        if not is_unique_violation(exc):
            raise
        raise _taken() from exc


async def _retries_in_last_hour(db: AsyncSession, store_id: uuid.UUID, einvoice_id: uuid.UUID, now: datetime) -> int:
    return await db.scalar(select(func.count()).select_from(AuditLog).where(
        AuditLog.store_id == store_id, AuditLog.action_type == RETRY_ACTION, AuditLog.target_id == str(einvoice_id),
        AuditLog.executed_at >= now - timedelta(hours=1))) or 0


async def _requeue_failed(db: AsyncSession, einvoice: InvoiceEinvoice, now: datetime) -> None:
    """FAILED to PENDING with a NEW outbox row (new Idempotency-Key: the rejected call issued nothing)."""
    operation, prepared = await documents.prepare_for(db, einvoice)
    einvoice.status, einvoice.error_code, einvoice.error_message = EinvoiceStatus.PENDING.value, None, None
    einvoice.amount_total, einvoice.vat_reduction_noted = prepared.amount_total, prepared.vat_reduction_noted
    db.add(EinvoiceOutbox(id=new_uuid7(), store_id=einvoice.store_id, einvoice_id=einvoice.id, operation=operation,
                          payload=prepared.payload, state=OutboxState.PENDING.value, attempt=0, next_attempt_at=now))


LOOKUP_REFERENCES = 3   # latest outbox rows of a FAILED e-invoice asked about before it is sent again


async def _issued_at_provider(
    provider: EinvoiceProvider, ctx: Any, references: list[uuid.UUID],
) -> Optional[ProviderOk]:
    """Ask the provider (no transaction open) whether any earlier reference code of the document was in fact issued.
    `ProviderOk` when one was; None when the provider has none of them or none issued (safe to send a new one);
    503 `EINVOICE_PROVIDER_UNAVAILABLE` when it cannot be asked (never guess: a resend could issue it twice)."""
    for reference in references:
        try:
            found = await provider.lookup(ctx, str(reference))
        except Exception:
            raise _unavailable() from None
        if isinstance(found, ProviderOk) and found.status == "ISSUED":
            return found
        if isinstance(found, ProviderTransient):
            raise _unavailable()
    return None


async def retry_einvoice(
    db: AsyncSession, user: User, einvoice_id: uuid.UUID, device_id: Optional[str], now: datetime,
    provider: Optional[EinvoiceProvider] = None,
) -> dict[str, Any]:
    """ADR 9.4, ADR-M11-0002 3.5. PENDING with a live outbox row: due now (at most `MAX_RETRIES_PER_HOUR` per hour, so a
    client cannot defeat the backoff). FAILED: payload rebuilt from current data, NEW outbox row; for a SePay store the
    provider is asked FIRST (outside the transaction) whether an earlier attempt was issued after all: then it is only
    recorded (`RECOVERED`) and nothing is queued. Returns the action taken; the audit row is written only when
    something changed (action is not NONE)."""
    store_id, user_id = user.store_id, user.id
    einvoice = (await db.execute(select(InvoiceEinvoice).where(
        InvoiceEinvoice.id == einvoice_id, InvoiceEinvoice.store_id == store_id).with_for_update())).scalar_one_or_none()
    if einvoice is None:
        raise not_found("Không tìm thấy hóa đơn điện tử.")
    cfg = await db.get(EinvoiceProviderConfig, store_id)
    if not is_registered(cfg):
        raise AppError(EinvoiceError.EINVOICE_NOT_REGISTERED, "Cửa hàng chưa đăng ký hóa đơn điện tử", 422)
    if einvoice.status in (EinvoiceStatus.ISSUED.value, EinvoiceStatus.CANCELLED.value):
        raise AppError(EinvoiceError.EINVOICE_RETRY_NOT_ALLOWED, "Hóa đơn đã phát hành hoặc đã hủy, không gửi lại được", 409)

    recovered: Optional[ProviderOk] = None
    if (einvoice.status == EinvoiceStatus.FAILED.value and cfg.provider_code == "SEPAY"
            and einvoice.kind != "REPLACEMENT"):
        references = list((await db.scalars(select(EinvoiceOutbox.id).where(
            EinvoiceOutbox.einvoice_id == einvoice_id).order_by(EinvoiceOutbox.created_at.desc(), EinvoiceOutbox.id.desc())
            .limit(LOOKUP_REFERENCES))).all())
        if references:
            if provider is None:
                raise _unavailable("Chưa cấu hình nhà cung cấp hóa đơn điện tử")
            ctx = build_context(store_id, cfg, now)
            await db.rollback()     # no transaction is held while waiting for the provider
            recovered = await _issued_at_provider(provider, ctx, references)
            # lock again and re-check: the document may have changed while we waited
            einvoice = (await db.execute(select(InvoiceEinvoice).where(
                InvoiceEinvoice.id == einvoice_id, InvoiceEinvoice.store_id == store_id).with_for_update()
                .execution_options(populate_existing=True))).scalar_one_or_none()
            if einvoice is None:
                raise not_found("Không tìm thấy hóa đơn điện tử.")
            cfg = await db.get(EinvoiceProviderConfig, store_id, populate_existing=True)
            if not is_registered(cfg):
                raise AppError(EinvoiceError.EINVOICE_NOT_REGISTERED, "Cửa hàng chưa đăng ký hóa đơn điện tử", 422)
            if einvoice.status in (EinvoiceStatus.ISSUED.value, EinvoiceStatus.CANCELLED.value):
                raise AppError(EinvoiceError.EINVOICE_RETRY_NOT_ALLOWED,
                               "Hóa đơn đã phát hành hoặc đã hủy, không gửi lại được", 409)

    action = RetryAction.NONE
    if einvoice.status == EinvoiceStatus.PENDING.value:
        if await db.scalar(select(EinvoiceOutbox.id).where(
                EinvoiceOutbox.einvoice_id == einvoice_id, EinvoiceOutbox.state == OutboxState.UNKNOWN.value).limit(1)):
            # The provider may already hold the document: a resend could issue it twice (ADR-M11-0002 3.5).
            raise AppError(EinvoiceError.EINVOICE_OUTCOME_UNKNOWN,
                           "Chưa xác định được kết quả phát hành, không gửi lại; vui lòng liên hệ hỗ trợ", 409)
        live = (await db.execute(select(EinvoiceOutbox).where(
            EinvoiceOutbox.einvoice_id == einvoice_id, EinvoiceOutbox.state.in_(LIVE_STATES)).with_for_update())
                ).scalar_one_or_none()
        idle = live is not None and (live.locked_until is None or live.locked_until < now)
        if idle and cfg.suspended_reason is not None and live.state != OutboxState.POLLING.value:
            idle = False  # suspended store: nothing is sent, so the schedule is not brought forward
        if idle and await _retries_in_last_hour(db, store_id, einvoice_id, now) < MAX_RETRIES_PER_HOUR:
            live.next_attempt_at, action = now, RetryAction.DUE_NOW
    elif recovered is not None:  # FAILED here, but the provider holds an issued invoice for it: record it, queue nothing
        from app.modules.tax.einvoice.worker import apply_issued   # lazy: worker imports setup, which imports this module
        apply_issued(einvoice, recovered, now)
        action = RetryAction.RECOVERED
    else:  # FAILED
        await _requeue_failed(db, einvoice, now)
        action = RetryAction.REQUEUED
    if action != RetryAction.NONE:
        audit(db, store_id=store_id, user_id=user_id, module="TAX", action=RETRY_ACTION, entity="invoice_einvoices",
              entity_id=einvoice_id, summary=f"Gửi lại hóa đơn điện tử ({action})", device_id=device_id)
    await db.commit()
    return {"id": einvoice_id, "action": action}
