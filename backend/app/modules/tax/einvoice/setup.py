"""Setup (onboarding) of the SePay account of a store (ADR-M11-0002 5.1-5.5, 6.2, 10; slice S10d).

The household registers on my.sepay.vn by itself; PosTax only receives the API key and follows the account:

  PUT    /registration/credentials   check the key at SePay FIRST (token, accounts, templates, usage), then save it
  DELETE /registration/credentials   forget the key; the registration stays (the obligation does not change)
  POST   /registration               re-read the account (refresh) and apply an optional choice of account/template/series
  `refresh_accounts_once`            background: end a suspension, follow a new yearly series

Rules kept here:
- The key is never stored when SePay refuses it (422 `EINVOICE_CREDENTIALS_INVALID`) or while it cannot be checked (503).
  The provider is called OUTSIDE any transaction; the write is one short transaction (lock order of ADR 10: store FOR SHARE,
  config FOR UPDATE, secrets). The unique indexes on the provider account and the tax code are the last guard.
- Nothing secret reaches the audit log, a log line or a response: the key stays inside `secrets.py` and the audit rows carry
  the masked client id only.
- At most `CREDENTIAL_ATTEMPTS` checks per store per `CREDENTIAL_WINDOW` (429), so the endpoint cannot be used to guess keys.
  The counter is per process, like the reconciliation guard.
- `decide` is pure (accounts, today, choice -> state), so every transition of ADR 5.1 is tested without a database.
- The ownership check of the tax code (ADR 5.5) is `taxcode_check.py`: after the FIRST issued invoice the worker reads the
  XML and compares the seller tax code; a mismatch suspends the store with `TAX_CODE_MISMATCH`, which a refresh never lifts.
"""
from __future__ import annotations

import logging
import uuid
from collections import deque
from dataclasses import dataclass
from datetime import date, datetime, time, timedelta, timezone
from typing import Any, Optional

from sqlalchemy import select, update
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.core.errors import AppError, is_unique_violation, not_found, validation_error
from app.db.enum import EinvoiceRegistrationStatus, EinvoiceStatus, OutboxState
from app.db.models.einvoice import EinvoiceOutbox, EinvoiceProviderConfig, InvoiceEinvoice
from app.db.models.store import Store
from app.db.models.user import User
from app.modules.tax.einvoice import secrets, service, suspension, usage
from app.modules.tax.einvoice.codes import LIVE_STATES, EinvoiceError, SetupStatus
from app.modules.tax.einvoice.gateway import build_context
from app.modules.tax.einvoice.provider import (
    AccountSnapshot, ProviderAccount, ProviderAccountBlocked, ProviderTemplate, ProviderTransient,
)
from app.services.audit import audit
from app.services.ledger import VN_TZ, vn_date
from app.services.tax_code import TaxCodeError, normalize_tax_code

logger = logging.getLogger(__name__)

PROVIDER_SEPAY = "SEPAY"
SALES_TEMPLATE = "2"                    # D-0002-10: sales invoice (households taxed by a percentage of revenue)
CREDENTIAL_ATTEMPTS = 5                 # checks allowed per window; the next one is answered 429
CREDENTIAL_WINDOW = timedelta(minutes=10)
REFRESH_INTERVAL = timedelta(minutes=30)
SWEEP_THRESHOLD = 256
TAX_CODE_CHECK_KEY = "tax_code_check"   # state of the MST ownership check (taxcode_check.py), kept in `config_json`
PENDING_REASON = "pending_reason"       # non-secret hint kept in `config_json`: NEEDS_SELECTION | WAITING_TAX_APPROVAL
SWITCHED = "PROVIDER_SWITCHED"
UPDATE_ACTION, DELETE_ACTION, SWITCH_ACTION = "EINVOICE_CREDENTIALS_UPDATE", "EINVOICE_CREDENTIALS_DELETE", "EINVOICE_PROVIDER_SWITCH"
REGISTER_ACTION, SERIES_ACTION = "EINVOICE_REGISTER", "EINVOICE_SERIES_UPDATE"

