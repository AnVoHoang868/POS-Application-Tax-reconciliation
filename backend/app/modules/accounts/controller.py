from __future__ import annotations

import uuid
from datetime import date
from typing import Annotated, Optional

from fastapi import APIRouter, Depends, Query, Response, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.db.models.user import User
from app.dependencies.auth import require_balance_viewer, require_permission, require_writable_store
from app.dependencies.db import get_db
from app.modules.accounts.schemas import (
    AccountAdjustRequest,
    AccountCreateRequest,
    AccountResponse,
    AccountSummaryResponse,
    AccountTransferRequest,
    AccountUpdateRequest,
    TransactionResponse,
    TransferResponse,
)
from app.modules.accounts.service import AccountService

router = APIRouter(prefix="/accounts", tags=["Accounts & Cashbook"])

DbSession = Annotated[AsyncSession, Depends(get_db)]
Manager = Annotated[User, Depends(require_permission("account.manage"))]


# ADR-M9-0001 D-08: only people who may see balances (account.manage, or MANAGER with cashbook.write).
# A STAFF granted cashbook.write gets 403 here: these APIs all carry current_balance / balance_after.
Viewer = Annotated[User, Depends(require_balance_viewer)]
WritableStore = Annotated[User, Depends(require_writable_store)]  # declared AFTER the permission guard


@router.get("", response_model=list[AccountResponse])
@router.get("/", response_model=list[AccountResponse], include_in_schema=False)
async def list_accounts(user: Viewer, db: DbSession, account_type: Optional[str] = None,
                        status_filter: Optional[str] = Query(None, alias="status")):
    return await AccountService.list(db, user, account_type, status_filter)


@router.post("", response_model=AccountResponse, status_code=status.HTTP_201_CREATED)
@router.post("/", response_model=AccountResponse, status_code=status.HTTP_201_CREATED, include_in_schema=False)
async def create_account(data: AccountCreateRequest, user: Manager, _writable: WritableStore, db: DbSession):
    return await AccountService.create(db, user, data)


@router.get("/summary", response_model=AccountSummaryResponse)
async def summary(user: Viewer, db: DbSession):
    return await AccountService.summary(db, user)


@router.post("/transfer", response_model=TransferResponse, status_code=status.HTTP_201_CREATED)
async def transfer(data: AccountTransferRequest, user: Viewer, _writable: WritableStore, db: DbSession,
                   response: Response):
    """Chỉ người xem được số dư (can_view_balances): ADMIN, MANAGER có cashbook.write (SEC-M9-02)."""
    result, created = await AccountService.transfer(db, user, data)
    if not created:
        response.status_code = status.HTTP_200_OK
    return result


@router.get("/{account_id}", response_model=AccountResponse)
async def get_account(account_id: uuid.UUID, user: Viewer, db: DbSession):
    return await AccountService.get(db, user, account_id)


@router.patch("/{account_id}", response_model=AccountResponse)
async def update_account(account_id: uuid.UUID, data: AccountUpdateRequest, user: Manager,
                         _writable: WritableStore, db: DbSession):
    return await AccountService.update(db, user, account_id, data)


@router.post("/{account_id}/close", response_model=AccountResponse)
async def close_account(account_id: uuid.UUID, user: Manager, _writable: WritableStore, db: DbSession):
    return await AccountService.close(db, user, account_id)


@router.post("/{account_id}/adjust", response_model=TransactionResponse, status_code=status.HTTP_201_CREATED)
async def adjust_account(account_id: uuid.UUID, data: AccountAdjustRequest, user: Manager,
                         _writable: WritableStore,
                         db: DbSession, response: Response):
    txn, created = await AccountService.adjust(db, user, account_id, data)
    if not created:
        response.status_code = status.HTTP_200_OK
    return txn


@router.get("/{account_id}/transactions")
async def account_transactions(
    account_id: uuid.UUID, user: Viewer, db: DbSession,
    date_from: Optional[date] = Query(None, alias="from"),
    date_to: Optional[date] = Query(None, alias="to"),
    txn_type: Optional[str] = None,
    limit: int = Query(50, ge=1, le=200),
    cursor: Optional[str] = None,
):
    return await AccountService.transactions(db, user, account_id, date_from, date_to, txn_type, limit, cursor)
