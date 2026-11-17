"""Phiếu chi / phiếu thu khác (ADR-M9-0001 E5-E8, mục 7).

Quy tắc đáng chú ý:
- Mọi thay đổi số dư đi qua `ledger.post_transaction`; khóa tài khoản trước khi đọc số dư (bẫy M8-BUG-01).
- Thứ tự khóa lập phiếu: Account -> ExpenseCategory (SHARE) -> bộ đếm mã. Hủy phiếu: Expense -> Account.
- Không bao giờ trả số dư trong phiếu hay trong lỗi (D-10); thiếu số dư chỉ có `details.required`.
- Chống lặp: `request_hash` trên payload chuẩn hóa; id trùng khác nội dung -> 409 DUPLICATE_REQUEST.
"""
from __future__ import annotations

import hashlib
import json
import uuid
from dataclasses import dataclass
from datetime import date, datetime, timedelta, timezone
from typing import Awaitable, Callable, Optional

from sqlalchemy import func, select, tuple_
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.orm import joinedload

from app.core.errors import AppError, is_unique_violation, not_found
from app.core.limits import MAX_MONEY_VND
from app.core.pagination import decode_time_id_cursor, encode_keyset
from app.db.enum import (
    AccountStatus, AccountTxnType, DocumentType, ExpenseCategoryStatus, ExpenseStatus, ExpenseType,
    PitExpenseGroup,
)
from app.db.models.account import Account
from app.db.models.account_transaction import AccountTransaction
from app.db.models.expense import Expense, ExpenseCategory
from app.db.models.user import User
from app.dependencies.auth import permissions_of
from app.modules.accounts.service import AccountService
from app.modules.expenses.common import (
    begin_snapshot, day_after_start_utc, iso_utc, iso_utc_z, validation_error, vn_date, vn_day_start_utc,
)
from app.modules.expenses.schemas import (
    AccountRef, CategoryRef, ExpenseCreateRequest, ExpenseDetail, ExpenseItem, ExpensePage, ExpenseSummary,
    LedgerEntryOut, UserRef,
)
from app.modules.expenses.tax_document import ensure_allowed_for_type, hash_fields, is_default_document
from app.services.audit import audit
from app.services.tax_period_lock import ensure_quarter_open
from app.services.ledger import (
    ensure_balance_sufficient, lock_account, next_document_code, post_transaction, utcnow,
)

EXPENSE_REF = "EXPENSE"
EXPENSE_VOID_REF = "EXPENSE_VOID"
BACKDATE_DAYS = 30  # P-2: lùi tối đa 30 ngày LỊCH giờ VN


# ---------------------------------------------------------------------------------------------
# Chuẩn hóa, băm, miền thời gian
# ---------------------------------------------------------------------------------------------
@dataclass
class ExpenseSpec:
    """Nội dung một phiếu đã chuẩn hóa. M10 (xử lý sai lệch) dùng qua `ExpenseService.post_expense`."""
    id: uuid.UUID
    category_id: uuid.UUID
    account_id: uuid.UUID
    amount: int
    expense_time: datetime  # UTC, đã điền giá trị mặc định
    recipient_name: Optional[str]
    description: Optional[str]
    request_hash: str
    device_id: Optional[str] = None
    document_type: DocumentType = DocumentType.NONE
    document_ref: Optional[str] = None
    pit_expense_group: PitExpenseGroup = PitExpenseGroup.NONE


def compute_request_hash(payload: ExpenseCreateRequest) -> str:
    """SHA-256 của payload chuẩn hóa (D-05). Không gồm `id`, không gồm giá trị máy chủ điền.
    Ba trường chứng từ M11 chỉ vào hash khi khác mặc định (request cũ giữ nguyên hash)."""
    canonical = json.dumps({
        "category_id": str(payload.category_id), "account_id": str(payload.account_id), "amount": payload.amount,
        "expense_time": iso_utc(payload.expense_time) if payload.expense_time is not None else None,
        "recipient_name": payload.recipient_name, "description": payload.description,
        **hash_fields(payload.document_type, payload.document_ref, payload.pit_expense_group),
    }, sort_keys=True, separators=(",", ":"), ensure_ascii=False)
    return hashlib.sha256(canonical.encode("utf-8")).hexdigest()


def expense_time_bounds(received_at: datetime) -> tuple[datetime, datetime]:
    """(earliest, latest): 00:00 VN của (ngày VN hôm nay - 30) đến thời điểm máy chủ nhận request."""
    earliest = vn_day_start_utc(vn_date(received_at) - timedelta(days=BACKDATE_DAYS))
    return earliest, received_at


