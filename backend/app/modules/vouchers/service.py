from __future__ import annotations

import uuid
from datetime import datetime, timezone
from typing import Optional

from sqlalchemy import and_, func, or_, select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError
from app.core.ids import new_uuid7
from app.db.models.customer import Customer
from app.db.models.invoice import Invoice
from app.db.models.user import User
from app.db.models.voucher import Voucher
from app.modules.vouchers.schemas import (
    VoucherAvailable, VoucherCreate, VoucherUpdate, VoucherValidateRequest, VoucherValidateResponse, VoucherView,
    check_rules,
)
from app.services.audit import audit
from app.services.vouchers import effective_status, evaluate_voucher, list_available_vouchers, normalize_code

VOUCHER_IN_USE = ("VOUCHER_IN_USE", "Voucher đã được sử dụng nên không xóa được, chỉ có thể tắt", 409)
CODE_USED = ("VOUCHER_CODE_USED", "Mã voucher đã tồn tại trong cửa hàng", 409)


def to_view(v: Voucher) -> VoucherView:
    return VoucherView(
        id=v.id, store_id=v.store_id, code=v.code, name=v.name, discount_type=v.discount_type,
        discount_value=v.discount_value, max_discount_amount=v.max_discount_amount,
        min_order_amount=v.min_order_amount, usage_limit=v.usage_limit,
        per_customer_limit=v.per_customer_limit, used_count=v.used_count, start_date=v.start_date,
        end_date=v.end_date, status=effective_status(v), created_at=v.created_at, updated_at=v.updated_at,
    )


def _invalid(fields: list[dict]) -> AppError:
    return AppError("VALIDATION_FAILED", "Dữ liệu gửi lên không hợp lệ", 400, {"fields": fields})


def _like(value: str) -> str:
    return "%" + value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"