_attempts: dict[uuid.UUID, deque[datetime]] = {}
_last_refresh: dict[uuid.UUID, datetime] = {}


# --- pure decision -----------------------------------------------------------------------------------------------------

@dataclass(frozen=True, slots=True)
class Selection:
    """The choice a person made (all fields optional). `seller_store_xid` is stored as given (not validated)."""
    provider_account_id: Optional[str] = None
    template_code: Optional[str] = None
    invoice_series: Optional[str] = None
    seller_store_xid: Optional[str] = None


class SelectionError(ValueError):
    """tạo lỗi khi chọn tài khoản hoặc mẫu không hợp lệ"""
    def __init__(self, field: str, message: str):
        super().__init__(message)
        self.field, self.message = field, message


@dataclass(frozen=True, slots=True)
class Decision:
    status: str                                   # READY | WAITING_TAX_APPROVAL | NEEDS_SELECTION
    account: Optional[ProviderAccount] = None
    template: Optional[ProviderTemplate] = None


"""lấy hai chữ số cuối của năm"""
def _yy(today: date) -> str:
    return f"{today.year % 100:02d}"


"""đọc năm từ ký hiệu hóa đơn"""
def series_year(series: Optional[str]) -> Optional[str]:
    """Two-digit year of a series such as `C26TSE` (characters 2-3), None when the series has no such year."""
    year = (series or "")[1:3]
    return year if len(year) == 2 and year.isascii() and year.isdigit() else None


"""kiểm tra ký hiệu đã qua năm"""
def series_expired(series: Optional[str], today: date) -> bool:
    year = series_year(series)
    return year is not None and year != _yy(today)


"""kiểm tra tài khoản đang hoạt động và đã được thuế chấp nhận"""
def _eligible(account: ProviderAccount, today: date) -> bool:
    """Active and approved by the tax authority on or before today (Vietnam time)."""
    return account.active and account.approved_date is not None and account.approved_date <= today


"""liệt kê các cặp mẫu và ký hiệu dùng được cho bán hàng"""
def _sales_pairs(account: ProviderAccount, today: date) -> list[ProviderTemplate]:
    return [t for t in account.templates if t.template_code == SALES_TEMPLATE and series_year(t.invoice_series) == _yy(today)]


"""chọn mẫu và ký hiệu trong một tài khoản"""
def _decide_account(account: ProviderAccount, today: date, selection: Selection) -> Decision:
    if not _eligible(account, today):
        return Decision(SetupStatus.WAITING_TAX_APPROVAL, account)
    if selection.template_code is not None or selection.invoice_series is not None:
        if selection.template_code is None or selection.invoice_series is None:
            raise SelectionError("template_code", "Cần chọn cả template_code và invoice_series")
        template = next((t for t in account.templates if t.template_code == selection.template_code
                         and t.invoice_series == selection.invoice_series), None)
        if template is None:
            raise SelectionError("template_code", "Mẫu hoặc ký hiệu hóa đơn không thuộc tài khoản này")
        return Decision(SetupStatus.READY, account, template)
    pairs = _sales_pairs(account, today)
    if len(pairs) == 1:
        return Decision(SetupStatus.READY, account, pairs[0])
    if not account.templates:
        return Decision(SetupStatus.WAITING_TAX_APPROVAL, account)
    return Decision(SetupStatus.NEEDS_SELECTION, account)


"""quyết định trạng thái cửa hàng từ các tài khoản SePay"""
def decide(
    accounts: tuple[ProviderAccount, ...] | list[ProviderAccount], today: date, selection: Optional[Selection] = None,
    current: Optional[tuple[str, str, str]] = None,
) -> Decision:
    """State of the store from the provider accounts (ADR 5.1/5.2). `today` is the Vietnam date. `current` is the
    (account, template, series) a READY store already has: while that account is still active and still lists that pair it
    is kept, so saving the same key again changes nothing. Raises `SelectionError` for a choice that does not exist."""
    selection = selection or Selection()
    by_id = {a.id: a for a in accounts}
    if selection.provider_account_id is not None:
        account = by_id.get(selection.provider_account_id)
        if account is None:
            raise SelectionError("provider_account_id", "Không có tài khoản SePay này")
        return _decide_account(account, today, selection)
    if current is not None:
        account = by_id.get(current[0])
        template = next((t for t in account.templates if (t.template_code, t.invoice_series) == current[1:]), None) if account else None
        if account is not None and account.active and template is not None:
            return Decision(SetupStatus.READY, account, template)
    eligible = [a for a in accounts if _eligible(a, today)]
    if len(eligible) > 1:
        return Decision(SetupStatus.NEEDS_SELECTION)
    if not eligible:
        # a single account is remembered even while it waits (so a second store cannot claim it); several are not
        return Decision(SetupStatus.WAITING_TAX_APPROVAL, accounts[0] if len(accounts) == 1 else None)
    return _decide_account(eligible[0], today, selection)