class _Replay(Exception):
    """Phiếu cùng id và cùng nội dung đã có (gửi lại)."""


# ---------------------------------------------------------------------------------------------
# Ánh xạ
# ---------------------------------------------------------------------------------------------
def _user_ref(u: User) -> UserRef:
    return UserRef(id=u.id, full_name=u.full_name)


def to_item(e: Expense) -> ExpenseItem:
    return ExpenseItem(
        id=e.id, expense_code=e.expense_code, type=e.category.type, status=e.status,
        category=CategoryRef(id=e.category.id, name=e.category.name, is_tax_deductible=e.category.is_tax_deductible),
        account=AccountRef(id=e.account.id, name=e.account.name, account_type=e.account.account_type),
        is_tax_deductible=e.is_tax_deductible, amount=e.amount, expense_time=e.expense_time,
        recipient_name=e.recipient_name, created_by=_user_ref(e.creator), created_at=e.created_at,
        voided_at=e.voided_at, voided_by=_user_ref(e.voider) if e.voider is not None else None,
        void_reason=e.void_reason, document_type=e.document_type, document_ref=e.document_ref,
        pit_expense_group=e.pit_expense_group)


def to_detail(e: Expense, entries: list[AccountTransaction]) -> ExpenseDetail:
    return ExpenseDetail(
        **to_item(e).model_dump(), description=e.description,
        ledger_entries=[LedgerEntryOut(id=t.id, txn_type=t.txn_type, signed_amount=t.signed_amount,
                                       ref_type=t.ref_type, occurred_at=t.occurred_at) for t in entries])


_LOAD = (joinedload(Expense.category), joinedload(Expense.account), joinedload(Expense.creator),
         joinedload(Expense.voider))


