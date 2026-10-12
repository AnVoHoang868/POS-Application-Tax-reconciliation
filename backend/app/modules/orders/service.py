import random
import time
from uuid import UUID
from typing import List, Optional
from fastapi import HTTPException
from sqlalchemy import select, desc
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.orm import selectinload

from app.db.models.order import Order, OrderItem
from app.db.models.product import Product
from app.modules.orders.schemas import OrderCreate, VietQRResponse
from app.services.vietqr import generate_vietqr_for_order


def generate_order_code() -> str:
    ts = int(time.time()) % 100000
    rnd = random.randint(10, 99)
    return f"DH{ts:05d}{rnd}"


class OrderService:
    @staticmethod
    async def create_order(db: AsyncSession, payload: OrderCreate) -> Order:
        if not payload.items:
            raise HTTPException(status_code=400, detail="Đơn hàng phải có ít nhất 1 sản phẩm.")

        product_ids = [item.product_id for item in payload.items]
        stmt = (
            select(Product)
            .options(selectinload(Product.tax_category))
            .where(Product.id.in_(product_ids))
        )
        res = await db.execute(stmt)
        products_by_id = {p.id: p for p in res.scalars().all()}

        missing_ids = set(product_ids) - set(products_by_id.keys())
        if missing_ids:
            raise HTTPException(
                status_code=404,
                detail=f"Không tìm thấy sản phẩm với ID: {list(missing_ids)}",
            )

        gross_amount = 0
        order_items: List[OrderItem] = []

        for item in payload.items:
            product = products_by_id[item.product_id]
            item_total = product.selling_price * item.quantity
            gross_amount += item_total

            order_item = OrderItem(
                product_id=product.id,
                quantity=item.quantity,
                unit_price=product.selling_price,
                total_price=item_total,
                tax_category_id=product.tax_category_code,
                vat_rate_snapshot=product.tax_category.vat_rate,
                pit_rate_snapshot=product.tax_category.pit_rate,
            )
            order_items.append(order_item)

        net_payable = max(0, gross_amount - payload.discount_amount)

        order = Order(
            order_code=generate_order_code(),
            source_platform=payload.source_platform,
            status="PENDING",
            gross_amount=gross_amount,
            discount_amount=payload.discount_amount,
            net_payable=net_payable,
            items=order_items,
        )

        db.add(order)
        await db.commit()
        await db.refresh(order)

        # Re-fetch with items loaded
        loaded_order = await db.scalar(
            select(Order).options(selectinload(Order.items)).where(Order.id == order.id)
        )
        return loaded_order

    @staticmethod
    async def list_orders(
        db: AsyncSession,
        status_filter: Optional[str] = None,
        limit: int = 50,
        offset: int = 0,
    ) -> List[Order]:
        query = select(Order).options(selectinload(Order.items)).order_by(desc(Order.created_at))
        if status_filter:
            query = query.where(Order.status == status_filter.upper())
        query = query.limit(limit).offset(offset)
        res = await db.execute(query)
        return list(res.scalars().all())

    @staticmethod
    async def get_by_id(db: AsyncSession, order_id: UUID) -> Optional[Order]:
        return await db.scalar(
            select(Order).options(selectinload(Order.items)).where(Order.id == order_id)
        )

    @staticmethod
    async def get_vietqr(db: AsyncSession, order_id: UUID) -> VietQRResponse:
        order = await db.scalar(select(Order).where(Order.id == order_id))
        if not order:
            raise HTTPException(status_code=404, detail="Không tìm thấy đơn hàng.")
        return VietQRResponse(**generate_vietqr_for_order(order))
