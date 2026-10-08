from __future__ import annotations

import logging
import uuid
from typing import Any, Mapping, Optional

from fastapi import FastAPI, HTTPException, Request, status
from fastapi.encoders import jsonable_encoder
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from starlette.exceptions import HTTPException as StarletteHTTPException
from starlette.types import ASGIApp, Message, Receive, Scope, Send

from app.core.responses import fail, request_id_ctx

logger = logging.getLogger("postax.errors")

# Fallback error code by HTTP status, used when an HTTPException carries no explicit code.
DEFAULT_ERROR_CODES: dict[int, str] = {
    status.HTTP_400_BAD_REQUEST: "BAD_REQUEST",
    status.HTTP_401_UNAUTHORIZED: "AUTH_REQUIRED",
    status.HTTP_403_FORBIDDEN: "PERMISSION_DENIED",
    status.HTTP_404_NOT_FOUND: "NOT_FOUND",
    status.HTTP_405_METHOD_NOT_ALLOWED: "METHOD_NOT_ALLOWED",
    status.HTTP_409_CONFLICT: "STATE_CONFLICT",
    413: "PAYLOAD_TOO_LARGE",
    422: "BUSINESS_RULE_VIOLATION",
    status.HTTP_429_TOO_MANY_REQUESTS: "RATE_LIMITED",
}

DEFAULT_ERROR_MESSAGES: dict[int, str] = {
    status.HTTP_401_UNAUTHORIZED: "Vui lòng đăng nhập để tiếp tục.",
    status.HTTP_403_FORBIDDEN: "Bạn không có quyền thực hiện thao tác này.",
    status.HTTP_404_NOT_FOUND: "Không tìm thấy dữ liệu yêu cầu.",
    status.HTTP_405_METHOD_NOT_ALLOWED: "Phương thức không được hỗ trợ.",
}

VALIDATION_MESSAGE = "Dữ liệu gửi lên không hợp lệ."
INTERNAL_ERROR_MESSAGE = "Đã xảy ra lỗi hệ thống. Vui lòng thử lại sau."


class AppException(HTTPException):
    """
    Business exception carrying a machine-readable error code (PROJECT_MODULES_ROADMAP §5).
    Subclasses HTTPException so existing `except HTTPException` paths keep working.
    """

    def __init__(
        self,
        status_code: int,
        code: str,
        message: str,
        details: Any = None,
        headers: Optional[Mapping[str, str]] = None,
    ) -> None:
        super().__init__(status_code=status_code, detail=message, headers=headers)
        self.code = code
        self.details = details


# Vietnamese messages for the most common Pydantic error types (others keep Pydantic's text)
VALIDATION_TYPE_MESSAGES: dict[str, str] = {
    "missing": "Trường này là bắt buộc.",
    "string_too_short": "Giá trị quá ngắn.",
    "string_too_long": "Giá trị quá dài.",
    "string_type": "Giá trị phải là chuỗi ký tự.",
    "int_parsing": "Giá trị phải là số nguyên.",
    "int_type": "Giá trị phải là số nguyên.",
    "decimal_parsing": "Giá trị phải là số.",
    "bool_parsing": "Giá trị phải là true hoặc false.",
    "greater_than": "Giá trị quá nhỏ.",
    "greater_than_equal": "Giá trị quá nhỏ.",
    "less_than": "Giá trị quá lớn.",
    "less_than_equal": "Giá trị quá lớn.",
    "uuid_parsing": "Mã định danh (UUID) không hợp lệ.",
    "enum": "Giá trị không nằm trong danh sách cho phép.",
    "literal_error": "Giá trị không nằm trong danh sách cho phép.",
    "string_pattern_mismatch": "Giá trị không đúng định dạng.",
    "date_parsing": "Ngày không đúng định dạng (YYYY-MM-DD).",
    "datetime_parsing": "Thời gian không đúng định dạng ISO-8601.",
    "json_invalid": "Dữ liệu JSON không hợp lệ.",
}


