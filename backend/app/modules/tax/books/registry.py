"""Book registry: validates a request and loads the source rows through the collector, then calls the pure builder.

`LOADERS` maps every `BookCode` to one loader. A loader gets the store, the already built `BookContext` and the
`BookRequest`; it reads only (the caller opened a read snapshot) and never writes.
"""
from __future__ import annotations

import logging
import uuid
from dataclasses import dataclass
from datetime import date
from typing import Awaitable, Callable, Optional

from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import validation_error
from app.modules.tax.books.bk_forms import build_bk_htk, build_bk_stk
from app.modules.tax.books.codes import BookCode
from app.modules.tax.books.common import vn_window
from app.modules.tax.books.period_tax import load_period_tax
from app.modules.tax.books.s1a import build_s1a
from app.modules.tax.books.s2a import build_s2a, build_s2b
from app.modules.tax.books.s2c import build_s2c
from app.modules.tax.books.s2d import build_s2d
from app.modules.tax.books.s2e import build_s2e
from app.modules.tax.books.types import Book, BookContext
from app.modules.tax.collector.books_cash import (
    collect_cash_book, collect_opening_inventory, collect_payment_accounts, collect_store_header,
)
from app.modules.tax.collector.books_expenses import collect_expense_book
from app.modules.tax.collector.books_revenue import collect_revenue_rows
from app.modules.tax.collector.books_stock import collect_stock_book
from app.modules.tax.collector.books_types import BookWindow
from app.modules.tax.collector.costs import collect_cogs_between
from app.modules.tax.engine.types import RuleSetIn
from app.modules.tax.rules.codes import ServiceParamCode
from app.modules.tax.rules.repository import find_active_rule_set, to_rule_set_in

logger = logging.getLogger(__name__)
NEEDS_PERIOD = frozenset((BookCode.S1A, BookCode.S2A, BookCode.S2B, BookCode.S2C, BookCode.S2D, BookCode.S2E))
# Extra gates on top of tax.view / tax.manage: these books show account balances or stock cost (decision of the owner).
BALANCE_BOOKS = frozenset((BookCode.S2E, BookCode.BK_STK))   # also need `user_can_view_balances`
PRODUCT_WRITE_BOOKS = frozenset((BookCode.S2D, BookCode.BK_HTK))   # also need the `product.write` flag (stock cost, opening stock)
MAX_PERIOD_DAYS = 366
DEFAULT_ROW_LIMIT = 1000
MAX_JSON_ROWS = 5000
MAX_XLSX_ROWS = 50000  # a full year of a busy store still fits; beyond it the sheet says "truncated"


@dataclass(frozen=True, slots=True)
class BookRequest:
    code: BookCode
    start: Optional[date]
    end: Optional[date]
    limit: int

    def window(self) -> BookWindow:
        """UTC window of the period; only valid for the books that need a period (checked by `check_period`)."""
        assert self.start is not None and self.end is not None
        start, end = vn_window(self.start, self.end)
        return BookWindow(start, end, self.limit)


Loader = Callable[[AsyncSession, uuid.UUID, BookContext, BookRequest], Awaitable[Book]]


def parse_code(code: str) -> BookCode:
    """Normalized book code (case and dashes ignored), or 400 VALIDATION_FAILED for an unknown one."""
    try:
        return BookCode(code.strip().upper().replace("-", "_"))
    except ValueError:
        raise validation_error("code", f"Mã sổ không hợp lệ, chọn một trong {', '.join(BookCode)}") from None


def check_period(code: BookCode, start: Optional[date], end: Optional[date]) -> None:
    """400 VALIDATION_FAILED for a missing or reversed range, or more than 366 days."""
    if code in NEEDS_PERIOD and (start is None or end is None):
        raise validation_error("from" if start is None else "to", "Bắt buộc nhập khoảng ngày (from, to)")
    if start is not None and end is not None:
        if start > end:
            raise validation_error("to", "Ngày kết thúc phải từ ngày bắt đầu trở đi")
        if (end - start).days + 1 > MAX_PERIOD_DAYS:
            raise validation_error("to", f"Khoảng ngày tối đa {MAX_PERIOD_DAYS} ngày")


async def _rules_for(db: AsyncSession, request: BookRequest) -> Optional[RuleSetIn]:
    """Rule set in force on the last day of the period; None when none covers it (the book then has no tax lines)."""
    rule_set = await find_active_rule_set(db, request.end)
    if rule_set is None:   # expected for old or future periods: not an error, so only a debug line
        logger.debug("no ACTIVE tax rule set for the book period ending %s", request.end)
        return None
    return to_rule_set_in(rule_set)


async def _bk_stk(db, store_id, ctx, request) -> Book:
    return build_bk_stk(ctx, await collect_payment_accounts(db, store_id))


async def _bk_htk(db, store_id, ctx, request) -> Book:
    return build_bk_htk(ctx, await collect_opening_inventory(db, store_id, request.start, request.end, request.limit))


async def _s1a(db, store_id, ctx, request) -> Book:
    return build_s1a(ctx, await collect_revenue_rows(db, store_id, request.window()))


async def _s2a(db, store_id, ctx, request) -> Book:
    revenue = await collect_revenue_rows(db, store_id, request.window())
    rules = await _rules_for(db, request)
    tax = await load_period_tax(db, store_id, request.start, request.end, rules)
    return build_s2a(ctx, revenue, rules, tax)


async def _s2b(db, store_id, ctx, request) -> Book:
    revenue = await collect_revenue_rows(db, store_id, request.window())
    rules = await _rules_for(db, request)
    tax = await load_period_tax(db, store_id, request.start, request.end, rules)
    return build_s2b(ctx, revenue, rules, tax)


async def _s2c(db, store_id, ctx, request) -> Book:
    window = request.window()
    rules = await _rules_for(db, request)
    noncash_min = rules.params[ServiceParamCode.NONCASH_PAYMENT_MIN] if rules else None
    revenue = await collect_revenue_rows(db, store_id, window)
    expenses = await collect_expense_book(db, store_id, window, noncash_min)
    cogs = await collect_cogs_between(db, store_id, window.start, window.end)
    return build_s2c(ctx, revenue, expenses, cogs, rules)


async def _s2d(db, store_id, ctx, request) -> Book:
    window = request.window()
    return build_s2d(ctx, await collect_stock_book(db, store_id, window.start, window.end))


async def _s2e(db, store_id, ctx, request) -> Book:
    return build_s2e(ctx, await collect_cash_book(db, store_id, request.window()))


LOADERS: dict[BookCode, Loader] = {
    BookCode.S1A: _s1a, BookCode.S2A: _s2a, BookCode.S2B: _s2b, BookCode.S2C: _s2c, BookCode.S2D: _s2d,
    BookCode.S2E: _s2e, BookCode.BK_STK: _bk_stk, BookCode.BK_HTK: _bk_htk,
}


async def load_book(db: AsyncSession, store_id: uuid.UUID, request: BookRequest) -> Book:
    """Read-only. The caller has already run `check_period` and the permission gates."""
    header = await collect_store_header(db, store_id, request.end.year if request.end else None)
    ctx = BookContext(store=header, period_from=request.start, period_to=request.end, limit=request.limit)
    return await LOADERS[request.code](db, store_id, ctx, request)
