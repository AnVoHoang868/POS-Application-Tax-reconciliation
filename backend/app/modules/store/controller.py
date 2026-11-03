from __future__ import annotations

from typing import Annotated, Any, Optional

from fastapi import APIRouter, Depends
from pydantic import BaseModel, Field, field_validator
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError
from app.db.models.store import Store
from app.db.models.user import User
from app.dependencies.auth import CurrentUser, permissions_of, require_permission
from app.dependencies.db import get_db
from app.core.security import validate_email_format, validate_vietnam_phone
from app.modules.auth.schemas import StoreOut
from app.services import store_settings
from app.services.audit import audit

router = APIRouter(prefix="/store", tags=["Store"])

DbSession = Annotated[AsyncSession, Depends(get_db)]
Manager = Annotated[User, Depends(require_permission("user.manage"))]

# DATABASE_SPECIFICATION section 7 (keys stored in snake_case, D18)
SETTING_RULES: dict[str, tuple[type | tuple, Optional[int]]] = {
    "pending_payment_timeout_minutes": ((int,), 1),
    "manual_discount_max_percent": ((int, float), 0),
    "refund_approval_threshold": ((int,), 0),
    "near_expiry_days": ((int,), 0),
    "loyalty_earn_per_amount": ((int,), 1),
    "loyalty_redeem_value": ((int,), 0),
    "invoice_code_format": ((str,), None),
    "receipt": ((dict,), None),
    "manual_confirm_review_hours": ((int,), 1),
    # `bank_import_mapping` thuộc M10: chỉ PUT /reconciliation/import-mapping được ghi (ADR-M10-0001 D-02)
}
DEFAULT_SETTINGS = {
    "pending_payment_timeout_minutes": 15,
    "refund_approval_threshold": 0,
    "near_expiry_days": 30,
    "manual_confirm_review_hours": 48,
}


class StoreUpdate(BaseModel):
    name: Optional[str] = Field(default=None, min_length=2, max_length=255)
    tax_code: Optional[str] = Field(default=None, max_length=50)
    business_type: Optional[str] = Field(default=None, max_length=100)
    default_tax_category_code: Optional[str] = Field(default=None, max_length=50)
    tax_filing_period: Optional[str] = Field(default=None, pattern="^(MONTH|QUARTER)$")
    address: Optional[str] = Field(default=None, max_length=500)
    phone: Optional[str] = Field(default=None, max_length=20)
    email: Optional[str] = Field(default=None, max_length=255)

    @field_validator("name")
    @classmethod
    def _name(cls, v: Optional[str]) -> Optional[str]:
        if v is None:
            return v
        v = v.strip()
        if len(v) < 2:
            raise ValueError("Tên cửa hàng tối thiểu 2 ký tự")
        return v

    @field_validator("phone")
    @classmethod
    def _phone(cls, v: Optional[str]) -> Optional[str]:
        return validate_vietnam_phone(v)

    @field_validator("email")
    @classmethod
    def _email(cls, v: Optional[str]) -> Optional[str]:
        return validate_email_format(v)


def _visible_settings(user: User, settings: dict) -> dict:
    """`bank_import_mapping` is M10 data (SPEC M10 section 8: ADMIN only): hidden from people without `reconciliation.manage`."""
    if "reconciliation.manage" in permissions_of(user):
        return settings
    return {k: v for k, v in settings.items() if k != "bank_import_mapping"}


async def _store(db: AsyncSession, user: User) -> Store:
    store = await db.get(Store, user.store_id)
    if store is None:
        raise AppError("NOT_FOUND", "Không tìm thấy cửa hàng", 404)
    return store


@router.get("", response_model=StoreOut, summary="Thông tin cửa hàng")
async def get_store(user: CurrentUser, db: DbSession):
    # Webhook key/secret are never exposed here.
    return StoreOut.model_validate(await _store(db, user))


@router.patch("", response_model=StoreOut, summary="Cập nhật thông tin cửa hàng")
async def update_store(data: StoreUpdate, user: Manager, db: DbSession):
    store = await _store(db, user)
    for field, value in data.model_dump(exclude_unset=True).items():
        setattr(store, field, value)
    audit(db, store_id=store.id, user_id=user.id, module="STORE", action="UPDATE",
          entity="Store", entity_id=store.id, summary="Cập nhật thông tin cửa hàng")
    await db.commit()
    await db.refresh(store)
    return StoreOut.model_validate(store)


@router.get("/settings", summary="Cấu hình cửa hàng")
async def get_settings(user: CurrentUser, db: DbSession):
    store = await _store(db, user)
    return _visible_settings(user, {**DEFAULT_SETTINGS, **(store.settings or {})})


@router.put("/settings", summary="Cập nhật khóa cấu hình (kiểm giá trị)")
async def put_settings(body: dict[str, Any], user: Manager, db: DbSession):
    fields = []
    for key, value in body.items():
        rule = SETTING_RULES.get(key)
        if rule is None:
            fields.append({"field": key, "message": "unknown_key"})
            continue
        types, minimum = rule
        if isinstance(value, bool) or not isinstance(value, types):
            fields.append({"field": key, "message": "invalid_type"})
        elif minimum is not None and isinstance(value, (int, float)) and value < minimum:
            fields.append({"field": key, "message": f"min_{minimum}"})
    if fields:
        raise AppError("VALIDATION_FAILED", "Cấu hình không hợp lệ", 400, {"fields": fields})
    store = await _store(db, user)
    settings = await store_settings.merge(db, store.id, body)   # one atomic UPDATE: no lost update with M10 mapping
    audit(db, store_id=store.id, user_id=user.id, module="STORE", action="UPDATE",
          entity="Store.settings", entity_id=store.id, summary=f"Cập nhật cấu hình: {', '.join(body)}")
    await db.commit()
    return _visible_settings(user, {**DEFAULT_SETTINGS, **settings})
