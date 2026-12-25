"""`SepayEinvoiceProvider`: SePay eInvoice API v1 behind the context-based `EinvoiceProvider` interface (ADR-M11-0002).

Sending is asynchronous: create/adjust/replace answer `ProviderAccepted(tracking_code)`; `check` then reports Pending,
Success or Failed. `reference_code` (= `einvoice_outbox.id`) is the idempotency key: SePay answers a repeated one with 409
`EINVOICE_DOCUMENT_EXISTED`, and this class then looks the document up by `reference_code` and reports ITS state, so a
resend after a lost answer never creates a second invoice. A `Failed` message "chưa xác nhận được kết quả" is
`ProviderUnknown`: the worker never resends it.

`check` follows the check path SePay returned for the document (`tracking_url`, same host only: SSRF guard). `ProviderAccepted`
carries it as `tracking_path` (path and query); the worker stores it in `einvoice_outbox.tracking_path` and passes it back, so
it survives a restart. Without a stored path (rows of before S10e, a path that fails `safe_tracking_path`) it composes
`/v1/invoices/{create|adjust|replace}/check/{tracking_code}`. The SePay documentation contradicts itself about the check
path of adjust and replace, so nothing is assumed beyond that fallback.

Read commands used by later slices (provider accounts, business locations, invoice list, usage, files) are here too.
The Protocol methods `register`, `status` and `list_issued` of the mock era are not supported by SePay.
"""
from __future__ import annotations

import logging
import uuid
from collections import OrderedDict
from datetime import date, datetime, timedelta, timezone
from typing import Any, NamedTuple, Optional
from urllib.parse import quote, urlsplit

from app.modules.tax.einvoice.provider import (
    AccountSnapshot, Capabilities, CheckResult, LookupResult, ProviderAccepted, ProviderAccount, ProviderAccountBlocked,
    ProviderContext, ProviderOk, ProviderPending, ProviderRejected, ProviderResult, ProviderTemplate, ProviderTransient,
    ProviderUnavailable, ProviderUnknown, RegistrationResult, SubmitResult,
)
from app.modules.tax.einvoice.secrets import SecretValue, SepayCredentials
from app.modules.tax.einvoice.sepay import mapping
from app.modules.tax.einvoice.sepay.client import MAX_FILE_BYTES, Issued, Reply, SepayClient

logger = logging.getLogger(__name__)

CAPABILITIES = Capabilities(async_issue=True, error_notice=False, replace=True, sync_registration=False, files=True)
UNSUPPORTED = "EINVOICE_OPERATION_UNSUPPORTED"
# Paths of API v1. [XÁC MINH] business-locations, usage, download: not confirmed by the research notes.
PATH_CREATE, PATH_ADJUST, PATH_REPLACE = "/v1/invoices/create", "/v1/invoices/adjust", "/v1/invoices/replace"
PATH_CHECK = "/v1/invoices/{op}/check/{tracking_code}"
PATH_ACCOUNTS = "/v1/provider-accounts"
PATH_LOCATIONS = "/v1/business-locations"
PATH_INVOICES = "/v1/invoices"
PATH_USAGE = "/v1/usage"
SANDBOX_URL_PREFIX = "https://einvoice-api-sandbox."
PATH_DOWNLOAD ="/v1/invoices/{tracking_code}/download"    # verified on sandbox: tracking_code or reference_code
CHECK_OPERATIONS = {"ISSUE": "create", "ADJUST": "adjust", "REPLACE": "replace"}
_REMEMBER = 10_000
TRACKING_PATH_MAX = 300      # `einvoice_outbox.tracking_path` is VARCHAR(300)


"""chỉ chấp nhận đường dẫn kiểm tra an toàn của SePay"""
def safe_tracking_path(path: Optional[str]) -> Optional[str]:
    """The stored check path when it is a plain absolute path of API v1 (never another host, never `..`); else None.
    The path comes from our own database but is re-checked on every use (defence in depth against SSRF)."""
    if not isinstance(path, str) or not path.startswith("/v1/") or len(path) > TRACKING_PATH_MAX:
        return None
    if "\\" in path or ".." in path or any(ch.isspace() or ord(ch) < 32 for ch in path):
        return None
    return path


class InvoicePage(NamedTuple):
    items: list[dict[str, Any]]
    has_more: bool


