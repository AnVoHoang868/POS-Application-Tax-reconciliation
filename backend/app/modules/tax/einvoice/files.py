"""PDF/XML of an issued e-invoice through the server (ADR-M11-0002 6.2, slice S10g). The app never talks to SePay.

Order: the document is read by id AND store (another store's id is 404, like an unknown one); a document that is not ISSUED
or belongs to the simulated provider has no file (409 `EINVOICE_FILE_UNAVAILABLE`); the per-store guard (30 downloads per
minute, per process: a cheap guard, not a quota) answers 429; then the transaction ENDS and the provider is called. The
provider reads at most 8 MB of the answer and never more: a file over 5 MB is `ProviderTransient`, so it is 503 and the rest of
the body is not read into memory. Nothing is stored (the file is not kept, not cached, not logged).
"""
from __future__ import annotations

import re
import uuid
from collections import deque
from datetime import datetime, timedelta
from typing import Literal

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError, not_found
from app.db.enum import EinvoiceStatus
from app.db.models.einvoice import EinvoiceProviderConfig, InvoiceEinvoice
from app.modules.tax.einvoice.codes import EinvoiceError
from app.modules.tax.einvoice.gateway import build_context
from app.modules.tax.einvoice.provider import (
    EinvoiceProvider, FileOut, ProviderAccountBlocked, ProviderRejected, ProviderTransient,
)

FileKind = Literal["pdf", "xml"]
FILE_CALLS = 30
FILE_WINDOW = timedelta(minutes=1)
SWEEP_THRESHOLD = 256
_recent: dict[uuid.UUID, deque[datetime]] = {}
_SAFE_NAME = re.compile(r"[^A-Za-z0-9_-]")


"""lỗi: không kết nối được nhà cung cấp"""
def _unavailable(message: str = "Không tải được tệp từ nhà cung cấp hóa đơn điện tử") -> AppError:
    return AppError(EinvoiceError.EINVOICE_PROVIDER_UNAVAILABLE, message, 503)


"""lỗi: hóa đơn chưa có file để tải"""
def _no_file(message: str) -> AppError:
    return AppError(EinvoiceError.EINVOICE_FILE_UNAVAILABLE, message, 409)


"""giới hạn số lần tải file của mỗi cửa hàng"""
def check_rate(store_id: uuid.UUID, now: datetime) -> None:
    """429 RATE_LIMITED when the store already downloaded `FILE_CALLS` files in the last window."""
    if len(_recent) > SWEEP_THRESHOLD:
        for key in [k for k, calls in _recent.items() if not calls or now - calls[-1] >= FILE_WINDOW]:
            del _recent[key]
    calls = _recent.setdefault(store_id, deque())
    while calls and now - calls[0] >= FILE_WINDOW:
        calls.popleft()
    if len(calls) >= FILE_CALLS:
        raise AppError("RATE_LIMITED", "Tải tệp hóa đơn điện tử quá thường xuyên, thử lại sau ít phút", 429)
    calls.append(now)


"""đặt tên file tải về theo ký hiệu và số hóa đơn"""
def file_name(series: str | None, number: int | None, einvoice_id: uuid.UUID, kind: str) -> str:
    """`<series>-<number>.<kind>` with only letters, digits, `_` and `-` (it goes into a header); the id when unnumbered."""
    stem = _SAFE_NAME.sub("", f"{series or ''}-{number}") if series and number is not None else str(einvoice_id)
    return f"{stem or einvoice_id}.{kind}"


"""tải file PDF hoặc XML của hóa đơn từ nhà cung cấp"""
async def fetch_file(
    db: AsyncSession, store_id: uuid.UUID, einvoice_id: uuid.UUID, kind: FileKind, provider: EinvoiceProvider | None,
    now: datetime,
) -> tuple[FileOut, str]:
    """(file, download name). Raises 404, 409 `EINVOICE_FILE_UNAVAILABLE`, 429 or 503 `EINVOICE_PROVIDER_UNAVAILABLE`."""
    einvoice = (await db.execute(select(InvoiceEinvoice).where(
        InvoiceEinvoice.id == einvoice_id, InvoiceEinvoice.store_id == store_id))).scalar_one_or_none()
    if einvoice is None:
        raise not_found("Không tìm thấy hóa đơn điện tử.")
    if einvoice.status != EinvoiceStatus.ISSUED.value:
        raise _no_file("Hóa đơn điện tử chưa được phát hành nên chưa có tệp")
    if einvoice.provider_code != "SEPAY":
        raise _no_file("Hóa đơn điện tử mô phỏng không có tệp")
    reference = einvoice.tracking_code or einvoice.provider_ref        # SePay takes either on the download path
    if not reference:
        raise _no_file("Hóa đơn điện tử chưa có mã tra cứu để tải tệp")
    if provider is None or not getattr(getattr(provider, "capabilities", None), "files", False):
        raise _unavailable("Chưa cấu hình nhà cung cấp hóa đơn điện tử có hỗ trợ tải tệp")
    check_rate(store_id, now)
    cfg = await db.get(EinvoiceProviderConfig, store_id)
    ctx = build_context(store_id, cfg, now)
    name = file_name(einvoice.series, einvoice.number, einvoice_id, kind)
    await db.rollback()                                    # no transaction is held while the provider answers
    result = await provider.download(ctx, reference, kind)
    if result is None:
        raise not_found("Nhà cung cấp không có tệp của hóa đơn điện tử này.")
    if isinstance(result, (ProviderTransient, ProviderAccountBlocked, ProviderRejected)):
        raise _unavailable(result.message)
    return result, name
