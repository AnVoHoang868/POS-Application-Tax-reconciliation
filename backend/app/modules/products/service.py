from __future__ import annotations

import uuid
from decimal import Decimal
from datetime import datetime, timezone
from typing import Optional, List, Dict, Any
from fastapi import HTTPException, status
from sqlalchemy import select, func, or_, and_
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.orm import selectinload

from app.db.models.product import Product, InventoryBatch, StockMovement, ProductImage
from app.db.models.category import Category
from app.db.models.tax import TaxCategory
from app.db.models.user import User
from app.modules.products.schemas import (
    ProductCreate,
    ProductUpdate,
    CategoryCreate,
    CategoryUpdate,
)


class ProductService:
    @staticmethod
    async def list_products(
        db: AsyncSession,
        current_user: User,
        limit: int = 50,
        offset: int = 0,
        keyword: Optional[str] = None,
        category_id: Optional[int] = None,
        business_status: Optional[str] = None,
        low_stock: Optional[bool] = None,
        include_deleted: bool = False,
    ) -> Dict[str, Any]:
        """
        List products for the current user's store with filtering and pagination.
        """
        filters = [Product.store_id == current_user.store_id]

        if not include_deleted:
            filters.append(Product.is_deleted.is_(False))

        if keyword:
            kw = f"%{keyword.strip()}%"
            filters.append(
                or_(
                    Product.name.ilike(kw),
                    Product.sku.ilike(kw),
                    Product.barcode.ilike(kw),
                )
            )

        if category_id is not None:
            filters.append(Product.category_id == category_id)

        if business_status:
            filters.append(Product.business_status == business_status)

        if low_stock:
            filters.append(Product.stock_quantity <= Product.min_stock_alert)

        # Count total
        count_stmt = select(func.count(Product.id)).where(and_(*filters))
        total = (await db.execute(count_stmt)).scalar() or 0

        # Query items
        stmt = (
            select(Product)
            .options(selectinload(Product.tax_category), selectinload(Product.category))
            .where(and_(*filters))
            .order_by(Product.created_at.desc())
            .limit(limit)
            .offset(offset)
        )
        res = await db.execute(stmt)
        items = list(res.scalars().all())

        return {
            "items": items,
            "total": total,
            "limit": limit,
            "offset": offset,
        }

    @staticmethod
    async def get_by_id(
        db: AsyncSession,
        product_id: uuid.UUID,
        current_user: User,
        include_deleted: bool = False,
    ) -> Optional[Product]:
        """
        Get product by ID within current store.
        """
        filters = [
            Product.id == product_id,
            Product.store_id == current_user.store_id,
        ]
        if not include_deleted:
            filters.append(Product.is_deleted.is_(False))

        stmt = (
            select(Product)
            .options(selectinload(Product.tax_category), selectinload(Product.category))
            .where(and_(*filters))
        )
        return await db.scalar(stmt)

    @staticmethod
    async def get_by_barcode(
        db: AsyncSession,
        barcode: str,
        current_user: User,
    ) -> Optional[Product]:
        """
        Lookup product by barcode within current store (camera scanning).
        """
        stmt = (
            select(Product)
            .options(selectinload(Product.tax_category), selectinload(Product.category))
            .where(
                Product.barcode == barcode.strip(),
                Product.store_id == current_user.store_id,
                Product.is_deleted.is_(False),
            )
        )
        return await db.scalar(stmt)

    @staticmethod
    async def create_product(
        db: AsyncSession,
        current_user: User,
        payload: ProductCreate,
    ) -> Product:
        """
        Create a new product scoped to the current user's store.
        Auto-generates SKU if not provided. Enforces unique SKU & Barcode per store.
        Initializes stock via StockMovement if stock_quantity > 0.
        """
        # 1. Verify Tax Category
        cat = await db.scalar(
            select(TaxCategory).where(TaxCategory.id == payload.tax_category_id)
        )
        if not cat:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail=f"Danh mục thuế '{payload.tax_category_id}' không tồn tại.",
            )

        # 2. Check or auto-generate SKU
        sku = payload.sku.strip() if payload.sku and payload.sku.strip() else None
        if not sku:
            count = (
                await db.scalar(
                    select(func.count(Product.id)).where(
                        Product.store_id == current_user.store_id
                    )
                )
                or 0
            )
            sku = f"SP{current_user.store_id:04d}-{count + 1:04d}"

        existing_sku = await db.scalar(
            select(Product).where(
                Product.sku == sku,
                Product.store_id == current_user.store_id,
                Product.is_deleted.is_(False),
            )
        )
        if existing_sku:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail=f"Mã SKU '{sku}' đã tồn tại trong cửa hàng.",
            )

        # 3. Check duplicate Barcode if provided
        barcode = payload.barcode.strip() if payload.barcode and payload.barcode.strip() else None
        if barcode:
            existing_barcode = await db.scalar(
                select(Product).where(
                    Product.barcode == barcode,
                    Product.store_id == current_user.store_id,
                    Product.is_deleted.is_(False),
                )
            )
            if existing_barcode:
                raise HTTPException(
                    status_code=status.HTTP_400_BAD_REQUEST,
                    detail=f"Mã vạch '{barcode}' đã tồn tại trong cửa hàng.",
                )

        # 4. Check category exists if provided
        if payload.category_id:
            category_exists = await db.scalar(
                select(Category).where(
                    Category.id == payload.category_id,
                    Category.store_id == current_user.store_id,
                    Category.is_deleted.is_(False),
                )
            )
            if not category_exists:
                raise HTTPException(
                    status_code=status.HTTP_400_BAD_REQUEST,
                    detail=f"Nhóm danh mục '{payload.category_id}' không tồn tại.",
                )

        initial_stock = payload.stock_quantity or Decimal("0.000")

        product = Product(
            store_id=current_user.store_id,
            category_id=payload.category_id,
            sku=sku,
            barcode=barcode,
            name=payload.name.strip(),
            unit=payload.unit.strip() if payload.unit else "cái",
            cost_price=payload.cost_price or 0,
            price=payload.price,
            stock_quantity=initial_stock,
            min_stock_alert=payload.min_stock_alert or Decimal("0.000"),
            tax_category_id=payload.tax_category_id,
            track_warranty=payload.track_warranty or False,
            warranty_days=payload.warranty_days or 0,
            track_expiry=payload.track_expiry or False,
            status=payload.status or "ACTIVE",
            business_status=payload.business_status or "ON_SALE",
            is_deleted=False,
        )
        db.add(product)
        await db.flush()

        # If opening stock > 0, record initial stock movement ledger (Invariant I-01)
        if initial_stock > 0:
            stock_movement = StockMovement(
                store_id=current_user.store_id,
                product_id=product.id,
                movement_type="ADJUST_IN",
                quantity=initial_stock,
                balance_after=initial_stock,
                unit_cost=payload.cost_price or 0,
                ref_type="MANUAL",
                created_by=current_user.id,
            )
            db.add(stock_movement)

        await db.commit()
        await db.refresh(product)

        return await ProductService.get_by_id(db, product.id, current_user)

    @staticmethod
    async def update_product(
        db: AsyncSession,
        product_id: uuid.UUID,
        current_user: User,
        payload: ProductUpdate,
    ) -> Product:
        """
        Update an existing product.
        """
        product = await db.scalar(
            select(Product)
            .options(selectinload(Product.tax_category), selectinload(Product.category))
            .where(
                Product.id == product_id,
                Product.store_id == current_user.store_id,
                Product.is_deleted.is_(False),
            )
        )
        if not product:
            raise HTTPException(
                status_code=status.HTTP_404_NOT_FOUND,
                detail="Không tìm thấy sản phẩm trong cửa hàng.",
            )

        # SKU check
        if payload.sku is not None and payload.sku.strip() != product.sku:
            new_sku = payload.sku.strip()
            existing_sku = await db.scalar(
                select(Product).where(
                    Product.sku == new_sku,
                    Product.store_id == current_user.store_id,
                    Product.id != product_id,
                    Product.is_deleted.is_(False),
                )
            )
            if existing_sku:
                raise HTTPException(
                    status_code=status.HTTP_400_BAD_REQUEST,
                    detail=f"Mã SKU '{new_sku}' đã được sử dụng.",
                )
            product.sku = new_sku

        # Barcode check
        if payload.barcode is not None and payload.barcode.strip() != (product.barcode or ""):
            new_bar = payload.barcode.strip()
            existing_bar = await db.scalar(
                select(Product).where(
                    Product.barcode == new_bar,
                    Product.store_id == current_user.store_id,
                    Product.id != product_id,
                    Product.is_deleted.is_(False),
                )
            )
            if existing_bar:
                raise HTTPException(
                    status_code=status.HTTP_400_BAD_REQUEST,
                    detail=f"Mã vạch '{new_bar}' đã được sử dụng.",
                )
            product.barcode = new_bar

        # Tax Category check
        if payload.tax_category_id is not None:
            cat = await db.scalar(
                select(TaxCategory).where(TaxCategory.id == payload.tax_category_id)
            )
            if not cat:
                raise HTTPException(
                    status_code=status.HTTP_400_BAD_REQUEST,
                    detail=f"Danh mục thuế '{payload.tax_category_id}' không tồn tại.",
                )
            product.tax_category_id = payload.tax_category_id

        if payload.name is not None:
            product.name = payload.name.strip()
        if payload.price is not None:
            product.price = payload.price
        if payload.cost_price is not None:
            product.cost_price = payload.cost_price
        if payload.stock_quantity is not None:
            product.stock_quantity = payload.stock_quantity
        if payload.unit is not None:
            product.unit = payload.unit.strip()
        if payload.category_id is not None:
            product.category_id = payload.category_id
        if payload.min_stock_alert is not None:
            product.min_stock_alert = payload.min_stock_alert
        if payload.track_warranty is not None:
            product.track_warranty = payload.track_warranty
        if payload.warranty_days is not None:
            product.warranty_days = payload.warranty_days
        if payload.track_expiry is not None:
            product.track_expiry = payload.track_expiry
        if payload.status is not None:
            product.status = payload.status
        if payload.business_status is not None:
            product.business_status = payload.business_status

        product.updated_at = datetime.now(timezone.utc)
        await db.commit()

        return await ProductService.get_by_id(db, product.id, current_user)

    @staticmethod
    async def delete_product(
        db: AsyncSession,
        product_id: uuid.UUID,
        current_user: User,
    ) -> None:
        """
        Soft delete a product.
        """
        product = await db.scalar(
            select(Product).where(
                Product.id == product_id,
                Product.store_id == current_user.store_id,
                Product.is_deleted.is_(False),
            )
        )
        if not product:
            raise HTTPException(
                status_code=status.HTTP_404_NOT_FOUND,
                detail="Không tìm thấy sản phẩm trong cửa hàng.",
            )

        product.is_deleted = True
        product.status = "INACTIVE"
        product.updated_at = datetime.now(timezone.utc)
        await db.commit()

    @staticmethod
    async def restore_product(
        db: AsyncSession,
        product_id: uuid.UUID,
        current_user: User,
    ) -> Product:
        """
        Restore a soft-deleted product.
        """
        product = await db.scalar(
            select(Product).where(
                Product.id == product_id,
                Product.store_id == current_user.store_id,
            )
        )
        if not product:
            raise HTTPException(
                status_code=status.HTTP_404_NOT_FOUND,
                detail="Không tìm thấy sản phẩm trong cửa hàng.",
            )

        product.is_deleted = False
        product.status = "ACTIVE"
        product.updated_at = datetime.now(timezone.utc)
        await db.commit()

        return await ProductService.get_by_id(db, product.id, current_user)


