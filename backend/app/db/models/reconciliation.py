"""M10 Kết quả đối soát: mỗi giao dịch tiền vào có đúng một kết quả hiện hành (ADR-M10-0001 mục 6.3, I-M10-1).

Không có `invoice_id` (suy từ `payment_id`), `difference_amount` (= actual - expected, API tính), `created_at`
(= `reconciliation_time`). Phải khớp migration `l6b8d0f2a4c6`.
"""
from __future__ import annotations

import uuid
from datetime import datetime
from typing import Optional

from sqlalchemy import BigInteger, CheckConstraint, DateTime, ForeignKey, Index, String, Text, text
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column

from app.core.ids import new_uuid7
from app.db.session import Base


class Reconciliation(Base):
    __tablename__ = "reconciliations"
    __table_args__ = (
        CheckConstraint(
            "result IN ('MATCHED','UNDERPAID','OVERPAID','UNMATCHED','DUPLICATE','MANUAL_CONFIRMED')",
            name="ck_recon_result"),
        CheckConstraint(
            "discrepancy_reason IS NULL OR discrepancy_reason IN ('NO_CODE','AMBIGUOUS_CODE','MULTIPLE_CODES',"
            "'EXPIRED_PAYMENT','NOT_PENDING','ACCOUNT_MISMATCH','ALREADY_SETTLED')",
            name="ck_recon_discrepancy_reason"),
        CheckConstraint("processing_status IN ('UNHANDLED','RESOLVED','IGNORED')", name="ck_recon_processing_status"),
        CheckConstraint(
            "resolution_action IS NULL OR resolution_action IN ('MATCH_TO_PAYMENT','REFUND_CUSTOMER',"
            "'RECORD_OTHER_INCOME','COLLECT_REMAINDER','IGNORE')",
            name="ck_recon_resolution_action"),
        CheckConstraint(
            "(resolution_action IS NULL) = (processed_at IS NULL) AND (processed_at IS NULL) = (processed_by IS NULL)"
            " AND (processed_at IS NULL) = (resolution_note IS NULL)",
            name="ck_recon_resolution"),
        CheckConstraint(
            "resolution_note IS NULL OR char_length(btrim(resolution_note)) >= 5", name="ck_recon_note_len"),
        Index("uq_recon_bank_txn", "bank_transaction_id", unique=True),
        Index("ix_recon_store_status", "store_id", "processing_status", "result"),
        # Chốt cuối của I-M10-5: một khoản thanh toán chỉ được một giao dịch xác nhận.
        Index("uq_recon_payment_settled", "payment_id", unique=True,
              postgresql_where=text("result IN ('MATCHED','OVERPAID','MANUAL_CONFIRMED')")),
    )

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=new_uuid7)
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), nullable=False)
    bank_transaction_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("bank_transactions.id"), nullable=False)
    payment_id: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("invoice_payments.id"), nullable=True)
    reconciliation_time: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)  # mốc 3
    result: Mapped[str] = mapped_column(String(20), nullable=False)
    discrepancy_reason: Mapped[Optional[str]] = mapped_column(String(30), nullable=True)
    expected_amount: Mapped[int] = mapped_column(BigInteger, nullable=False, default=0, server_default=text("0"))
    actual_amount: Mapped[int] = mapped_column(BigInteger, nullable=False)
    processing_status: Mapped[str] = mapped_column(String(20), nullable=False)
    resolution_action: Mapped[Optional[str]] = mapped_column(String(30), nullable=True)
    resolution_note: Mapped[Optional[str]] = mapped_column(Text, nullable=True)
    processed_by: Mapped[Optional[uuid.UUID]] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id"), nullable=True)
    processed_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)  # mốc 4
    updated_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