"""kiểm tra có thể mở treo cửa hàng"""
def resumable(account: Optional[ProviderAccount], quota: Optional[int]) -> bool:
    """A suspension can end: the account is active, approved and has quota left (an unreported quota is not "exhausted")."""
    return account is not None and account.active and account.approved_date is not None and (quota is None or quota > 0)


"""tính trạng thái thiết lập để hiển thị"""
def setup_status(cfg: Optional[EinvoiceProviderConfig], credentials_saved: bool) -> SetupStatus:
    """`setup_status` of ADR 5.1, computed on read."""
    if cfg is None:
        return SetupStatus.NOT_CONNECTED
    if cfg.provider_code == PROVIDER_SEPAY and not credentials_saved:
        return SetupStatus.NOT_CONNECTED
    if cfg.registration_status == EinvoiceRegistrationStatus.REJECTED:
        return SetupStatus.REJECTED
    if cfg.registration_status == EinvoiceRegistrationStatus.NONE:
        return SetupStatus.NOT_CONNECTED
    if cfg.registration_status == EinvoiceRegistrationStatus.PENDING:
        return (SetupStatus.NEEDS_SELECTION if (cfg.config_json or {}).get(PENDING_REASON) == SetupStatus.NEEDS_SELECTION
                else SetupStatus.WAITING_TAX_APPROVAL)
    return SetupStatus.SUSPENDED if cfg.suspended_reason else SetupStatus.READY


"""lấy 0 giờ Việt Nam của một ngày, đổi sang UTC"""
def vn_midnight_utc(day: date) -> datetime:
    """00:00 Vietnam time of `day`, as UTC: the legal moment the registration starts (ADR 4.1)."""
    return datetime.combine(day, time.min, VN_TZ).astimezone(timezone.utc)


# --- guards ------------------------------------------------------------------------------------------------------------

"""giới hạn số lần kiểm tra khóa"""
def check_credentials_rate(store_id: uuid.UUID, now: datetime) -> None:
    """429 RATE_LIMITED when the store already made `CREDENTIAL_ATTEMPTS` checks in the last window."""
    if len(_attempts) > SWEEP_THRESHOLD:
        for key in [k for k, d in _attempts.items() if not d or now - d[-1] >= CREDENTIAL_WINDOW]:
            del _attempts[key]
    calls = _attempts.setdefault(store_id, deque())
    while calls and now - calls[0] >= CREDENTIAL_WINDOW:
        calls.popleft()
    if len(calls) >= CREDENTIAL_ATTEMPTS:
        raise AppError("RATE_LIMITED", "Nhập khóa hóa đơn điện tử quá thường xuyên, vui lòng thử lại sau ít phút", 429)
    calls.append(now)


"""lấy dữ liệu tài khoản hoặc ném lỗi tương ứng"""
def _require_snapshot(result: Any) -> AccountSnapshot:
    """The snapshot, or the HTTP error the provider answer stands for."""
    if isinstance(result, AccountSnapshot):
        return result
    if isinstance(result, ProviderAccountBlocked):
        if result.reason == "INVALID_CREDENTIALS":
            raise AppError(EinvoiceError.EINVOICE_CREDENTIALS_INVALID,
                           "SePay từ chối client_id hoặc client_secret, vui lòng kiểm tra lại khóa", 422)
        raise service._unavailable(f"Tài khoản SePay chưa dùng được: {result.message}")
    if isinstance(result, ProviderTransient):
        raise service._unavailable()
    raise service._unavailable()


