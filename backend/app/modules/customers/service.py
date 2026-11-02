from __future__ import annotations

import uuid
from typing import Optional

from sqlalchemy import and_, func, or_, select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError
from app.core.ids import new_uuid7
from app.db.models.customer import Customer
from app.db.models.user import User
from app.modules.customers.schemas import CustomerCreate, CustomerUpdate
from app.services.audit import audit

PHONE_USED = ("CUSTOMER_PHONE_USED", "Số điện thoại đã thuộc về một khách hàng khác trong cửa hàng", 409)


def _not_found() -> AppError:
    return AppError("NOT_FOUND", "Không tìm thấy khách hàng trong cửa hàng", 404)


def _like(value: str) -> str:
    return "%" + value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"


def _same_request(existing: Customer, payload: CustomerCreate) -> bool:
    return (existing.name == payload.name and existing.phone == payload.phone
            and existing.email == payload.email and existing.address == payload.address
            and existing.note == payload.note)


class CustomerService:
    @staticmethod
    async def _phone_taken(db: AsyncSession, store_id: uuid.UUID, phone: str,
                           exclude_id: Optional[uuid.UUID] = None) -> bool:
        cond = [Customer.store_id == store_id, Customer.phone == phone, Customer.is_deleted.is_(False)]
        if exclude_id is not None:
            cond.append(Customer.id != exclude_id)
        return (await db.execute(select(Customer.id).where(*cond))).first() is not None

    @staticmethod
    async def _replay_by_client_id(db: AsyncSession, store_id: uuid.UUID,
                                   payload: CustomerCreate) -> Optional[Customer]:
        """Row already stored under the client id: same store and same body -> that row (idempotent replay);
        any other content -> DUPLICATE_REQUEST; no row -> None.
        Takes the store id by value: after a rollback every ORM instance of the session (including the current
        user) is expired and reading its attributes would need IO outside the async greenlet."""
        if payload.id is None:
            return None
        existing = await db.get(Customer, payload.id)
        if existing is None:
            return None
        if existing.store_id == store_id and _same_request(existing, payload):
            return existing
        raise AppError("DUPLICATE_REQUEST", "Mã khách hàng đã được dùng với nội dung khác", 409)

    @staticmethod
    async def create(db: AsyncSession, user: User, payload: CustomerCreate) -> tuple[Customer, bool]:
        """Returns (customer, created). A replay of the same client id and body returns the existing row."""
        store_id = user.store_id
        replay = await CustomerService._replay_by_client_id(db, store_id, payload)
        if replay is not None:
            return replay, False
        if payload.phone and await CustomerService._phone_taken(db, store_id, payload.phone):
            # Race: an identical request (same client id) may have committed between the check above and here.
            replay = await CustomerService._replay_by_client_id(db, store_id, payload)
            if replay is not None:
                return replay, False
            raise AppError(*PHONE_USED)
        customer = Customer(
            id=payload.id or new_uuid7(), store_id=store_id, name=payload.name, phone=payload.phone,
            email=payload.email, address=payload.address, note=payload.note, status="ACTIVE",
        )
        db.add(customer)
        try:
            await db.commit()
        except IntegrityError:
            await db.rollback()
            # Same race lost at the unique index (primary key or phone): the winner may be this very request.
            replay = await CustomerService._replay_by_client_id(db, store_id, payload)
            if replay is not None:
                return replay, False
            raise AppError(*PHONE_USED)
        await db.refresh(customer)
        return customer, True

    @staticmethod
    async def list(db: AsyncSession, user: User, q: Optional[str], status: Optional[str],
                   limit: int, offset: int) -> tuple[list[Customer], int]:
        cond = [Customer.store_id == user.store_id, Customer.is_deleted.is_(False)]
        if status:
            cond.append(Customer.status == status)
        if q and q.strip():
            like = _like(q.strip())
            cond.append(or_(Customer.name.ilike(like, escape="\\"), Customer.phone.ilike(like, escape="\\")))
        total = int((await db.execute(select(func.count(Customer.id)).where(and_(*cond)))).scalar_one())
        rows = (await db.execute(
            select(Customer).where(and_(*cond)).order_by(func.lower(Customer.name), Customer.id)
            .limit(limit + 1).offset(offset)
        )).scalars().all()
        return list(rows), total

    @staticmethod
    async def get(db: AsyncSession, user: User, customer_id: uuid.UUID) -> Customer:
        customer = (await db.execute(
            select(Customer).where(Customer.id == customer_id, Customer.store_id == user.store_id,
                                   Customer.is_deleted.is_(False))
        )).scalar_one_or_none()
        if customer is None:
            raise _not_found()
        return customer

    @staticmethod
    async def update(db: AsyncSession, user: User, customer_id: uuid.UUID, payload: CustomerUpdate) -> Customer:
        customer = await CustomerService.get(db, user, customer_id)
        changes = {k: getattr(payload, k) for k in payload.model_fields_set}
        if "name" in changes and changes["name"] is None:
            raise AppError("VALIDATION_FAILED", "Dữ liệu gửi lên không hợp lệ", 400,
                           {"fields": [{"field": "name", "message": "required"}]})
        if changes.get("status") is None:
            changes.pop("status", None)
        phone = changes.get("phone")
        if phone and phone != customer.phone and await CustomerService._phone_taken(
                db, user.store_id, phone, exclude_id=customer.id):
            raise AppError(*PHONE_USED)
        for field, value in changes.items():
            setattr(customer, field, value)
        try:
            await db.commit()
        except IntegrityError:
            await db.rollback()
            raise AppError(*PHONE_USED)
        await db.refresh(customer)
        return customer

    @staticmethod
    async def delete(db: AsyncSession, user: User, customer_id: uuid.UUID) -> None:
        """Soft delete (M4-R6): old invoices keep the link, the phone number becomes free again."""
        customer = await CustomerService.get(db, user, customer_id)
        customer.is_deleted = True
        audit(db, store_id=user.store_id, user_id=user.id, module="CUSTOMER", action="DELETE",
              entity="Customer", entity_id=customer.id, summary=f"Xóa khách hàng {customer.name}")
        await db.commit()
