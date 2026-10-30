"""Phiếu trả hàng M8 (ReturnOrder, ReturnOrderDetail): trả theo hóa đơn gốc, hoàn tiền, nhập lại kho hoặc ghi hủy hỏng.

Thay mô hình cũ gắn với `orders`. Phiếu mang `id` UUIDv7 do máy khách sinh (chống gửi trùng).
`PENDING_APPROVAL`: chưa ghi kho, quỹ, `returned_quantity` (BR-RET-07).
"""
from __future__ import annotations

import uuid
from datetime import datetime, timezone
from decimal import Decimal
from typing import List, Optional, TYPE_CHECKING

from sqlalchemy import (
    BigInteger, Boolean, CheckConstraint, DateTime, ForeignKey, Index, Integer, Numeric, String, Text,
    UniqueConstraint, func,
)
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.core.ids import new_uuid7
from app.db.enum import ReturnStatus
from app.db.session import Base

if TYPE_CHECKING:
    from app.db.models.account import Account
    from app.db.models.customer import Customer
    from app.db.models.invoice import Invoice
    from app.db.models.product import Product
    from app.db.models.store import Store
    from app.db.models.user import User


def _now() -> datetime:
    return datetime.now(timezone.utc)


class ReturnOrder(Base):
    __tablename__ = "return_orders"
    __table_args__ = (
        UniqueConstraint("store_id", "return_code", name="uq_return_orders_store_code"),
        CheckConstraint("total_refund_amount >= 0", name="ck_return_orders_amount"),
        Index("ix_return_orders_store_time", "store_id", "return_time"),
        Index("ix_return_orders_store_invoice", "store_id", "invoice_id"),
        Index("ix_return_orders_store_status", "store_id", "status"),
    )

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=new_uuid7)
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), nullable=False)
    return_code: Mapped[str] = mapped_column(String(50), nullable=False)  # TH000001
    invoice_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("invoices.id"), nullable=False)
    customer_id: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("customers.id"), nullable=True)
    created_by: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id"), nullable=False)
    account_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("accounts.id"), nullable=False)

    # Căn cứ kỳ thuế của khoản hoàn (BR-RET-06): lúc phiếu có hiệu lực (tạo, hoặc duyệt khi phải duyệt)
    return_time: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=_now, nullable=False)
    total_refund_amount: Mapped[int] = mapped_column(BigInteger, default=0, nullable=False)
    refund_method: Mapped[str] = mapped_column(String(30), nullable=False)  # CASH, BANK_TRANSFER
    reason: Mapped[Optional[str]] = mapped_column(Text, nullable=True)
    status: Mapped[str] = mapped_column(String(30), default=ReturnStatus.COMPLETED.value, nullable=False)
    request_hash: Mapped[str] = mapped_column(String(64), nullable=False)

    approved_by: Mapped[Optional[uuid.UUID]] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id"), nullable=True)
    approved_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
    rejected_by: Mapped[Optional[uuid.UUID]] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id"), nullable=True)
    rejected_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
    reject_reason: Mapped[Optional[str]] = mapped_column(Text, nullable=True)

    # Điểm tích lũy đã thu hồi (điểm đã tích từ hóa đơn) / đã hoàn lại (điểm khách đã đổi) khi trả
    loyalty_points_reversed: Mapped[int] = mapped_column(Integer, default=0, server_default="0", nullable=False)
    loyalty_points_restored: Mapped[int] = mapped_column(Integer, default=0, server_default="0", nullable=False)

    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(), default=_now, nullable=False)
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(), default=_now, onupdate=_now, nullable=False)

    store: Mapped[Optional[Store]] = relationship("Store", back_populates="return_orders", lazy="raise")
    account: Mapped[Account] = relationship("Account", back_populates="return_orders", lazy="raise")
    invoice: Mapped[Invoice] = relationship("Invoice", lazy="raise")
    customer: Mapped[Optional[Customer]] = relationship("Customer", lazy="raise")
    creator: Mapped[User] = relationship("User", foreign_keys=[created_by], lazy="raise")
    items: Mapped[List["ReturnOrderDetail"]] = relationship(
        "ReturnOrderDetail", back_populates="return_order", order_by="ReturnOrderDetail.line_no",
        cascade="all, delete-orphan", lazy="raise",
    )


class ReturnOrderDetail(Base):
    """
    Dòng trả. Trả combo: một dòng `COMBO_PARENT` (chỉ để hiển thị, không tính tiền, không ghi kho)
    và các dòng `COMBO_CHILD` mang tiền hoàn và kho theo dòng con của hóa đơn gốc (BR-RET-05).
    """
    __tablename__ = "return_order_details"
    __table_args__ = (
        UniqueConstraint("return_order_id", "line_no", name="uq_return_order_details_line"),
        CheckConstraint("quantity > 0 AND refund_price >= 0 AND amount >= 0", name="ck_return_order_details_values"),
        Index("ix_return_order_details_invoice_detail", "invoice_detail_id"),
    )

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=new_uuid7)
    return_order_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("return_orders.id", ondelete="CASCADE"), nullable=False)
    line_no: Mapped[int] = mapped_column(Integer, nullable=False)
    line_type: Mapped[str] = mapped_column(String(20), default="NORMAL", server_default="NORMAL", nullable=False)
    invoice_detail_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("invoice_details.id"), nullable=False)
    product_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("products.id"), nullable=False)
    batch_id: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("inventory_batches.id"), nullable=True)
    quantity: Mapped[Decimal] = mapped_column(Numeric(18, 3), nullable=False)
    refund_price: Mapped[int] = mapped_column(BigInteger, nullable=False)  # đơn giá hoàn (làm tròn, để hiển thị)
    amount: Mapped[int] = mapped_column(BigInteger, nullable=False)  # tiền hoàn của dòng (tính theo thành tiền sau giảm)
    unit_cost: Mapped[int] = mapped_column(BigInteger, default=0, server_default="0", nullable=False)
    restock: Mapped[bool] = mapped_column(Boolean, default=True, server_default="true", nullable=False)
    serial_number: Mapped[Optional[str]] = mapped_column(String(100), nullable=True)
    reason: Mapped[Optional[str]] = mapped_column(Text, nullable=True)

    return_order: Mapped[ReturnOrder] = relationship("ReturnOrder", back_populates="items", lazy="raise")
    product: Mapped[Product] = relationship("Product", back_populates="return_order_items", lazy="raise")
