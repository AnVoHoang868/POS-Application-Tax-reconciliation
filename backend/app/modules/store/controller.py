from __future__ import annotations

from typing import Annotated, Any, Optional

from fastapi import APIRouter, Depends
from pydantic import BaseModel, Field, field_validator
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError
from app.db.models.store import Store
from app.db.models.user import User
from app.dependencies.auth import CurrentUser, require_permission
from app.dependencies.db import get_db
from app.core.security import validate_email_format, validate_vietnam_phone
from app.modules.auth.schemas import StoreOut
from app.services.audit import audit
from app.services.tax_code import ensure_tax_code_unlocked, is_valid_tax_code, normalize_tax_code

router = APIRouter(prefix="/store", tags=["Store"])

DbSession = Annotated[AsyncSession, Depends(get_db)]
Manager = Annotated[User, Depends(require_permission("user.manage"))]

# DATABASE_SPECIFICATION section 7 (keys stored in snake_case, D18)
SETTING_RULES: dict[str, tuple[type | tuple, Optional[int]]] = {
    "pending_payment_timeout_minutes": ((int,), 1),
    "manual_discount_max_percent": ((int, float), 0),
    "refund_approval_threshold": ((int,), 0),
    "return_staff_requires_approval": ((bool,), None),
    "near_expiry_days": ((int,), 0),
    "loyalty_earn_per_amount": ((int,), 1),
    "loyalty_redeem_value": ((int,), 0),
    "invoice_code_format": ((str,), None),
    "receipt": ((dict,), None),
    "manual_confirm_review_hours": ((int,), 1),
    "bank_import_mapping": ((dict,), None),
}
DEFAULT_SETTINGS = {
    "pending_payment_timeout_minutes": 15,
    "refund_approval_threshold": 0,
    "return_staff_requires_approval": True,
    "near_expiry_days": 30,
    "manual_confirm_review_hours": 48,
}


class StoreUpdate(BaseModel):
    name: Optional[str] = Field(default=None, min_length=2, max_length=255)
    tax_code: Optional[str] = Field(default=None, max_length=50)
    business_type: Optional[str] = Field(default=None, max_length=100)
    default_tax_category_code: Optional[str] = Field(default=None, max_length=50)
    # M11 only files by quarter (spec 3.3, TT89 Điều 19.1): monthly filing is out of scope, so MONTH is rejected.
    tax_filing_period: Optional[str] = Field(default=None, pattern="^QUARTER$")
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

    @field_validator("tax_code")
    @classmethod
    def _tax_code(cls, v: Optional[str]) -> Optional[str]:
        """Blank clears the code; anything else must be a well-formed MST (10, 10-3 or 12 ASCII digits)."""
        if v is None or not v.strip():
            return None
        if not is_valid_tax_code(v):
            raise ValueError("Mã số thuế phải có 10 số, 10 số-3 số hoặc 12 số")
        return normalize_tax_code(v)

    @field_validator("phone")
    @classmethod
    def _phone(cls, v: Optional[str]) -> Optional[str]:
        return validate_vietnam_phone(v)

    @field_validator("email")
    @classmethod
    def _email(cls, v: Optional[str]) -> Optional[str]:
        return validate_email_format(v)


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
    changes = data.model_dump(exclude_unset=True)
    if "tax_code" in changes:  # 409 TAX_CODE_LOCKED once the store has an ACCEPTED e-invoice registration
        await ensure_tax_code_unlocked(db, store.id, changes["tax_code"])
    for field, value in changes.items():
        setattr(store, field, value)
    audit(db, store_id=store.id, user_id=user.id, module="STORE", action="UPDATE",
          entity="Store", entity_id=store.id, summary="Cập nhật thông tin cửa hàng")
    await db.commit()
    await db.refresh(store)
    return StoreOut.model_validate(store)


@router.get("/settings", summary="Cấu hình cửa hàng")
async def get_settings(user: CurrentUser, db: DbSession):
    store = await _store(db, user)
    return {**DEFAULT_SETTINGS, **(store.settings or {})}


@router.put("/settings", summary="Cập nhật khóa cấu hình (kiểm giá trị)")
async def put_settings(body: dict[str, Any], user: Manager, db: DbSession):
    fields = []
    for key, value in body.items():
        rule = SETTING_RULES.get(key)
        if rule is None:
            fields.append({"field": key, "message": "unknown_key"})
            continue
        types, minimum = rule
        types_tuple = types if isinstance(types, tuple) else (types,)
        # bool is an int subclass: reject it for numeric keys, accept it only where bool is declared.
        if (isinstance(value, bool) and bool not in types_tuple) or not isinstance(value, types_tuple):
            fields.append({"field": key, "message": "invalid_type"})
        elif minimum is not None and isinstance(value, (int, float)) and value < minimum:
            fields.append({"field": key, "message": f"min_{minimum}"})
    if fields:
        raise AppError("VALIDATION_FAILED", "Cấu hình không hợp lệ", 400, {"fields": fields})
    store = await _store(db, user)
    store.settings = {**(store.settings or {}), **body}
    audit(db, store_id=store.id, user_id=user.id, module="STORE", action="UPDATE",
          entity="Store.settings", entity_id=store.id, summary=f"Cập nhật cấu hình: {', '.join(body)}")
    await db.commit()
    return {**DEFAULT_SETTINGS, **store.settings}
