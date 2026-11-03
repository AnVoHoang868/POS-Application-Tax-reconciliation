from __future__ import annotations

import uuid
from datetime import date, datetime, timedelta, timezone
from typing import Optional

from sqlalchemy import func, select, update
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError, is_unique_violation
from app.core.ids import new_uuid7

from app.core.pagination import build_page, clamp_limit, decode_cursor
from app.db.enum import AccountStatus, AccountTxnType, AccountType
from app.db.models.account import Account
from app.db.models.account_transaction import AccountTransaction
from app.db.models.user import User
from app.modules.accounts.schemas import (
    AccountAdjustRequest,
    AccountCreateRequest,
    AccountOption,
    AccountResponse,
    AccountSummaryResponse,
    AccountTransferRequest,
    AccountUpdateRequest,
    TransactionResponse,
    TransferResponse,
)
from app.services.audit import audit
from app.services.ledger import lock_account, post_transaction, vn_day_start_utc, vn_next_day_start_utc


def _transfer_response(transfer_id: uuid.UUID, out: AccountTransaction, inn: AccountTransaction) -> TransferResponse:
    return TransferResponse(id=transfer_id, transactions=[
        TransactionResponse.model_validate(out), TransactionResponse.model_validate(inn)])


class AccountService:
    @staticmethod
    async def options(db: AsyncSession, store_id: uuid.UUID, include_inactive: bool) -> list[AccountOption]:
        """Accounts to pick from, without any balance (ADR-M9-0001 D-09)."""
        q = select(Account).where(Account.store_id == store_id)
        if not include_inactive:
            q = q.where(Account.status == AccountStatus.ACTIVE.value)
        rows = (await db.execute(q.order_by(Account.is_default.desc(), Account.name, Account.id))).scalars().all()
        return [AccountOption.model_validate(a) for a in rows]

    @staticmethod
    async def exists_in_store(db: AsyncSession, store_id: uuid.UUID, account_id: uuid.UUID) -> bool:
        return (await db.scalar(select(Account.id).where(
            Account.id == account_id, Account.store_id == store_id))) is not None

    @staticmethod
    async def names(db: AsyncSession, store_id: uuid.UUID, account_ids) -> dict[uuid.UUID, str]:
        """Tên các tài khoản của cửa hàng (không số dư), cho danh sách của module khác (M10). Không khóa."""
        wanted = list(set(account_ids))
        if not wanted:
            return {}
        rows = (await db.execute(select(Account.id, Account.name).where(
            Account.store_id == store_id, Account.id.in_(wanted)))).all()
        return {row[0]: row[1] for row in rows}

    @staticmethod
    async def bank_balances(db: AsyncSession, store_id: uuid.UUID) -> list[tuple[uuid.UUID, str, str, int]]:
        """(id, name, status, current_balance) của mọi tài khoản BANK của cửa hàng (ADR-M10-0001 3.2).
        Số dư là dữ liệu nhạy cảm: chỉ gọi cho người có quyền xem (M10: ADMIN). Không khóa."""
        rows = (await db.execute(
            select(Account.id, Account.name, Account.status, Account.current_balance)
            .where(Account.store_id == store_id, Account.account_type == AccountType.BANK.value)
            .order_by(Account.name, Account.id))).all()
        return [(r[0], r[1], r[2], r[3]) for r in rows]

    @staticmethod
    async def _get(db: AsyncSession, user: User, account_id: uuid.UUID) -> Account:
        acc = (await db.execute(
            select(Account).where(Account.id == account_id, Account.store_id == user.store_id)
        )).scalar_one_or_none()
        if acc is None:
            raise AppError("NOT_FOUND", "Không tìm thấy tài khoản", 404)
        return acc

    @staticmethod
    async def get(db: AsyncSession, user: User, account_id: uuid.UUID) -> Account:
        return await AccountService._get(db, user, account_id)

    @staticmethod
    async def _check_bank_unique(db: AsyncSession, bank_code, number, exclude: Optional[uuid.UUID] = None):
        q = select(Account.id).where(
            Account.account_type == AccountType.BANK.value, Account.bank_code == bank_code,
            Account.account_number == number, Account.status != AccountStatus.CLOSED.value)
        if exclude:
            q = q.where(Account.id != exclude)
        if await db.scalar(q):
            raise AppError("BANK_ACCOUNT_DUPLICATE", "Tài khoản ngân hàng này đã được đăng ký", 409)

    @staticmethod
    async def create(db: AsyncSession, user: User, data: AccountCreateRequest) -> Account:
        if await db.scalar(select(Account.id).where(Account.store_id == user.store_id,
                                                     Account.name == data.name)):
            raise AppError("STATE_CONFLICT", f"Tài khoản '{data.name}' đã tồn tại", 409)
        if data.account_type == AccountType.BANK:
            if not data.bank_code or not data.account_number:
                raise AppError("VALIDATION_FAILED", "Tài khoản ngân hàng cần bank_code và account_number", 400,
                               {"fields": [{"field": "bank_code", "message": "required"},
                                           {"field": "account_number", "message": "required"}]})
            await AccountService._check_bank_unique(db, data.bank_code, data.account_number)
        if data.is_default:
            await db.execute(update(Account).where(
                Account.store_id == user.store_id, Account.account_type == data.account_type.value
            ).values(is_default=False))
        acc = Account(
            store_id=user.store_id, name=data.name, account_type=data.account_type.value,
            bank_code=data.bank_code, bank_name=data.bank_name, account_number=data.account_number,
            account_holder=data.account_holder, branch=data.branch,
            opening_balance=data.opening_balance, current_balance=0,
            allow_negative=data.allow_negative, fee_rate=data.fee_rate,
            is_default=data.is_default, status=AccountStatus.ACTIVE.value,
        )
        db.add(acc)
        await db.flush()
        if data.opening_balance != 0:
            await post_transaction(db, acc, txn_type=AccountTxnType.OPENING.value,
                                   signed_amount=data.opening_balance, ref_type="ACCOUNT_OPENING",
                                   ref_id=acc.id, note="Số dư đầu kỳ", created_by=user.id)
        audit(db, store_id=user.store_id, user_id=user.id, module="ACCOUNT", action="CREATE",
              entity="Account", entity_id=acc.id,
              summary=f"Tạo tài khoản '{acc.name}' ({acc.account_type}), số dư đầu {data.opening_balance:,}")
        await db.commit()
        await db.refresh(acc)
        return acc

    @staticmethod
    async def list(db: AsyncSession, user: User, account_type: Optional[str],
                   status_filter: Optional[str]) -> list[Account]:
        q = select(Account).where(Account.store_id == user.store_id)
        if account_type:
            q = q.where(Account.account_type == account_type)
        if status_filter:
            q = q.where(Account.status == status_filter)
        return list((await db.execute(q.order_by(Account.created_at, Account.id))).scalars().all())

    @staticmethod
    async def update(db: AsyncSession, user: User, account_id: uuid.UUID,
                     data: AccountUpdateRequest) -> Account:
        acc = await AccountService._get(db, user, account_id)
        if acc.status == AccountStatus.CLOSED.value:
            raise AppError("ACCOUNT_CLOSED", "Tài khoản đã đóng", 422)
        changes = data.model_dump(exclude_unset=True)
        if "name" in changes and changes["name"] != acc.name:
            if await db.scalar(select(Account.id).where(
                    Account.store_id == user.store_id, Account.name == changes["name"],
                    Account.id != acc.id)):
                raise AppError("STATE_CONFLICT", f"Tài khoản '{changes['name']}' đã tồn tại", 409)
        if acc.account_type == AccountType.BANK.value and (
                "bank_code" in changes or "account_number" in changes):
            await AccountService._check_bank_unique(
                db, changes.get("bank_code", acc.bank_code),
                changes.get("account_number", acc.account_number), exclude=acc.id)
        if changes.get("is_default"):
            await db.execute(update(Account).where(
                Account.store_id == user.store_id, Account.account_type == acc.account_type,
                Account.id != acc.id).values(is_default=False))
        for k, v in changes.items():
            setattr(acc, k, v)
        if acc.status == AccountStatus.INACTIVE.value:
            acc.is_default = False
        audit(db, store_id=user.store_id, user_id=user.id, module="ACCOUNT", action="UPDATE",
              entity="Account", entity_id=acc.id, summary=f"Cập nhật tài khoản '{acc.name}'")
        await db.commit()
        await db.refresh(acc)
        return acc

    @staticmethod
    async def close(db: AsyncSession, user: User, account_id: uuid.UUID) -> Account:
        acc = await lock_account(db, user.store_id, account_id)
        if acc.status == AccountStatus.CLOSED.value:
            raise AppError("ACCOUNT_CLOSED", "Tài khoản đã đóng", 422)
        if acc.current_balance != 0:
            raise AppError("ACCOUNT_NOT_EMPTY", "Tài khoản còn số dư, hãy chuyển hoặc điều chỉnh về 0 trước khi đóng",
                           422, {"balance": acc.current_balance})
        if acc.account_type == AccountType.CASH.value:
            others = await db.scalar(select(func.count(Account.id)).where(
                Account.store_id == user.store_id, Account.account_type == AccountType.CASH.value,
                Account.status == AccountStatus.ACTIVE.value, Account.id != acc.id))
            if not others:
                raise AppError("STATE_CONFLICT", "Cửa hàng phải còn ít nhất một tài khoản tiền mặt hoạt động", 409)
        acc.status = AccountStatus.CLOSED.value
        acc.is_default = False
        acc.closed_at = datetime.now(timezone.utc)
        audit(db, store_id=user.store_id, user_id=user.id, module="ACCOUNT", action="CLOSE",
              entity="Account", entity_id=acc.id, summary=f"Đóng tài khoản '{acc.name}'")
        await db.commit()
        await db.refresh(acc)
        return acc

    @staticmethod
    async def adjust(db: AsyncSession, user: User, account_id: uuid.UUID,
                     data: AccountAdjustRequest) -> tuple[AccountTransaction, bool]:
        """M1-R9. Returns (transaction, created). Replay with the same id is idempotent."""
        acc = await lock_account(db, user.store_id, account_id)
        prev = (await db.execute(select(AccountTransaction).where(
            AccountTransaction.id == data.id))).scalar_one_or_none()
        if prev is not None:
            same = (prev.store_id == user.store_id and prev.account_id == acc.id
                    and prev.txn_type == AccountTxnType.ADJUSTMENT.value
                    and prev.balance_after == data.actual_balance and prev.note == data.reason)
            if not same:
                raise AppError("DUPLICATE_REQUEST", "Mã yêu cầu đã dùng cho nội dung khác", 409)
            return prev, False
        if acc.status == AccountStatus.CLOSED.value:
            raise AppError("ACCOUNT_CLOSED", "Tài khoản đã đóng", 422)
        diff = data.actual_balance - acc.current_balance
        if diff == 0:
            raise AppError("STATE_CONFLICT", "Số dư thực tế trùng số dư sổ sách, không cần điều chỉnh", 409)
        txn = await post_transaction(
            db, acc, txn_type=AccountTxnType.ADJUSTMENT.value, signed_amount=diff,
            ref_type="ACCOUNT_ADJUST", ref_id=data.id, note=data.reason,
            created_by=user.id, txn_id=data.id, enforce_balance=False)
        audit(db, store_id=user.store_id, user_id=user.id, module="ACCOUNT", action="ADJUST",
              entity="Account", entity_id=acc.id,
              summary=f"Điều chỉnh '{acc.name}' về {data.actual_balance:,} (chênh {diff:+,}). Lý do: {data.reason}")
        await db.commit()
        await db.refresh(txn)
        return txn, True

    @staticmethod
    async def _find_transfer(db: AsyncSession, store_id: uuid.UUID, data: AccountTransferRequest
                             ) -> Optional[tuple[AccountTransaction, AccountTransaction]]:
        """Replay lookup by ref_id. Same content (accounts, amount, note) -> the old rows; other -> 409."""
        rows = (await db.execute(select(AccountTransaction).where(
            AccountTransaction.ref_type == "ACCOUNT_TRANSFER", AccountTransaction.ref_id == data.id)
            .order_by(AccountTransaction.signed_amount).execution_options(populate_existing=True))).scalars().all()
        if not rows:
            return None
        out, inn = rows[0], rows[-1]
        same = (len(rows) == 2 and out.store_id == store_id and out.account_id == data.from_account_id
                and inn.account_id == data.to_account_id and inn.signed_amount == data.amount
                and out.signed_amount == -data.amount and (out.note or None) == data.note)
        if not same:
            raise AppError("DUPLICATE_REQUEST", "Mã yêu cầu đã dùng cho nội dung khác", 409, {"id": str(data.id)})
        return out, inn

    @staticmethod
    async def transfer(db: AsyncSession, user: User,
                       data: AccountTransferRequest) -> tuple[TransferResponse, bool]:
        """
        M1-R10: two ledger rows sharing ref_type ACCOUNT_TRANSFER and ref_id = data.id.
        Idempotent by id: looked up before AND after the account locks (concurrent same-id requests queue on the
        locks, so only the first writes), with a partial unique index as the last line of defence (SEC-M9-01).
        """
        if data.from_account_id == data.to_account_id:
            raise AppError("ACCOUNT_SAME_TRANSFER", "Hai tài khoản phải khác nhau", 422)
        store_id, actor_id = user.store_id, user.id  # read now: a rollback below expires the instance
        found = await AccountService._find_transfer(db, store_id, data)
        if found:
            return _transfer_response(data.id, *found), False
        try:
            # lock in a stable order to avoid deadlocks between opposite transfers
            first, second = sorted([data.from_account_id, data.to_account_id])
            locked = {first: await lock_account(db, store_id, first)}
            locked[second] = await lock_account(db, store_id, second)
            found = await AccountService._find_transfer(db, store_id, data)  # again, now holding both locks
            if found:
                await db.commit()  # releases the locks; nothing was written (commit keeps loaded rows usable)
                return _transfer_response(data.id, *found), False
            src, dst = locked[data.from_account_id], locked[data.to_account_id]
            for a in (src, dst):
                if a.status != AccountStatus.ACTIVE.value:
                    raise AppError("ACCOUNT_CLOSED", f"Tài khoản '{a.name}' không hoạt động", 422)
            out = await post_transaction(db, src, txn_type=AccountTxnType.TRANSFER_OUT.value,
                                         signed_amount=-data.amount, ref_type="ACCOUNT_TRANSFER",
                                         ref_id=data.id, note=data.note, created_by=actor_id)
            inn = await post_transaction(db, dst, txn_type=AccountTxnType.TRANSFER_IN.value,
                                         signed_amount=data.amount, ref_type="ACCOUNT_TRANSFER",
                                         ref_id=data.id, note=data.note, created_by=actor_id)
            audit(db, store_id=store_id, user_id=actor_id, module="ACCOUNT", action="TRANSFER",
                  entity="AccountTransfer", entity_id=data.id,
                  summary=f"Chuyển {data.amount:,} từ '{src.name}' sang '{dst.name}'")
            await db.commit()
        except IntegrityError as exc:
            await db.rollback()
            if not is_unique_violation(exc):
                raise
            found = await AccountService._find_transfer(db, store_id, data)
            if not found:
                raise AppError("STATE_CONFLICT", "Dữ liệu vừa được thay đổi bởi thao tác khác, vui lòng thử lại.", 409)
            return _transfer_response(data.id, *found), False
        return _transfer_response(data.id, out, inn), True

    @staticmethod
    async def transactions(db: AsyncSession, user: User, account_id: uuid.UUID,
                           date_from: Optional[date], date_to: Optional[date],
                           txn_type: Optional[str], limit: int, cursor: Optional[str]) -> dict:
        acc = await AccountService._get(db, user, account_id)
        limit = clamp_limit(limit)
        offset = decode_cursor(cursor)
        filters = [AccountTransaction.account_id == acc.id]
        if date_from:
            filters.append(AccountTransaction.occurred_at >= vn_day_start_utc(date_from))
        if date_to:
            filters.append(AccountTransaction.occurred_at < vn_next_day_start_utc(date_to))
        if txn_type:
            filters.append(AccountTransaction.txn_type == txn_type)
        total = await db.scalar(select(func.count(AccountTransaction.id)).where(*filters)) or 0
        rows = (await db.execute(
            select(AccountTransaction).where(*filters)
            .order_by(AccountTransaction.occurred_at.desc(), AccountTransaction.id.desc())
            .limit(limit + 1).offset(offset))).scalars().all()
        page = build_page(list(rows), limit, offset, total)
        page["items"] = [TransactionResponse.model_validate(r) for r in page["items"]]
        return page

    @staticmethod
    async def summary(db: AsyncSession, user: User) -> AccountSummaryResponse:
        accounts = await AccountService.list(db, user, None, None)
        totals = {AccountType.CASH.value: 0, AccountType.BANK.value: 0, AccountType.E_WALLET.value: 0}
        active = 0
        for a in accounts:
            if a.status == AccountStatus.ACTIVE.value:
                active += 1
                totals[a.account_type] = totals.get(a.account_type, 0) + a.current_balance
        return AccountSummaryResponse(
            total_balance=sum(totals.values()), cash_balance=totals[AccountType.CASH.value],
            bank_balance=totals[AccountType.BANK.value],
            e_wallet_balance=totals[AccountType.E_WALLET.value], total_accounts=active,
            accounts=[AccountResponse.model_validate(a) for a in accounts])
