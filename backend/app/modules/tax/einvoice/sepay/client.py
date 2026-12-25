"""HTTP client of SePay eInvoice API v1 (ADR-M11-0002 3.3, D-0002-04, D-0002-22). No business meaning here: it sends
requests, keeps the Bearer token and enforces the limits. `provider.py` gives the answers their meaning.

- One `httpx.AsyncClient` per process (timeouts connect/write/read; redirects are NOT followed, so no credential is ever
  sent to another host).
- Token: Basic `client_id:client_secret` -> Bearer token valid 24 h, cached in memory per store (never in the DB, never in
  a log). It is renewed before it expires (one hour of margin) and, when a request answers 401, ONCE for that request; the
  renewal is done under a per-store lock and compares with the token the failed request used, so two requests failing at
  once renew only once. A 401 on the token call itself means bad credentials: `ProviderAccountBlocked(INVALID_CREDENTIALS)`.
- Limits: at most one request in flight per provider account (a semaphore; the token call and the retry after a 401 run
  inside it), and at most `max_rps` requests per second per process (token bucket). A 429 puts the account on cooldown for
  `Retry-After` seconds (default 30): calls during the cooldown answer `ProviderTransient` without touching the network.
- Secrets: credentials come from an injected loader (`secrets.credentials_loader`), are used to build the Basic header and are
  dropped. Messages and exceptions carry only exception class names, never headers, bodies or tokens.
- Time: `clock` (monotonic seconds) and `sleep` are injectable so tests drive expiry, cooldown and the rate limit
  without waiting.
"""
from __future__ import annotations

import asyncio
import json as jsonlib
import logging
import time
import uuid
from dataclasses import dataclass, field
from typing import Any, Awaitable, Callable, NamedTuple, Optional
from urllib.parse import urlparse

import httpx

from app.modules.tax.einvoice.provider import ProviderAccountBlocked, ProviderTransient
from app.modules.tax.einvoice.secrets import CredentialsLoader, SecretError, SepayCredentials

logger = logging.getLogger(__name__)

WRITE_TIMEOUT_SECONDS = 5.0
TOKEN_PATH = "/v1/token"
DEFAULT_TOKEN_TTL_SECONDS = 86400.0
TOKEN_REFRESH_MARGIN_SECONDS = 3600.0
DEFAULT_RETRY_AFTER_SECONDS = 30
MAX_RETRY_AFTER_SECONDS = 3600
MAX_JSON_BYTES = 1_000_000
MAX_FILE_BYTES = 8_000_000          # base64 of a 5 MB file is about 6.7 MB
_UNREADABLE = "Phản hồi của nhà cung cấp không đọc được"


class Reply(NamedTuple):
    """An HTTP answer. `body` is the JSON object, None when the body is not a JSON object (or was too large)."""
    status: int
    body: Optional[dict[str, Any]]
    retry_after: Optional[int] = None
    too_large: bool = False


ClientResult = Reply | ProviderTransient | ProviderAccountBlocked


"""lấy phần giao thức, máy chủ, cổng của địa chỉ"""
def origin_of(url: str) -> tuple[str, str, int]:
    parts = urlparse(url)
    scheme = parts.scheme.lower()
    return scheme, (parts.hostname or "").lower(), parts.port or (443 if scheme == "https" else 80)


"""đọc số giây phải chờ trong header Retry-After"""
def parse_retry_after(value: Optional[str]) -> int:
    """`Retry-After` in seconds (a number); anything else gives the default."""
    try:
        seconds = int(float((value or "").strip()))
    except ValueError:
        return DEFAULT_RETRY_AFTER_SECONDS
    return min(max(seconds, 1), MAX_RETRY_AFTER_SECONDS)