"""lỗi: máy chủ không dùng SePay"""
def _not_sepay() -> AppError:
    return AppError(EinvoiceError.EINVOICE_PROVIDER_NOT_SEPAY, "Máy chủ không chạy nhà cung cấp SePay", 422)


"""lỗi: tài khoản SePay đã gắn với cửa hàng khác"""
def _taken_account() -> AppError:
    return AppError(EinvoiceError.EINVOICE_PROVIDER_ACCOUNT_TAKEN,
                    "Tài khoản SePay này đã được một cửa hàng khác sử dụng", 409)


"""lấy tài khoản và mẫu đang chọn"""
def _current_choice(cfg: Optional[EinvoiceProviderConfig]) -> Optional[tuple[str, str, str]]:
    if (cfg is not None and cfg.provider_code == PROVIDER_SEPAY and cfg.registration_status == EinvoiceRegistrationStatus.ACCEPTED
            and cfg.provider_account_id and cfg.template_code and cfg.invoice_series):
        return cfg.provider_account_id, cfg.template_code, cfg.invoice_series
    return None


# --- writes ------------------------------------------------------------------------------------------------------------

"""hủy hàng đợi giả lập khi cửa hàng chuyển sang SePay"""
async def _cancel_mock_queue(db: AsyncSession, store_id: uuid.UUID) -> tuple[int, int]:
    """ADR 9.3: the simulated queue of the store is cancelled when it moves to SePay. ISSUED mock documents stay as history."""
    mock_documents = select(InvoiceEinvoice.id).where(InvoiceEinvoice.store_id == store_id, InvoiceEinvoice.provider_code == "MOCK")
    outbox = await db.execute(update(EinvoiceOutbox).where(
        EinvoiceOutbox.store_id == store_id, EinvoiceOutbox.state.in_(LIVE_STATES), EinvoiceOutbox.einvoice_id.in_(mock_documents))
        .values(state=OutboxState.DEAD.value, locked_until=None, last_error="Đổi nhà cung cấp: hủy hàng đợi mô phỏng")
        .execution_options(synchronize_session=False))
    documents = await db.execute(update(InvoiceEinvoice).where(
        InvoiceEinvoice.store_id == store_id, InvoiceEinvoice.provider_code == "MOCK",
        InvoiceEinvoice.status.in_((EinvoiceStatus.PENDING.value, EinvoiceStatus.FAILED.value)))
        .values(status=EinvoiceStatus.CANCELLED.value, error_code=SWITCHED,
                error_message="Đổi nhà cung cấp: hóa đơn mô phỏng đã hủy")
        .execution_options(synchronize_session=False))
    return outbox.rowcount or 0, documents.rowcount or 0


"""xóa cấu hình khi đổi nhà cung cấp"""
def _reset(cfg: EinvoiceProviderConfig, provider_code: str) -> None:
    cfg.provider_code, cfg.registration_status = provider_code, EinvoiceRegistrationStatus.NONE.value
    cfg.registered_at = cfg.registration_ref = cfg.registered_tax_code = cfg.issuing_since = None
    cfg.provider_account_id = cfg.template_code = cfg.invoice_series = cfg.seller_store_xid = None
    cfg.suspended_reason = cfg.suspended_at = None
    cfg.config_json = {}


