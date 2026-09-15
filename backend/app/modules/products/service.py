from uuid import UUID
from typing import List, Optional
from fastapi import HTTPException
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.orm import selectinload

from app.db.models.product import Product
from app.db.models.tax import TaxCategory
from app.modules.products.schemas import ProductCreate


class ProductService:
    @staticmethod
    async def list_products(
        db: AsyncSession, limit: int = 50, offset: int = 0
    ) -> List[Product]:
        stmt = (
            select(Product)
            .options(selectinload(Product.tax_category))
            .limit(limit)
            .offset(offset)
        )
        res = await db.execute(stmt)
        return list(res.scalars().all())

    @staticmethod
    async def get_by_id(db: AsyncSession, product_id: UUID) -> Optional[Product]:
        stmt = (
            select(Product)
            .options(selectinload(Product.tax_category))
            .where(Product.id == product_id)
        )
        return await db.scalar(stmt)

    @staticmethod
    async def create_product(db: AsyncSession, payload: ProductCreate) -> Product:
        # Verify tax category exists
        cat = await db.scalar(
            select(TaxCategory).where(TaxCategory.id == payload.tax_category_id)
        )
        if not cat:
            raise HTTPException(
                status_code=400,
                detail=f"Danh mục thuế '{payload.tax_category_id}' không tồn tại.",
            )

        # Check SKU uniqueness
        existing_sku = await db.scalar(
            select(Product).where(Product.sku == payload.sku)
        )
        if existing_sku:
            raise HTTPException(
                status_code=400, detail=f"Mã SKU '{payload.sku}' đã tồn tại."
            )

        product = Product(
            sku=payload.sku,
            name=payload.name,
            price=payload.price,
            tax_category_id=payload.tax_category_id,
        )
        db.add(product)
        await db.commit()
        await db.refresh(product)

        loaded = await db.scalar(
            select(Product)
            .options(selectinload(Product.tax_category))
            .where(Product.id == product.id)
        )
        return loaded
