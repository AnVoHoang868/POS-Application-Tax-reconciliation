"""`HttpEinvoiceProvider`: calls the einvoice-mock service (spec 8A.2). Idempotency-Key = `einvoice_outbox.id`.

Mapping (ADR 9.1): 2xx -> ProviderOk; 4xx except 408/429 -> ProviderRejected; 408, 429, 5xx, network errors and
timeouts -> ProviderTransient. 401/403 also count as transient: a wrong API key is a configuration problem that must
not kill (DEAD) every invoice in the queue. A 2xx answer that cannot be read (bad JSON, missing or oversized fields,
a provider reference that is not a plain token) is transient too. The API key is never logged.
"""
from __future__ import annotations

import logging
import re
import uuid
from datetime import datetime, timezone
from typing import Any, Optional
from urllib.parse import quote

import httpx

from app.modules.tax.einvoice.provider import (
    ProviderOk, ProviderRejected, ProviderResult, ProviderTransient, ProviderUnavailable, RegistrationOk,
    RegistrationResult,
)

logger = logging.getLogger(__name__)
_TRANSIENT_4XX = {401, 403, 408, 429}
_MESSAGE_LIMIT = 500
_REF_RE = re.compile(r"[A-Za-z0-9-]{1,100}")  # provider_ref of the mock is "MOCK-<hex>"; nothing else is accepted
_SERIES_MAX = 20           # invoice_einvoices.series
_AUTHORITY_CODE_MAX = 100  # invoice_einvoices.tax_authority_code
_UNREADABLE = "Phản hồi của nhà cung cấp không đọc được"


class _Unreadable(Exception):
    """A 2xx body that does not have the documented shape."""


"""đổi chuỗi thời gian nhà cung cấp trả về thành datetime"""
def _moment(value: Any) -> Optional[datetime]:
    if not isinstance(value, str):
        return None
    try:
        parsed = datetime.fromisoformat(value.replace("Z", "+00:00"))
    except ValueError:
        return None
    return parsed if parsed.tzinfo else parsed.replace(tzinfo=timezone.utc)


"""đọc nội dung lỗi trong phản hồi"""
def _error_body(response: httpx.Response) -> tuple[str, str]:
    try:
        body = response.json()
        code, message = str(body.get("code") or ""), str(body.get("message") or "")
    except (ValueError, AttributeError):
        code, message = "", ""
    return code or f"HTTP_{response.status_code}", (message or f"Nhà cung cấp trả HTTP {response.status_code}")[:_MESSAGE_LIMIT]


"""kiểm tra mã tham chiếu nhận về có hợp lệ"""
def valid_ref(value: Any) -> bool:
    return isinstance(value, str) and _REF_RE.fullmatch(value) is not None


"""lấy chuỗi không bắt buộc, quá dài thì bỏ"""
def _optional_text(value: Any, limit: int) -> Optional[str]:
    if value is None:
        return None
    if not isinstance(value, str) or len(value) > limit:
        raise _Unreadable
    return value


"""đọc phản hồi thành công thành kết quả phát hành"""
def _ok_from(body: Any) -> ProviderOk:
    """Raises `_Unreadable` for any answer that would not fit the e-invoice columns."""
    if not isinstance(body, dict) or not valid_ref(body.get("provider_ref")):
        raise _Unreadable
    number = body.get("number")
    if number is not None and (isinstance(number, bool) or not isinstance(number, int) or not 0 <= number < 2**31):
        raise _Unreadable
    status = "ISSUED" if body.get("status") in ("ISSUED", "ADJUSTED", "REPLACED") else "RECEIVED"
    return ProviderOk(
        status=status, provider_ref=body["provider_ref"], series=_optional_text(body.get("series"), _SERIES_MAX),
        number=number, tax_authority_code=_optional_text(body.get("tax_authority_code"), _AUTHORITY_CODE_MAX),
        issued_at=_moment(body.get("issued_at")))

WRITE_TIMEOUT_SECONDS = 5.0  # sending a small JSON body; connect, pool and read timeouts come from settings