"""ghi quyết định vào cấu hình cửa hàng"""
def _apply(
    cfg: EinvoiceProviderConfig, decision: Decision, snapshot: AccountSnapshot, code: str, selection: Selection, now: datetime,
) -> tuple[bool, Optional[str]]:
    """Write the decision on the locked config. Returns (became ACCEPTED, suspension that ended)."""
    account, template = decision.account, decision.template
    same_account = account is not None and cfg.provider_account_id == account.id
    was_accepted = cfg.registration_status == EinvoiceRegistrationStatus.ACCEPTED
    xid = selection.seller_store_xid if selection.seller_store_xid is not None else (cfg.seller_store_xid if same_account else None)
    config = {k: v for k, v in (cfg.config_json or {}).items() if k not in (PENDING_REASON, "last_message")}
    ended: Optional[str] = None
    if decision.status == SetupStatus.READY and account is not None and template is not None:
        stays = was_accepted and same_account and cfg.registered_at is not None
        cfg.registration_status = EinvoiceRegistrationStatus.ACCEPTED.value
        if not stays:
            cfg.registered_at = vn_midnight_utc(account.approved_date) if account.approved_date else now
            cfg.issuing_since = now          # D-0002-15: reset when the account changes
        cfg.registered_tax_code, cfg.registration_ref = code, account.id[:100]
        cfg.provider_account_id, cfg.template_code, cfg.invoice_series = account.id, template.template_code, template.invoice_series
        cfg.seller_store_xid = xid
        if not stays:
            config.pop(TAX_CODE_CHECK_KEY, None)      # a new account is checked again at its first issued invoice
        sticky = cfg.suspended_reason in suspension.STICKY_REASONS and stays   # a person lifts TAX_CODE_MISMATCH, not a refresh
        if cfg.suspended_reason is not None and not sticky and (not stays or resumable(account, snapshot.quota_remaining)):
            ended, cfg.suspended_reason, cfg.suspended_at = cfg.suspended_reason, None, None
    else:
        config.pop(TAX_CODE_CHECK_KEY, None)
        cfg.registration_status = EinvoiceRegistrationStatus.PENDING.value
        cfg.registered_at = cfg.registration_ref = cfg.registered_tax_code = cfg.issuing_since = None
        cfg.provider_account_id, cfg.template_code, cfg.invoice_series = (account.id if account else None), None, None
        cfg.seller_store_xid = xid
        cfg.suspended_reason = cfg.suspended_at = None
        config[PENDING_REASON] = str(decision.status)
    cfg.config_json = config
    return (not was_accepted and cfg.registration_status == EinvoiceRegistrationStatus.ACCEPTED), ended


"""lưu kết quả thiết lập trong một transaction"""
async def _store_outcome(
    db: AsyncSession, user_id: uuid.UUID, store_id: uuid.UUID, code: str, decision: Decision, snapshot: AccountSnapshot,
    selection: Selection, device_id: Optional[str], now: datetime, credentials: Optional[tuple[str, str]],
) -> None:
    """The one short write transaction of PUT credentials and POST registration. Commits (or raises, rolled back)."""
    current_code = await db.scalar(select(Store.tax_code).where(Store.id == store_id).with_for_update(read=True))
    if normalize_tax_code(current_code) != code:
        await db.rollback()
        raise AppError(TaxCodeError.TAX_CODE_LOCKED,
                       "Mã số thuế của cửa hàng đã thay đổi trong lúc thiết lập, vui lòng thử lại", 409)
    cfg = await service._locked_config(db, store_id, PROVIDER_SEPAY)
    switched: Optional[tuple[int, int]] = None
    if cfg.provider_code != PROVIDER_SEPAY:
        was_status = cfg.registration_status
        switched = await _cancel_mock_queue(db, store_id)
        _reset(cfg, PROVIDER_SEPAY)
        audit(db, store_id=store_id, user_id=user_id, module="TAX", action=SWITCH_ACTION, entity="einvoice_provider_configs",
              entity_id=store_id, summary="Chuyển nhà cung cấp hóa đơn điện tử từ mô phỏng sang SePay",
              before={"provider_code": "MOCK", "registration_status": was_status},
              after={"provider_code": PROVIDER_SEPAY, "cancelled_outbox": switched[0], "cancelled_einvoices": switched[1]},
              device_id=device_id)
    if decision.account is not None:
        other = await db.scalar(select(EinvoiceProviderConfig.store_id).where(
            EinvoiceProviderConfig.provider_code == PROVIDER_SEPAY, EinvoiceProviderConfig.provider_account_id == decision.account.id,
            EinvoiceProviderConfig.store_id != store_id))
        if other is not None:
            await db.rollback()
            raise _taken_account()
    became_ready, ended = _apply(cfg, decision, snapshot, code, selection, now)
    if credentials is not None:
        await secrets.save_credentials(db, store_id, credentials[0], credentials[1], updated_by=user_id)
        masked = secrets.mask_client_id(credentials[0])
        audit(db, store_id=store_id, user_id=user_id, module="TAX", action=UPDATE_ACTION, entity="einvoice_provider_configs",
              entity_id=store_id, summary="Cập nhật khóa nhà cung cấp hóa đơn điện tử",
              after={"client_id_masked": masked, "provider_account_id": cfg.provider_account_id,
                     "setup_status": str(decision.status)}, device_id=device_id)
    if became_ready:
        audit(db, store_id=store_id, user_id=user_id, module="TAX", action=REGISTER_ACTION, entity="einvoice_provider_configs",
              entity_id=store_id, summary="Đăng ký hóa đơn điện tử được tiếp nhận",
              after={"registration_status": cfg.registration_status, "tax_code": code,
                     "provider_account_id": cfg.provider_account_id, "series": cfg.invoice_series}, device_id=device_id)
    if ended is not None:
        audit(db, store_id=store_id, user_id=user_id, module="TAX", action=suspension.SUSPEND_ACTION,
              entity="einvoice_provider_configs", entity_id=store_id, summary="Hết tạm ngưng phát hành",
              before={"suspended_reason": ended}, after={"suspended_reason": None}, device_id=device_id)
    try:
        await db.commit()
    except IntegrityError as exc:
        await db.rollback()
        if not is_unique_violation(exc):
            raise
        raise (_taken_account() if "uq_einvoice_provider_configs_account" in str(exc.orig) else service._taken()) from exc


