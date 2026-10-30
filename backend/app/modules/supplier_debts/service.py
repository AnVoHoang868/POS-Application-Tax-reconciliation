from __future__ import annotations

import uuid
from datetime import date, timedelta
from typing import Optional

from fastapi import status
from sqlalchemy import and_, case, func, or_, select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.orm import joinedload, selectinload

from app.core.errors import AppError, is_unique_violation, not_found
from app.db.enum import AccountStatus, AccountTxnType, AccountType, SupplierDebtStatus
from app.db.models.account import Account
from app.db.models.debt import SupplierDebt, SupplierDebtPayment
from app.db.models.inventory import ImportReceipt, Supplier
from app.db.models.user import User
from app.modules.import_receipts.schemas import SupplierBrief
from app.modules.supplier_debts.schemas import (
    DebtPaymentAccountResponse,
    DebtReceiptBrief,
    PaymentAccountBrief,
    SupplierDebtDetailResponse,
    SupplierDebtPaymentCreate,
    SupplierDebtPaymentResponse,
    SupplierDebtPaymentResult,
    SupplierDebtResponse,
    SupplierDebtSummaryResponse,
    TopSupplierDebt,
)
from app.services.audit import audit
from app.services.ledger import VN_TZ, lock_account, post_transaction, utcnow

REF_TYPE = "SUPPLIER_DEBT_PAYMENT"
OPEN_STATUSES = (SupplierDebtStatus.UNPAID.value, SupplierDebtStatus.PARTIAL.value)
PAYMENT_TIME_CLOCK_SKEW = timedelta(minutes=5)
TOP_SUPPLIERS_LIMIT = 5


def today_vn() -> date:
    return utcnow().astimezone(VN_TZ).date()


def _overdue(today: date):
    """M7-R3: đã qua hạn trả (hạn là hôm nay thì chưa quá hạn) và còn nợ; tính lúc truy vấn."""
    return and_(
        SupplierDebt.status.in_(OPEN_STATUSES),
        SupplierDebt.remain_amount > 0,
        SupplierDebt.due_date < today,
    )


def _not_overdue(today: date):
    """Phủ định của _overdue viết tường minh: NOT(... AND due_date < today) là NULL khi chưa đặt hạn trả."""
    return or_(
        SupplierDebt.status.not_in(OPEN_STATUSES),
        SupplierDebt.remain_amount == 0,
        SupplierDebt.due_date.is_(None),
        SupplierDebt.due_date >= today,
    )


def _payment_method(account: Account) -> str:
    """outflow_method chỉ có CASH và BANK_TRANSFER: ngân hàng và ví điện tử đều là chuyển khoản."""
    return "CASH" if account.account_type == AccountType.CASH.value else "BANK_TRANSFER"


