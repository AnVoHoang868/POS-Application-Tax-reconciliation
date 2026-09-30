from __future__ import annotations

from typing import List, Optional
from fastapi import HTTPException, status
from sqlalchemy import select, update
from sqlalchemy.ext.asyncio import AsyncSession

from app.db.models.account import Account
from app.db.models.audit import AuditLog
from app.db.models.user import User
from app.db.enum import AccountType, AccountStatus
from app.modules.accounts.schemas import (
    AccountCreateRequest,
    AccountUpdateRequest,
    AccountAdjustBalanceRequest,
    AccountSummaryResponse,
    AccountResponse,
)


class AccountService:
    @staticmethod
    async def create_account(
        db: AsyncSession,
        current_user: User,
        payload: AccountCreateRequest,
    ) -> Account:
        """
        Khai báo tài khoản sổ quỹ mới (Két tiền mặt, Ngân hàng, Ví điện tử).
        Đảm bảo cô lập đa chi nhánh/hộ kinh doanh (Multi-Tenancy) theo store_id.
        """
        # Kiểm tra trùng tên tài khoản trong cùng cửa hàng
        existing = await db.scalar(
            select(Account).where(
                Account.store_id == current_user.store_id,
                Account.name == payload.name,
            )
        )
        if existing:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail=f"Tài khoản với tên '{payload.name}' đã tồn tại trong cửa hàng.",
            )

        # Nếu đặt làm tài khoản mặc định, hủy cờ mặc định của các tài khoản cùng loại
        if payload.is_default:
            await db.execute(
                update(Account)
                .where(
                    Account.store_id == current_user.store_id,
                    Account.account_type == payload.account_type.value,
                )
                .values(is_default=False)
            )

        # Khởi tạo bản ghi Account
        account = Account(
            store_id=current_user.store_id,
            name=payload.name,
            account_type=payload.account_type.value,
            account_number=payload.account_number,
            bank_name=payload.bank_name,
            branch=payload.branch,
            account_holder_name=payload.account_holder_name,
            initial_balance=payload.initial_balance,
            current_balance=payload.initial_balance,
            currency=payload.currency,
            is_default=payload.is_default,
            status=AccountStatus.ACTIVE.value,
            description=payload.description,
        )
        db.add(account)
        await db.flush()

        # Ghi nhận lịch sử thao tác (Audit Log / Operation History)
        audit = AuditLog(
            store_id=current_user.store_id,
            user_id=current_user.id,
            function_module="ACCOUNT",
            action_type="CREATE",
            target_entity="Account",
            target_id=str(account.id),
            changes_summary=(
                f"Khai báo tài khoản '{account.name}' loại {account.account_type} "
                f"với số dư ban đầu {account.initial_balance:,} {account.currency}"
            ),
        )
        db.add(audit)
        await db.commit()
        await db.refresh(account)
        return account

    @staticmethod
    async def list_accounts(
        db: AsyncSession,
        current_user: User,
        account_type: Optional[str] = None,
        status_filter: Optional[str] = None,
    ) -> List[Account]:
        """
        Lấy danh sách tài khoản sổ quỹ thuộc cửa hàng hiện tại.
        Hỗ trợ lọc theo loại tài khoản (CASH, BANK, E_WALLET) và trạng thái.
        """
        stmt = select(Account).where(Account.store_id == current_user.store_id)

        if account_type:
            stmt = stmt.where(Account.account_type == account_type.upper())
        if status_filter:
            stmt = stmt.where(Account.status == status_filter.upper())

        stmt = stmt.order_by(Account.is_default.desc(), Account.id.asc())
        res = await db.execute(stmt)
        return list(res.scalars().all())

    @staticmethod
    async def get_account_by_id(
        db: AsyncSession,
        current_user: User,
        account_id: int,
    ) -> Account:
        """
        Xem chi tiết tài khoản sổ quỹ.
        Kiểm tra quyền sở hữu đa người dùng (Multi-tenant isolation).
        """
        stmt = select(Account).where(
            Account.id == account_id,
            Account.store_id == current_user.store_id,
        )
        account = await db.scalar(stmt)
        if not account:
            raise HTTPException(
                status_code=status.HTTP_404_NOT_FOUND,
                detail=f"Không tìm thấy tài khoản sổ quỹ với ID {account_id}.",
            )
        return account

    @staticmethod
    async def update_account(
        db: AsyncSession,
        current_user: User,
        account_id: int,
        payload: AccountUpdateRequest,
    ) -> Account:
        """
        Cập nhật thông tin tài khoản sổ quỹ (Tên, STK, Ngân hàng, Chủ TK, Ghi chú).
        """
        account = await AccountService.get_account_by_id(db, current_user, account_id)

        # Kiểm tra trùng lặp tên nếu đổi tên
        if payload.name is not None and payload.name != account.name:
            dup = await db.scalar(
                select(Account).where(
                    Account.store_id == current_user.store_id,
                    Account.name == payload.name,
                    Account.id != account_id,
                )
            )
            if dup:
                raise HTTPException(
                    status_code=status.HTTP_400_BAD_REQUEST,
                    detail=f"Tài khoản với tên '{payload.name}' đã tồn tại trong cửa hàng.",
                )
            account.name = payload.name

        if payload.is_default is not None:
            if payload.is_default:
                # Bỏ mặc định các tài khoản cùng loại
                await db.execute(
                    update(Account)
                    .where(
                        Account.store_id == current_user.store_id,
                        Account.account_type == account.account_type,
                        Account.id != account_id,
                    )
                    .values(is_default=False)
                )
            account.is_default = payload.is_default

        if payload.account_number is not None:
            account.account_number = payload.account_number
        if payload.bank_name is not None:
            account.bank_name = payload.bank_name
        if payload.branch is not None:
            account.branch = payload.branch
        if payload.account_holder_name is not None:
            account.account_holder_name = payload.account_holder_name
        if payload.status is not None:
            account.status = payload.status.value
        if payload.description is not None:
            account.description = payload.description

        audit = AuditLog(
            store_id=current_user.store_id,
            user_id=current_user.id,
            function_module="ACCOUNT",
            action_type="UPDATE",
            target_entity="Account",
            target_id=str(account.id),
            changes_summary=f"Cập nhật thông tin tài khoản sổ quỹ ID {account.id} ('{account.name}')",
        )
        db.add(audit)
        await db.commit()
        await db.refresh(account)
        return account

    @staticmethod
    async def adjust_balance(
        db: AsyncSession,
        current_user: User,
        account_id: int,
        payload: AccountAdjustBalanceRequest,
    ) -> Account:
        """
        Điều chỉnh số dư sổ quỹ (dùng khi kiểm đếm két tiền hoặc phát hiện sai lệch).
        Lưu vết toàn bộ chênh lệch vào AuditLog.
        """
        account = await AccountService.get_account_by_id(db, current_user, account_id)
        old_balance = account.current_balance
        new_balance = payload.adjusted_balance
        diff = new_balance - old_balance

        account.current_balance = new_balance

        audit = AuditLog(
            store_id=current_user.store_id,
            user_id=current_user.id,
            function_module="ACCOUNT",
            action_type="UPDATE",
            target_entity="Account",
            target_id=str(account.id),
            changes_summary=(
                f"Điều chỉnh số dư tài khoản '{account.name}' từ {old_balance:,} "
                f"thành {new_balance:,} {account.currency} (Chênh lệch: {diff:+,}). "
                f"Lý do: {payload.reason}"
            ),
        )
        db.add(audit)
        await db.commit()
        await db.refresh(account)
        return account

    @staticmethod
    async def close_account(
        db: AsyncSession,
        current_user: User,
        account_id: int,
    ) -> Account:
        """
        Đóng / khóa tài khoản sổ quỹ.
        Không xóa cứng (hard delete) nhằm đảm bảo toàn vẹn dữ liệu cho các báo cáo sổ quỹ S1-HKD.
        """
        account = await AccountService.get_account_by_id(db, current_user, account_id)
        if account.status == AccountStatus.CLOSED.value:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="Tài khoản này đã ở trạng thái đóng (CLOSED).",
            )

        account.status = AccountStatus.CLOSED.value
        account.is_default = False

        audit = AuditLog(
            store_id=current_user.store_id,
            user_id=current_user.id,
            function_module="ACCOUNT",
            action_type="DELETE",
            target_entity="Account",
            target_id=str(account.id),
            changes_summary=f"Đóng tài khoản sổ quỹ ID {account.id} ('{account.name}')",
        )
        db.add(audit)
        await db.commit()
        await db.refresh(account)
        return account

    @staticmethod
    async def get_summary(
        db: AsyncSession,
        current_user: User,
    ) -> AccountSummaryResponse:
        """
        Tổng hợp tình hình số dư các nguồn tiền (Két tiền mặt, Ngân hàng, Ví điện tử) của cửa hàng.
        """
        accounts = await AccountService.list_accounts(db, current_user)

        total_balance = 0
        cash_balance = 0
        bank_balance = 0
        e_wallet_balance = 0
        active_count = 0

        account_responses = []
        for acc in accounts:
            if acc.status == AccountStatus.ACTIVE.value:
                active_count += 1
                total_balance += acc.current_balance
                if acc.account_type == AccountType.CASH.value:
                    cash_balance += acc.current_balance
                elif acc.account_type == AccountType.BANK.value:
                    bank_balance += acc.current_balance
                elif acc.account_type == AccountType.E_WALLET.value:
                    e_wallet_balance += acc.current_balance

            account_responses.append(AccountResponse.model_validate(acc))

        return AccountSummaryResponse(
            total_balance=total_balance,
            cash_balance=cash_balance,
            bank_balance=bank_balance,
            e_wallet_balance=e_wallet_balance,
            total_accounts=active_count,
            accounts=account_responses,
        )