class ManualDocuments(NamedTuple):
    """Hand-made SePay invoices of a period. `truncated`: more pages exist than were read, so the list may be incomplete."""
    documents: list[dict[str, Any]]
    truncated: bool


MAX_LIST_PAGES = 50                          # ADR 12: more pages than this make the reconciliation `truncated`
COUNTED_STATUSES = {"issued", "adjusted"}    # "replaced" is dropped (its replacement counts); drafts and failures never count
_UNDATED = object()


"""lấy mã định danh của hóa đơn lập tay"""
def _manual_ref(raw: dict[str, Any]) -> Optional[str]:
    """Identity of a listed invoice: `reference_code`, else its `id` (a hand-made invoice may have no reference)."""
    invoice = raw.get("invoice") if isinstance(raw.get("invoice"), dict) else raw
    for key in ("reference_code", "id"):
        value = invoice.get(key)
        if isinstance(value, (str, int)) and not isinstance(value, bool) and str(value).strip():
            return str(value).strip()[:100]
    return None


"""chuẩn hóa một hóa đơn lập tay để đối soát"""
def _manual_document(raw: dict[str, Any], ref: str):
    """Neutral form of a listed hand-made invoice: None (not counted), `_UNDATED` (no readable issue time) or
    `ProviderTransient` (an amount that is present but unreadable: the total would be wrong, so the list is refused).
    The sign follows `document_type` (`mapping.signed_manual_total`): SePay lists a decrease adjustment (7) with a positive
    total (Q-S15, verified 2026-11-23). Status stays a filter too: only issued/adjusted documents count."""
    invoice = raw.get("invoice") if isinstance(raw.get("invoice"), dict) else raw
    source = invoice.get("source", raw.get("source"))
    if isinstance(source, str) and source.strip().lower() != "manual":
        return None                                    # the server ignored the `source` filter: API invoices are ours
    status = invoice.get("status")
    if isinstance(status, str) and status.strip().lower() not in COUNTED_STATUSES:
        return None
    issued = mapping.moment(invoice.get("issued_date") or invoice.get("issued_at"))
    if issued is None:
        return _UNDATED
    try:
        total = mapping.money(invoice.get("total_amount"))
    except ValueError:
        return ProviderTransient(mapping.UNREADABLE)
    if total is None:
        return ProviderTransient(mapping.UNREADABLE)
    document_type = invoice.get("document_type")
    document_type = document_type if isinstance(document_type, int) and not isinstance(document_type, bool) else None
    signed = mapping.signed_manual_total(document_type, total)
    if signed is None:
        return None                                    # draft, deleted, replaced or information-only: adds no revenue
    return {"provider_ref": ref, "total_amount": signed, "issued_at": issued, "pos_invoice_code": None,
            "document_type": document_type}


"""đọc ngày từ chuỗi"""
def _parse_day(value: Any) -> Optional[date]:
    """Calendar day of `YYYY-MM-DD...` (the time part, if any, is ignored: SePay gives a day)."""
    if not isinstance(value, str) or len(value.strip()) < 10:
        return None
    try:
        return date.fromisoformat(value.strip()[:10])
    except ValueError:
        return None


"""đọc mẫu và ký hiệu hóa đơn"""
def _template(raw: dict[str, Any]) -> Optional[ProviderTemplate]:
    code, series = raw.get("template_code"), raw.get("invoice_series")
    if code is None or isinstance(code, (dict, list)) or not isinstance(series, str) or not series.strip():
        return None
    label = raw.get("invoice_label")
    return ProviderTemplate(str(code).strip(), series.strip(), label if isinstance(label, str) else "")


class _Memory(OrderedDict):
    """Small bounded map (oldest entries are dropped)."""

    """ghi vào bộ nhớ tạm có giới hạn kích thước"""
    def put(self, key: str, value: Any) -> None:
        self[key] = value
        self.move_to_end(key)
        while len(self) > _REMEMBER:
            self.popitem(last=False)


"""lời gọi đọc bị lỗi thì coi là lỗi tạm"""
def _as_blocked_or_transient(result: Any) -> Any:
    """Read calls answer Transient for anything that is not data; a blocked account stays blocked."""
    return ProviderTransient(result.message) if isinstance(result, ProviderRejected) else result


