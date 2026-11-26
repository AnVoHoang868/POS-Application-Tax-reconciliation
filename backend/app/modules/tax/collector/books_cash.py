"""Cash, payment accounts, opening inventory and store header for S2e, 01/BK-STK, 01/BK-HTK (spec 7).

Cash book source is `account_transactions` (the `post_transaction` ledger, OPENING rows included), so
opening + in - out of a window equals the account balance at the end of the window (I-05).
"""
from __future__ import annotations

import uuid
from datetime import date
from decimal import Decimal
from typing import Optional

from sqlalchemy import case, collate, func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.db.enum import AccountType
from app.db.models.account import Account
from app.db.models.account_transaction import AccountTransaction
from app.db.models.store import Store
from app.db.models.tax import TaxOpeningInventoryItem, TaxProfile
from app.modules.tax.collector.books_types import (
    BookWindow, CashAccountLine, CashBook, CashEntry, OpeningInventoryBook, OpeningInventoryRow, OpeningItemType,
    OpeningTotals, PaymentAccountRow, StoreHeader,
)
from app.modules.tax.collector.window import sum_if

_TXN = AccountTransaction
MAX_OPENING_DAYS = 366  # as-of dates read by 01/BK-HTK when the request gives no (or a wide) range


async def _account_totals(db: AsyncSession, store_id: uuid.UUID, window: BookWindow) -> tuple[CashAccountLine, ...]:
    """Opening, total in and total out of every account of the store; accounts with no activity are left out."""
    amount = _TXN.signed_amount
    inside = _TXN.occurred_at >= window.start
    stmt = (
        select(Account.id, Account.name, Account.account_type, Account.bank_name,
               sum_if(_TXN.occurred_at < window.start, amount), sum_if(inside & (amount > 0), amount),
               sum_if(inside & (amount < 0), -amount))
        .select_from(Account).outerjoin(_TXN, (_TXN.account_id == Account.id) & (_TXN.store_id == store_id)
                                        & (_TXN.occurred_at < window.end))
        .where(Account.store_id == store_id)
        .group_by(Account.id, Account.name, Account.account_type, Account.bank_name)
        .order_by(Account.account_type, Account.name, Account.id))
    accounts = (CashAccountLine(r[0], r[1], r[2], r[3], int(r[4]), int(r[5]), int(r[6]))
                for r in (await db.execute(stmt)).all())
    return tuple(a for a in accounts if a.opening or a.total_in or a.total_out)


async def collect_cash_book(db: AsyncSession, store_id: uuid.UUID, window: BookWindow) -> CashBook:
    """Totals cover every ledger row of the window; only the listed entries are cut at `window.limit`."""
    accounts = await _account_totals(db, store_id, window)
    stmt = (
        select(_TXN.account_id, _TXN.id, _TXN.occurred_at, _TXN.txn_type, _TXN.ref_type, _TXN.note,
               _TXN.signed_amount)
        .where(_TXN.store_id == store_id, _TXN.occurred_at >= window.start, _TXN.occurred_at < window.end)
        .order_by(_TXN.occurred_at, _TXN.id).limit(window.limit + 1))
    rows = (await db.execute(stmt)).all()
    entries = tuple(CashEntry(r[0], r[1], r[2], r[3], r[4], r[5], int(r[6])) for r in rows[:window.limit])
    return CashBook(accounts=accounts, entries=entries, truncated=len(rows) > window.limit)


async def collect_payment_accounts(db: AsyncSession, store_id: uuid.UUID) -> tuple[PaymentAccountRow, ...]:
    """Bank and e-wallet accounts of the store (01/BK-STK); cash drawers are not reported."""
    rows = (await db.execute(
        select(Account.account_type, Account.account_number, Account.account_holder, Account.bank_name,
               Account.status, Account.closed_at)
        .where(Account.store_id == store_id,
               Account.account_type.in_((AccountType.BANK.value, AccountType.E_WALLET.value)))
        .order_by(Account.account_type, Account.bank_name, Account.created_at, Account.id))).all()
    return tuple(PaymentAccountRow(*r) for r in rows)


async def collect_opening_inventory(
    db: AsyncSession, store_id: uuid.UUID, start: Optional[date], end: Optional[date], limit: int,
) -> OpeningInventoryBook:
    """Rows of `tax_opening_inventory_items` with `as_of_date` in [start, end] (None = unbounded).

    Bounded work whatever the request: at most `MAX_OPENING_DAYS` most recent as-of dates are read and at most
    `limit` rows are listed (`truncated` says either cut happened). Totals come from one grouped query, so they stay
    exact when the listed rows are cut. Names sort with the "C" collation so the order does not depend on the locale."""
    item = TaxOpeningInventoryItem
    conditions = [item.store_id == store_id]
    if start is not None:
        conditions.append(item.as_of_date >= start)
    if end is not None:
        conditions.append(item.as_of_date <= end)
    days = list(await db.scalars(select(item.as_of_date).where(*conditions).distinct()
                                 .order_by(item.as_of_date.desc()).limit(MAX_OPENING_DAYS + 1)))
    truncated = len(days) > MAX_OPENING_DAYS
    if truncated:
        conditions.append(item.as_of_date >= days[MAX_OPENING_DAYS - 1])
    amount = func.round(item.quantity * item.unit_value)  # quantity > 0, so half-away equals half-up
    grouped = (await db.execute(
        select(item.as_of_date, item.type, func.sum(item.quantity), func.sum(amount)).where(*conditions)
        .group_by(item.as_of_date, item.type))).all()
    totals = {(r[0], OpeningItemType(r[1])): OpeningTotals(Decimal(r[2]), int(r[3])) for r in grouped}
    stmt = select(item.as_of_date, item.item_name, item.unit, item.quantity, item.unit_value, item.type) \
        .where(*conditions).order_by(item.as_of_date, item.type, collate(item.item_name, "C"), item.id) \
        .limit(limit + 1)
    rows = (await db.execute(stmt)).all()
    return OpeningInventoryBook(rows=tuple(OpeningInventoryRow(*r) for r in rows[:limit]), totals=totals,
                                truncated=truncated or len(rows) > limit)


async def collect_store_header(db: AsyncSession, store_id: uuid.UUID, tax_year: Optional[int] = None) -> StoreHeader:
    """Name, tax code, address, and the location code of the tax profile of `tax_year`.

    When the store has no profile for that year (or no year is given) the most recent profile with a location code
    is used: the location code of a household rarely changes, and the books only print it."""
    store = (await db.execute(select(Store.name, Store.tax_code, Store.address)
                              .where(Store.id == store_id))).one()
    order = [TaxProfile.tax_year.desc()]
    if tax_year is not None:
        order.insert(0, case((TaxProfile.tax_year == tax_year, 0), else_=1))
    location = await db.scalar(
        select(TaxProfile.location_code).where(TaxProfile.store_id == store_id, TaxProfile.location_code.is_not(None))
        .order_by(*order).limit(1))
    return StoreHeader(name=store[0], tax_code=store[1], address=store[2], location_code=location)