"""bỏ token đang nhớ của cửa hàng"""
def _forget(provider: Any, store_id: uuid.UUID) -> None:
    forget = getattr(provider, "forget_store", None)
    if forget is not None:
        forget(store_id)
    usage.forget(store_id)            # the cached quota belongs to the old key


"""lưu khóa SePay sau khi đã kiểm tra với SePay"""
async def connect_credentials(
    db: AsyncSession, user: User, provider: Any, client_id: str, client_secret: str, device_id: Optional[str], now: datetime,
) -> tuple[AccountSnapshot, Decision]:
    """PUT credentials. Order: server runs SePay, rate limit, tax code, the key is checked at SePay, then one transaction
    saves it. A refused key (422) or an unreachable SePay (503) saves nothing."""
    store_id, user_id = user.store_id, user.id
    probe = getattr(provider, "probe_accounts", None)
    if probe is None:
        raise _not_sepay()
    check_credentials_rate(store_id, now)
    code, _seller = await service._tax_code_to_register(db, store_id)
    await service._ensure_not_taken(db, store_id, code)
    current = _current_choice(await db.get(EinvoiceProviderConfig, store_id))
    await db.rollback()                                   # no transaction stays open while SePay answers
    snapshot = _require_snapshot(await probe(client_id, client_secret))
    decision = decide(snapshot.accounts, vn_date(now), None, current)
    await _store_outcome(db, user_id, store_id, code, decision, snapshot, Selection(), device_id, now, (client_id, client_secret))
    _forget(provider, store_id)                           # the cached token belongs to the old key
    return snapshot, decision


"""đọc lại tài khoản và áp lựa chọn mẫu hóa đơn"""
async def sync_registration(
    db: AsyncSession, user: User, provider: Any, selection: Selection, device_id: Optional[str], now: datetime,
) -> tuple[AccountSnapshot, Decision]:
    """POST /registration for SePay: re-read the account with the saved key and apply the optional choice."""
    store_id, user_id = user.store_id, user.id
    snapshot_of = getattr(provider, "account_snapshot", None)
    if snapshot_of is None:
        raise _not_sepay()
    cfg = await db.get(EinvoiceProviderConfig, store_id)
    if cfg is None or cfg.provider_code != PROVIDER_SEPAY or not await secrets.has_credentials(db, store_id):
        raise AppError(EinvoiceError.EINVOICE_CREDENTIALS_REQUIRED, "Chưa nhập khóa SePay cho cửa hàng", 422)
    code, _seller = await service._tax_code_to_register(db, store_id)
    await service._ensure_not_taken(db, store_id, code)
    context, current = build_context(store_id, cfg, now), _current_choice(cfg)
    await db.rollback()
    snapshot = _require_snapshot(await snapshot_of(context))
    try:
        decision = decide(snapshot.accounts, vn_date(now), selection, current)
    except SelectionError as exc:
        raise validation_error(exc.field, exc.message) from None
    await _store_outcome(db, user_id, store_id, code, decision, snapshot, selection, device_id, now, None)
    return snapshot, decision


