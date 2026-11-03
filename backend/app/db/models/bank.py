"""M10 Đối soát ngân hàng: lần nhập sao kê và giao dịch ngân hàng (ADR-M10-0001 mục 6.1, 6.2).

- `bank_statement_imports.id` = `import_batch_id` máy khách gửi (UUIDv7); lưu để trả lại kết quả cũ (idempotency).
- `bank_transactions` không có `status` (suy từ `reconciliations`), không có `raw_payload` (không lưu dữ liệu thô).
- `counterparty_account` chỉ nhận dạng đã che (`******1234`).
- Phải khớp migration `l6b8d0f2a4c6`.
"""
from __future__ import annotations

import uuid
from datetime import datetime
from typing import Any, Dict, Optional

from sqlalchemy import BigInteger, CheckConstraint, DateTime, ForeignKey, Index, String, Text, UniqueConstraint, text
from sqlalchemy.dialects.postgresql import JSONB, UUID
from sqlalchemy.orm import Mapped, mapped_column

from app.core.ids import new_uuid7
from app.core.limits import MAX_MONEY_VND
from app.db.session import Base


class BankStatementImport(Base):
    """Một lần nhập sao kê đã ghi (kể cả lần mà mọi dòng đều trùng)."""
    __tablename__ = "bank_statement_imports"
    __table_args__ = (
        Index("ix_bank_imports_account_time", "account_id", text("imported_at DESC")),
    )

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True)  # = import_batch_id
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), nullable=False)
    account_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("accounts.id"), nullable=False)
    profile_code: Mapped[str] = mapped_column(String(30), nullable=False)
    request_hash: Mapped[str] = mapped_column(String(64), nullable=False)
    result_summary: Mapped[Dict[str, Any]] = mapped_column(JSONB, nullable=False)
    imported_by: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id"), nullable=False)
    imported_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)


class BankTransaction(Base):
    """Giao dịch ngân hàng (nhập từ sao kê hoặc nhập tay). Số tiền `bigint` VNĐ, thời điểm UTC."""
    __tablename__ = "bank_transactions"
    __table_args__ = (
        UniqueConstraint("account_id", "source_transaction_id", name="uq_bank_txn_account_source"),
        CheckConstraint(f"amount BETWEEN 1 AND {MAX_MONEY_VND}", name="ck_bank_txn_amount"),
        CheckConstraint(
            "counterparty_account IS NULL OR counterparty_account ~ '^\\*{4,}[0-9]{0,4}$'",
            name="ck_bank_txn_counterparty_masked"),
        CheckConstraint("transaction_type IN ('CREDIT','DEBIT')", name="ck_bank_txn_type"),
        CheckConstraint("data_source IN ('STATEMENT_IMPORT','MANUAL')", name="ck_bank_txn_data_source"),
        CheckConstraint(
            "(data_source = 'STATEMENT_IMPORT') = (import_batch_id IS NOT NULL)", name="ck_bank_txn_import_batch"),
        Index("ix_bank_txn_store_time", "store_id", text("transaction_time DESC"), text("id DESC")),
        Index("ix_bank_txn_account_time", "account_id", text("transaction_time DESC")),
        Index("ix_bank_txn_import_batch", "import_batch_id"),
    )

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=new_uuid7)
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), nullable=False)
    account_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("accounts.id"), nullable=False)
    source_transaction_id: Mapped[str] = mapped_column(String(255), nullable=False)
    provider: Mapped[str] = mapped_column(String(30), nullable=False)  # MB, VIETINBANK, GENERIC, MANUAL
    transaction_time: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)  # mốc 1
    imported_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)  # mốc 2
    amount: Mapped[int] = mapped_column(BigInteger, nullable=False)
    balance_after_txn: Mapped[Optional[int]] = mapped_column(BigInteger, nullable=True)  # chỉ để tham khảo (BR-REC-06)
    description: Mapped[Optional[str]] = mapped_column(Text, nullable=True)
    counterparty_name: Mapped[Optional[str]] = mapped_column(String(255), nullable=True)
    counterparty_account: Mapped[Optional[str]] = mapped_column(String(50), nullable=True)  # đã che: ******1234
    transaction_type: Mapped[str] = mapped_column(String(10), nullable=False)
    data_source: Mapped[str] = mapped_column(String(20), nullable=False)
    import_batch_id: Mapped[Optional[uuid.UUID]] = mapped_column(
        UUID(as_uuid=True), ForeignKey("bank_statement_imports.id"), nullable=True)
