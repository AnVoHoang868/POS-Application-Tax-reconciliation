"""Hóa đơn bán hàng M5 (Invoice, InvoiceDetail, InvoicePayment).

Thay thế mô hình `orders / order_items / payments` cũ (vẫn giữ nguyên tới khi M8, M10, M11 chuyển sang
hóa đơn). Bảng thanh toán mới đặt tên `invoice_payments` để không đụng bảng `payments` cũ.
"""
from __future__ import annotations

import uuid
from datetime import datetime, timezone
from decimal import Decimal
from typing import List, Optional

from sqlalchemy import (
    BigInteger, Boolean, CheckConstraint, DateTime, ForeignKey, Index, Integer, Numeric, String, Text,
    UniqueConstraint, func, text,
)
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.core.ids import new_uuid7
from app.db.enum import InvoiceLineType, InvoiceReturnStatus, InvoiceStatus, PaymentStatus
from app.db.session import Base


def _now() -> datetime:
    return datetime.now(timezone.utc)


class Invoice(Base):
    """
    Hóa đơn bán hàng. Khóa chính UUID do máy khách sinh để chống tạo trùng khi gửi lại (BR-POS-10).
    Thanh toán đủ 100%, không công nợ khách. `COMPLETED` không sửa, không hủy (D9, I-14).
    """
    __tablename__ = "invoices"
    __table_args__ = (
        UniqueConstraint("store_id", "invoice_code", name="uq_invoices_store_code"),
        CheckConstraint(
            "total_amount >= 0 AND discount_amount >= 0 AND payment_amount >= 0 "
            "AND discount_amount = voucher_discount_amount + manual_discount_amount + loyalty_discount_amount "
            "AND payment_amount = total_amount - discount_amount",
            name="ck_invoices_amounts",
        ),
        CheckConstraint("paid_amount >= 0 AND paid_amount <= payment_amount", name="ck_invoices_paid"),
        Index("ix_invoices_store_completed", "store_id", "completed_at"),
        Index("ix_invoices_store_status", "store_id", "status"),
        Index("ix_invoices_store_customer", "store_id", "customer_id"),
        Index("ix_invoices_store_creator", "store_id", "created_by"),
        Index("ix_invoices_pending_expiry", "pending_expires_at",
              postgresql_where=text("status = 'PENDING_PAYMENT'")),
        # M6: tra cứu mã hóa đơn không phân biệt hoa thường
        Index("ix_invoices_store_code_lower", "store_id", text("lower(invoice_code)")),
    )

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True)
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), nullable=False)
    invoice_code: Mapped[str] = mapped_column(String(100), nullable=False)  # HD-YYYYMMDD-0001, cấp khi chốt đơn
    device_id: Mapped[Optional[str]] = mapped_column(String(100), nullable=True)
    created_by: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id"), nullable=False)
    customer_id: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("customers.id"), nullable=True
    )
    voucher_id: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("vouchers.id"), nullable=True
    )
    voucher_code_snapshot: Mapped[Optional[str]] = mapped_column(String(100), nullable=True)

    created_time: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=_now, nullable=False)
    completed_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
    pending_expires_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
    cancelled_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
    cancelled_by: Mapped[Optional[uuid.UUID]] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id"), nullable=True)
    cancel_reason: Mapped[Optional[str]] = mapped_column(Text, nullable=True)

    total_amount: Mapped[int] = mapped_column(BigInteger, default=0, server_default="0", nullable=False)
    voucher_discount_amount: Mapped[int] = mapped_column(BigInteger, default=0, server_default="0", nullable=False)
    manual_discount_amount: Mapped[int] = mapped_column(BigInteger, default=0, server_default="0", nullable=False)
    loyalty_discount_amount: Mapped[int] = mapped_column(BigInteger, default=0, server_default="0", nullable=False)
    discount_amount: Mapped[int] = mapped_column(BigInteger, default=0, server_default="0", nullable=False)
    payment_amount: Mapped[int] = mapped_column(BigInteger, default=0, server_default="0", nullable=False)
    paid_amount: Mapped[int] = mapped_column(BigInteger, default=0, server_default="0", nullable=False)
    loyalty_points_earned: Mapped[int] = mapped_column(Integer, default=0, server_default="0", nullable=False)
    loyalty_points_redeemed: Mapped[int] = mapped_column(Integer, default=0, server_default="0", nullable=False)

    status: Mapped[str] = mapped_column(
        String(30), default=InvoiceStatus.PENDING_PAYMENT.value, server_default=InvoiceStatus.PENDING_PAYMENT.value, nullable=False
    )
    return_status: Mapped[str] = mapped_column(
        String(20), default=InvoiceReturnStatus.NONE.value, server_default=InvoiceReturnStatus.NONE.value, nullable=False
    )
    manual_discount_reason: Mapped[Optional[str]] = mapped_column(Text, nullable=True)
    note: Mapped[Optional[str]] = mapped_column(Text, nullable=True)
    request_hash: Mapped[str] = mapped_column(String(64), nullable=False)  # SHA-256 nội dung request chốt đơn
    # Buyer of the e-invoice (company invoice request). All None = retail sale, issued to "Khách lẻ".
    buyer_type: Mapped[Optional[str]] = mapped_column(String(20), nullable=True)
    buyer_name: Mapped[Optional[str]] = mapped_column(String(255), nullable=True)
    buyer_tax_code: Mapped[Optional[str]] = mapped_column(String(20), nullable=True)
    buyer_address: Mapped[Optional[str]] = mapped_column(String(500), nullable=True)
    buyer_email: Mapped[Optional[str]] = mapped_column(String(255), nullable=True)
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(), default=_now, onupdate=_now, nullable=False
    )

    details: Mapped[List["InvoiceDetail"]] = relationship(
        "InvoiceDetail", back_populates="invoice", order_by="InvoiceDetail.line_no",
        cascade="all, delete-orphan", lazy="raise",
    )
    payments: Mapped[List["InvoicePayment"]] = relationship(
        "InvoicePayment", back_populates="invoice", order_by="InvoicePayment.created_at",
        cascade="all, delete-orphan", lazy="raise",
    )
    creator = relationship("User", foreign_keys=[created_by], lazy="raise")
    customer = relationship("Customer", foreign_keys=[customer_id], lazy="raise")
    # M10: bank lines that brought more than the payment asked for. Only OVERPAID and MANUAL_CONFIRMED rows can have
    # a positive difference (UNDERPAID is negative, UNMATCHED is 0), so the sign alone selects them.
    overpayments = relationship(
        "Reconciliation", primaryjoin="and_(Invoice.id == foreign(Reconciliation.invoice_id), "
                                      "Reconciliation.difference_amount > 0)",
        order_by="Reconciliation.reconciliation_time", viewonly=True, lazy="raise",
    )

    @property
    def is_pending(self) -> bool:
        return self.status == InvoiceStatus.PENDING_PAYMENT.value


