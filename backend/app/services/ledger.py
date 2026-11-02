"""Ledger writers shared by every document (M1 accounts, M3 import receipts, later M5 / M7 / M8).

- Every balance change goes through post_transaction() (I-05, I-13).
- Every stock change goes through post_stock_movement() (I-01, I-02).
- Callers lock the Product / InventoryBatch / Account rows (SELECT ... FOR UPDATE) first and
  commit once for the whole document.
"""
from __future__ import annotations

import uuid
from datetime import date, datetime, timedelta, timezone
from decimal import ROUND_HALF_UP, Decimal
from typing import Optional

from sqlalchemy import func, select, tuple_
from sqlalchemy.dialects.postgresql import insert as pg_insert
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError
from app.core.ids import new_uuid7
from app.db.models.account import Account
from app.db.models.account_transaction import AccountTransaction
from app.db.models.product import InventoryBatch, Product, StockMovement
from app.db.models.sequence import DocumentSequence

# Vietnam has no daylight saving time: fixed UTC+7 (D3)
VN_TZ = timezone(timedelta(hours=7))


def vn_date(moment: datetime) -> date:
    """Ngày lịch theo giờ Việt Nam (Asia/Ho_Chi_Minh, UTC+7 cố định)."""
    return moment.astimezone(VN_TZ).date()


def utcnow() -> datetime:
    return datetime.now(timezone.utc)


def round_vnd(value: Decimal) -> int:
    """Round half up to a whole VND."""
    return int(value.quantize(Decimal("1"), rounding=ROUND_HALF_UP))


async def lock_account(db: AsyncSession, store_id: uuid.UUID, account_id: uuid.UUID) -> Account:
    """
    Load an account of the store with a row lock; NOT_FOUND hides other stores' ids.
    populate_existing: if the Account is already in the session identity map (read earlier without a lock),
    its attributes are refreshed from the locked row, so current_balance is never a stale pre-lock value (I-05).
    """
    acc = (await db.execute(
        select(Account).where(Account.id == account_id, Account.store_id == store_id)
        .with_for_update().execution_options(populate_existing=True)
    )).scalar_one_or_none()
    if acc is None:
        raise AppError("NOT_FOUND", "Không tìm thấy tài khoản", 404)
    return acc


def ensure_balance_sufficient(account: Account, signed_amount: int) -> None:
    """
    An outflow may not take the balance below zero unless the account allows it (BR-CASH-01).
    The error never carries the balance: the caller may be a STAFF, who must not see account balances.
    """
    if signed_amount < 0 and account.current_balance + signed_amount < 0 and not account.allow_negative:
        raise AppError("ACCOUNT_BALANCE_INSUFFICIENT", "Số dư tài khoản không đủ", 422,
                       {"required": -signed_amount})


async def post_transaction(
    db: AsyncSession, account: Account, *, txn_type: str, signed_amount: int,
    ref_type: Optional[str] = None, ref_id: Optional[uuid.UUID] = None, note: Optional[str] = None,
    created_by: Optional[uuid.UUID] = None, txn_id: Optional[uuid.UUID] = None,
    occurred_at: Optional[datetime] = None, enforce_balance: bool = True,
) -> AccountTransaction:
    """Append one ledger row and move current_balance. The account row must already be locked."""
    if enforce_balance:
        ensure_balance_sufficient(account, signed_amount)
    new_balance = account.current_balance + signed_amount
    account.current_balance = new_balance
    row = AccountTransaction(
        id=txn_id or new_uuid7(), store_id=account.store_id, account_id=account.id,
        txn_type=txn_type, signed_amount=signed_amount, balance_after=new_balance,
        ref_type=ref_type, ref_id=ref_id, note=note, created_by=created_by,
        occurred_at=occurred_at or datetime.now(timezone.utc),
    )
    db.add(row)
    await db.flush()
    return row


