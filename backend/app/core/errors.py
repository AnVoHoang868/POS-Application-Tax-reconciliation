"""Error model and exception handlers (ROADMAP section 5, SYSTEM_SPECIFICATION 4.3)."""
from __future__ import annotations

import logging
from typing import Any, Optional

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from sqlalchemy.exc import IntegrityError
from starlette.exceptions import HTTPException as StarletteHTTPException

PG_UNIQUE_VIOLATION = "23505"
logger = logging.getLogger("app.core.errors")


def sqlstate_of(exc: BaseException) -> Optional[str]:
    """SQLSTATE of a database error (wrapped or not), else None. Never the message."""
    for candidate in (getattr(exc, "orig", None), exc, getattr(exc, "__cause__", None)):
        state = getattr(candidate, "sqlstate", None) or getattr(candidate, "pgcode", None)
        if isinstance(state, str):
            return state
    return None


class AppError(Exception):
    """Business error with a stable machine-readable code."""

    def __init__(self, code: str, message: str, status_code: int = 400,
                 details: Optional[dict[str, Any]] = None):
        self.code = code
        self.message = message
        self.status_code = status_code
        self.details = details
        super().__init__(message)


def not_found(message: str = "Không tìm thấy dữ liệu.") -> AppError:
    """Không phân biệt 'không tồn tại' và 'thuộc cửa hàng khác' (BR-SEC-02)."""
    return AppError("NOT_FOUND", message, 404)


def is_unique_violation(exc: IntegrityError) -> bool:
    """Trùng khóa chính / unique, ví dụ hai request cùng id chứng từ tới đồng thời (SYSTEM_SPEC 4.7)."""
    orig = exc.orig
    return (getattr(orig, "sqlstate", None) or getattr(orig, "pgcode", None)) == PG_UNIQUE_VIOLATION


_STATUS_TO_CODE = {
    400: "VALIDATION_FAILED",
    401: "AUTH_TOKEN_INVALID",
    403: "PERMISSION_DENIED",
    404: "NOT_FOUND",
    405: "NOT_FOUND",
    409: "STATE_CONFLICT",
    422: "VALIDATION_FAILED",
    429: "RATE_LIMITED",
}


def request_id_of(request: Request) -> Optional[str]:
    return getattr(request.state, "request_id", None)


def error_body(request: Request, code: str, message: str,
               details: Optional[dict[str, Any]] = None) -> dict[str, Any]:
    err: dict[str, Any] = {"code": code}
    if details:
        err["details"] = details
    return {"success": False, "data": None, "message": message,
            "error": err, "request_id": request_id_of(request)}


def success_body(request: Request, data: Any, message: Optional[str] = None) -> dict[str, Any]:
    return {"success": True, "data": data, "message": message,
            "error": None, "request_id": request_id_of(request)}


def register_exception_handlers(app: FastAPI) -> None:
    @app.exception_handler(AppError)
    async def _app_error(request: Request, exc: AppError):
        return JSONResponse(error_body(request, exc.code, exc.message, exc.details),
                            status_code=exc.status_code)

    @app.exception_handler(StarletteHTTPException)
    async def _http_error(request: Request, exc: StarletteHTTPException):
        detail = exc.detail
        code = _STATUS_TO_CODE.get(exc.status_code, "STATE_CONFLICT")
        message = detail if isinstance(detail, str) else "Yêu cầu không hợp lệ"
        resp = JSONResponse(error_body(request, code, message), status_code=exc.status_code)
        for k, v in (exc.headers or {}).items():
            resp.headers[k] = v
        return resp

    @app.exception_handler(RequestValidationError)
    async def _validation_error(request: Request, exc: RequestValidationError):
        fields = []
        for e in exc.errors():
            loc = [str(p) for p in e.get("loc", []) if p not in ("body", "query", "path")]
            fields.append({"field": ".".join(loc), "message": e.get("msg", "")})
        return JSONResponse(
            error_body(request, "VALIDATION_FAILED", "Dữ liệu gửi lên không hợp lệ",
                       {"fields": fields}),
            status_code=400,
        )

    @app.exception_handler(Exception)
    async def _unhandled(request: Request, exc: Exception):
        # Only the error class and the SQLSTATE: str(exc) of a database error carries the server's DETAIL line with
        # column values (R3-05). The traceback uvicorn prints after this handler is scrubbed by log_redact.
        logger.error("unhandled error type=%s sqlstate=%s request_id=%s", type(exc).__name__, sqlstate_of(exc),
                     request_id_of(request))
        return JSONResponse(
            error_body(request, "INTERNAL_ERROR", "Lỗi hệ thống, vui lòng thử lại sau"),
            status_code=500,
        )


def validation_error(field: str, message: str) -> AppError:
    """400 VALIDATION_FAILED với một lỗi trường (dùng chung M6, M9)."""
    return AppError("VALIDATION_FAILED", "Dữ liệu gửi lên không hợp lệ", 400,
                    {"fields": [{"field": field, "message": message}]})