class InvoiceDetail(Base):
    """
    Dòng hóa đơn. Dòng hàng thường có thể tách nhiều dòng theo lô (FEFO). Combo: một dòng cha
    (`COMBO_PARENT`, chỉ để hiển thị) và các dòng con (`COMBO_CHILD`, mang doanh thu, thuế, kho).
    """
    __tablename__ = "invoice_details"
    __table_args__ = (
        CheckConstraint("quantity > 0 AND amount >= 0 AND discount_amount >= 0", name="ck_invoice_details_amounts"),
        CheckConstraint("returned_quantity >= 0 AND returned_quantity <= quantity", name="ck_invoice_details_returned"),
        Index("ix_invoice_details_invoice", "invoice_id"),
        Index("ix_invoice_details_product_serial", "product_id", "serial_number"),
        # M6: tra cứu serial không phân biệt hoa thường, không cần biết product_id
        Index("ix_invoice_details_serial_lower", text("lower(serial_number)"),
              postgresql_where=text("serial_number IS NOT NULL")),
    )

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=new_uuid7)
    invoice_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("invoices.id", ondelete="CASCADE"), nullable=False
    )
    line_no: Mapped[int] = mapped_column(Integer, nullable=False)
    line_type: Mapped[str] = mapped_column(String(20), default=InvoiceLineType.NORMAL.value, server_default=InvoiceLineType.NORMAL.value, nullable=False)
    parent_detail_id: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("invoice_details.id", ondelete="CASCADE"), nullable=True
    )
    product_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("products.id"), nullable=False)
    batch_id: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("inventory_batches.id"), nullable=True
    )
    quantity: Mapped[Decimal] = mapped_column(Numeric(18, 3), nullable=False)
    list_price: Mapped[int] = mapped_column(BigInteger, nullable=False)
    selling_price: Mapped[int] = mapped_column(BigInteger, nullable=False)
    price_override_reason: Mapped[Optional[str]] = mapped_column(Text, nullable=True)
    cost_price: Mapped[int] = mapped_column(BigInteger, default=0, server_default="0", nullable=False)
    discount_amount: Mapped[int] = mapped_column(BigInteger, default=0, server_default="0", nullable=False)
    amount: Mapped[int] = mapped_column(BigInteger, nullable=False)  # thành tiền SAU giảm

    tax_category_code: Mapped[str] = mapped_column(String(50), ForeignKey("tax_categories.id"), nullable=False)
    vat_rate_snapshot: Mapped[Decimal] = mapped_column(Numeric(6, 4), nullable=False)
    pit_rate_snapshot: Mapped[Decimal] = mapped_column(Numeric(6, 4), nullable=False)
    # M11: bản chụp lúc bán (sản phẩm ELIGIBLE giảm VAT 20%); không phải trường tiền (I-14)
    vat_reduction_eligible: Mapped[bool] = mapped_column(
        Boolean, default=False, server_default=text("false"), nullable=False)

    serial_number: Mapped[Optional[str]] = mapped_column(String(100), nullable=True)
    warranty_days: Mapped[int] = mapped_column(Integer, default=0, server_default="0", nullable=False)
    warranty_start_date: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
    warranty_end_date: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
    returned_quantity: Mapped[Decimal] = mapped_column(Numeric(18, 3), default=Decimal("0.000"), server_default="0", nullable=False)

    invoice: Mapped[Invoice] = relationship("Invoice", back_populates="details", lazy="raise")
    product = relationship("Product", lazy="raise")