class VoucherService:
    @staticmethod
    async def _code_taken(db: AsyncSession, store_id: uuid.UUID, code: str,
                          exclude_id: Optional[uuid.UUID] = None) -> bool:
        cond = [Voucher.store_id == store_id, Voucher.code == code]
        if exclude_id is not None:
            cond.append(Voucher.id != exclude_id)
        return (await db.execute(select(Voucher.id).where(*cond))).first() is not None

    @staticmethod
    async def create(db: AsyncSession, user: User, payload: VoucherCreate) -> Voucher:
        code = normalize_code(payload.code)
        bad = check_rules(
            discount_type=payload.discount_type, discount_value=payload.discount_value,
            max_discount_amount=payload.max_discount_amount, usage_limit=payload.usage_limit,
            per_customer_limit=payload.per_customer_limit, start_date=payload.start_date,
            end_date=payload.end_date)
        if bad:
            raise _invalid(bad)
        if await VoucherService._code_taken(db, user.store_id, code):
            raise AppError(*CODE_USED)
        voucher = Voucher(
            id=new_uuid7(), store_id=user.store_id, code=code, name=payload.name, discount_type=payload.discount_type,
            discount_value=payload.discount_value, max_discount_amount=payload.max_discount_amount,
            min_order_amount=payload.min_order_amount, usage_limit=payload.usage_limit,
            per_customer_limit=payload.per_customer_limit, start_date=payload.start_date,
            end_date=payload.end_date, status="ACTIVE",
        )
        db.add(voucher)
        audit(db, store_id=user.store_id, user_id=user.id, module="VOUCHER", action="CREATE",
              entity="Voucher", entity_id=voucher.id, summary=f"Tạo voucher {code}")
        try:
            await db.commit()
        except IntegrityError:
            await db.rollback()
            raise AppError(*CODE_USED)
        await db.refresh(voucher)
        return voucher

    @staticmethod
    async def get(db: AsyncSession, user: User, voucher_id: uuid.UUID) -> Voucher:
        voucher = (await db.execute(
            select(Voucher).where(Voucher.id == voucher_id, Voucher.store_id == user.store_id)
        )).scalar_one_or_none()
        if voucher is None:
            raise AppError("NOT_FOUND", "Không tìm thấy voucher trong cửa hàng", 404)
        return voucher

    @staticmethod
    async def list(db: AsyncSession, user: User, status: Optional[str], q: Optional[str],
                   limit: int, offset: int) -> tuple[list[Voucher], int]:
        now = datetime.now(timezone.utc)
        cond = [Voucher.store_id == user.store_id]
        if status == "EXPIRED":
            cond += [Voucher.status == "ACTIVE", Voucher.end_date.is_not(None), Voucher.end_date < now]
        elif status == "ACTIVE":
            cond += [Voucher.status == "ACTIVE", or_(Voucher.end_date.is_(None), Voucher.end_date >= now)]
        elif status == "INACTIVE":
            cond.append(Voucher.status == "INACTIVE")
        if q and q.strip():
            like = _like(q.strip())
            cond.append(or_(Voucher.code.ilike(like, escape="\\"), Voucher.name.ilike(like, escape="\\")))
        total = int((await db.execute(select(func.count(Voucher.id)).where(and_(*cond)))).scalar_one())
        rows = (await db.execute(
            select(Voucher).where(and_(*cond)).order_by(Voucher.created_at.desc(), Voucher.id)
            .limit(limit + 1).offset(offset)
        )).scalars().all()
        return list(rows), total

    @staticmethod
    async def update(db: AsyncSession, user: User, voucher_id: uuid.UUID, payload: VoucherUpdate) -> Voucher:
        voucher = await VoucherService.get(db, user, voucher_id)
        changes = {k: getattr(payload, k) for k in payload.model_fields_set}
        for required in ("discount_type", "discount_value", "min_order_amount", "start_date", "end_date",
                         "code", "status"):
            if required in changes and changes[required] is None:
                raise _invalid([{"field": required, "message": "cannot_be_null"}])

        if "code" in changes:
            changes["code"] = normalize_code(changes["code"])
        # M4-R5: identity of a voucher that has been used cannot change
        if voucher.used_count > 0:
            for locked in ("code", "discount_type"):
                if locked in changes and changes[locked] != getattr(voucher, locked):
                    raise AppError("VOUCHER_FIELD_LOCKED",
                                   "Voucher đã được sử dụng nên không thể đổi mã hoặc loại giảm giá", 409,
                                   {"field": locked})
        if changes.get("code") and changes["code"] != voucher.code and await VoucherService._code_taken(
                db, user.store_id, changes["code"], exclude_id=voucher.id):
            raise AppError(*CODE_USED)

        merged = {f: changes.get(f, getattr(voucher, f)) for f in (
            "discount_type", "discount_value", "max_discount_amount", "usage_limit",
            "per_customer_limit", "start_date", "end_date")}
        bad = check_rules(**merged)
        if merged["usage_limit"] is not None and merged["usage_limit"] < voucher.used_count:
            bad.append({"field": "usage_limit", "message": "below_used_count"})
        if bad:
            raise _invalid(bad)

        before = effective_status(voucher)
        for field, value in changes.items():
            setattr(voucher, field, value)
        if "status" in changes and changes["status"] != before:
            audit(db, store_id=user.store_id, user_id=user.id, module="VOUCHER", action="UPDATE_STATUS",
                  entity="Voucher", entity_id=voucher.id, summary=f"{voucher.code}: {before} -> {changes['status']}")
        else:
            audit(db, store_id=user.store_id, user_id=user.id, module="VOUCHER", action="UPDATE",
                  entity="Voucher", entity_id=voucher.id, summary=f"Sửa voucher {voucher.code}: {', '.join(changes)}")
        try:
            await db.commit()
        except IntegrityError:
            await db.rollback()
            raise AppError(*CODE_USED)
        await db.refresh(voucher)
        return voucher

    @staticmethod
    async def delete(db: AsyncSession, user: User, voucher_id: uuid.UUID) -> None:
        """Xóa cứng, chỉ khi chưa từng được dùng (used_count = 0 và không có đơn nào gắn voucher). Đã dùng thì chỉ tắt."""
        voucher = await VoucherService.get(db, user, voucher_id)
        # Any invoice (even a cancelled or expired one) keeps a foreign key to the voucher, so it blocks the delete.
        linked = (await db.execute(
            select(Invoice.id).where(Invoice.store_id == user.store_id, Invoice.voucher_id == voucher.id).limit(1)
        )).first()
        if voucher.used_count > 0 or linked is not None:
            raise AppError(*VOUCHER_IN_USE)
        audit(db, store_id=user.store_id, user_id=user.id, module="VOUCHER", action="DELETE",
              entity="Voucher", entity_id=voucher.id, summary=f"Xóa voucher {voucher.code}")
        await db.delete(voucher)
        await db.commit()

    @staticmethod
    async def _ensure_customer(db: AsyncSession, user: User, customer_id: Optional[uuid.UUID]) -> None:
        if customer_id is None:
            return
        owner = (await db.execute(
            select(Customer.id).where(Customer.id == customer_id, Customer.store_id == user.store_id,
                                      Customer.is_deleted.is_(False))
        )).first()
        if owner is None:
            raise AppError("NOT_FOUND", "Không tìm thấy khách hàng trong cửa hàng", 404)

    @staticmethod
    async def available(db: AsyncSession, user: User, order_amount: int,
                        customer_id: Optional[uuid.UUID]) -> list[VoucherAvailable]:
        """Danh sách voucher cho bảng chọn ở màn bán hàng: chỉ tính, không tiêu thụ lượt (M4-R4)."""
        await VoucherService._ensure_customer(db, user, customer_id)
        checks = await list_available_vouchers(db, user.store_id, order_amount, customer_id)
        return [
            VoucherAvailable(
                id=c.voucher.id, code=c.voucher.code, name=c.voucher.name, discount_type=c.voucher.discount_type,
                discount_value=c.voucher.discount_value, max_discount_amount=c.voucher.max_discount_amount,
                min_order_amount=c.voucher.min_order_amount, end_date=c.voucher.end_date,
                eligible=c.valid, estimated_discount=c.discount_amount, reason=c.reason, message=c.message,
            )
            for c in checks
        ]

    @staticmethod
    async def validate(db: AsyncSession, user: User, payload: VoucherValidateRequest) -> VoucherValidateResponse:
        """Pure calculation: never consumes a use (M4-R4)."""
        await VoucherService._ensure_customer(db, user, payload.customer_id)
        check = await evaluate_voucher(db, user.store_id, payload.code, payload.order_amount, payload.customer_id)
        return VoucherValidateResponse(
            valid=check.valid, discount_amount=check.discount_amount, reason=check.reason,
            message=check.message, voucher_id=check.voucher.id if check.voucher else None,
            code=check.voucher.code if check.voucher else normalize_code(payload.code),
        )
