from __future__ import annotations

import uuid

from sqlalchemy import String, BigInteger, ForeignKey
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column

from app.db.session import Base


class DocumentSequence(Base):
    """
    Bộ đếm mã chứng từ theo cửa hàng (PN000001, HD000123...).
    Cấp số bằng INSERT ... ON CONFLICT DO UPDATE ... RETURNING nên không trùng khi tạo đồng thời.
    """
    __tablename__ = "document_sequences"

    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), primary_key=True)
    doc_type: Mapped[str] = mapped_column(String(30), primary_key=True)  # IMPORT_RECEIPT, INVOICE...
    last_value: Mapped[int] = mapped_column(BigInteger, default=0, server_default="0", nullable=False)
