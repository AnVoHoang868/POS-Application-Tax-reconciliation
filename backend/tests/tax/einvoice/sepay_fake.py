"""`FakeSepayTransport`: an in-process SePay eInvoice API v1 (httpx.MockTransport) with state.

It recreates the answer shapes and error codes described in the SePay documentation (ADR-M11-0002 3.4): token by Basic
auth, Bearer on every other call, `tracking_code` + `tracking_url` on create/adjust/replace, 409 `EINVOICE_DOCUMENT_EXISTED`
for a repeated `reference_code`, `Pending`/`Success`/`Failed` on the check URL, detail by `reference_code`. The shapes are
written from the documentation notes, NOT recorded from the sandbox yet: replace them with filtered recordings when the
sandbox keys exist (ADR 8.2). Credentials and tokens here are dummies.
"""
from __future__ import annotations

import asyncio
import base64
import json
from collections import Counter, deque
from dataclasses import dataclass, field
from typing import Any, Callable, Optional
from urllib.parse import unquote, urlparse

import httpx

BASE = "https://einvoice-api-sandbox.sepay.vn"
CLIENT_ID = "test-client-0001"
CLIENT_SECRET = "test-secret-do-not-use"
UNKNOWN_MESSAGE = "Hệ thống chưa xác nhận được kết quả phát hành với nhà cung cấp hóa đơn"


@dataclass
class Doc:
    operation: str
    reference_code: str
    tracking_code: str
    body: dict
    state: str = "Pending"            # Pending | Success | Failed
    message: str = ""
    number: int = 0


@dataclass
class Seen:
    method: str
    host: str
    path: str
    params: dict
    json: Any
    authorization: Optional[str]


def error_body(code: str, message: str = "lỗi") -> dict:
    return {"success": False, "error": {"code": code, "message": message}}


def json_response(status: int, body: Any, headers: Optional[dict] = None) -> httpx.Response:
    return httpx.Response(status, json=body, headers=headers)