class RateLimiter:
    """Token bucket: `rate` tokens per second, capacity `rate` (a burst of up to `rate` requests)."""

    """khởi tạo bộ giới hạn tốc độ gọi"""
    def __init__(self, rate: int, clock: Callable[[], float], sleep: Callable[[float], Awaitable[None]]):
        self._rate, self._clock, self._sleep = float(rate), clock, sleep
        self._tokens, self._stamp = float(rate), clock()
        self._lock = asyncio.Lock()

    """chờ tới lượt được gọi"""
    async def acquire(self) -> None:
        async with self._lock:
            while True:
                now = self._clock()
                self._tokens = min(self._rate, self._tokens + (now - self._stamp) * self._rate)
                self._stamp = now
                if self._tokens >= 1.0 - 1e-9:        # tolerance: float error must not cause a spin without progress
                    self._tokens = max(self._tokens - 1.0, 0.0)
                    return
                await self._sleep(max((1.0 - self._tokens) / self._rate, 0.001))


@dataclass(slots=True)
class _Token:
    value: str = field(repr=False)
    refresh_at: float


class Issued(NamedTuple):
    token: str
    ttl_seconds: float


class TokenManager:
    """Bearer token cache per store with a lock per store. `fetch(store_id)` talks to SePay."""

    """khởi tạo bộ quản lý token"""
    def __init__(self, fetch: Callable[[uuid.UUID], Awaitable["Issued | ProviderTransient | ProviderAccountBlocked"]],
                 clock: Callable[[], float]):
        self._fetch, self._clock = fetch, clock
        self._tokens: dict[uuid.UUID, _Token] = {}
        self._locks: dict[uuid.UUID, asyncio.Lock] = {}

    """kiểm tra token đang nhớ còn dùng được"""
    def _usable(self, store_id: uuid.UUID, stale: Optional[str]) -> Optional[str]:
        token = self._tokens.get(store_id)
        if token is not None and self._clock() < token.refresh_at and token.value != stale:
            return token.value
        return None

    """lấy token còn hạn, hết thì xin mới"""
    async def get(
        self, store_id: uuid.UUID, stale: Optional[str] = None,
    ) -> "str | ProviderTransient | ProviderAccountBlocked":
        """A token that is not about to expire. `stale` is the token a request just got 401 for: it is replaced
        unless another task already did."""
        token = self._usable(store_id, stale)
        if token is not None:
            return token
        lock = self._locks.setdefault(store_id, asyncio.Lock())
        async with lock:
            token = self._usable(store_id, stale)       # another task renewed it while we waited
            if token is not None:
                return token
            issued = await self._fetch(store_id)
            if not isinstance(issued, Issued):
                self._tokens.pop(store_id, None)
                return issued
            ttl = issued.ttl_seconds
            renew_after = max(ttl - TOKEN_REFRESH_MARGIN_SECONDS, ttl / 2)
            self._tokens[store_id] = _Token(issued.token, self._clock() + renew_after)
            return issued.token

    """bỏ token đang nhớ"""
    def forget(self, store_id: uuid.UUID) -> None:
        """Drop the cached token (credentials changed or removed)."""
        self._tokens.pop(store_id, None)


