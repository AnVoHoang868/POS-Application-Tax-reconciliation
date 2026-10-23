"""Người thao tác, chụp thành giá trị thuần để dùng được sau rollback (đối tượng ORM bị expire)."""
from __future__ import annotations

import uuid
from dataclasses import dataclass

from app.db.enum import UserRole
from app.db.models.user import User
from app.dependencies.auth import permissions_of

# Vai trò xem được hóa đơn của người khác (roadmap 6.5 mục 6): STAFF chỉ thấy hóa đơn của mình
_VIEW_ALL_ROLES = frozenset({UserRole.ADMIN.value, UserRole.MANAGER.value})


@dataclass(frozen=True)
class Actor:
    user_id: uuid.UUID
    store_id: uuid.UUID
    role: str
    permissions: frozenset[str]

    @classmethod
    def from_user(cls, user: User) -> "Actor":
        return cls(user.id, user.store_id, user.role, frozenset(permissions_of(user)))

    def can(self, flag: str) -> bool:
        return flag in self.permissions

    @property
    def can_view_all_invoices(self) -> bool:
        return self.role in _VIEW_ALL_ROLES