"""liệt kê tài khoản của khóa đã lưu"""
async def list_accounts(db: AsyncSession, store_id: uuid.UUID, provider: Any, now: datetime) -> AccountSnapshot:
    """GET /registration/provider-accounts: the accounts behind the saved key (nothing is written)."""
    snapshot_of = getattr(provider, "account_snapshot", None)
    if snapshot_of is None:
        raise _not_sepay()
    cfg = await db.get(EinvoiceProviderConfig, store_id)
    if cfg is None or cfg.provider_code != PROVIDER_SEPAY or not await secrets.has_credentials(db, store_id):
        raise AppError(EinvoiceError.EINVOICE_CREDENTIALS_REQUIRED, "Chưa nhập khóa SePay cho cửa hàng", 422)
    context = build_context(store_id, cfg, now)
    await db.rollback()
    return _require_snapshot(await snapshot_of(context))


"""xóa khóa SePay và treo việc phát hành"""
async def delete_credentials(db: AsyncSession, user: User, provider: Any, device_id: Optional[str], now: datetime) -> None:
    """DELETE credentials. 404 without a saved key. An ACCEPTED store stays registered but suspended
    (`INVALID_CREDENTIALS`): the obligation does not change, documents stay queued. A store still waiting is reset."""
    store_id, user_id = user.store_id, user.id
    await db.execute(select(Store.id).where(Store.id == store_id).with_for_update(read=True))
    cfg = await db.get(EinvoiceProviderConfig, store_id, with_for_update=True, populate_existing=True)
    masked = await secrets.masked_client_id(db, store_id)
    if cfg is None or masked is None:
        await db.rollback()
        raise not_found("Cửa hàng chưa có khóa nhà cung cấp hóa đơn điện tử.")
    await secrets.delete_credentials(db, store_id)
    account_id, was = cfg.provider_account_id, cfg.registration_status
    if was == EinvoiceRegistrationStatus.ACCEPTED:
        if cfg.suspended_reason != "INVALID_CREDENTIALS" and cfg.suspended_reason not in suspension.STICKY_REASONS:
            cfg.suspended_reason, cfg.suspended_at = "INVALID_CREDENTIALS", now
    else:
        _reset(cfg, cfg.provider_code)
    audit(db, store_id=store_id, user_id=user_id, module="TAX", action=DELETE_ACTION, entity="einvoice_provider_configs",
          entity_id=store_id, summary="Xóa khóa nhà cung cấp hóa đơn điện tử",
          before={"client_id_masked": masked, "provider_account_id": account_id, "registration_status": was},
          after={"registration_status": cfg.registration_status, "suspended_reason": cfg.suspended_reason}, device_id=device_id)
    await db.commit()
    _forget(provider, store_id)


# --- background refresh ------------------------------------------------------------------------------------------------

"""lấy các cửa hàng cần làm mới tài khoản"""
async def _due_stores(
    session_factory: async_sessionmaker[AsyncSession], now: datetime, only_store: Optional[uuid.UUID],
) -> list[uuid.UUID]:
    """SePay stores that are ACCEPTED and either suspended or on a series of a past year."""
    async with session_factory() as db:
        stmt = select(EinvoiceProviderConfig.store_id, EinvoiceProviderConfig.suspended_reason,
                      EinvoiceProviderConfig.invoice_series).where(
            EinvoiceProviderConfig.provider_code == PROVIDER_SEPAY,
            EinvoiceProviderConfig.registration_status == EinvoiceRegistrationStatus.ACCEPTED.value)
        if only_store is not None:
            stmt = stmt.where(EinvoiceProviderConfig.store_id == only_store)
        rows = (await db.execute(stmt.order_by(EinvoiceProviderConfig.store_id))).all()
        today = vn_date(now)
        due = [sid for sid, reason, series in rows if reason is not None or series_expired(series, today)]
        return [sid for sid in due if await secrets.has_credentials(db, sid)]


