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
from app.dependencies.auth import user_can_view_balances
from app.modules.tax.api.books_schemas import BookOut, NoticePeriodOut, NoticePeriodsOut, OverpaidOut, book_view
from app.modules.tax.api.deps import DbSession, TaxViewer, ensure_product_write
from app.modules.tax.books.codes import BookCode, BookFormat, DeclarationFormat, OverpaidAction
from app.modules.tax.books.declaration_form import UNSUPPORTED, declaration_form, pit_reduction_form, quarter_end
from app.modules.tax.books.declaration_sheet import declaration_sheet
from app.modules.tax.books.form_xlsx import FORM_BOOKS, render_form
from app.modules.tax.books.registry import (
    BALANCE_BOOKS, DEFAULT_ROW_LIMIT, MAX_JSON_ROWS, MAX_XLSX_ROWS, PRODUCT_WRITE_BOOKS, BookRequest, check_period,
    load_book, parse_code,
)
from app.modules.tax.books.xlsx import SheetSpec, book_sheet, render
from app.modules.tax.collector.books_cash import collect_store_header
from app.modules.tax.engine.codes import ParamCode, PeriodType
from app.modules.tax.engine.periods import half_year_due_date
from app.modules.tax.rules.repository import find_active_rule_set, to_rule_set_in
from app.modules.tax.service.declaration_calc import half_year_notice_revenue
from app.modules.tax.service.inputs import find_profile
from app.modules.tax.service.declaration_queries import get_declaration, overpaid_of_year, paid_in_quarters
from app.services.ledger import utcnow, vn_date

router = APIRouter(tags=["Sổ sách và bảng kê (M11)"])
XLSX_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
DOCX_TYPE = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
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
    if code in PRODUCT_WRITE_BOOKS:
        ensure_product_write(user, {"book": code.value})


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
        book = await load_book(db, store_id, request)
        if book.code in FORM_BOOKS:   # S1a and S2a follow the layout of the state form
            content = await run_in_threadpool(render_form, book)
        else:
            content = await _build_xlsx(book_sheet(book))
    span = f"{period_from}-{period_to}" if period_from and period_to else "all"
    return _xlsx_response(content, f"{book_code.value.lower()}-{span}.xlsx")


@router.get("/declarations/{declaration_id}/overpaid", response_model=OverpaidOut,
            summary="Số thuế đã nộp thừa trong năm của thông báo năm (mục E của 01/TKN-CNKD)")
async def declaration_overpaid(declaration_id: uuid.UUID, user: TaxViewer, db: DbSession):
    """Zero for anything but an annual notice. The household picks refund or offset when it exports the form."""
    store_id = user.store_id                 # read before the snapshot starts: it expires the user object
    await begin_snapshot(db)
    declaration = await get_declaration(db, store_id, declaration_id, vn_date(utcnow()))
    vat, pit = (0, 0) if declaration["period_type"] != PeriodType.ANNUAL_NOTICE else await overpaid_of_year(
        db, store_id, declaration)
    return OverpaidOut(vat=vat, pit=pit, total=vat + pit)


_HALF_LABELS = {1: "6 tháng đầu năm", 2: "6 tháng cuối năm"}


def _notice_halves(start: Optional[date], year: int) -> list[int]:
    """Halves a household that started business on `start` notifies in `year`: both when it started up to 30/6, only
    the last when it started from 01/7, none when it did not start in that year."""
    if start is None or start.year != year:
        return []
    return [1, 2] if start <= date(year, 6, 30) else [2]


@router.get("/declarations/{declaration_id}/notice-periods", response_model=NoticePeriodsOut,
            summary="Các thông báo doanh thu nửa năm của hộ mới ra kinh doanh (Nghị định 68 Điều 9 khoản 1)")
async def declaration_notice_periods(declaration_id: uuid.UUID, user: TaxViewer, db: DbSession):
    """Empty for anything but an annual notice of a household that started business in that year."""
    store_id = user.store_id
    await begin_snapshot(db)
    declaration = await get_declaration(db, store_id, declaration_id, vn_date(utcnow()))
    year = declaration["tax_year"]
    profile = await find_profile(db, store_id, year)
    start = profile.business_start_date if profile is not None else None
    halves = _notice_halves(start, year) if declaration["period_type"] == PeriodType.ANNUAL_NOTICE else []
    return NoticePeriodsOut(new_business=bool(halves), start_date=start if halves else None, periods=[
        NoticePeriodOut(half=h, label=_HALF_LABELS[h], due_date=half_year_due_date(year, h)) for h in halves])


