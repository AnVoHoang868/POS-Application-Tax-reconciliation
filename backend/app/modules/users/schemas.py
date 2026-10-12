from __future__ import annotations

import uuid
from typing import Optional

from pydantic import BaseModel, Field, field_validator

from app.core.security import validate_email_format, validate_vietnam_phone
from app.db.enum import UserRole


class PermissionOverrides(BaseModel):
    grant: list[str] = []
    revoke: list[str] = []


class UserCreateRequest(BaseModel):
    full_name: str = Field(..., min_length=2, max_length=255)
    email: str = Field(..., max_length=255)
    username: str = Field(..., min_length=2, max_length=100)
    role: UserRole = UserRole.STAFF
    password: str
    phone: Optional[str] = Field(default=None, max_length=20)
    permissions: Optional[PermissionOverrides] = None

    @field_validator("email")
    @classmethod
    def _email(cls, v: str) -> str:
        out = validate_email_format(v)
        if out is None:
            raise ValueError("Email là bắt buộc")
        return out

    @field_validator("phone")
    @classmethod
    def _phone(cls, v: Optional[str]) -> Optional[str]:
        return validate_vietnam_phone(v)


class UserUpdateRequest(BaseModel):
    full_name: Optional[str] = Field(default=None, min_length=2, max_length=255)
    email: Optional[str] = Field(default=None, max_length=255)
    phone: Optional[str] = Field(default=None, max_length=20)
    role: Optional[UserRole] = None
    permissions: Optional[PermissionOverrides] = None

    @field_validator("email")
    @classmethod
    def _email(cls, v: Optional[str]) -> Optional[str]:
        return None if v is None else validate_email_format(v)

    @field_validator("phone")
    @classmethod
    def _phone(cls, v: Optional[str]) -> Optional[str]:
        return validate_vietnam_phone(v)


class LockRequest(BaseModel):
    reason: Optional[str] = Field(default=None, max_length=500)


class ResetPasswordRequest(BaseModel):
    new_password: str