"""sang năm mới thì chuyển sang ký hiệu của năm mới"""
async def _follow_series(
    session_factory: async_sessionmaker[AsyncSession], store_id: uuid.UUID, account: Optional[ProviderAccount], now: datetime,
) -> bool:
    """A new year: exactly one series of the same template for the new year is taken over (audited); otherwise the store is
    suspended with SERIES_EXPIRED until a person chooses. True when the series is fine afterwards."""
    today = vn_date(now)
    async with session_factory() as db:
        cfg = await db.get(EinvoiceProviderConfig, store_id, with_for_update=True)
        if cfg is None or not series_expired(cfg.invoice_series, today):
            await db.rollback()
            return True
        fresh = [t for t in (account.templates if account else ()) if t.template_code == cfg.template_code
                 and series_year(t.invoice_series) == _yy(today)]
        if len(fresh) == 1:
            before = cfg.invoice_series
            cfg.invoice_series = fresh[0].invoice_series
            audit(db, store_id=store_id, user_id=None, module="TAX", action=SERIES_ACTION, entity="einvoice_provider_configs",
                  entity_id=store_id, summary="Tự đổi ký hiệu hóa đơn sang năm mới",
                  before={"invoice_series": before}, after={"invoice_series": cfg.invoice_series})
            await db.commit()
            return True
        await db.rollback()
    await suspension.suspend_store(session_factory, store_id, "SERIES_EXPIRED",
                                   "Ký hiệu hóa đơn đã hết hiệu lực, cần chọn ký hiệu mới", now)
    return False


"""làm mới tài khoản các cửa hàng bị treo hoặc ký hiệu cũ"""
async def refresh_accounts_once(
    session_factory: async_sessionmaker[AsyncSession], provider: Any, *, now: datetime, store_id: Optional[uuid.UUID] = None,
    interval: timedelta = REFRESH_INTERVAL,
) -> int:
    """ADR 3.6, 5.2: for each SePay store that is suspended (or whose series year has passed) and was not looked at in the
    last `interval` (per process): read the account at SePay (outside any transaction), follow the new yearly series, and end the
    suspension when the account is active, approved and has quota. Returns how many suspensions ended. A provider answer
    that is not data changes nothing. `store_id` forces one store (tests, the "check again" action)."""
    snapshot_of = getattr(provider, "account_snapshot", None)
    if snapshot_of is None:
        return 0
    ended = 0
    for sid in await _due_stores(session_factory, now, store_id):
        if store_id is None and (_last_refresh.get(sid) or datetime.min.replace(tzinfo=timezone.utc)) + interval > now:
            continue
        _last_refresh[sid] = now
        async with session_factory() as db:
            cfg = await db.get(EinvoiceProviderConfig, sid)
            context = build_context(sid, cfg, now) if cfg is not None else None
            account_id = cfg.provider_account_id if cfg is not None else None
        if context is None:
            continue
        snapshot = await snapshot_of(context)
        if not isinstance(snapshot, AccountSnapshot):
            logger.warning("Làm mới tài khoản SePay của cửa hàng %s chưa được: %s", sid, type(snapshot).__name__)
            continue
        account = next((a for a in snapshot.accounts if a.id == account_id), None)
        if account is None:
            await suspension.suspend_store(session_factory, sid, "ACCOUNT_NOT_FOUND", "Không còn thấy tài khoản SePay", now)
            continue
        if not await _follow_series(session_factory, sid, account, now):
            continue
        if resumable(account, snapshot.quota_remaining) and await suspension.resume_store(session_factory, sid, now):
            ended += 1
    if len(_last_refresh) > SWEEP_THRESHOLD:
        for key in [k for k, at in _last_refresh.items() if now - at >= interval]:
            del _last_refresh[key]
    return ended
