from __future__ import annotations

import uuid
from typing import List, TYPE_CHECKING
from sqlalchemy import String, BigInteger, ForeignKey
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.db.session import Base

if TYPE_CHECKING:
    from app.db.models.tax import TaxCategory
    from app.db.models.order import OrderItem


class Product(Base):
    """
    Product item in inventory / catalog.
    Price is represented as BIGINT (VNĐ) to prevent floating point inaccuracies.
    Default tax category is DISTRIBUTION_GOODS per Circular 40/2021/TT-BTC.
    """
    __tablename__ = "products"

    id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), primary_key=True, default=uuid.uuid4
    )
    sku: Mapped[str] = mapped_column(String(100), unique=True, index=True, nullable=False)
    name: Mapped[str] = mapped_column(String(255), nullable=False)
    price: Mapped[int] = mapped_column(BigInteger, nullable=False)  # Price in VNĐ

    tax_category_id: Mapped[str] = mapped_column(
        String(50), ForeignKey("tax_categories.id"), default="DISTRIBUTION_GOODS", nullable=False
    )

    tax_category: Mapped[TaxCategory] = relationship("TaxCategory", back_populates="products")
    order_items: Mapped[List[OrderItem]] = relationship("OrderItem", back_populates="product")
