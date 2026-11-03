"""Error factories of the statement import (SPEC M10 7.2, ADR-M10-0001 4.1).

`details` carry only codes, row numbers, header labels and amounts: never cell contents such as names, descriptions
or account numbers (spec section 8, R-09).
"""
from __future__ import annotations

from typing import Any, Optional

from app.core.errors import AppError


def file_invalid(reason: str, **details: Any) -> AppError:
    return AppError("IMPORT_FILE_INVALID", "Tệp sao kê không hợp lệ", 422, {"reason": reason, **details})


def file_too_large(reason: str, **details: Any) -> AppError:
    return AppError("IMPORT_FILE_TOO_LARGE", "Tệp sao kê quá lớn", 413, {"reason": reason, **details})


def mapping_required(profile_code: str, required: list[str], headers: list[str]) -> AppError:
    return AppError(
        "IMPORT_MAPPING_REQUIRED", "Chưa xác định được các cột của sao kê, vui lòng chọn cột", 422,
        {"profile_code": profile_code, "required_fields": required, "headers": headers},
    )


def account_not_bank() -> AppError:
    return AppError("IMPORT_ACCOUNT_NOT_BANK", "Tài khoản đã chọn không phải tài khoản ngân hàng", 422)


def account_mismatch() -> AppError:
    return AppError("IMPORT_ACCOUNT_MISMATCH", "Số tài khoản trong tệp khác với tài khoản đã chọn", 422)


def balance_mismatch(kind: str, row: Optional[int] = None, expected: Optional[int] = None,
                     actual: Optional[int] = None) -> AppError:
    details: dict[str, Any] = {"check": kind}
    if row is not None:
        details["row"] = row
    if expected is not None:
        details["expected"] = expected
    if actual is not None:
        details["actual"] = actual
    return AppError("IMPORT_BALANCE_MISMATCH", "Số dư trong tệp sao kê không khớp", 422, details)


def import_in_progress(reason: Optional[str] = None) -> AppError:
    """Another write is running for the same account, or a row lock was not granted within lock_timeout (ADR D-05)."""
    return AppError("IMPORT_IN_PROGRESS", "Đang có lần nhập sao kê khác cho tài khoản này, vui lòng thử lại sau", 409,
                    {"reason": reason} if reason else None)


def duplicate_request(import_batch_id) -> AppError:
    """Same `import_batch_id` with different content, or one that belongs to another store (ADR 7, step 2)."""
    return AppError("DUPLICATE_REQUEST", "Mã lần nhập này đã được dùng với nội dung khác", 409,
                    {"import_batch_id": str(import_batch_id)})


def import_busy() -> AppError:
    """Too many statements are being analysed and the waiting line is full (M10-4)."""
    return AppError("RATE_LIMITED", "Hệ thống đang xử lý nhiều tệp sao kê, vui lòng thử lại sau giây lát", 429,
                    {"reason": "IMPORT_QUEUE_FULL"})


def import_store_busy() -> AppError:
    """The store already has one statement being analysed or waiting for a slot (R2-02)."""
    return AppError("RATE_LIMITED", "Cửa hàng đang có một tệp sao kê được xử lý, vui lòng thử lại sau giây lát", 429,
                    {"reason": "IMPORT_STORE_BUSY"})