@dataclass
class FakeSepay:
    token_ttl: int = 86400
    delay: float = 0.0                                            # seconds each request takes (concurrency tests)
    script: deque = field(default_factory=deque)                  # answers for the next create/adjust/replace calls
    check_script: dict[str, deque] = field(default_factory=dict)  # tracking_code or "*" -> next check answers
    seen: list[Seen] = field(default_factory=list)
    documents: dict[str, Doc] = field(default_factory=dict)       # reference_code -> document
    token_calls: int = 0
    in_flight: int = 0
    max_in_flight: int = 0
    next_retry_at: str = "2026-11-20 10:00:30"
    foreign_tracking_host: bool = False                           # tracking_url points to another host
    accounts: list[dict] = field(default_factory=list)
    usage: dict = field(default_factory=lambda: {"quota": 100, "used": 7})
    file_payload: dict[str, Any] = field(default_factory=dict)
    xml_content: Optional[bytes] = None                           # when set, `download?type=xml` answers it (base64 in data.content)
    created: Counter = field(default_factory=Counter)             # reference_code -> times a document was really created
    dead: set = field(default_factory=set)                        # references SePay failed for good (never issued)
    _valid_tokens: set = field(default_factory=set)
    _counter: int = 0

    # --- test controls ---------------------------------------------------------------------------------------------
    def transport(self) -> httpx.MockTransport:
        return httpx.MockTransport(self.handle)

    def expire_tokens(self) -> None:
        self._valid_tokens.clear()

    def by_tracking(self, tracking_code: str) -> Optional[Doc]:
        return next((d for d in self.documents.values() if d.tracking_code == tracking_code), None)

    def succeed(self, reference_code: str) -> None:
        self.documents[reference_code].state = "Success"

    def fail(self, reference_code: str, message: str) -> None:
        doc = self.documents[reference_code]
        doc.state, doc.message = "Failed", message

    def paths(self, method: Optional[str] = None) -> list[str]:
        return [s.path for s in self.seen if method is None or s.method == method]

    # --- the API ---------------------------------------------------------------------------------------------------
    async def handle(self, request: httpx.Request) -> httpx.Response:
        url = request.url
        body = None
        if request.content:
            try:
                body = json.loads(request.content)
            except ValueError:
                body = None
        self.seen.append(Seen(request.method, url.host, url.path, dict(url.params), body,
                              request.headers.get("authorization")))
        self.in_flight += 1
        self.max_in_flight = max(self.max_in_flight, self.in_flight)
        try:
            if self.delay:
                await asyncio.sleep(self.delay)
            return self._route(request, body)
        finally:
            self.in_flight -= 1

    def _route(self, request: httpx.Request, body: Any) -> httpx.Response:
        path, method = request.url.path, request.method
        if path == "/v1/token" and method == "POST":
            return self._token(request)
        auth = request.headers.get("authorization", "")
        if not auth.startswith("Bearer ") or auth[7:] not in self._valid_tokens:
            return json_response(401, error_body("TOKEN_EXPIRED", "Token hết hạn"))
        if method == "POST" and path in ("/v1/invoices/create", "/v1/invoices/adjust", "/v1/invoices/replace"):
            return self._submit(path.rsplit("/", 1)[1], body)
        if "/check/" in path and method == "GET":
            return self._check(unquote(path.rsplit("/", 1)[1]))
        if path == "/v1/provider-accounts":
            return json_response(200, {"success": True, "data": self.accounts})
        if path.startswith("/v1/provider-accounts/"):
            account = next((a for a in self.accounts if a["id"] == unquote(path.rsplit("/", 1)[1])), None)
            return (json_response(200, {"success": True, "data": account}) if account
                    else json_response(404, error_body("PROVIDER_ACCOUNT_NOT_FOUND")))
        if path == "/v1/business-locations":
            return json_response(200, {"success": True, "data": [{"id": "loc-1", "name": "Cửa hàng 1"}]})
        if path == "/v1/usage":
            return json_response(200, {"success": True, "data": self.usage})
        if path.startswith("/v1/invoices/") and path.endswith("/download"):
            if self.xml_content is not None and request.url.params.get("type") == "xml":
                return json_response(200, {"success": True, "data": {
                    "content": base64.b64encode(self.xml_content).decode()}})
            return json_response(200, {"success": True, "data": self.file_payload})
        if path == "/v1/invoices":
            return json_response(200, {"success": True, "data": [{"reference_code": "manual-1", "source": "manual"}],
                                       "pagination": {"current_page": int(request.url.params.get("page", 1)), "total_pages": 2}})
        if path.startswith("/v1/invoices/") and method == "GET":
            return self._detail(unquote(path.rsplit("/", 1)[1]))
        return json_response(404, error_body("NOT_FOUND"))

    def _token(self, request: httpx.Request) -> httpx.Response:
        header = request.headers.get("authorization", "")
        try:
            given = base64.b64decode(header.removeprefix("Basic ")).decode()
        except ValueError:
            given = ""
        if given != f"{CLIENT_ID}:{CLIENT_SECRET}":
            return json_response(401, error_body("INVALID_CREDENTIALS", "Sai client_id hoặc client_secret"))
        self.token_calls += 1
        token = f"tok-{self.token_calls}-{'x' * 12}"
        self._valid_tokens.add(token)
        return json_response(200, {"success": True, "data": {"access_token": token, "token_type": "Bearer",
                                                            "expires_in": self.token_ttl}})

    def _tracking_url(self, operation: str, tracking_code: str) -> str:
        host = "https://evil.example" if self.foreign_tracking_host else BASE
        # adjust and replace deliberately use another path than the one the provider composes as a fallback
        style = "/v1/invoices/{op}/check/{t}" if operation == "create" else "/v1/invoices/check-{op}/check/{t}"
        return host + style.format(op=operation, t=tracking_code)

    def _submit(self, operation: str, body: Any) -> httpx.Response:
        if self.script:
            step = self.script.popleft()
            if step == "LOST":                            # SePay stores the document, the answer never arrives
                self._store(operation, body)
                raise httpx.ReadTimeout("answer lost")
            if isinstance(step, Exception):
                raise step
            if isinstance(step, httpx.Response):
                return step
            if callable(step):
                return step()
        reference = (body or {}).get("reference_code")
        if not reference:
            return json_response(400, error_body("REFERENCE_CODE_REQUIRED"))
        for item in (body or {}).get("items") or ():
            # verified on the sandbox 2026-11-23: goods (1) and service (2) lines need a non-empty item_code
            if item.get("line_type") in (1, 2) and not str(item.get("item_code") or "").strip():
                return json_response(400, error_body("VALIDATION_ERROR", "item_code là bắt buộc đối với line_type = 1|2"))
        if reference in self.documents:
            return json_response(409, error_body("EINVOICE_DOCUMENT_EXISTED", "reference_code đã tồn tại"))
        doc = self._store(operation, body)
        return json_response(200, {"success": True, "data": {
            "tracking_code": doc.tracking_code, "tracking_url": self._tracking_url(operation, doc.tracking_code)}})

    def _store(self, operation: str, body: Any) -> Doc:
        self._counter += 1
        reference = (body or {}).get("reference_code") or f"ref-{self._counter}"
        doc = Doc(operation, reference, f"trk-{self._counter:04d}", body or {}, number=self._counter)
        if reference not in self.documents:
            self.created[reference] += 1
        self.documents.setdefault(reference, doc)
        return self.documents[reference]

    def _check(self, tracking_code: str) -> httpx.Response:
        queue = self.check_script.get(tracking_code) or self.check_script.get("*")
        if queue:
            step = queue.popleft()
            if isinstance(step, httpx.Response):
                return step
            if isinstance(step, Exception):
                raise step
        doc = self.by_tracking(tracking_code)
        if doc is None:
            return json_response(404, error_body("TRACKING_NOT_FOUND"))
        data: dict[str, Any] = {"status": doc.state, "tracking_code": tracking_code}
        if doc.state == "Pending":
            data["retry"] = {"attempt": 1, "next_retry_at": self.next_retry_at}
        elif doc.state == "Success":
            data["invoice"] = self._invoice(doc)
        else:
            data["message"] = doc.message
        return json_response(200, {"success": True, "data": data})

    def _invoice(self, doc: Doc) -> dict:
        return {"reference_code": doc.reference_code, "status": "issued", "invoice_series": "C26TSE",
                "invoice_number": f"{doc.number:08d}", "issued_date": "2026-11-20 10:00:05",
                "total_amount": f"{doc.body.get('total_amount', 0)}"}

    def _detail(self, reference_code: str) -> httpx.Response:
        doc = self.documents.get(reference_code)
        if doc is None:
            return json_response(404, error_body("EINVOICE_DOCUMENT_NOT_FOUND", "Không có hóa đơn"))
        if doc.state == "Success":
            return json_response(200, {"success": True, "data": {"invoice": self._invoice(doc),
                                                               "tracking_code": doc.tracking_code}})
        return json_response(200, {"success": True, "data": {
            "invoice": {"reference_code": reference_code, "status": "processing"}, "tracking_code": doc.tracking_code}})