class SepayClient:
    """khởi tạo client gọi SePay"""
    def __init__(
        self, base_url: str, credentials: CredentialsLoader, *, transport: Optional[httpx.AsyncBaseTransport] = None,
        connect_timeout: float = 3.0, read_timeout: float = 15.0, max_rps: int = 5,
        clock: Callable[[], float] = time.monotonic, sleep: Callable[[float], Awaitable[None]] = asyncio.sleep,
    ):
        self.base_url = base_url.rstrip("/")
        self.origin = origin_of(self.base_url)
        self._credentials, self._clock = credentials, clock
        self._http = httpx.AsyncClient(
            base_url=self.base_url, transport=transport, follow_redirects=False,
            timeout=httpx.Timeout(read_timeout, connect=connect_timeout, write=WRITE_TIMEOUT_SECONDS, pool=connect_timeout))
        self._limiter = RateLimiter(max_rps, clock, sleep)
        self._gates: dict[str, asyncio.Semaphore] = {}
        self._cooldown_until: dict[str, float] = {}
        self.tokens = TokenManager(self._fetch_token, clock)

    """đóng kết nối"""
    async def aclose(self) -> None:
        await self._http.aclose()

    """quên token của một cửa hàng"""
    def forget(self, store_id: uuid.UUID) -> None:
        self.tokens.forget(store_id)

    """kiểm tra địa chỉ có đúng máy chủ SePay"""
    def same_origin(self, url: str) -> bool:
        """True when `url` points to the configured SePay host (scheme, host and port)."""
        try:
            return origin_of(url) == self.origin
        except ValueError:
            return False

    # --- low level ---------------------------------------------------------------------------------------------------

    """gửi yêu cầu HTTP thô, lỗi mạng trả về lỗi tạm"""
    async def _http_call(
        self, method: str, url: str, *, headers: Optional[dict[str, str]] = None, auth: Optional[httpx.Auth] = None,
        json: Any = None, params: Optional[dict[str, Any]] = None, max_bytes: int = MAX_JSON_BYTES,
    ) -> "Reply | ProviderTransient":
        await self._limiter.acquire()
        try:
            async with self._http.stream(method, url, headers=headers, auth=auth, json=json, params=params) as response:
                data, too_large = bytearray(), False
                async for chunk in response.aiter_bytes():
                    data += chunk
                    if len(data) > max_bytes:
                        too_large = True
                        break
                retry_after = parse_retry_after(response.headers.get("retry-after")) if response.status_code == 429 else None
                status = response.status_code
        except httpx.HTTPError as exc:
            return ProviderTransient(f"Lỗi kết nối nhà cung cấp: {type(exc).__name__}")
        body: Optional[dict[str, Any]] = None
        if not too_large and data:
            try:
                parsed = jsonlib.loads(bytes(data))
            except (ValueError, UnicodeDecodeError):
                parsed = None
            body = parsed if isinstance(parsed, dict) else None
        return Reply(status, body, retry_after, too_large)

    """đọc khóa của cửa hàng rồi xin token"""
    async def _fetch_token(self, store_id: uuid.UUID) -> "Issued | ProviderTransient | ProviderAccountBlocked":
        try:
            creds = await self._credentials(store_id)
        except SecretError as exc:
            logger.error("Không giải mã được khóa SePay của cửa hàng %s: %s", store_id, exc)
            return ProviderAccountBlocked("INVALID_CREDENTIALS", "Không đọc được khóa SePay đã lưu, cần nhập lại khóa")
        if creds is None:
            return ProviderAccountBlocked("INVALID_CREDENTIALS", "Cửa hàng chưa có khóa SePay")
        return await self.issue_token(creds)

    """đổi client id và secret lấy token"""
    async def issue_token(self, creds: SepayCredentials) -> "Issued | ProviderTransient | ProviderAccountBlocked":
        """Exchange credentials for a Bearer token. Public so the setup flow can check a key BEFORE it is saved."""
        auth = httpx.BasicAuth(creds.client_id, creds.client_secret.reveal())
        reply = await self._http_call("POST", TOKEN_PATH, auth=auth)
        if isinstance(reply, ProviderTransient):
            return reply
        if reply.status == 429:
            return ProviderTransient(f"SePay giới hạn tần suất, thử lại sau {reply.retry_after} giây")
        if reply.status in (400, 401, 403):
            return ProviderAccountBlocked("INVALID_CREDENTIALS", "SePay từ chối client_id/client_secret")
        if not 200 <= reply.status < 300:
            return ProviderTransient(f"SePay trả HTTP {reply.status} khi lấy token")
        data = (reply.body or {}).get("data")
        data = data if isinstance(data, dict) else (reply.body or {})
        token, expires_in = data.get("access_token"), data.get("expires_in", DEFAULT_TOKEN_TTL_SECONDS)
        if not isinstance(token, str) or not token or isinstance(expires_in, bool) or not isinstance(expires_in, (int, float)) \
                or expires_in <= 0:
            return ProviderTransient(_UNREADABLE)
        return Issued(token, float(expires_in))

    """khóa để mỗi tài khoản chỉ có một yêu cầu đang chạy"""
    def _gate(self, key: str) -> asyncio.Semaphore:
        return self._gates.setdefault(key, asyncio.Semaphore(1))

    """kiểm tra có đang phải nghỉ do bị giới hạn tần suất"""
    def _cooling(self, key: str) -> Optional[ProviderTransient]:
        until = self._cooldown_until.get(key)
        if until is None:
            return None
        remaining = until - self._clock()
        if remaining <= 0:
            self._cooldown_until.pop(key, None)
            return None
        return ProviderTransient(f"SePay giới hạn tần suất, thử lại sau {int(remaining) + 1} giây")

    # --- one authenticated request ---------------------------------------------------------------------------------

    """gọi API có token, tự làm mới khi 401, nghỉ khi 429"""
    async def call(
        self, store_id: uuid.UUID, account_key: Optional[str], method: str, url: str, *, json: Any = None,
        params: Optional[dict[str, Any]] = None, max_bytes: int = MAX_JSON_BYTES,
    ) -> ClientResult:
        """Authenticated request. `url` is a path under the base URL or an absolute URL of the SAME host (the caller checks
        it with `same_origin`). Returns the `Reply` (any status, except that a 401 is retried once with a new token and a
        429 sets the cooldown), a `ProviderTransient`, or `ProviderAccountBlocked(INVALID_CREDENTIALS)`."""
        key = account_key or str(store_id)
        async with self._gate(key):
            cooling = self._cooling(key)
            if cooling is not None:
                return cooling
            token = await self.tokens.get(store_id)
            if not isinstance(token, str):
                return token
            reply = await self._authorized(method, url, token, json, params, max_bytes)
            if isinstance(reply, Reply) and reply.status == 401:
                renewed = await self.tokens.get(store_id, stale=token)    # once: a second 401 is final
                if not isinstance(renewed, str):
                    return renewed
                reply = await self._authorized(method, url, renewed, json, params, max_bytes)
                if isinstance(reply, Reply) and reply.status == 401:
                    self.tokens.forget(store_id)
                    return ProviderAccountBlocked("INVALID_CREDENTIALS", "SePay từ chối token sau khi làm mới")
            if isinstance(reply, Reply) and reply.status == 429:
                seconds = reply.retry_after or DEFAULT_RETRY_AFTER_SECONDS
                self._cooldown_until[key] = self._clock() + seconds
                return ProviderTransient(f"SePay giới hạn tần suất, thử lại sau {seconds} giây")
            return reply

    """gọi API bằng token đưa sẵn (dùng khi kiểm tra khóa chưa lưu)"""
    async def call_with_token(
        self, gate_key: str, token: str, method: str, url: str, *, params: Optional[dict[str, Any]] = None,
    ) -> "Reply | ProviderTransient":
        """One request with a token the caller holds (the key check before saving: nothing is cached or stored). Same
        limits as `call` (one in flight per `gate_key`, process rate); a 429 is reported as Transient."""
        async with self._gate(gate_key):
            reply = await self._authorized(method, url, token, None, params, MAX_JSON_BYTES)
        if isinstance(reply, Reply) and reply.status == 429:
            return ProviderTransient(f"SePay giới hạn tần suất, thử lại sau {reply.retry_after or DEFAULT_RETRY_AFTER_SECONDS} giây")
        return reply

    """gắn token vào header rồi gửi"""
    async def _authorized(self, method, url, token, json, params, max_bytes) -> "Reply | ProviderTransient":
        return await self._http_call(
            method, url, headers={"Authorization": f"Bearer {token}"}, json=json, params=params, max_bytes=max_bytes)
