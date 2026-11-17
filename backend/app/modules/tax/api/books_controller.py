"""Book and export endpoints of `/tax` (S7, spec 5.3): `GET /tax/books/{code}` and `GET /tax/declarations/{id}/export`.

Both need `tax.view` or `tax.manage` and stay readable when the subscription has expired (BR-SUB-03). Some books need
more: S2E and BK_STK show account balances and numbers (`user_can_view_balances`), S2D shows stock cost (`product.write`);
the missing flag is 403 PERMISSION_DENIED.

The Excel file is built in a worker thread after the data is loaded and returned as one `Response` (no streaming). At
most `MAX_CONCURRENT_XLSX` exports run at once in a worker process and `MAX_XLSX_PER_STORE` per store; the next ones
get 429 RATE_LIMITED (counters are per worker). openpyxl write-only mode
uses a temporary file in the OS temp directory while it builds (see `books.xlsx`). Every response is `no-store`: the
books hold sales, balances and account numbers that no shared cache may keep.
"""
from __future__ import annotations

import uuid
from contextlib import contextmanager
from datetime import date
from typing import Iterator, Optional

from fastapi import APIRouter, Query, Response
from fastapi.concurrency import run_in_threadpool

from app.core.db_snapshot import begin_snapshot
from app.core.errors import AppError, validation_error
from app.db.models.user import User
from app.dependencies.auth import permissions_of, user_can_view_balances
from app.modules.tax.api.books_schemas import BookOut, book_view
from app.modules.tax.api.deps import DbSession, TaxViewer
from app.modules.tax.books.codes import BookCode, BookFormat
from app.modules.tax.books.declaration_sheet import declaration_sheet
from app.modules.tax.books.registry import (
    BALANCE_BOOKS, DEFAULT_ROW_LIMIT, MAX_JSON_ROWS, MAX_XLSX_ROWS, PRODUCT_WRITE_BOOKS, BookRequest, check_period,
    load_book, parse_code,
)
from app.modules.tax.books.xlsx import SheetSpec, book_sheet, render
from app.modules.tax.collector.books_cash import collect_store_header
from app.modules.tax.service.declaration_queries import get_declaration
from app.services.ledger import utcnow, vn_date

router = APIRouter(tags=["Sổ sách và bảng kê (M11)"])
XLSX_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
NO_STORE = {"Cache-Control": "no-store"}
MAX_CONCURRENT_XLSX = 2            # per worker process, all stores together
MAX_XLSX_PER_STORE = 1             # per worker process, one store
_running_xlsx = 0
_running_by_store: dict[uuid.UUID, int] = {}


@contextmanager
def _xlsx_slot(store_id: uuid.UUID) -> Iterator[None]:
    """Take a process slot and a per-store slot, or fail fast with 429; both are released in `finally`.

    Counted per worker process (each uvicorn worker has its own counters). The event loop is single-threaded and
    nothing awaits between the check and the increment, so no lock is needed."""
    global _running_xlsx
    if _running_xlsx >= MAX_CONCURRENT_XLSX or _running_by_store.get(store_id, 0) >= MAX_XLSX_PER_STORE:
        raise AppError("RATE_LIMITED", "Đang có quá nhiều yêu cầu xuất Excel, vui lòng thử lại sau ít giây", 429)
    _running_xlsx += 1
    _running_by_store[store_id] = _running_by_store.get(store_id, 0) + 1
    try:
        yield
    finally:
        _running_xlsx -= 1
        remaining = _running_by_store.get(store_id, 1) - 1
        if remaining > 0:
            _running_by_store[store_id] = remaining
        else:
            _running_by_store.pop(store_id, None)


def _check_book_access(user: User, code: BookCode) -> None:
    """Extra gate of the books that show balances or stock cost; runs after `tax.view` / `tax.manage`."""
    if code in BALANCE_BOOKS and not user_can_view_balances(user):
        raise AppError("PERMISSION_DENIED", "Bạn không có quyền xem số dư và số tài khoản", 403,
                       {"book": code.value})
    if code in PRODUCT_WRITE_BOOKS and "product.write" not in permissions_of(user):
        raise AppError("PERMISSION_DENIED", "Bạn không có quyền xem giá vốn hàng tồn kho", 403,
                       {"book": code.value, "required": ["product.write"]})


def _xlsx_response(content: bytes, filename: str) -> Response:
    return Response(content=content, media_type=XLSX_TYPE,
                    headers={"Content-Disposition": f'attachment; filename="{filename}"', **NO_STORE})


async def _build_xlsx(spec: SheetSpec) -> bytes:
    return await run_in_threadpool(render, spec)


@router.get("/books/{code}", response_model=BookOut,
            responses={200: {"content": {XLSX_TYPE: {}}, "description": "JSON, hoặc file Excel khi format=xlsx"}},
            summary="Sổ sách và bảng kê (JSON hoặc Excel)")
async def get_book(
    code: str, user: TaxViewer, db: DbSession, response: Response,
    period_from: Optional[date] = Query(None, alias="from"), period_to: Optional[date] = Query(None, alias="to"),
    format: BookFormat = Query(BookFormat.JSON), limit: int = Query(DEFAULT_ROW_LIMIT, ge=1, le=MAX_JSON_ROWS),
):
    store_id = user.store_id  # read before begin_snapshot invalidates the user object
    book_code = parse_code(code)
    _check_book_access(user, book_code)
    check_period(book_code, period_from, period_to)
    xlsx = format == BookFormat.XLSX
    request = BookRequest(book_code, period_from, period_to, MAX_XLSX_ROWS if xlsx else limit)
    await begin_snapshot(db)
    if not xlsx:
        response.headers["Cache-Control"] = NO_STORE["Cache-Control"]
        return book_view(await load_book(db, store_id, request))
    with _xlsx_slot(store_id):
        spec = book_sheet(await load_book(db, store_id, request))
        content = await _build_xlsx(spec)
    span = f"{period_from}-{period_to}" if period_from and period_to else "all"
    return _xlsx_response(content, f"{book_code.value.lower()}-{span}.xlsx")


@router.get("/declarations/{declaration_id}/export", response_class=Response,
            responses={200: {"content": {XLSX_TYPE: {}}}}, summary="Bảng đối chiếu tờ khai (Excel)")
async def export_declaration(
    declaration_id: uuid.UUID, user: TaxViewer, db: DbSession, format: BookFormat = Query(BookFormat.XLSX),
):
    store_id = user.store_id
    if format != BookFormat.XLSX:
        raise validation_error("format", "Chỉ hỗ trợ format=xlsx")
    await begin_snapshot(db)
    with _xlsx_slot(store_id):
        declaration = await get_declaration(db, store_id, declaration_id, vn_date(utcnow()))
        spec = declaration_sheet(declaration, await collect_store_header(db, store_id, declaration["tax_year"]))
        content = await _build_xlsx(spec)
    name = f"tokhai-{declaration['tax_year']}-{declaration['period_type'].lower()}-{declaration['period_no']}"
    return _xlsx_response(content, f"{name}-{str(declaration_id)[-8:]}.xlsx")