class HttpEinvoiceProvider:
    """khởi tạo client HTTP của nhà cung cấp giả lập"""
    def __init__(self, base_url: str, api_key: str, *, connect_timeout: float = 3.0, read_timeout: float = 10.0,
                 client: Optional[httpx.AsyncClient] = None):
        """`client` is injectable so tests can mount the mock in-process (ASGI transport)."""
        self._client = client or httpx.AsyncClient(
            base_url=base_url.rstrip("/"),
            timeout=httpx.Timeout(read_timeout, connect=connect_timeout, write=WRITE_TIMEOUT_SECONDS,
                                  pool=connect_timeout))
        self._headers = {"X-Api-Key": api_key}

    """đóng kết nối HTTP"""
    async def aclose(self) -> None:
        await self._client.aclose()

    """gửi một yêu cầu HTTP tới nhà cung cấp"""
    async def _call(self, method: str, path: str, *, key: Optional[uuid.UUID] = None,
                    json: Any = None, params: Optional[dict] = None) -> httpx.Response | ProviderTransient:
        headers = dict(self._headers)
        if key is not None:
            headers["Idempotency-Key"] = str(key)
        try:
            return await self._client.request(method, path, headers=headers, json=json, params=params)
        except httpx.HTTPError as exc:
            return ProviderTransient(f"Lỗi kết nối nhà cung cấp: {type(exc).__name__}")

    """phân loại phản hồi: thành công, lỗi tạm hay từ chối"""
    @staticmethod
    def _classify(response: httpx.Response | ProviderTransient) -> ProviderResult:
        if isinstance(response, ProviderTransient):
            return response
        code = response.status_code
        if 200 <= code < 300:
            try:
                return _ok_from(response.json())
            except (ValueError, _Unreadable):
                return ProviderTransient(_UNREADABLE)
        if code in _TRANSIENT_4XX or code >= 500:
            return ProviderTransient(_error_body(response)[1])
        if 400 <= code < 500:
            return ProviderRejected(*_error_body(response))
        return ProviderTransient(f"Nhà cung cấp trả HTTP {code}")

    """đăng ký cửa hàng với nhà cung cấp"""
    async def register(self, store_tax_code: str, payload: dict[str, Any]) -> RegistrationResult:
        res = await self._call("POST", "/v1/registrations", json={"store_tax_code": store_tax_code, **payload})
        if isinstance(res, ProviderTransient) or res.status_code >= 500 or res.status_code in _TRANSIENT_4XX:
            return res if isinstance(res, ProviderTransient) else ProviderTransient(_error_body(res)[1])
        if res.status_code >= 400:
            return ProviderRejected(*_error_body(res))
        try:
            body = res.json()
            if body.get("status") != "ACCEPTED":
                message = str(body.get("message") or "Không tiếp nhận đăng ký")[:_MESSAGE_LIMIT]
                return ProviderRejected("REGISTRATION_REJECTED", message)
            ref, registered_at = body["registration_ref"], _moment(body.get("registered_at"))
        except (ValueError, KeyError, AttributeError):
            return ProviderTransient(_UNREADABLE)
        if not valid_ref(ref) or registered_at is None:  # no invented timestamp: the answer is unusable
            return ProviderTransient(_UNREADABLE)
        return RegistrationOk(ref, registered_at)

    """phát hành hóa đơn gốc"""
    async def issue(self, payload: dict[str, Any], idempotency_key: uuid.UUID) -> ProviderResult:
        return self._classify(await self._call("POST", "/v1/invoices", key=idempotency_key, json=payload))

    """gọi thao tác trên một hóa đơn đã có"""
    async def _on_ref(self, suffix: str, ref: str, payload: dict[str, Any], key: uuid.UUID) -> ProviderResult:
        if not valid_ref(ref):
            return ProviderRejected("INVALID_PROVIDER_REF", "Mã tham chiếu hóa đơn gốc không hợp lệ")
        path = f"/v1/invoices/{quote(ref, safe='')}/{suffix}"
        return self._classify(await self._call("POST", path, key=key, json=payload))

    """điều chỉnh hóa đơn"""
    async def adjust(self, original_ref: str, payload: dict[str, Any], idempotency_key: uuid.UUID) -> ProviderResult:
        return await self._on_ref("adjust", original_ref, payload, idempotency_key)

    """thay thế hóa đơn"""
    async def replace(self, original_ref: str, payload: dict[str, Any], idempotency_key: uuid.UUID) -> ProviderResult:
        return await self._on_ref("replace", original_ref, payload, idempotency_key)

    """thông báo sai sót"""
    async def notify_error(
        self, original_ref: str, payload: dict[str, Any], idempotency_key: uuid.UUID,
    ) -> ProviderResult:
        return await self._on_ref("error-notice", original_ref, payload, idempotency_key)

    """hỏi trạng thái hóa đơn"""
    async def status(self, provider_ref: str) -> ProviderResult:
        if not valid_ref(provider_ref):
            return ProviderTransient("Mã tham chiếu hóa đơn không hợp lệ")
        return self._classify(await self._call("GET", f"/v1/invoices/{quote(provider_ref, safe='')}"))

    """lấy danh sách hóa đơn đã phát hành"""
    async def list_issued(
        self, store_tax_code: str, start: datetime, end: datetime, limit: int = 5000,
    ) -> list[dict[str, Any]]:
        res = await self._call("GET", "/v1/invoices", params={
            "store_tax_code": store_tax_code, "from": start.isoformat(), "to": end.isoformat(),
            "status": "ISSUED,ADJUSTED", "limit": limit})
        if isinstance(res, ProviderTransient) or res.status_code != 200:
            logger.warning("einvoice list_issued failed: %s",
                           res.message if isinstance(res, ProviderTransient) else res.status_code)
            raise ProviderUnavailable("Không lấy được danh sách hóa đơn từ nhà cung cấp")
        try:
            items = res.json()["items"]
        except (ValueError, KeyError, TypeError):
            raise ProviderUnavailable("Danh sách hóa đơn của nhà cung cấp không đọc được") from None
        if not isinstance(items, list):
            raise ProviderUnavailable("Danh sách hóa đơn của nhà cung cấp không đọc được")
        return items
