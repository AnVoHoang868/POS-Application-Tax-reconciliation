"""Size guard for the statement upload, run BEFORE FastAPI / Starlette parse the multipart body (M10-2).

A plain ASGI middleware: it never reads the form. The multipart parser spools every part to a temporary file, so
without this guard a client could make the server write an arbitrarily large body to disk before the 5 MB check on
the file part ever ran.

* `Content-Length` present: bigger than MAX_REQUEST_BODY_BYTES -> `413 IMPORT_FILE_TOO_LARGE` at once, the body is
  never read; not a plain number -> `400 VALIDATION_FAILED`.
* `Transfer-Encoding: chunked` (or no length at all): the body is counted while the app reads it and the request is
  aborted with the same 413 as soon as the budget is exceeded.
* No `Authorization: Bearer <something>` header -> `401 AUTH_TOKEN_INVALID` at once (L-1), before any body byte is
  read. Only the PRESENCE of the scheme is checked here; a wrong or expired token is still judged by the existing
  authentication dependency (`tokenVersion`, status, ...): this layer never validates tokens itself.
* Only `POST` on the import path is touched; every other request passes through unchanged.

MAX_REQUEST_BODY_BYTES = the 5 MB file + MULTIPART_OVERHEAD_BYTES for boundaries, part headers and the small form
fields (`mapping` is capped at 8 KB). The reverse proxy allows a little more (`client_max_body_size 6m` for this
route in deploy/nginx/postax.conf) so this layer, not nginx, is the one that answers with the API error body.
"""
from __future__ import annotations

from typing import Any

from starlette.requests import Request
from starlette.responses import JSONResponse
from starlette.types import ASGIApp, Message, Receive, Scope, Send

from app.core.errors import error_body
from app.modules.reconciliation.statement.errors import file_too_large
from app.modules.reconciliation.statement.reader import MAX_FILE_BYTES

MULTIPART_OVERHEAD_BYTES = 64 * 1024
MAX_REQUEST_BODY_BYTES = MAX_FILE_BYTES + MULTIPART_OVERHEAD_BYTES


class _BodyTooLarge(Exception):
    """Raised from the wrapped `receive` when a body without a trusted length exceeds the budget."""


class ImportUploadLimitMiddleware:
    def __init__(self, app: ASGIApp, path: str, max_body_bytes: int = MAX_REQUEST_BODY_BYTES) -> None:
        self.app = app
        self.path = path.rstrip("/")
        self.max_body_bytes = max_body_bytes

    def _applies(self, scope: Scope) -> bool:
        return (scope["type"] == "http" and scope["method"] == "POST"
                and scope["path"].rstrip("/") == self.path)

    async def __call__(self, scope: Scope, receive: Receive, send: Send) -> None:
        if not self._applies(scope):
            await self.app(scope, receive, send)
            return
        headers = {k.lower(): v for k, v in scope.get("headers", [])}
        if not self._has_bearer(headers.get(b"authorization")):
            await self._reject(scope, receive, send, 401)
            return
        declared = headers.get(b"content-length")
        if declared is not None:
            if not declared.isdigit():
                await self._reject(scope, receive, send, 400)
                return
            if int(declared) > self.max_body_bytes:
                await self._reject(scope, receive, send, 413)
                return
            await self.app(scope, receive, send)   # a declared length is enforced by the ASGI server itself
            return
        await self._run_counting(scope, receive, send)

    @staticmethod
    def _has_bearer(value: Any) -> bool:
        if not value:
            return False
        scheme, _, token = value.decode("latin-1").partition(" ")
        return scheme.lower() == "bearer" and bool(token.strip())

    async def _run_counting(self, scope: Scope, receive: Receive, send: Send) -> None:
        """Chunked / length-less body: count what the app reads, abort when over budget."""
        received = 0
        started = False

        async def counting_receive() -> Message:
            nonlocal received
            message = await receive()
            if message["type"] == "http.request":
                received += len(message.get("body", b""))
                if received > self.max_body_bytes:
                    raise _BodyTooLarge()
            return message

        async def tracking_send(message: Message) -> None:
            nonlocal started
            if message["type"] == "http.response.start":
                started = True
            await send(message)

        try:
            await self.app(scope, counting_receive, tracking_send)
        except _BodyTooLarge:
            if started:       # a response is already on the wire: nothing safe left to say
                raise
            await self._reject(scope, receive, send, 413)

    async def _reject(self, scope: Scope, receive: Receive, send: Send, status: int) -> None:
        request = Request(scope, receive)
        body: dict[str, Any]
        if status == 401:
            body = error_body(request, "AUTH_TOKEN_INVALID", "Chưa cung cấp token xác thực")
        elif status == 413:
            err = file_too_large("FILE_SIZE", max_bytes=MAX_FILE_BYTES)
            body = error_body(request, err.code, err.message, err.details)
        else:
            body = error_body(request, "VALIDATION_FAILED", "Dữ liệu gửi lên không hợp lệ",
                              {"fields": [{"field": "content-length", "message": "Content-Length không hợp lệ"}]})
        response = JSONResponse(body, status_code=status, headers={"Connection": "close"})
        await response(scope, receive, send)