def _clean_validation_message(err: dict) -> str:
    err_type = err.get("type", "")
    if err_type == "value_error":
        # Message raised inside our own validators, already Vietnamese
        return err.get("msg", "").removeprefix("Value error, ")
    return VALIDATION_TYPE_MESSAGES.get(err_type, err.get("msg", ""))


async def http_exception_handler(request: Request, exc: StarletteHTTPException) -> JSONResponse:
    code = getattr(exc, "code", None) or DEFAULT_ERROR_CODES.get(exc.status_code, "HTTP_ERROR")
    details = getattr(exc, "details", None)
    if isinstance(exc.detail, str) and exc.detail and exc.detail != _starlette_phrase(exc.status_code):
        message = exc.detail
    else:
        message = DEFAULT_ERROR_MESSAGES.get(exc.status_code, "Yêu cầu không thể xử lý.")
        if details is None and exc.detail is not None and not isinstance(exc.detail, str):
            details = exc.detail
    return JSONResponse(
        status_code=exc.status_code,
        content=jsonable_encoder(fail(code, message, details)),
        headers=getattr(exc, "headers", None),
    )


async def validation_exception_handler(request: Request, exc: RequestValidationError) -> JSONResponse:
    fields = []
    for err in exc.errors():
        loc = [str(part) for part in err.get("loc", ())]
        # Drop the leading "body" / "query" / "path" segment for readability
        field = ".".join(loc[1:]) if len(loc) > 1 else ".".join(loc)
        fields.append(
            {
                "field": field,
                "location": loc[0] if loc else None,
                "message": _clean_validation_message(err),
                "type": err.get("type"),
            }
        )
    if len(fields) == 1 and fields[0]["message"]:
        only = fields[0]
        # Own validators already name the field ("Định dạng email..."); generic ones need a prefix
        message = only["message"] if only["type"] == "value_error" else f"{only['field']}: {only['message']}"
    else:
        message = VALIDATION_MESSAGE
    return JSONResponse(
        status_code=status.HTTP_400_BAD_REQUEST,
        content=jsonable_encoder(fail("VALIDATION_FAILED", message, {"fields": fields})),
    )


async def unhandled_exception_handler(request: Request, exc: Exception) -> JSONResponse:
    logger.exception("Unhandled error on %s %s (requestId=%s)", request.method, request.url.path, request_id_ctx.get())
    return JSONResponse(
        status_code=status.HTTP_500_INTERNAL_SERVER_ERROR,
        content=fail("INTERNAL_ERROR", INTERNAL_ERROR_MESSAGE),
    )


def _starlette_phrase(status_code: int) -> str:
    from http import HTTPStatus

    try:
        return HTTPStatus(status_code).phrase
    except ValueError:
        return ""


class RequestIdMiddleware:
    """
    Pure ASGI middleware: reuses a sane client `X-Request-ID` or generates one,
    exposes it to handlers via `request_id_ctx`, and echoes it in the response header.
    """

    header_name = b"x-request-id"

    def __init__(self, app: ASGIApp) -> None:
        self.app = app

    async def __call__(self, scope: Scope, receive: Receive, send: Send) -> None:
        if scope["type"] != "http":
            await self.app(scope, receive, send)
            return

        incoming = dict(scope.get("headers") or []).get(self.header_name, b"").decode("latin-1").strip()
        request_id = incoming if 0 < len(incoming) <= 100 and incoming.isprintable() else uuid.uuid4().hex
        # Not reset afterwards on purpose: the 500 handler runs in the outer ServerErrorMiddleware
        # and still needs it. Every request sets a fresh value, so nothing leaks between requests.
        request_id_ctx.set(request_id)

        async def send_with_request_id(message: Message) -> None:
            if message["type"] == "http.response.start":
                headers = list(message.get("headers", []))
                headers.append((self.header_name, request_id.encode("latin-1")))
                message["headers"] = headers
            await send(message)

        await self.app(scope, receive, send_with_request_id)


def register_exception_handlers(app: FastAPI) -> None:
    app.add_exception_handler(StarletteHTTPException, http_exception_handler)
    app.add_exception_handler(RequestValidationError, validation_exception_handler)
    app.add_exception_handler(Exception, unhandled_exception_handler)
