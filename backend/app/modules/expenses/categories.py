"""Danh mục thu chi (ADR-M9-0001 E1-E3, 7.3, D-03)."""
from __future__ import annotations

import uuid
from typing import Optional

from sqlalchemy import func, select, tuple_
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError, is_unique_violation, not_found, validation_error
from app.core.ids import new_uuid7
from app.core.pagination import decode_time_id_cursor, encode_keyset
from app.db.enum import ExpenseCategoryStatus, ExpenseType
from app.db.models.expense import ExpenseCategory
from app.db.models.tax import TaxCategory
from app.db.models.user import User
from app.modules.expenses.common import iso_utc
from app.modules.expenses.schemas import CategoryCreateRequest, CategoryOut, CategoryPage, CategoryUpdateRequest
from app.services.audit import audit

UNIQUE_NAME_INDEX = "uq_expense_categories_store_type_name_ci"


def to_out(c: ExpenseCategory) -> CategoryOut:
    return CategoryOut(id=c.id, name=c.name, type=c.type, is_tax_deductible=c.is_tax_deductible,
                       status=c.status, tax_category_code=c.tax_category_code, created_at=c.created_at)


async def _check_tax_code(db: AsyncSession, code: str) -> None:
    """Same rule as products (M2-R8): the tax group must exist. 422 TAX_CATEGORY_UNKNOWN otherwise."""
    if not await db.scalar(select(TaxCategory.id).where(TaxCategory.id == code)):
        raise AppError("TAX_CATEGORY_UNKNOWN", f"Nhóm thuế '{code}' không tồn tại", 422, {"tax_category_code": code})


def _name_conflict(name: str, type_: str) -> AppError:
    return AppError("EXPENSE_CATEGORY_NAME_ALREADY_USED", "Tên danh mục đã được dùng", 409,
                    {"name": name, "type": type_})


def _is_name_violation(exc: IntegrityError) -> bool:
    return is_unique_violation(exc) and UNIQUE_NAME_INDEX in str(exc.orig)


class CategoryService:
    @staticmethod
    async def list(db: AsyncSession, user: User, *, type_: Optional[ExpenseType],
                   status: Optional[ExpenseCategoryStatus], limit: int, cursor: Optional[str]) -> CategoryPage:
        conds = [ExpenseCategory.store_id == user.store_id]
        if type_ is not None:
            conds.append(ExpenseCategory.type == type_.value)
        if status is not None:
            conds.append(ExpenseCategory.status == status.value)
        total = await db.scalar(select(func.count()).select_from(ExpenseCategory).where(*conds)) or 0
        q = select(ExpenseCategory).where(*conds)
        after = decode_time_id_cursor(cursor)
        if after is not None:
            q = q.where(tuple_(ExpenseCategory.created_at, ExpenseCategory.id) < tuple_(*after))
        rows = list((await db.execute(
            q.order_by(ExpenseCategory.created_at.desc(), ExpenseCategory.id.desc()).limit(limit + 1))).scalars())
        next_cursor = None
        if len(rows) > limit:
            rows = rows[:limit]
            next_cursor = encode_keyset({"t": iso_utc(rows[-1].created_at), "i": str(rows[-1].id)})
        return CategoryPage(items=[to_out(c) for c in rows], next_cursor=next_cursor, total=int(total))

    @staticmethod
    async def create(db: AsyncSession, user: User, data: CategoryCreateRequest,
                     device_id: Optional[str]) -> CategoryOut:
        if data.tax_category_code is not None:
            await _check_tax_code(db, data.tax_category_code)
        cat = ExpenseCategory(
            id=new_uuid7(), store_id=user.store_id, name=data.name, type=data.type.value,
            is_tax_deductible=data.is_tax_deductible, status=ExpenseCategoryStatus.ACTIVE.value,
            tax_category_code=data.tax_category_code)
        db.add(cat)
        try:
            await db.flush()
        except IntegrityError as exc:
            await db.rollback()
            if _is_name_violation(exc):
                raise _name_conflict(data.name, data.type.value)
            raise
        audit(db, store_id=user.store_id, user_id=user.id, module="EXPENSE_CATEGORY", action="CREATE",
              entity="ExpenseCategory", entity_id=cat.id, summary=f"Tạo danh mục thu chi '{cat.name}'",
              after={"name": cat.name, "type": cat.type, "is_tax_deductible": cat.is_tax_deductible,
                     **({"tax_category_code": cat.tax_category_code} if cat.tax_category_code else {})},
              device_id=device_id)
        await db.commit()
        await db.refresh(cat)
        return to_out(cat)

    @staticmethod
    async def update(db: AsyncSession, user: User, category_id: uuid.UUID, data: CategoryUpdateRequest,
                     device_id: Optional[str]) -> CategoryOut:
        cat = (await db.execute(
            select(ExpenseCategory).where(ExpenseCategory.id == category_id,
                                          ExpenseCategory.store_id == user.store_id)
            .with_for_update().execution_options(populate_existing=True))).scalar_one_or_none()
        if cat is None:
            raise not_found("Không tìm thấy danh mục.")
        if data.tax_category_code is not None:
            if cat.type != ExpenseType.OTHER_INCOME.value:
                raise validation_error("tax_category_code", "only for OTHER_INCOME categories")
            await _check_tax_code(db, data.tax_category_code)
        wanted = {"name": data.name, "is_tax_deductible": data.is_tax_deductible,
                  "status": data.status.value if data.status is not None else None,
                  "tax_category_code": data.tax_category_code}
        before: dict = {}
        after: dict = {}
        for key, value in wanted.items():
            if value is not None and getattr(cat, key) != value:
                before[key] = getattr(cat, key)
                after[key] = value
        if not after:
            return to_out(cat)  # không đổi gì: 200, không ghi nhật ký
        cat_name, cat_type = cat.name, cat.type  # keep: the rollback below expires the instance
        for key, value in after.items():
            setattr(cat, key, value)
        try:
            await db.flush()
        except IntegrityError as exc:
            await db.rollback()
            if _is_name_violation(exc):
                raise _name_conflict(after.get("name", cat_name), cat_type)
            raise
        audit(db, store_id=user.store_id, user_id=user.id, module="EXPENSE_CATEGORY", action="UPDATE",
              entity="ExpenseCategory", entity_id=cat.id, summary=f"Sửa danh mục thu chi '{cat.name}'",
              before=before, after=after, device_id=device_id)
        await db.commit()
        await db.refresh(cat)
        return to_out(cat)
