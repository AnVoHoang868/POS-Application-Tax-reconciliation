"""M9 Thu chi: danh mục thu chi và phiếu chi / phiếu thu khác (ADR-M9-0001, mục 4).

- `expense_categories.id` UUIDv7 do máy chủ sinh; `expenses.id` UUID do máy khách gửi (chống lặp).
- `type` của phiếu suy ra từ danh mục (bất biến), không lưu ở phiếu.
- `expenses.is_tax_deductible` chụp từ danh mục lúc lập phiếu và không bao giờ cập nhật (D-14).
- Phải khớp migration `i3e5a7c9d1f3` (kiểm bằng so lược đồ create_all với alembic upgrade).
"""
from __future__ import annotations

import uuid
from datetime import datetime, timezone
from typing import Optional, List, TYPE_CHECKING

from sqlalchemy import (
    BigInteger, Boolean, CheckConstraint, DateTime, ForeignKey, Index, String, Text, UniqueConstraint,
    func, text,
)
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.core.ids import new_uuid7
from app.core.limits import MAX_MONEY_VND
from app.db.session import Base

if TYPE_CHECKING:
    from app.db.models.store import Store
    from app.db.models.user import User
    from app.db.models.account import Account


class ExpenseCategory(Base):
    """Danh mục thu chi: EXPENSE (khoản chi) hoặc OTHER_INCOME (thu khác). Không có xóa, chỉ INACTIVE."""
    __tablename__ = "expense_categories"
    __table_args__ = (
        CheckConstraint("char_length(btrim(name)) BETWEEN 1 AND 255", name="ck_expense_categories_name"),
        CheckConstraint("type IN ('EXPENSE','OTHER_INCOME')", name="ck_expense_categories_type"),
        CheckConstraint("status IN ('ACTIVE','INACTIVE')", name="ck_expense_categories_status"),
        # D-03: duy nhất theo (cửa hàng, loại, tên không phân biệt hoa thường), tính cả INACTIVE
        Index("uq_expense_categories_store_type_name_ci", "store_id", "type", text("lower(name)"), unique=True),
    )

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=new_uuid7)
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), nullable=False)
    name: Mapped[str] = mapped_column(String(255), nullable=False)
    type: Mapped[str] = mapped_column(String(20), nullable=False)
    is_tax_deductible: Mapped[bool] = mapped_column(Boolean, nullable=False, default=True, server_default=text("true"))
    status: Mapped[str] = mapped_column(String(20), nullable=False, default="ACTIVE", server_default=text("'ACTIVE'"))
    # OTHER_INCOME only (plan M10+M11 section 5): the tax group its vouchers are declared under. NULL = not declared
    # as revenue yet; M11 lists such vouchers as "to review" (OTHER_INCOME_UNCLASSIFIED). Always NULL for EXPENSE.
    tax_category_code: Mapped[Optional[str]] = mapped_column(
        String(50), ForeignKey("tax_categories.id"), nullable=True)
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(),
        default=lambda: datetime.now(timezone.utc), nullable=False,
    )

    store: Mapped[Optional[Store]] = relationship("Store", back_populates="expense_categories")
    expenses: Mapped[List[Expense]] = relationship("Expense", back_populates="category")


class Expense(Base):
    """Phiếu chi / phiếu thu khác. Mỗi phiếu có đúng một dòng sổ cái gốc (I-M9-a); không sửa, chỉ hủy (VOIDED)."""
    __tablename__ = "expenses"
    __table_args__ = (
        UniqueConstraint("store_id", "expense_code", name="uq_expenses_store_code"),
        CheckConstraint(f"amount BETWEEN 1 AND {MAX_MONEY_VND}", name="ck_expenses_amount"),
        CheckConstraint("status IN ('ACTIVE','VOIDED')", name="ck_expenses_status"),
        CheckConstraint(
            "(status = 'VOIDED') = (voided_at IS NOT NULL AND voided_by IS NOT NULL AND void_reason IS NOT NULL)",
            name="ck_expenses_void_fields"),
        # M11 (ADR-M11-0001 3.5): chứng từ để tính chi phí được trừ; bản ghi cũ là NONE (không được trừ)
        CheckConstraint("document_type IN ('HOA_DON','BANG_KE','NONE')", name="ck_expenses_document_type"),
        CheckConstraint("document_type <> 'HOA_DON' OR document_ref IS NOT NULL", name="ck_expenses_document_ref"),
        CheckConstraint("pit_expense_group IN ('A','B','C','D','DD','E','NONE')", name="ck_expenses_pit_expense_group"),
        Index("ix_expenses_store_time", "store_id", text("expense_time DESC"), text("id DESC")),
    )

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True)  # do máy khách sinh
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), nullable=False)
    expense_code: Mapped[str] = mapped_column(String(20), nullable=False)
    category_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("expense_categories.id"), nullable=False)
    account_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("accounts.id"), nullable=False)
    created_by: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id"), nullable=False)
    amount: Mapped[int] = mapped_column(BigInteger, nullable=False)
    expense_time: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)
    is_tax_deductible: Mapped[bool] = mapped_column(Boolean, nullable=False)
    recipient_name: Mapped[Optional[str]] = mapped_column(String(255), nullable=True)
    description: Mapped[Optional[str]] = mapped_column(Text, nullable=True)
    status: Mapped[str] = mapped_column(String(20), nullable=False, default="ACTIVE", server_default=text("'ACTIVE'"))
    voided_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
    voided_by: Mapped[Optional[uuid.UUID]] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id"), nullable=True)
    void_reason: Mapped[Optional[str]] = mapped_column(Text, nullable=True)
    request_hash: Mapped[str] = mapped_column(String(64), nullable=False)
    document_type: Mapped[str] = mapped_column(String(10), nullable=False, default="NONE", server_default=text("'NONE'"))
    document_ref: Mapped[Optional[str]] = mapped_column(String(100), nullable=True)
    pit_expense_group: Mapped[str] = mapped_column(
        String(4), nullable=False, default="NONE", server_default=text("'NONE'"))  # A,B,C,D,DD (Đ),E,NONE
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(),
        default=lambda: datetime.now(timezone.utc), nullable=False,
    )

    store: Mapped[Optional[Store]] = relationship("Store", back_populates="expenses")
    category: Mapped[ExpenseCategory] = relationship("ExpenseCategory", back_populates="expenses")
    account: Mapped[Account] = relationship("Account", back_populates="expenses")
    creator: Mapped[User] = relationship("User", foreign_keys=[created_by])
    voider: Mapped[Optional[User]] = relationship("User", foreign_keys=[voided_by])