async def next_document_code(
    db: AsyncSession, store_id: uuid.UUID, doc_type: str, prefix: str, width: int = 6,
) -> str:
    """
    Next document code of the store (PN000001...). The counter row stays locked until commit,
    so concurrent transactions never get the same number; a rollback gives the number back.
    """
    stmt = (
        pg_insert(DocumentSequence)
        .values(store_id=store_id, doc_type=doc_type, last_value=1)
        .on_conflict_do_update(
            index_elements=[DocumentSequence.store_id, DocumentSequence.doc_type],
            set_={"last_value": DocumentSequence.last_value + 1},
        )
        .returning(DocumentSequence.last_value)
    )
    value = (await db.execute(stmt)).scalar_one()
    return f"{prefix}{value:0{width}d}"


def post_stock_movement(
    db: AsyncSession, *, product: Product, quantity: Decimal, movement_type: str, unit_cost: int,
    ref_type: Optional[str], ref_id: Optional[uuid.UUID], created_by: Optional[uuid.UUID],
    batch: Optional[InventoryBatch] = None, occurred_at: Optional[datetime] = None,
) -> StockMovement:
    """
    Append one stock ledger row (positive = in, negative = out) and move the product / batch cache.
    Product or batch stock may never go below zero.
    The batch must belong to the product, and a track_expiry product always moves through a batch (I-02).
    Rows of one product are ordered by `seq`, assigned by the database at insert time: callers hold the
    product row lock until commit, so `seq` follows the real posting order whatever `occurred_at` says.
    """
    if batch is not None and (batch.product_id != product.id or batch.store_id != product.store_id):
        raise AppError("STOCK_BATCH_INVALID", f"Lô {batch.batch_code} không thuộc sản phẩm {product.name}.", 422,
                       {"product_id": str(product.id), "batch_id": str(batch.id)})
    if batch is None and product.track_expiry:
        raise AppError("STOCK_BATCH_INVALID", f"Sản phẩm {product.name} theo dõi hạn dùng phải ghi kho theo lô.", 422,
                       {"product_id": str(product.id)})
    new_stock = product.stock_quantity + quantity
    if new_stock < 0:
        raise AppError("STOCK_INSUFFICIENT", f"Không đủ tồn kho cho sản phẩm {product.name}.", 422,
                       {"product_id": str(product.id), "available": f"{product.stock_quantity:.3f}"})
    if batch is not None:
        new_batch_qty = batch.quantity + quantity
        if new_batch_qty < 0:
            raise AppError(
                "STOCK_INSUFFICIENT",
                f"Không đủ tồn trong lô {batch.batch_code} của sản phẩm {product.name}.", 422,
                {"product_id": str(product.id), "batch_id": str(batch.id), "available": f"{batch.quantity:.3f}"},
            )
        batch.quantity = new_batch_qty

    product.stock_quantity = new_stock
    product.updated_at = utcnow()
    movement = StockMovement(
        id=new_uuid7(), store_id=product.store_id, product_id=product.id,
        batch_id=batch.id if batch is not None else None, movement_type=movement_type,
        quantity=quantity, balance_after=new_stock, unit_cost=unit_cost,
        ref_type=ref_type, ref_id=ref_id, created_by=created_by,
        occurred_at=occurred_at or utcnow(),
    )
    db.add(movement)
    return movement


# --------------------------------------------------------------------------------------------------
# Read-only ledger queries for the cashbook report (M9, ADR-M9-0001 8.2).
# account_id = None means every account of the store (all statuses). Always filtered by store_id.
# --------------------------------------------------------------------------------------------------
def _scope(store_id: uuid.UUID, account_id: Optional[uuid.UUID]) -> list:
    conds = [AccountTransaction.store_id == store_id]
    if account_id is not None:
        conds.append(AccountTransaction.account_id == account_id)
    return conds