class CategoryService:
    @staticmethod
    async def list_categories(
        db: AsyncSession,
        current_user: User,
    ) -> List[Category]:
        stmt = (
            select(Category)
            .where(
                Category.store_id == current_user.store_id,
                Category.is_deleted.is_(False),
            )
            .order_by(Category.name.asc())
        )
        res = await db.execute(stmt)
        return list(res.scalars().all())

    @staticmethod
    async def create_category(
        db: AsyncSession,
        current_user: User,
        payload: CategoryCreate,
    ) -> Category:
        category = Category(
            store_id=current_user.store_id,
            name=payload.name.strip(),
            description=payload.description.strip() if payload.description else None,
            status="ACTIVE",
            is_deleted=False,
        )
        db.add(category)
        await db.commit()
        await db.refresh(category)
        return category

    @staticmethod
    async def update_category(
        db: AsyncSession,
        category_id: int,
        current_user: User,
        payload: CategoryUpdate,
    ) -> Category:
        category = await db.scalar(
            select(Category).where(
                Category.id == category_id,
                Category.store_id == current_user.store_id,
                Category.is_deleted.is_(False),
            )
        )
        if not category:
            raise HTTPException(
                status_code=status.HTTP_404_NOT_FOUND,
                detail="Không tìm thấy danh mục trong cửa hàng.",
            )

        if payload.name is not None:
            category.name = payload.name.strip()
        if payload.description is not None:
            category.description = payload.description.strip()
        if payload.status is not None:
            category.status = payload.status

        category.updated_at = datetime.now(timezone.utc)
        await db.commit()
        await db.refresh(category)
        return category

    @staticmethod
    async def delete_category(
        db: AsyncSession,
        category_id: int,
        current_user: User,
    ) -> None:
        category = await db.scalar(
            select(Category).where(
                Category.id == category_id,
                Category.store_id == current_user.store_id,
                Category.is_deleted.is_(False),
            )
        )
        if not category:
            raise HTTPException(
                status_code=status.HTTP_404_NOT_FOUND,
                detail="Không tìm thấy danh mục trong cửa hàng.",
            )

        # Check if any active products belong to this category (CATEGORY_NOT_EMPTY)
        product_count = (
            await db.scalar(
                select(func.count(Product.id)).where(
                    Product.category_id == category_id,
                    Product.store_id == current_user.store_id,
                    Product.is_deleted.is_(False),
                )
            )
            or 0
        )
        if product_count > 0:
            raise HTTPException(
                status_code=422,
                detail=f"Không thể xóa danh mục đang có {product_count} sản phẩm trực thuộc.",
            )

        category.is_deleted = True
        category.status = "INACTIVE"
        category.updated_at = datetime.now(timezone.utc)
        await db.commit()


