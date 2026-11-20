"""
Provider credentials of a store (ADR-M11-0002 D-0002-03, slice S10b). One row per store at most. `client_secret_enc` is
AES-256-GCM output (nonce 12 bytes || ciphertext || tag 16 bytes) produced by `modules/tax/einvoice/secrets.py`, the ONLY
module allowed to import this model. Must match migration s3c5e7a9b1d3.
"""
import uuid
from datetime import datetime
from typing import Optional

from sqlalchemy import CheckConstraint, ForeignKey, LargeBinary, String
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column

from app.db.mixins import TimestampMixin
from app.db.session import Base


class EinvoiceProviderSecret(Base, TimestampMixin):
    __tablename__ = "einvoice_provider_secrets"
    __table_args__ = (
        CheckConstraint("provider_code IN ('SEPAY')", name="ck_einvoice_provider_secrets_provider"),
        # nonce (12) + GCM tag (16) is the shortest possible ciphertext (empty plaintext)
        CheckConstraint("octet_length(client_secret_enc) >= 28", name="ck_einvoice_provider_secrets_enc_length"),
    )

    store_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("einvoice_provider_configs.store_id"), primary_key=True)
    provider_code: Mapped[str] = mapped_column(String(10), nullable=False)
    client_id: Mapped[str] = mapped_column(String(200), nullable=False)
    client_secret_enc: Mapped[bytes] = mapped_column(LargeBinary, nullable=False)
    key_id: Mapped[str] = mapped_column(String(20), nullable=False)
    updated_by: Mapped[Optional[uuid.UUID]] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id"), nullable=True)

    def __repr__(self) -> str:  # never show the ciphertext or the client id
        return f"<EinvoiceProviderSecret store_id={self.store_id} key_id={self.key_id}>"