class SupplierDebtService:
    # ==========================================
    # CHỐNG GỬI TRÙNG
    # ==========================================
    @staticmethod
    async def _find_replay(
        db: AsyncSession, store_id: uuid.UUID, debt_id: uuid.UUID, payload: SupplierDebtPaymentCreate
    ) -> Optional[uuid.UUID]:
        """
        Đợt trả đã ghi với cùng id: cùng nội dung → trả lại id đó; khác nội dung → 409 (SYSTEM_SPEC 4.7).
        Không gửi payment_time thì không so trường này (lần đầu máy chủ đã tự điền).
        """
        prev = (
            await db.execute(
                select(
                    SupplierDebtPayment.store_id,
                    SupplierDebtPayment.debt_id,
                    SupplierDebtPayment.account_id,
                    SupplierDebtPayment.paid_amount,
                    SupplierDebtPayment.payment_time,
                    SupplierDebtPayment.note,
                ).where(SupplierDebtPayment.id == payload.id)
            )
        ).first()
        if prev is None:
            return None
        same = (
            prev.store_id == store_id
            and prev.debt_id == debt_id
            and prev.account_id == payload.account_id
            and prev.paid_amount == payload.amount
            and prev.note == payload.note
            and (payload.payment_time is None or prev.payment_time == payload.payment_time)
        )
        if not same:
            raise AppError(
                "DUPLICATE_REQUEST",
                "Mã chứng từ này đã được dùng với nội dung khác.",
                status.HTTP_409_CONFLICT,
                {"id": str(payload.id)},
            )
        return payload.id

    # ==========================================
    # TRẢ NỢ
    # ==========================================
    @staticmethod
    async def pay(
        db: AsyncSession,
        current_user: User,
        debt_id: uuid.UUID,
        payload: SupplierDebtPaymentCreate,
    ) -> tuple[SupplierDebtPaymentResult, bool]:
        """
        Ghi một đợt trả nợ trong một giao dịch nguyên tử (BR-PUR-03, M7-R1, M7-R2).
        Trả về (kết quả, created): created = False khi là request gửi lại cùng nội dung.
        """
        # Giữ giá trị thuần: sau rollback mọi đối tượng ORM (kể cả current_user) bị expire
        store_id = current_user.store_id
        user_id = current_user.id

        origin = (
            await db.execute(
                select(SupplierDebt.supplier_id, ImportReceipt.receipt_code, ImportReceipt.import_time)
                .join(ImportReceipt, ImportReceipt.id == SupplierDebt.import_receipt_id)
                .where(SupplierDebt.id == debt_id, SupplierDebt.store_id == store_id)
            )
        ).first()
        if origin is None:
            raise not_found("Không tìm thấy khoản nợ.")

        replay_id = await SupplierDebtService._find_replay(db, store_id, debt_id, payload)
        if replay_id is None:
            try:
                created = await SupplierDebtService._pay(db, store_id, user_id, debt_id, origin, payload)
                if created:
                    return await SupplierDebtService._payment_result(db, store_id, payload.id), True
                replay_id = payload.id
            except IntegrityError as exc:
                await db.rollback()
                if not is_unique_violation(exc):
                    raise
                # Cùng id gửi đồng thời cho một khoản nợ khác (không chung khóa NCC): đọc lại để so nội dung
                replay_id = await SupplierDebtService._find_replay(db, store_id, debt_id, payload)
                if replay_id is None:
                    raise AppError(
                        "STATE_CONFLICT",
                        "Dữ liệu vừa được thay đổi bởi thao tác khác, vui lòng gửi lại.",
                        status.HTTP_409_CONFLICT,
                    )

        return await SupplierDebtService._payment_result(db, store_id, replay_id), False

    @staticmethod
    async def _pay(
        db: AsyncSession,
        store_id: uuid.UUID,
        user_id: uuid.UUID,
        debt_id: uuid.UUID,
        origin,
        payload: SupplierDebtPaymentCreate,
    ) -> bool:
        """Ghi đợt trả và commit. False: đợt trả cùng id đã được request trước đó ghi xong (gửi lại)."""
        now = utcnow()
        payment_time = payload.payment_time or now
        # Chỉ kiểm tra ngày trả do máy khách gửi: phiếu nhập có thể ghi import_time lệch tới 5 phút sau `now`
        sent = payload.payment_time is not None
        if sent and payment_time > now + PAYMENT_TIME_CLOCK_SKEW:
            raise AppError(
                "VALIDATION_FAILED",
                "Ngày trả nợ không được ở tương lai.",
                status.HTTP_400_BAD_REQUEST,
                {"fields": [{"field": "payment_time", "message": "in_future"}]},
            )
        # So theo ngày giờ Việt Nam như hạn trả của M3: trả cùng ngày nhập nhưng giờ sớm hơn vẫn hợp lệ
        if sent and payment_time.astimezone(VN_TZ).date() < origin.import_time.astimezone(VN_TZ).date():
            raise AppError(
                "VALIDATION_FAILED",
                "Ngày trả nợ không được trước ngày nhập hàng.",
                status.HTTP_400_BAD_REQUEST,
                {"fields": [{"field": "payment_time", "message": "before_import_time"}]},
            )

        # Khóa dòng theo thứ tự như lập / hủy phiếu nhập: NCC → tài khoản → khoản nợ
        supplier = await db.scalar(
            select(Supplier)
            .where(Supplier.id == origin.supplier_id, Supplier.store_id == store_id)
            .with_for_update()
            .execution_options(populate_existing=True)
        )
        # Request gửi trùng đồng thời chờ khóa NCC tới khi request trước commit:
        # kiểm tra lại trước mọi điều kiện phụ thuộc trạng thái (còn nợ, số dư) để trả về đợt trả đã có
        if await SupplierDebtService._find_replay(db, store_id, debt_id, payload) is not None:
            await db.rollback()
            return False
        account = await lock_account(db, store_id, payload.account_id)
        debt = await db.scalar(
            select(SupplierDebt)
            .where(SupplierDebt.id == debt_id)
            .with_for_update()
            .execution_options(populate_existing=True)
        )

        if debt.status == SupplierDebtStatus.CANCELLED.value:
            raise AppError(
                "STATE_CONFLICT",
                "Khoản nợ đã bị hủy cùng phiếu nhập.",
                status.HTTP_409_CONFLICT,
                {"status": debt.status},
            )
        if debt.status == SupplierDebtStatus.PAID.value or debt.remain_amount == 0:
            raise AppError("DEBT_ALREADY_PAID", "Khoản nợ đã được trả hết.", status.HTTP_409_CONFLICT)
        if payload.amount > debt.remain_amount:
            raise AppError(
                "DEBT_PAYMENT_EXCEEDS_REMAIN",
                "Số tiền trả vượt quá số còn nợ.",
                422,
                {"amount": payload.amount, "remain_amount": debt.remain_amount},
            )
        if account.status != AccountStatus.ACTIVE.value:
            raise AppError(
                "ACCOUNT_CLOSED",
                "Tài khoản chi không hoạt động.",
                422,
                {"account_id": str(account.id), "status": account.status},
            )
        # Không kèm số dư trong lỗi như M3: người có debt.pay chưa chắc được xem số dư tài khoản
        if account.current_balance < payload.amount and not account.allow_negative:
            raise AppError(
                "ACCOUNT_BALANCE_INSUFFICIENT",
                "Số dư tài khoản không đủ",
                422,
                {"account_id": str(account.id), "required": payload.amount},
            )

        # Ghi chứng từ (thời điểm ghi sổ lấy sau khi đã khóa dòng, như D-M3-06)
        posted_at = utcnow()
        db.add(SupplierDebtPayment(
            id=payload.id,
            store_id=store_id,
            debt_id=debt.id,
            account_id=account.id,
            paid_amount=payload.amount,
            payment_method=_payment_method(account),
            payment_time=payment_time,
            created_by=user_id,
            note=payload.note,
        ))
        await db.flush()  # Trùng id do gửi đồng thời sẽ báo lỗi ở đây

        debt.paid_amount += payload.amount
        debt.remain_amount -= payload.amount
        debt.status = (SupplierDebtStatus.PAID if debt.remain_amount == 0 else SupplierDebtStatus.PARTIAL).value
        debt.updated_at = posted_at
        supplier.current_debt -= payload.amount  # I-07
        supplier.updated_at = posted_at

        await post_transaction(
            db,
            account,
            signed_amount=-payload.amount,
            txn_type=AccountTxnType.SUPPLIER_PAYMENT_OUT.value,
            ref_type=REF_TYPE,
            ref_id=payload.id,
            created_by=user_id,
            note=f"Trả nợ NCC {supplier.name} (phiếu nhập {origin.receipt_code})",
            occurred_at=posted_at,
        )

        audit(db, store_id=store_id, user_id=user_id, module="SUPPLIER_DEBT", action="PAY",
              entity="SupplierDebt", entity_id=debt.id,
              summary=(f"Trả nợ {payload.amount:,} cho NCC '{supplier.name}' (phiếu nhập {origin.receipt_code}) "
                       f"từ tài khoản '{account.name}', còn nợ {debt.remain_amount:,}"))
        await db.commit()
        return True

    # ==========================================
    # TRA CỨU
    # ==========================================
    @staticmethod
    async def list_debts(
        db: AsyncSession,
        current_user: User,
        today: date,
        supplier_id: Optional[uuid.UUID] = None,
        status_filter: Optional[str] = None,
        overdue: Optional[bool] = None,
        due_from: Optional[date] = None,
        due_to: Optional[date] = None,
        limit: int = 50,
        offset: int = 0,
    ) -> tuple[list[SupplierDebt], int]:
        """
        Mặc định không gồm khoản nợ CANCELLED (phiếu nhập đã hủy); lọc `status=CANCELLED` để xem.
        Thứ tự: quá hạn → còn nợ → đã trả; trong mỗi nhóm hạn trả gần nhất trước.
        `today` do người gọi truyền vào và dùng lại khi dựng is_overdue, để bộ lọc và cờ trả về
        không lệch nhau khi request chạy qua nửa đêm.
        """
        filters = [SupplierDebt.store_id == current_user.store_id]
        if supplier_id is not None:
            filters.append(SupplierDebt.supplier_id == supplier_id)
        if status_filter:
            filters.append(SupplierDebt.status == status_filter)
        else:
            filters.append(SupplierDebt.status != SupplierDebtStatus.CANCELLED.value)
        if overdue is True:
            filters.append(_overdue(today))
        elif overdue is False:
            filters.append(_not_overdue(today))
        if due_from is not None:
            filters.append(SupplierDebt.due_date >= due_from)
        if due_to is not None:
            filters.append(SupplierDebt.due_date <= due_to)

        group = case(
            (_overdue(today), 0),
            (SupplierDebt.status.in_(OPEN_STATUSES), 1),
            else_=2,
        )
        total = await db.scalar(select(func.count(SupplierDebt.id)).where(*filters)) or 0
        rows = await db.execute(
            select(SupplierDebt)
            .options(joinedload(SupplierDebt.supplier), joinedload(SupplierDebt.import_receipt))
            .where(*filters)
            .order_by(group, SupplierDebt.due_date.asc().nulls_last(),
                      SupplierDebt.created_at.desc(), SupplierDebt.id.desc())
            .limit(limit)
            .offset(offset)
        )
        return list(rows.scalars().all()), total

    @staticmethod
    async def payment_accounts(db: AsyncSession, store_id: uuid.UUID) -> list[DebtPaymentAccountResponse]:
        """Tài khoản đang hoạt động để chi trả nợ; không kèm số dư (người trả nợ không cần xem sổ quỹ)."""
        accounts = (await db.execute(
            select(Account)
            .where(Account.store_id == store_id, Account.status == AccountStatus.ACTIVE.value)
            .order_by(Account.is_default.desc(), Account.name)
        )).scalars().all()
        return [DebtPaymentAccountResponse.model_validate(a) for a in accounts]

    @staticmethod
    async def summary(db: AsyncSession, current_user: User) -> SupplierDebtSummaryResponse:
        today = today_vn()
        is_overdue = _overdue(today)
        open_debts = [SupplierDebt.store_id == current_user.store_id, SupplierDebt.status.in_(OPEN_STATUSES)]
        overdue_remain = func.coalesce(func.sum(SupplierDebt.remain_amount).filter(is_overdue), 0)

        totals = (
            await db.execute(
                select(
                    func.coalesce(func.sum(SupplierDebt.remain_amount), 0).label("total_remain"),
                    overdue_remain.label("overdue_remain"),
                    func.count(SupplierDebt.id).label("open_debt_count"),
                    func.count(SupplierDebt.id).filter(is_overdue).label("overdue_debt_count"),
                    func.count(func.distinct(SupplierDebt.supplier_id)).label("supplier_count"),
                ).where(*open_debts)
            )
        ).one()

        remain = func.sum(SupplierDebt.remain_amount)
        top = await db.execute(
            select(
                Supplier.id,
                Supplier.name,
                remain.label("remain_amount"),
                overdue_remain.label("overdue_amount"),
                func.count(SupplierDebt.id).label("debt_count"),
            )
            .join(Supplier, Supplier.id == SupplierDebt.supplier_id)
            .where(*open_debts)
            .group_by(Supplier.id, Supplier.name)
            .order_by(remain.desc(), Supplier.id.asc())
            .limit(TOP_SUPPLIERS_LIMIT)
        )
        return SupplierDebtSummaryResponse(
            total_remain=totals.total_remain,
            overdue_remain=totals.overdue_remain,
            open_debt_count=totals.open_debt_count,
            overdue_debt_count=totals.overdue_debt_count,
            supplier_count=totals.supplier_count,
            top_suppliers=[
                TopSupplierDebt(
                    supplier_id=r.id,
                    name=r.name,
                    remain_amount=r.remain_amount,
                    overdue_amount=r.overdue_amount,
                    debt_count=r.debt_count,
                )
                for r in top.all()
            ],
        )

    @staticmethod
    async def get_debt(db: AsyncSession, store_id: uuid.UUID, debt_id: uuid.UUID) -> SupplierDebt:
        debt = await db.scalar(
            select(SupplierDebt)
            .options(
                joinedload(SupplierDebt.supplier),
                joinedload(SupplierDebt.import_receipt),
                selectinload(SupplierDebt.payments).joinedload(SupplierDebtPayment.account),
            )
            .where(SupplierDebt.id == debt_id, SupplierDebt.store_id == store_id)
            .execution_options(populate_existing=True)
        )
        if debt is None:
            raise not_found("Không tìm thấy khoản nợ.")
        return debt

    @staticmethod
    async def _payment_result(
        db: AsyncSession, store_id: uuid.UUID, payment_id: uuid.UUID
    ) -> SupplierDebtPaymentResult:
        """Nạp lại đợt trả sau khi ghi / gửi lại: kèm tài khoản và khoản nợ (không nạp các đợt trả khác)."""
        payment = await db.scalar(
            select(SupplierDebtPayment)
            .options(
                joinedload(SupplierDebtPayment.account),
                joinedload(SupplierDebtPayment.debt).joinedload(SupplierDebt.supplier),
                joinedload(SupplierDebtPayment.debt).joinedload(SupplierDebt.import_receipt),
            )
            .where(SupplierDebtPayment.id == payment_id, SupplierDebtPayment.store_id == store_id)
            .execution_options(populate_existing=True)
        )
        if payment is None:
            raise not_found("Không tìm thấy đợt trả nợ.")
        return SupplierDebtPaymentResult(
            payment=SupplierDebtService.payment_response(payment),
            debt=SupplierDebtService.to_response(payment.debt),
        )

    # ==========================================
    # RESPONSE BUILDERS
    # ==========================================
    @staticmethod
    def to_response(debt: SupplierDebt, today: Optional[date] = None) -> SupplierDebtResponse:
        return SupplierDebtResponse(**SupplierDebtService._base_fields(debt, today or today_vn()))

    @staticmethod
    def to_detail_response(debt: SupplierDebt) -> SupplierDebtDetailResponse:
        payments = sorted(debt.payments, key=lambda p: (p.payment_time, p.id))
        return SupplierDebtDetailResponse(
            **SupplierDebtService._base_fields(debt, today_vn()),
            payments=[SupplierDebtService.payment_response(p) for p in payments],
        )

    @staticmethod
    def payment_response(payment: SupplierDebtPayment) -> SupplierDebtPaymentResponse:
        return SupplierDebtPaymentResponse(
            id=payment.id,
            debt_id=payment.debt_id,
            amount=payment.paid_amount,
            account=PaymentAccountBrief(
                id=payment.account.id, name=payment.account.name, account_type=payment.account.account_type
            ),
            payment_method=payment.payment_method,
            payment_time=payment.payment_time,
            created_by=payment.created_by,
            note=payment.note,
        )

    @staticmethod
    def _base_fields(debt: SupplierDebt, today: date) -> dict:
        receipt = debt.import_receipt
        overdue = (
            debt.status in OPEN_STATUSES and debt.remain_amount > 0
            and debt.due_date is not None and debt.due_date < today
        )
        return {
            "id": debt.id,
            "supplier": SupplierBrief(id=debt.supplier.id, name=debt.supplier.name),
            "import_receipt": DebtReceiptBrief(
                id=receipt.id,
                receipt_code=receipt.receipt_code,
                import_time=receipt.import_time,
                total_amount=receipt.total_amount,
                paid_amount=receipt.paid_amount,
                status=receipt.status,
            ),
            "total_amount": debt.total_amount,
            "paid_amount": debt.paid_amount,
            "remain_amount": debt.remain_amount,
            "due_date": debt.due_date,
            "status": debt.status,
            "is_overdue": overdue,
            "overdue_days": (today - debt.due_date).days if overdue else 0,
            "note": debt.note,
            "created_at": debt.created_at,
            "updated_at": debt.updated_at,
        }