class InventoryBatchService:
    @staticmethod
    async def list_batches(
        db: AsyncSession,
        product_id: uuid.UUID,
        current_user: User,
        only_available: bool = True,
    ) -> List[InventoryBatch]:
        """
        List batches for product sorted by expiry date ascending (FEFO).
        """
        filters = [
            InventoryBatch.product_id == product_id,
            InventoryBatch.store_id == current_user.store_id,
        ]
        if only_available:
            filters.append(InventoryBatch.quantity > 0)

        stmt = (
            select(InventoryBatch)
            .where(and_(*filters))
            .order_by(InventoryBatch.expiry_date.asc())
        )
        res = await db.execute(stmt)
        return list(res.scalars().all())


class StockMovementService:
    @staticmethod
    async def list_stock_movements(
        db: AsyncSession,
        product_id: uuid.UUID,
        current_user: User,
        limit: int = 50,
        offset: int = 0,
        movement_type: Optional[str] = None,
    ) -> Dict[str, Any]:
        """
        List append-only stock movement ledger for product.
        """
        filters = [
            StockMovement.product_id == product_id,
            StockMovement.store_id == current_user.store_id,
        ]
        if movement_type:
            filters.append(StockMovement.movement_type == movement_type)

        count_stmt = select(func.count(StockMovement.id)).where(and_(*filters))
        total = (await db.execute(count_stmt)).scalar() or 0

        stmt = (
            select(StockMovement)
            .where(and_(*filters))
            .order_by(StockMovement.occurred_at.desc())
            .limit(limit)
            .offset(offset)
        )
        res = await db.execute(stmt)
        items = list(res.scalars().all())

        return {
            "items": items,
            "total": total,
        }
