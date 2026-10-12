"""Money ledger writer (I-05, I-13). Every balance change goes through post_transaction()."""
from __future__ import annotations

import uuid
from datetime import datetime, timezone
from typing import Optional

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError
from app.core.ids import new_uuid7
from app.db.models.account import Account
from app.db.models.account_transaction import AccountTransaction


async def lock_account(db: AsyncSession, store_id: uuid.UUID, account_id: uuid.UUID) -> Account:
    """Load an account of the store with a row lock; NOT_FOUND hides other stores' ids."""
    acc = (await db.execute(
        select(Account).where(Account.id == account_id, Account.store_id == store_id).with_for_update()
    )).scalar_one_or_none()
    if acc is None:
        raise AppError("NOT_FOUND", "Không tìm thấy tài khoản", 404)
    return acc


async def post_transaction(
    db: AsyncSession, account: Account, *, txn_type: str, signed_amount: int,
    ref_type: Optional[str] = None, ref_id: Optional[uuid.UUID] = None, note: Optional[str] = None,
    created_by: Optional[uuid.UUID] = None, txn_id: Optional[uuid.UUID] = None,
    occurred_at: Optional[datetime] = None, enforce_balance: bool = True,
) -> AccountTransaction:
    """Append one ledger row and move current_balance. The account row must already be locked."""
    new_balance = account.current_balance + signed_amount
    if enforce_balance and signed_amount < 0 and new_balance < 0 and not account.allow_negative:
        raise AppError("ACCOUNT_BALANCE_INSUFFICIENT", "Số dư tài khoản không đủ", 422,
                       {"balance": account.current_balance, "required": -signed_amount})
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