class SepayEinvoiceProvider:
    capabilities = CAPABILITIES

    """khởi tạo nhà cung cấp SePay"""
    def __init__(self, client: SepayClient):
        self._client = client
        self._tracking_urls = _Memory()     # tracking_code -> tracking_url given by SePay (same host only)
        self._references = _Memory()        # tracking_code -> reference_code
        self._date_rejections = _Memory()   # reference_code -> times SePay refused the invoice date

    """đóng kết nối"""
    async def aclose(self) -> None:
        await self._client.aclose()

    """quên token khi khóa của cửa hàng đổi"""
    def forget_store(self, store_id: uuid.UUID) -> None:
        """Credentials of the store changed or were removed: drop its cached token."""
        self._client.forget(store_id)

    # --- sending ---------------------------------------------------------------------------------------------------

    """phát hành hóa đơn gốc lên SePay"""
    async def issue(self, ctx: ProviderContext, doc: dict[str, Any], reference_code: str) -> SubmitResult:
        return await self._submit(ctx, "ISSUE", PATH_CREATE, reference_code, lambda: mapping.build_create_body(ctx, doc, reference_code))

    """điều chỉnh hóa đơn trên SePay"""
    async def adjust(
        self, ctx: ProviderContext, original_ref: str, doc: dict[str, Any], reference_code: str) -> SubmitResult:
        return await self._submit(ctx, "ADJUST", PATH_ADJUST, reference_code,
                                  lambda: mapping.build_adjust_body(ctx, original_ref, doc, reference_code))

    """thay thế hóa đơn trên SePay"""
    async def replace(
        self, ctx: ProviderContext, original_ref: str, doc: dict[str, Any], reference_code: str) -> SubmitResult:
        return await self._submit(ctx, "REPLACE", PATH_REPLACE, reference_code,
                                  lambda: mapping.build_replace_body(ctx, original_ref, doc, reference_code))

    """thông báo sai sót: SePay không hỗ trợ"""
    async def notify_error(
        self, ctx: ProviderContext, original_ref: str, doc: dict[str, Any], reference_code: str) -> SubmitResult:
        return ProviderRejected(UNSUPPORTED, "SePay không có API thông báo sai sót")

    """gửi yêu cầu lên SePay và đọc phản hồi"""
    async def _submit(self, ctx: ProviderContext, operation: str, path: str, reference_code: str, build) -> SubmitResult:
        try:
            body = build()
        except mapping.ConfigIncomplete as exc:
            return ProviderTransient(str(exc))
        except mapping.MappingError as exc:
            return ProviderRejected("PAYLOAD_SCHEMA_UNSUPPORTED" if str(exc) == "PAYLOAD_SCHEMA_UNSUPPORTED"
                                    else "PAYLOAD_INVALID", str(exc))
        reply = await self._client.call(ctx.store_id, ctx.provider_account_id, "POST", path, json=body)
        if not isinstance(reply, Reply):
            return reply
        if 200 <= reply.status < 300:
            accepted = mapping.parse_accepted(reply.status, reply.body, reference_code)
            if isinstance(accepted, ProviderTransient):
                return accepted
            tracking, url = accepted
            if url is not None and self._client.same_origin(url):
                self._tracking_urls.put(tracking, url)
            self._references.put(tracking, reference_code)
            return ProviderAccepted(reference_code=reference_code, tracking_code=tracking,
                                    tracking_path=self._path_of(url))
        code, message = mapping.error_of(reply.status, reply.body)
        if reply.status == 409 and code == mapping.EXISTED_CODE:
            return await self._after_conflict(ctx, reference_code)
        if code in mapping.DATE_INVALID_CODES:
            times = self._date_rejections.get(reference_code, 0) + 1
            self._date_rejections.put(reference_code, times)
            # the first refusal is a resend with the new day's date; a second one is final
            return ProviderTransient(message) if times == 1 else ProviderRejected(code, message)
        if code in mapping.OUR_BUG_CODES:
            logger.error("SePay từ chối yêu cầu do PosTax dựng sai (%s), reference_code=%s", code, reference_code)
        return mapping.classify_error(reply.status, reply.body)

    """SePay báo mã đã tồn tại (409): tra hóa đơn cũ, không tạo mới"""
    async def _after_conflict(self, ctx: ProviderContext, reference_code: str) -> SubmitResult:
        """409 EINVOICE_DOCUMENT_EXISTED: the document is already at SePay. Report its state; never FAILED."""
        found = await self._lookup(ctx, reference_code)
        if found is None:
            return ProviderTransient("SePay báo reference_code đã tồn tại nhưng không tra cứu được hóa đơn")
        if isinstance(found, ProviderPending) and found.tracking_code:
            self._references.put(found.tracking_code, reference_code)
        return found

    # --- polling and lookup ------------------------------------------------------------------------------------------

    """lấy phần đường dẫn của địa chỉ kiểm tra"""
    def _path_of(self, url: Optional[str]) -> Optional[str]:
        """Path and query of a `tracking_url` of the configured host, or None (other host, odd characters, too long)."""
        if not url or not self._client.same_origin(url):
            return None
        parts = urlsplit(url)
        return safe_tracking_path(parts.path + (f"?{parts.query}" if parts.query else ""))

    """chọn địa chỉ để hỏi kết quả"""
    def _check_url(self, operation: str, tracking_code: str, tracking_path: Optional[str] = None) -> Optional[str]:
        stored = safe_tracking_path(tracking_path)
        if stored is not None:
            return stored                      # the path SePay gave for this document, kept across restarts
        remembered = self._tracking_urls.get(tracking_code)
        if remembered is not None and self._client.same_origin(remembered):
            return remembered
        kind = CHECK_OPERATIONS.get(operation)
        return None if kind is None else PATH_CHECK.format(op=kind, tracking_code=quote(tracking_code, safe=""))

    """hỏi kết quả bằng mã theo dõi"""
    async def check(
        self, ctx: ProviderContext, operation: str, tracking_code: str, tracking_path: Optional[str] = None,
    ) -> CheckResult:
        url = self._check_url(operation, tracking_code, tracking_path)
        if url is None:
            return ProviderRejected(UNSUPPORTED, f"Thao tác {operation} không có kiểm tra trạng thái trên SePay")
        reply = await self._client.call(ctx.store_id, ctx.provider_account_id, "GET", url)
        if not isinstance(reply, Reply):
            return reply
        if 200 <= reply.status < 300:
            result = mapping.parse_check(reply.status, reply.body, self._references.get(tracking_code))
            if isinstance(result, (ProviderOk, ProviderRejected, ProviderUnknown)):
                self._tracking_urls.pop(tracking_code, None)
                self._references.pop(tracking_code, None)
            return result
        code, message = mapping.error_of(reply.status, reply.body)
        if reply.status == 404 and code not in mapping.ACCOUNT_CODES:
            return ProviderUnknown("SePay không tìm thấy mã tra cứu của hóa đơn đã nhận")
        # a failed check says nothing about the document: keep polling (the worker turns "too long" into UNKNOWN)
        return _as_blocked_or_transient(mapping.classify_error(reply.status, reply.body))

    """tra hóa đơn theo mã tham chiếu"""
    async def _lookup(self, ctx: ProviderContext, reference_code: str):
        reply = await self._client.call(
            ctx.store_id, ctx.provider_account_id, "GET", f"{PATH_INVOICES}/{quote(reference_code, safe='')}")
        if not isinstance(reply, Reply):
            return reply
        if 200 <= reply.status < 300:
            return mapping.parse_lookup(reply.body, reference_code)
        code, _message = mapping.error_of(reply.status, reply.body)
        if reply.status == 404 and code not in mapping.ACCOUNT_CODES:
            return None
        return _as_blocked_or_transient(mapping.classify_error(reply.status, reply.body))

    """tra theo mã tham chiếu cho worker"""
    async def lookup(self, ctx: ProviderContext, reference_code: str) -> LookupResult:
        result = await self._lookup(ctx, reference_code)
        if isinstance(result, ProviderAccountBlocked):
            return ProviderTransient(result.message)
        return result

    # --- mock-era calls SePay does not have -------------------------------------------------------------------------

    """đăng ký: SePay không có API này"""
    async def register(self, store_tax_code: str, payload: dict[str, Any]) -> RegistrationResult:
        return ProviderRejected(UNSUPPORTED, "Đăng ký hóa đơn điện tử với SePay làm trên my.sepay.vn, không có API")

    """hỏi theo provider_ref: SePay không hỗ trợ"""
    async def status(self, provider_ref: str) -> ProviderResult:
        return ProviderTransient("SePay không có tra cứu theo provider_ref; dùng check/lookup")

    """lấy danh sách theo mã số thuế: SePay không hỗ trợ"""
    async def list_issued(self, store_tax_code, start, end, limit: int = 5000) -> list[dict[str, Any]]:
        raise ProviderUnavailable("SePay không có danh sách theo MST; đối chiếu dùng list_manual_documents")

    """lấy các hóa đơn lập tay trong kỳ để đối soát"""
    async def list_manual_documents(self, ctx: ProviderContext, start: datetime, end: datetime, *,
                                    max_pages: Optional[int] = None) -> "ManualDocuments | ProviderTransient | ProviderAccountBlocked":
        """Invoices the household made by hand on my.sepay.vn (`source=manual`) whose issue time is in [start, end) (D-0002-17).
        Documents made through the API are NOT read here: PosTax compares those with the figures it stored itself.
        No date filter is documented, so every page is read (at most `max_pages`; more means `truncated`) and the day is
        filtered here. Stops early on an empty page or a page that brings nothing new (a server that ignores `page`)."""
        documents: dict[str, dict[str, Any]] = {}      # in the period
        seen: set[str] = set()                         # every reference read, in the period or not
        undated = 0
        truncated = True
        for page in range(1, (max_pages or MAX_LIST_PAGES) + 1):
            result = await self.list_invoices(ctx, page=page, source="manual")
            if not isinstance(result, InvoicePage):
                return result
            before = len(seen)
            for raw in result.items:
                ref = _manual_ref(raw)
                if ref is None:
                    continue
                seen.add(ref)
                parsed = _manual_document(raw, ref)
                if parsed is None:
                    continue                           # not an issued document (draft, cancelled, ...) or not manual
                if parsed is _UNDATED:
                    undated += 1
                    continue
                if isinstance(parsed, ProviderTransient):
                    return parsed
                if start <= parsed["issued_at"] < end:
                    documents.setdefault(ref, parsed)
            if not result.has_more or len(seen) == before:
                truncated = False
                break
        if undated:
            logger.warning("Danh sách hóa đơn SePay có %d chứng từ không đọc được ngày lập, bỏ qua khi đối chiếu", undated)
        return ManualDocuments(list(documents.values()), truncated)

    # --- read commands for later slices ----------------------------------------------------------------------------

    """gọi API GET của SePay"""
    async def _get(self, ctx: ProviderContext, path: str, params: Optional[dict[str, Any]] = None, *,
                   not_found_ok: bool = False, max_bytes: Optional[int] = None):
        extra = {} if max_bytes is None else {"max_bytes": max_bytes}
        reply = await self._client.call(ctx.store_id, ctx.provider_account_id, "GET", path, params=params, **extra)
        return self._interpret(reply, not_found_ok)

    """diễn giải phản hồi của lời gọi đọc"""
    @staticmethod
    def _interpret(reply: Any, not_found_ok: bool):
        """The `Reply` of a 2xx answer; None for a 404 when `not_found_ok`; else Transient / Blocked."""
        if not isinstance(reply, Reply):
            return reply
        if reply.too_large:
            return ProviderTransient("Phản hồi của nhà cung cấp quá lớn")
        if 200 <= reply.status < 300:
            return reply
        code, _message = mapping.error_of(reply.status, reply.body)
        if reply.status == 404 and not_found_ok and code not in mapping.ACCOUNT_CODES:
            return None
        return _as_blocked_or_transient(mapping.classify_error(reply.status, reply.body))

    """lấy danh sách phần tử trong phản hồi"""
    @staticmethod
    def _items(body: Optional[dict[str, Any]]) -> Optional[list[dict[str, Any]]]:
        raw = (body or {}).get("data")
        if isinstance(raw, dict):
            raw = raw.get("items", raw.get("invoices", raw.get("data")))
        return [item for item in raw if isinstance(item, dict)] if isinstance(raw, list) else None

    # --- account snapshot for the setup flow (slice S10d) ------------------------------------------------------------

    """đọc tài khoản, mẫu hóa đơn và hạn ngạch còn lại"""
    async def _snapshot(self, get) -> "AccountSnapshot | ProviderTransient | ProviderAccountBlocked":
        """Accounts (with the templates of the active ones) and the remaining quota. `get(path, not_found_ok)` answers
        like `_get`. Verified on the sandbox (2026-11-20): the account detail has the templates but NOT the tax approval
        date; `/v1/usage` has `quota_remaining` and `tax_authority_approved_date` of the credentials' tenant, so that date
        is the fallback of every active account when the list or the detail does not carry one."""
        reply = await get(PATH_ACCOUNTS, False)
        if not isinstance(reply, Reply):
            return reply
        items = self._items(reply.body)
        if items is None:
            return ProviderTransient(mapping.UNREADABLE)
        parsed: list[ProviderAccount] = []
        for item in items:
            raw_id = item.get("id")
            if raw_id is None or isinstance(raw_id, (dict, list)):
                continue
            account_id = str(raw_id)
            active, detail = bool(item.get("active", item.get("is_active", False))), {}
            if active:
                detail_reply = await get(f"{PATH_ACCOUNTS}/{quote(account_id, safe='')}", True)
                if detail_reply is None:
                    continue                      # vanished between the two calls
                if not isinstance(detail_reply, Reply):
                    return detail_reply
                detail = mapping.data_of(detail_reply.body)
                active = bool(detail.get("active", detail.get("is_active", active)))
            approved = _parse_day(detail.get("tax_authority_approved_date")) or _parse_day(item.get("tax_authority_approved_date"))
            templates = tuple(t for t in (_template(raw) for raw in detail.get("templates") or [] if isinstance(raw, dict)) if t)
            parsed.append(ProviderAccount(account_id, str(item.get("provider") or item.get("name") or ""), active, approved, templates))
        usage_reply = await get(PATH_USAGE, False)
        if not isinstance(usage_reply, Reply):
            return usage_reply
        usage = mapping.data_of(usage_reply.body)
        try:
            quota = mapping.money(usage.get("quota_remaining"))
        except ValueError:
            quota = None
        fallback = _parse_day(usage.get("tax_authority_approved_date"))
        if fallback is None and self._client.base_url.startswith(SANDBOX_URL_PREFIX):
            # The sandbox reports no approval date (it skips the tax-authority date check): treat it as approved today.
            fallback = datetime.now(timezone(timedelta(hours=7))).date()
        accounts = tuple(a._replace(approved_date=a.approved_date or fallback) if a.active else a for a in parsed)
        return AccountSnapshot(accounts, quota)

    """kiểm tra một khóa chưa lưu"""
    async def probe_accounts(
        self, client_id: str, client_secret: str,
    ) -> "AccountSnapshot | ProviderTransient | ProviderAccountBlocked":
        """Check a key that is NOT saved yet: token, accounts, templates, usage. Nothing is cached; a refused key is
        `ProviderAccountBlocked(INVALID_CREDENTIALS)`."""
        issued = await self._client.issue_token(SepayCredentials(client_id, SecretValue(client_secret)))
        if not isinstance(issued, Issued):
            return issued
        gate = f"probe:{client_id}"

        async def get(path: str, not_found_ok: bool):
            return self._interpret(await self._client.call_with_token(gate, issued.token, "GET", path), not_found_ok)

        return await self._snapshot(get)

    """đọc tài khoản bằng khóa đã lưu"""
    async def account_snapshot(self, ctx: ProviderContext) -> "AccountSnapshot | ProviderTransient | ProviderAccountBlocked":
        """Same as `probe_accounts` for the key already saved for `ctx.store_id`."""
        async def get(path: str, not_found_ok: bool):
            return await self._get(ctx, path, not_found_ok=not_found_ok)

        return await self._snapshot(get)

    """lấy danh sách tài khoản nhà cung cấp"""
    async def provider_accounts(self, ctx: ProviderContext):
        """`GET /v1/provider-accounts`: list of accounts, or Transient/Blocked."""
        reply = await self._get(ctx, PATH_ACCOUNTS)
        if not isinstance(reply, Reply):
            return reply
        items = self._items(reply.body)
        return ProviderTransient(mapping.UNREADABLE) if items is None else items

    """lấy chi tiết một tài khoản"""
    async def provider_account(self, ctx: ProviderContext, account_id: str):
        """`GET /v1/provider-accounts/{id}`: the account with its templates; None when it does not exist."""
        reply = await self._get(ctx, f"{PATH_ACCOUNTS}/{quote(account_id, safe='')}", not_found_ok=True)
        if not isinstance(reply, Reply):
            return reply
        data = mapping.data_of(reply.body)
        return data if data else ProviderTransient(mapping.UNREADABLE)

    """lấy danh sách địa điểm kinh doanh"""
    async def business_locations(self, ctx: ProviderContext):
        reply = await self._get(ctx, PATH_LOCATIONS, params={"provider_account_id": ctx.provider_account_id}
                                if ctx.provider_account_id else None)
        if not isinstance(reply, Reply):
            return reply
        items = self._items(reply.body)
        return ProviderTransient(mapping.UNREADABLE) if items is None else items

    """lấy một trang danh sách hóa đơn"""
    async def list_invoices(
        self, ctx: ProviderContext, *, page: int = 1, source: Optional[str] = None, document_type: Optional[int] = None,
        seller_store_xid: Optional[str] = None,
    ):
        """`GET /v1/invoices`: one page (`InvoicePage`). [XÁC MINH] Q-S15: no date filter is documented."""
        params: dict[str, Any] = {"page": page}
        for name, value in (("source", source), ("document_type", document_type), ("seller_store_xid", seller_store_xid)):
            if value is not None:
                params[name] = value
        reply = await self._get(ctx, PATH_INVOICES, params)
        if not isinstance(reply, Reply):
            return reply
        items = self._items(reply.body)
        if items is None:
            return ProviderTransient(mapping.UNREADABLE)
        paging = (reply.body or {}).get("pagination") or (reply.body or {}).get("meta") or {}
        paging = paging if isinstance(paging, dict) else {}
        current = paging.get("current_page") or paging.get("page") or page
        last = paging.get("total_pages") or paging.get("last_page") or 0
        more = bool(paging.get("has_more") or paging.get("has_next")
                    or (isinstance(current, int) and isinstance(last, int) and current < last))
        return InvoicePage(items, more)

    """lấy chi tiết hóa đơn theo mã tham chiếu"""
    async def invoice(self, ctx: ProviderContext, reference_code: str):
        """`GET /v1/invoices/{reference_code}`: the raw detail (dict), None when absent."""
        reply = await self._get(ctx, f"{PATH_INVOICES}/{quote(reference_code, safe='')}", not_found_ok=True)
        if not isinstance(reply, Reply):
            return reply
        return mapping.data_of(reply.body)

    """lấy thông tin sử dụng gói"""
    async def usage(self, ctx: ProviderContext):
        """`GET /v1/usage`: the raw usage data (dict)."""
        reply = await self._get(ctx, PATH_USAGE)
        return reply if not isinstance(reply, Reply) else mapping.data_of(reply.body)

    """lấy số hóa đơn còn được phát hành"""
    async def quota_remaining(self, ctx: ProviderContext) -> "int | ProviderTransient | ProviderAccountBlocked":
        """Invoices the account may still issue (`data.quota_remaining`, verified on the sandbox 2026-11-20). A missing or
        unreadable number is `ProviderTransient`: the quota is never guessed."""
        data = await self.usage(ctx)
        if not isinstance(data, dict):
            return data
        try:
            quota = mapping.money(data.get("quota_remaining"))
        except ValueError:
            quota = None
        return ProviderTransient("SePay không trả hạn ngạch còn lại") if quota is None else max(quota, 0)

    """tải file PDF hoặc XML của hóa đơn"""
    async def download(self, ctx: ProviderContext, tracking_code: str, kind: str):
        """PDF or XML of an issued document as bytes (base64 in the answer), at most 5 MB."""
        if kind not in ("pdf", "xml"):
            return ProviderRejected("INVALID_FILE_KIND", "Chỉ hỗ trợ pdf hoặc xml")
        reply = await self._get(ctx, PATH_DOWNLOAD.format(tracking_code=quote(tracking_code, safe="")), {"type": kind},
                                not_found_ok=True, max_bytes=MAX_FILE_BYTES)
        if reply is None or not isinstance(reply, Reply):
            return reply
        return mapping.decode_file(mapping.data_of(reply.body), kind)