@router.get("/declarations/{declaration_id}/export", response_class=Response,
            responses={200: {"content": {XLSX_TYPE: {}, DOCX_TYPE: {}}}},
            summary="Tờ khai: bảng đối chiếu Excel hoặc mẫu Word (01/CNKD quý, 01/TKN-CNKD thông báo năm)")
async def export_declaration(
    declaration_id: uuid.UUID, user: TaxViewer, db: DbSession, format: DeclarationFormat = Query(DeclarationFormat.XLSX),
    overpaid_action: Optional[OverpaidAction] = Query(None, description="Chỉ cho thông báo năm: hoàn trả hoặc bù trừ số nộp thừa"),
    half: Optional[int] = Query(None, ge=1, le=2, description="Chỉ cho thông báo năm của hộ mới ra kinh doanh: 1 là 6 tháng đầu năm, 2 là 6 tháng cuối năm"),
):
    """`format=xlsx` is the reconciliation sheet of any declaration; `format=docx` is the state form filled in: 01/CNKD
    for a quarterly declaration, 01/TKN-CNKD for an annual notice (the settlement has no Word form yet)."""
    store_id = user.store_id
    await begin_snapshot(db)
    with _xlsx_slot(store_id):
        declaration = await get_declaration(db, store_id, declaration_id, vn_date(utcnow()))
        header = await collect_store_header(db, store_id, declaration["tax_year"])
        name = f"tokhai-{declaration['tax_year']}-{declaration['period_type'].lower()}-{declaration['period_no']}"
        suffix = str(declaration_id)[-8:]
        if format == DeclarationFormat.DOCX_PIT_REDUCTION:
            content = await run_in_threadpool(pit_reduction_form, declaration, header)
            return Response(content=content, media_type=DOCX_TYPE, headers={
                "Content-Disposition": f'attachment; filename="{name}-giam-thue-tncn-{suffix}.docx"', **NO_STORE})
        if format == DeclarationFormat.DOCX:
            if declaration["period_type"] not in (PeriodType.QUARTER, PeriodType.ANNUAL_NOTICE):
                raise validation_error("format", UNSUPPORTED)
            limit = None                    # only the quarterly form tells how much of the 1 billion deduction is unused
            if declaration["period_type"] == PeriodType.QUARTER:
                rule_set = await find_active_rule_set(db, quarter_end(declaration["tax_year"], declaration["period_no"]))
                limit = None if rule_set is None else int(to_rule_set_in(rule_set).params[ParamCode.EXEMPT_THRESHOLD])
            overpaid, refund, paid = (0, 0), False, None
            if declaration["period_type"] == PeriodType.ANNUAL_NOTICE:
                profile = await find_profile(db, store_id, declaration["tax_year"])
                halves = _notice_halves(profile.business_start_date if profile else None, declaration["tax_year"])
                declaration = {**declaration, "new_business": bool(halves)}
                if half is not None and half not in halves:
                    raise validation_error("half", "Chỉ hộ mới ra kinh doanh trong năm mới thông báo theo nửa năm")
                if half is not None:       # a half-year notice carries the revenue of that half and no refund request
                    lines = await half_year_notice_revenue(db, store_id, declaration["tax_year"], half, vn_date(utcnow()))
                    declaration = {**declaration, "lines": lines, "half_year": half}
            if declaration["period_type"] == PeriodType.ANNUAL_NOTICE and half is None:
                overpaid = await overpaid_of_year(db, store_id, declaration)
                paid = await paid_in_quarters(db, store_id, declaration["tax_year"])
                # No choice made: tick the refund box when there is a surplus; with a choice only a refund ticks it.
                refund = sum(overpaid) > 0 if overpaid_action is None else overpaid_action == OverpaidAction.REFUND
            content = await run_in_threadpool(declaration_form, declaration, header, limit, refund, overpaid, overpaid_action, paid)
            return Response(content=content, media_type=DOCX_TYPE, headers={
                "Content-Disposition": f'attachment; filename="{name}-{suffix}.docx"', **NO_STORE})
        content = await _build_xlsx(declaration_sheet(declaration, header))
    return _xlsx_response(content, f"{name}-{suffix}.xlsx")