class ExpenseService:
    # ------------------------------------------------------------------ đọc
    @staticmethod
    async def _load(db: AsyncSession, store_id: uuid.UUID, expense_id: uuid.UUID) -> Optional[Expense]:
        return (await db.execute(
            select(Expense).options(*_LOAD).where(Expense.id == expense_id, Expense.store_id == store_id)
            .execution_options(populate_existing=True))).unique().scalar_one_or_none()

    @staticmethod
    async def _detail(db: AsyncSession, store_id: uuid.UUID, expense_id: uuid.UUID) -> ExpenseDetail:
        exp = await ExpenseService._load(db, store_id, expense_id)
        if exp is None:
            raise not_found("Không tìm thấy phiếu.")
        entries = list((await db.execute(
            select(AccountTransaction).where(
                AccountTransaction.store_id == store_id, AccountTransaction.ref_id == expense_id,
                AccountTransaction.ref_type.in_([EXPENSE_REF, EXPENSE_VOID_REF]))
            .order_by(AccountTransaction.occurred_at, AccountTransaction.id))).scalars())
        return to_detail(exp, entries)

    @staticmethod
    async def get(db: AsyncSession, user: User, expense_id: uuid.UUID) -> ExpenseDetail:
        return await ExpenseService._detail(db, user.store_id, expense_id)

    @staticmethod
    async def list(db: AsyncSession, user: User, *, date_from: Optional[date], date_to: Optional[date],
                   category_id: Optional[uuid.UUID], account_id: Optional[uuid.UUID],
                   type_: Optional[ExpenseType], status: Optional[ExpenseStatus],
                   limit: int, cursor: Optional[str]) -> ExpensePage:
        store_id = user.store_id
        if date_from is not None and date_to is not None and date_from > date_to:
            raise validation_error("from", "from must be <= to")
        after = decode_time_id_cursor(cursor)
        if category_id is not None and (await db.scalar(select(ExpenseCategory.id).where(
                ExpenseCategory.id == category_id, ExpenseCategory.store_id == store_id))) is None:
            raise not_found("Không tìm thấy danh mục.")  # D-07: cửa hàng khác = không tồn tại
        if account_id is not None and not await AccountService.exists_in_store(db, store_id, account_id):
            raise not_found("Không tìm thấy tài khoản.")

        conds = [Expense.store_id == store_id]
        if date_from is not None:
            conds.append(Expense.expense_time >= vn_day_start_utc(date_from))
        if date_to is not None:
            conds.append(Expense.expense_time < day_after_start_utc(date_to))
        if category_id is not None:
            conds.append(Expense.category_id == category_id)
        if account_id is not None:
            conds.append(Expense.account_id == account_id)
        if type_ is not None:
            conds.append(ExpenseCategory.type == type_.value)
        if status is not None:
            conds.append(Expense.status == status.value)

        await begin_snapshot(db)  # trang, total và summary cùng một ảnh chụp
        total = await db.scalar(select(func.count()).select_from(Expense)
                                .join(ExpenseCategory, ExpenseCategory.id == Expense.category_id).where(*conds)) or 0
        amount = Expense.amount
        srow = (await db.execute(
            select(
                func.coalesce(func.sum(amount).filter(ExpenseCategory.type == ExpenseType.EXPENSE.value), 0),
                func.coalesce(func.sum(amount).filter(ExpenseCategory.type == ExpenseType.OTHER_INCOME.value), 0),
                func.count(),
            ).select_from(Expense).join(ExpenseCategory, ExpenseCategory.id == Expense.category_id)
            .where(*conds, Expense.status == ExpenseStatus.ACTIVE.value))).one()
        q = (select(Expense).options(*_LOAD).join(ExpenseCategory, ExpenseCategory.id == Expense.category_id)
             .where(*conds))
        if after is not None:
            q = q.where(tuple_(Expense.expense_time, Expense.id) < tuple_(*after))
        rows = list((await db.execute(
            q.order_by(Expense.expense_time.desc(), Expense.id.desc()).limit(limit + 1))).unique().scalars())
        next_cursor = None
        if len(rows) > limit:
            rows = rows[:limit]
            next_cursor = encode_keyset({"t": iso_utc(rows[-1].expense_time), "i": str(rows[-1].id)})
        return ExpensePage(
            items=[to_item(e) for e in rows],
            summary=ExpenseSummary(total_expense=int(srow[0]), total_other_income=int(srow[1]), count=int(srow[2])),
            next_cursor=next_cursor, total=int(total))

    # ------------------------------------------------------------------ lập phiếu
    @staticmethod
    async def _find_replay(db: AsyncSession, store_id: uuid.UUID, expense_id: uuid.UUID,
                           request_hash: str) -> bool:
        row = (await db.execute(
            select(Expense.store_id, Expense.request_hash).where(Expense.id == expense_id)
            .execution_options(populate_existing=True))).first()
        if row is None:
            return False
        if row.store_id != store_id or row.request_hash != request_hash:
            raise AppError("DUPLICATE_REQUEST", "Mã phiếu này đã được dùng với nội dung khác.", 409,
                           {"id": str(expense_id)})
        return True

    @staticmethod
    async def create(db: AsyncSession, user: User, payload: ExpenseCreateRequest, *, received_at: datetime,
                     device_id: Optional[str] = None) -> tuple[ExpenseDetail, bool]:
        """Trả (phiếu, created). created = False khi là gửi lại cùng id và cùng nội dung."""
        store_id = user.store_id
        if not is_default_document(payload.document_type, payload.document_ref, payload.pit_expense_group) \
                and "tax.manage" not in permissions_of(user):   # trước replay: gửi lại luôn cho cùng kết quả
            raise AppError("PERMISSION_DENIED", "Bạn không có quyền nhập chứng từ thuế", 403,
                           {"required": ["tax.manage"]})
        if payload.amount < 1 or payload.amount > MAX_MONEY_VND:
            raise AppError("EXPENSE_AMOUNT_INVALID", "Số tiền không hợp lệ", 400,
                           {"min_amount": 1, "max_amount": MAX_MONEY_VND})
        request_hash = compute_request_hash(payload)
        if await ExpenseService._find_replay(db, store_id, payload.id, request_hash):
            return await ExpenseService._detail(db, store_id, payload.id), False

        expense_time = payload.expense_time.astimezone(timezone.utc) if payload.expense_time else received_at
        earliest, latest = expense_time_bounds(received_at)
        if not (earliest <= expense_time <= latest):
            raise AppError("EXPENSE_TIME_OUT_OF_RANGE", "Thời điểm lập phiếu ngoài khoảng cho phép", 422,
                           {"earliest": iso_utc_z(earliest),
                            "latest": iso_utc_z(latest)})
        category_type = await db.scalar(select(ExpenseCategory.type).where(
            ExpenseCategory.id == payload.category_id, ExpenseCategory.store_id == store_id))
        await ensure_tax_period_open(db, store_id, category_type, expense_time)  # before any M9 row lock

        spec = ExpenseSpec(
            id=payload.id, category_id=payload.category_id, account_id=payload.account_id, amount=payload.amount,
            expense_time=expense_time, recipient_name=payload.recipient_name, description=payload.description,
            request_hash=request_hash, device_id=device_id, document_type=payload.document_type,
            document_ref=payload.document_ref, pit_expense_group=payload.pit_expense_group)

        async def after_lock() -> None:
            if await ExpenseService._find_replay(db, store_id, spec.id, spec.request_hash):
                raise _Replay()

        try:
            await ExpenseService.post_expense(db, user, spec, commit=True, after_lock=after_lock)
        except _Replay:
            await db.rollback()
            return await ExpenseService._detail(db, store_id, payload.id), False
        except IntegrityError as exc:
            await db.rollback()
            if not is_unique_violation(exc):
                raise
            if not await ExpenseService._find_replay(db, store_id, payload.id, request_hash):
                raise AppError("STATE_CONFLICT",
                               "Dữ liệu vừa được thay đổi bởi thao tác khác, vui lòng thử lại.", 409)
            return await ExpenseService._detail(db, store_id, payload.id), False
        return await ExpenseService._detail(db, store_id, payload.id), True

    @staticmethod
    async def post_expense(db: AsyncSession, actor: User, spec: ExpenseSpec, *, commit: bool = False,
                           after_lock: Optional[Callable[[], Awaitable[None]]] = None) -> Expense:
        """
        Ghi phiếu theo thứ tự khóa ADR 7.1 (dịch vụ công khai cho M10). Chưa commit khi commit=False;
        người gọi tự khóa dòng của mình TRƯỚC khi gọi hàm này.
        """
        store_id = actor.store_id
        acc = await lock_account(db, store_id, spec.account_id)  # 1. khóa tài khoản, populate_existing
        cat = (await db.execute(                                  # 2. danh mục FOR SHARE
            select(ExpenseCategory).where(ExpenseCategory.id == spec.category_id,
                                          ExpenseCategory.store_id == store_id)
            .with_for_update(read=True).execution_options(populate_existing=True))).scalar_one_or_none()
        if cat is None:
            raise not_found("Không tìm thấy danh mục.")
        if after_lock is not None:                                # 3. tra lại id khi đang giữ khóa
            await after_lock()
        ensure_allowed_for_type(cat.type, spec.document_type, spec.pit_expense_group)  # M11: thu khác không có chứng từ
        if cat.status != ExpenseCategoryStatus.ACTIVE.value:      # 4
            raise AppError("EXPENSE_CATEGORY_INACTIVE", "Danh mục đã ngừng sử dụng", 422,
                           {"category_id": str(cat.id)})
        if acc.status != AccountStatus.ACTIVE.value:              # 5
            raise AppError("ACCOUNT_CLOSED", "Tài khoản không hoạt động", 422, {"status": acc.status})
        posted_at = utcnow()                                      # 6. lấy giờ SAU khi khóa
        is_expense = cat.type == ExpenseType.EXPENSE.value
        signed = -spec.amount if is_expense else spec.amount
        # 7. kiểm số dư: details chỉ có `required` (post_transaction cũng kiểm; kiểm sớm để không tiêu mã)
        ensure_balance_sufficient(acc, signed)
        code = await next_document_code(db, store_id, cat.type, "PC" if is_expense else "PT")  # 8
        exp = Expense(                                            # 9. chụp cờ thuế từ dòng đang FOR SHARE (D-14)
            id=spec.id, store_id=store_id, expense_code=code, category_id=cat.id, account_id=acc.id,
            created_by=actor.id, amount=spec.amount, expense_time=spec.expense_time,
            is_tax_deductible=cat.is_tax_deductible, recipient_name=spec.recipient_name,
            description=spec.description, status=ExpenseStatus.ACTIVE.value, request_hash=spec.request_hash,
            document_type=spec.document_type, document_ref=spec.document_ref,
            pit_expense_group=spec.pit_expense_group)
        db.add(exp)
        await db.flush()
        await post_transaction(                                   # 10. chỉ post_transaction ghi số dư
            db, acc, txn_type=(AccountTxnType.EXPENSE_OUT if is_expense else AccountTxnType.INCOME_IN).value,
            signed_amount=signed, ref_type=EXPENSE_REF, ref_id=exp.id, occurred_at=posted_at,
            note=f"{'Phiếu chi' if is_expense else 'Phiếu thu'} {code}", created_by=actor.id)
        audit(db, store_id=store_id, user_id=actor.id, module="EXPENSE", action="CREATE",  # 11
              entity="Expense", entity_id=exp.id,
              summary=f"Lập {'phiếu chi' if is_expense else 'phiếu thu'} {code} {spec.amount:,} VNĐ",
              after={"expense_code": code, "type": cat.type, "amount": spec.amount, "account_id": str(acc.id),
                     "category_id": str(cat.id), "is_tax_deductible": cat.is_tax_deductible,
                     "document_type": spec.document_type, "document_ref": spec.document_ref,
                     "pit_expense_group": spec.pit_expense_group},
              device_id=spec.device_id)
        if commit:
            await db.commit()
        return exp

    # ------------------------------------------------------------------ hủy phiếu
    @staticmethod
    async def void(db: AsyncSession, user: User, expense_id: uuid.UUID, reason: str,
                   device_id: Optional[str] = None) -> ExpenseDetail:
        store_id = user.store_id
        head = (await db.execute(                                 # 0. M11: the closed-quarter guard locks tax_profiles first
            select(Expense.expense_time, ExpenseCategory.type, Expense.status)
            .join(ExpenseCategory, ExpenseCategory.id == Expense.category_id)
            .where(Expense.id == expense_id, Expense.store_id == store_id))).first()
        if head is not None and head.status == ExpenseStatus.ACTIVE.value:
            await ensure_tax_period_open(db, store_id, head.type, head.expense_time)
        exp = (await db.execute(                                  # 1. khóa dòng phiếu
            select(Expense).where(Expense.id == expense_id, Expense.store_id == store_id)
            .with_for_update().execution_options(populate_existing=True))).scalar_one_or_none()
        if exp is None:
            raise not_found("Không tìm thấy phiếu.")
        if exp.status == ExpenseStatus.VOIDED.value:              # 2
            raise AppError("EXPENSE_ALREADY_VOIDED", "Phiếu đã được hủy", 409, {
                "status": ExpenseStatus.VOIDED.value, "voided_at": iso_utc_z(exp.voided_at),
                "voided_by": str(exp.voided_by)})
        orig = list((await db.execute(                            # 3. đúng một dòng gốc
            select(AccountTransaction).where(
                AccountTransaction.store_id == store_id, AccountTransaction.ref_type == EXPENSE_REF,
                AccountTransaction.ref_id == expense_id))).scalars())
        if len(orig) != 1:
            raise AppError("STATE_CONFLICT", "Không tìm thấy đúng một dòng sổ cái gốc của phiếu", 409)
        acc = await lock_account(db, store_id, exp.account_id)    # 4
        if acc.status == AccountStatus.CLOSED.value:              # 5 (P-8: INACTIVE vẫn hủy được)
            raise AppError("ACCOUNT_CLOSED", "Tài khoản đã đóng", 422, {"status": acc.status})
        posted_at = utcnow()                                      # 6
        original = orig[0]
        await post_transaction(                                   # 7. dòng âm tự áp BR-CASH-01 (details.required)
            db, acc, txn_type=original.txn_type, signed_amount=-original.signed_amount,
            ref_type=EXPENSE_VOID_REF, ref_id=exp.id, occurred_at=posted_at,
            note=f"Hủy {'phiếu chi' if original.signed_amount < 0 else 'phiếu thu'} {exp.expense_code}",
            created_by=user.id)
        exp.status = ExpenseStatus.VOIDED.value                   # 8
        exp.voided_at = posted_at
        exp.voided_by = user.id
        exp.void_reason = reason
        audit(db, store_id=store_id, user_id=user.id, module="EXPENSE", action="VOID",  # 9
              entity="Expense", entity_id=exp.id, summary=reason,
              before={"status": ExpenseStatus.ACTIVE.value},
              after={"status": ExpenseStatus.VOIDED.value, "voided_by": str(user.id),
                     "voided_at": iso_utc(posted_at)},
              device_id=device_id)
        await db.commit()
        return await ExpenseService._detail(db, store_id, expense_id)


# ---------------------------------------------------------------------------------------------
# M11 period lock (ADR-M11-0001 8): a quarter with a FINALIZED/SUBMITTED declaration takes no new or voided expense.
# ---------------------------------------------------------------------------------------------
async def ensure_tax_period_open(db: AsyncSession, store_id: uuid.UUID, category_type: Optional[str],
                                 expense_time: datetime) -> None:
    """409 TAX_PERIOD_FINALIZED when an EXPENSE (not an other-income slip) falls in a closed tax quarter.

    Lock order is `tax_profiles` FOR SHARE first (taken inside the guard), then the M9 rows, so finalize (which locks
    the profile FOR UPDATE) cannot close the quarter between this check and the write. The guard lives in the neutral
    `app.services.tax_period_lock`, so the expenses module never imports the tax module.
    """
    if category_type != ExpenseType.EXPENSE.value:
        return
    await ensure_quarter_open(db, store_id, expense_time)
