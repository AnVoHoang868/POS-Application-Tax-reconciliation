from uuid import UUID
from typing import List, Optional
from fastapi import HTTPException
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.orm import selectinload

from app.db.models.product import Product
from app.db.models.tax import TaxCategory
from app.modules.products.schemas import ProductCreate, ProductUpdate


class ProductService:
    @staticmethod
    async def list_products(
        db: AsyncSession, limit: int = 50, offset: int = 0
    ) -> List[Product]:
        stmt = (
            select(Product)
            .options(selectinload(Product.tax_category))
            .where(Product.is_deleted.is_(False))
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
            .where(Product.id == product_id, Product.is_deleted.is_(False))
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
            unit=payload.unit,
            barcode=payload.barcode,
            cost_price=payload.cost_price or 0,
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

    @staticmethod
    async def update_product(
        db: AsyncSession, product_id: UUID, payload: ProductUpdate
    ) -> Product:
        product = await db.scalar(
            select(Product)
            .options(selectinload(Product.tax_category))
            .where(Product.id == product_id, Product.is_deleted.is_(False))
        )
        if not product:
            raise HTTPException(status_code=404, detail="Không tìm thấy sản phẩm.")

        # If SKU changed, verify uniqueness
        if payload.sku is not None and payload.sku != product.sku:
            existing_sku = await db.scalar(
                select(Product).where(
                    Product.sku == payload.sku,
                    Product.id != product_id,
                )
            )
            if existing_sku:
                raise HTTPException(
                    status_code=400, detail=f"Mã SKU '{payload.sku}' đã được sử dụng."
                )
            product.sku = payload.sku

        # If tax_category_id changed, verify exists
        if payload.tax_category_id is not None:
            cat = await db.scalar(
                select(TaxCategory).where(TaxCategory.id == payload.tax_category_id)
            )
            if not cat:
                raise HTTPException(
                    status_code=400,
                    detail=f"Danh mục thuế '{payload.tax_category_id}' không tồn tại.",
                )
            product.tax_category_id = payload.tax_category_id

        if payload.name is not None:
            product.name = payload.name
        if payload.price is not None:
            product.price = payload.price
        if payload.cost_price is not None:
            product.cost_price = payload.cost_price
        if payload.unit is not None:
            product.unit = payload.unit
        if payload.barcode is not None:
            product.barcode = payload.barcode
        if payload.status is not None:
            product.status = payload.status

        await db.commit()
        await db.refresh(product)

        loaded = await db.scalar(
            select(Product)
            .options(selectinload(Product.tax_category))
            .where(Product.id == product.id)
        )
        return loaded

    @staticmethod
    async def delete_product(db: AsyncSession, product_id: UUID) -> None:
        product = await db.scalar(
            select(Product).where(Product.id == product_id, Product.is_deleted.is_(False))
        )
        if not product:
            raise HTTPException(status_code=404, detail="Không tìm thấy sản phẩm.")

        # Soft delete
        product.is_deleted = True
        product.status = "INACTIVE"
        await db.commit()

