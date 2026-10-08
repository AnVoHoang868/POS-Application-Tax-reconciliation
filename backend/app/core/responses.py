from __future__ import annotations

from contextvars import ContextVar
from typing import Any, Generic, Optional, TypeVar

from pydantic import BaseModel, ConfigDict, Field

T = TypeVar("T")

# Request ID of the request being processed (set by RequestIdMiddleware)
request_id_ctx: ContextVar[Optional[str]] = ContextVar("request_id", default=None)

DEFAULT_SUCCESS_MESSAGE = "Thành công"


class ApiError(BaseModel):
    """
    Error block of the unified response (SYSTEM_SPECIFICATION 4.3).
    `code` is a fixed machine-readable string, e.g. VALIDATION_FAILED, NOT_FOUND.
    """
    code: str
    details: Optional[Any] = None


class ApiResponse(BaseModel, Generic[T]):
    """
    Unified response envelope for every JSON API:
    { success, data, message, error, requestId }
    """
    model_config = ConfigDict(populate_by_name=True)

    success: bool = True
    data: Optional[T] = None
    message: str = DEFAULT_SUCCESS_MESSAGE
    error: Optional[ApiError] = None
    request_id: Optional[str] = Field(default=None, alias="requestId")


def ok(data: Any = None, message: str = DEFAULT_SUCCESS_MESSAGE) -> dict:
    """
    Build a success envelope. `data` may be ORM objects: FastAPI validates it
    against the endpoint's `response_model=ApiResponse[...]` with from_attributes.
    """
    return {
        "success": True,
        "data": data,
        "message": message,
        "error": None,
        "requestId": request_id_ctx.get(),
    }


def fail(code: str, message: str, details: Any = None) -> dict:
    """
    Build an error envelope (used by the global exception handlers).
    """
    return {
        "success": False,
        "data": None,
        "message": message,
        "error": {"code": code, "details": details},
        "requestId": request_id_ctx.get(),
    }
