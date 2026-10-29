from __future__ import annotations

import uuid

from datetime import datetime, timezone
from typing import Optional, TYPE_CHECKING
from sqlalchemy import String, BigInteger, Text, DateTime, func, ForeignKey
from sqlalchemy.dialects.postgresql import JSONB, UUID
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.db.session import Base

if TYPE_CHECKING:
    from app.db.models.store import Store
    from app.db.models.user import User


class AuditLog(Base):
    """
    Operation & Activity Audit Log entity (Lịch sử thao tác).
    Tracks user actions for security, traceability, and tax compliance auditing.
    """
    __tablename__ = "audit_logs"

    id: Mapped[int] = mapped_column(BigInteger, primary_key=True, autoincrement=True)
    store_id: Mapped[Optional[uuid.UUID]] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), index=True, nullable=True)
    user_id: Mapped[Optional[uuid.UUID]] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id"), index=True, nullable=True)

    function_module: Mapped[str] = mapped_column(String(100), index=True, nullable=False)
    action_type: Mapped[str] = mapped_column(String(50), index=True, nullable=False)  # CREATE, UPDATE, DELETE, RECONCILE, EXPORT, LOGIN
    target_entity: Mapped[Optional[str]] = mapped_column(String(100), nullable=True)  # e.g. 'Order', 'Product', 'TaxDeclaration'
    target_id: Mapped[Optional[str]] = mapped_column(String(100), nullable=True)

    executed_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        server_default=func.now(),
        default=lambda: datetime.now(timezone.utc),
        nullable=False,
    )
    changes_summary: Mapped[Optional[str]] = mapped_column(Text, nullable=True)
    # M9 (ADR-M9-0001 4.3): trạng thái trước / sau (chỉ khóa đổi) và thiết bị gửi yêu cầu
    before_data: Mapped[Optional[dict]] = mapped_column(JSONB, nullable=True)
    after_data: Mapped[Optional[dict]] = mapped_column(JSONB, nullable=True)
    device_id: Mapped[Optional[str]] = mapped_column(String(100), nullable=True)

    store: Mapped[Optional[Store]] = relationship("Store", back_populates="audit_logs")
    user: Mapped[Optional[User]] = relationship("User", back_populates="audit_logs")