async def sum_before(db: AsyncSession, store_id: uuid.UUID, account_id: Optional[uuid.UUID],
                     at: datetime) -> int:
    """Opening balance: sum of every ledger row (OPENING included) strictly before `at` (I-05)."""
    value = await db.scalar(
        select(func.coalesce(func.sum(AccountTransaction.signed_amount), 0))
        .where(*_scope(store_id, account_id), AccountTransaction.occurred_at < at))
    return int(value or 0)


async def period_breakdown(db: AsyncSession, store_id: uuid.UUID, account_id: Optional[uuid.UUID],
                           start: datetime, end: datetime) -> list[dict]:
    """In / out totals per txn_type for rows with start <= occurred_at < end (one scan)."""
    amount = AccountTransaction.signed_amount
    rows = (await db.execute(
        select(
            AccountTransaction.txn_type,
            func.coalesce(func.sum(amount).filter(amount > 0), 0).label("total_in"),
            func.coalesce(-func.sum(amount).filter(amount < 0), 0).label("total_out"),
            func.count().label("count"),
        ).where(*_scope(store_id, account_id), AccountTransaction.occurred_at >= start,
                AccountTransaction.occurred_at < end)
        .group_by(AccountTransaction.txn_type).order_by(AccountTransaction.txn_type))).all()
    return [{"txn_type": r.txn_type, "total_in": int(r.total_in), "total_out": int(r.total_out),
             "count": int(r.count)} for r in rows]


async def count_entries(db: AsyncSession, store_id: uuid.UUID, account_id: Optional[uuid.UUID],
                        start: datetime, end: datetime) -> int:
    return int(await db.scalar(
        select(func.count()).select_from(AccountTransaction)
        .where(*_scope(store_id, account_id), AccountTransaction.occurred_at >= start,
               AccountTransaction.occurred_at < end)) or 0)


async def list_entries(db: AsyncSession, store_id: uuid.UUID, account_id: Optional[uuid.UUID],
                       start: datetime, end: datetime,
                       after: Optional[tuple[datetime, uuid.UUID]], limit: int) -> list[tuple[AccountTransaction, str]]:
    """Page of rows ordered by (occurred_at, id) ascending; `after` is the keyset of the last row seen."""
    q = (select(AccountTransaction, Account.name)
         .join(Account, Account.id == AccountTransaction.account_id)
         .where(*_scope(store_id, account_id), AccountTransaction.occurred_at >= start,
                AccountTransaction.occurred_at < end))
    if after is not None:
        q = q.where(tuple_(AccountTransaction.occurred_at, AccountTransaction.id) > tuple_(*after))
    q = q.order_by(AccountTransaction.occurred_at, AccountTransaction.id).limit(limit)
    return [(r[0], r[1]) for r in (await db.execute(q)).all()]



_UTC_MIN = datetime.min.replace(tzinfo=timezone.utc)
_UTC_MAX = datetime.max.replace(tzinfo=timezone.utc)


def vn_day_start_utc(day) -> datetime:
    """
    00:00:00 giờ Việt Nam (UTC+7 cố định) của `day` (kiểu date), quy về UTC. Dùng chung cho M1 và M9.
    Ngày ở sát cận miền datetime (0001-01-01, 9999-12-31) không bao giờ ném OverflowError (M9-BUG-01): kết quả
    bị chặn ở cận datetime, nên bộ lọc cho tập rỗng hoặc toàn bộ thay vì lỗi 500.
    """
    try:
        return datetime(day.year, day.month, day.day, tzinfo=VN_TZ).astimezone(timezone.utc)
    except OverflowError:
        return _UTC_MIN if day.year <= 1 else _UTC_MAX


def vn_next_day_start_utc(day) -> datetime:
    """00:00 giờ VN của ngày kế tiếp `day`, quy về UTC (cận trên nửa mở của một khoảng ngày); chặn ở cận datetime."""
    try:
        return vn_day_start_utc(day + timedelta(days=1))
    except OverflowError:
        return _UTC_MAX