class InvoicePayment(Base):
    """
    Một khoản thanh toán của hóa đơn (chia nhiều phương thức). Khóa chính do máy khách sinh.
    `payment_amount` là số tính vào hóa đơn (đã trừ tiền thừa với tiền mặt).
    """
    __tablename__ = "invoice_payments"
    __table_args__ = (
        CheckConstraint("payment_amount > 0 AND payment_fee >= 0", name="ck_invoice_payments_amounts"),
        Index("ix_invoice_payments_invoice", "invoice_id"),
        Index("ix_invoice_payments_store_status", "store_id", "status"),
        Index("uq_invoice_payments_transfer_code", "store_id", "transfer_code", unique=True,
              postgresql_where=text("transfer_code IS NOT NULL")),
    )

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True)
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), nullable=False)
    invoice_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("invoices.id", ondelete="CASCADE"), nullable=False
    )
    account_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("accounts.id"), nullable=False)
    payment_method: Mapped[str] = mapped_column(String(30), nullable=False)
    payment_amount: Mapped[int] = mapped_column(BigInteger, nullable=False)
    tendered_amount: Mapped[Optional[int]] = mapped_column(BigInteger, nullable=True)
    change_amount: Mapped[Optional[int]] = mapped_column(BigInteger, nullable=True)
    transfer_code: Mapped[Optional[str]] = mapped_column(String(30), nullable=True)
    status: Mapped[str] = mapped_column(String(20), default=PaymentStatus.PENDING.value, server_default=PaymentStatus.PENDING.value, nullable=False)
    confirmation_source: Mapped[Optional[str]] = mapped_column(String(20), nullable=True)
    confirmed_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
    confirmed_by: Mapped[Optional[uuid.UUID]] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id"), nullable=True)
    expires_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
    payment_fee: Mapped[int] = mapped_column(BigInteger, default=0, server_default="0", nullable=False)
    note: Mapped[Optional[str]] = mapped_column(Text, nullable=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=_now, nullable=False)

    invoice: Mapped[Invoice] = relationship("Invoice", back_populates="payments", lazy="raise")
    account = relationship("Account", lazy="raise")
