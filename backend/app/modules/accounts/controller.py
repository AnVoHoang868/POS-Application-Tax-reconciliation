from __future__ import annotations

import uuid
from datetime import date
from typing import Annotated, Optional

from fastapi import APIRouter, Depends, Query, Response, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError
from app.db.models.user import User
from app.dependencies.auth import CurrentUser, permissions_of, require_permission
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
Writer = Annotated[User, Depends(require_permission("cashbook.write"))]


async def _viewer(user: CurrentUser) -> User:
    """ADMIN (account.manage) or MANAGER (cashbook.write) may view; STAFF may not."""
    have = permissions_of(user)
    if "account.manage" not in have and "cashbook.write" not in have:
        raise AppError("PERMISSION_DENIED", "Bạn không có quyền xem tài khoản", 403)
    return user


Viewer = Annotated[User, Depends(_viewer)]


@router.get("", response_model=list[AccountResponse])
@router.get("/", response_model=list[AccountResponse], include_in_schema=False)
async def list_accounts(user: Viewer, db: DbSession, account_type: Optional[str] = None,
                        status_filter: Optional[str] = Query(None, alias="status")):
    return await AccountService.list(db, user, account_type, status_filter)


@router.post("", response_model=AccountResponse, status_code=status.HTTP_201_CREATED)
@router.post("/", response_model=AccountResponse, status_code=status.HTTP_201_CREATED, include_in_schema=False)
async def create_account(data: AccountCreateRequest, user: Manager, db: DbSession):
    return await AccountService.create(db, user, data)


@router.get("/summary", response_model=AccountSummaryResponse)
async def summary(user: Viewer, db: DbSession):
    return await AccountService.summary(db, user)


@router.post("/transfer", response_model=TransferResponse, status_code=status.HTTP_201_CREATED)
async def transfer(data: AccountTransferRequest, user: Writer, db: DbSession, response: Response):
    result, created = await AccountService.transfer(db, user, data)
    if not created:
        response.status_code = status.HTTP_200_OK
    return result


@router.get("/{account_id}", response_model=AccountResponse)
async def get_account(account_id: uuid.UUID, user: Viewer, db: DbSession):
    return await AccountService.get(db, user, account_id)


@router.patch("/{account_id}", response_model=AccountResponse)
async def update_account(account_id: uuid.UUID, data: AccountUpdateRequest, user: Manager, db: DbSession):
    return await AccountService.update(db, user, account_id, data)


@router.post("/{account_id}/close", response_model=AccountResponse)
async def close_account(account_id: uuid.UUID, user: Manager, db: DbSession):
    return await AccountService.close(db, user, account_id)


@router.post("/{account_id}/adjust", response_model=TransactionResponse, status_code=status.HTTP_201_CREATED)
async def adjust_account(account_id: uuid.UUID, data: AccountAdjustRequest, user: Manager,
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
