"""Kho khi bán: khóa dòng, xuất theo lô FEFO (BR-PRD-07) và kiểm tra serial (BR-PRD-09)."""
from __future__ import annotations

import uuid
from datetime import date
from decimal import ROUND_FLOOR, Decimal
from typing import Iterable, Optional

from sqlalchemy import func, select, tuple_
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError
from app.db.enum import InvoiceStatus, ProductBusinessStatus, ProductType
from app.db.models.invoice import Invoice, InvoiceDetail
from app.db.models.product import ComboComponent, InventoryBatch, Product
from app.modules.pos.pricing import QUANTITY_SCALE

StockPiece = tuple[Optional[InventoryBatch], Decimal]


async def combo_components(
    db: AsyncSession, combo_ids: Iterable[uuid.UUID]
) -> dict[uuid.UUID, list[ComboComponent]]:
    ids = list(set(combo_ids))
    if not ids:
        return {}
    rows = (await db.execute(
        select(ComboComponent).where(ComboComponent.parent_product_id.in_(ids)).order_by(ComboComponent.id)
    )).scalars().all()
    grouped: dict[uuid.UUID, list[ComboComponent]] = {}
    for row in rows:
        grouped.setdefault(row.parent_product_id, []).append(row)
    return grouped


async def lock_products(
    db: AsyncSession, store_id: uuid.UUID, product_ids: Iterable[uuid.UUID]
) -> dict[uuid.UUID, Product]:
    """Khóa sản phẩm theo thứ tự id tăng dần (cùng thứ tự với phiếu nhập) để không bế tắc."""
    ids = sorted(set(product_ids), key=str)
    if not ids:
        return {}
    rows = await db.execute(
        select(Product)
        .where(Product.id.in_(ids), Product.store_id == store_id)
        .order_by(Product.id)
        .with_for_update()
        .execution_options(populate_existing=True)
    )
    return {p.id: p for p in rows.scalars().all()}


async def lock_batches_of_products(
    db: AsyncSession, store_id: uuid.UUID, product_ids: Iterable[uuid.UUID]
) -> dict[uuid.UUID, list[InventoryBatch]]:
    """Khóa mọi lô còn hàng của các sản phẩm theo dõi hạn dùng, theo thứ tự (product_id, batch_code)."""
    ids = list(set(product_ids))
    if not ids:
        return {}
    rows = await db.execute(
        select(InventoryBatch)
        .where(InventoryBatch.store_id == store_id, InventoryBatch.product_id.in_(ids),
               InventoryBatch.quantity > 0)
        .order_by(InventoryBatch.product_id, InventoryBatch.batch_code)
        .with_for_update()
        .execution_options(populate_existing=True)
    )
    grouped: dict[uuid.UUID, list[InventoryBatch]] = {}
    for batch in rows.scalars().all():
        grouped.setdefault(batch.product_id, []).append(batch)
    return grouped


async def lock_batches_by_id(
    db: AsyncSession, store_id: uuid.UUID, batch_ids: Iterable[uuid.UUID]
) -> dict[uuid.UUID, InventoryBatch]:
    ids = list(set(batch_ids))
    if not ids:
        return {}
    rows = await db.execute(
        select(InventoryBatch)
        .where(InventoryBatch.store_id == store_id, InventoryBatch.id.in_(ids))
        .order_by(InventoryBatch.product_id, InventoryBatch.batch_code)
        .with_for_update()
        .execution_options(populate_existing=True)
    )
    return {b.id: b for b in rows.scalars().all()}


def allocate_stock(
    product: Product, batches: list[InventoryBatch], quantity: Decimal, today: date
) -> list[StockPiece]:
    """
    Chia số lượng bán theo lô. Hàng không theo dõi hạn dùng: một phần không lô (đủ tồn do sổ kho kiểm).
    Hàng có hạn dùng: lô sắp hết hạn xuất trước; lô đã hết hạn không bán (M5-R4).
    """
    if not product.track_expiry:
        return [(None, quantity)]

    sellable = sorted(
        (b for b in batches if b.expiry_date >= today and b.quantity > 0),
        key=lambda b: (b.expiry_date, b.batch_code),
    )
    available = sum((b.quantity for b in sellable), Decimal("0"))
    if available < quantity:
        expired = sum((b.quantity for b in batches if b.expiry_date < today), Decimal("0"))
        if expired > 0:
            raise AppError(
                "PRODUCT_NOT_SELLABLE",
                f"Sản phẩm {product.name} chỉ còn hàng đã hết hạn dùng hoặc không đủ hàng còn hạn.",
                422,
                {"product_id": str(product.id), "reason": "EXPIRED_BATCH", "available": f"{available:.3f}"},
            )
        raise AppError(
            "STOCK_INSUFFICIENT", f"Không đủ tồn kho cho sản phẩm {product.name}.", 422,
            {"product_id": str(product.id), "available": f"{available:.3f}"},
        )

    pieces: list[StockPiece] = []
    remaining = quantity
    for batch in sellable:
        take = min(batch.quantity, remaining)
        pieces.append((batch, take))
        remaining -= take
        if remaining == 0:
            break
    return pieces


async def ensure_serials_available(
    db: AsyncSession, store_id: uuid.UUID, pairs: list[tuple[uuid.UUID, str]]
) -> None:
    """Serial đã bán (hóa đơn chờ hoặc hoàn tất) mà chưa trả thì không bán lại (M5-R5)."""
    if not pairs:
        return
    # Serial comparison ignores case, matching the warranty lookup (M6): "SN-1" and "sn-1" are the same device.
    lowered = [(product_id, serial.lower()) for product_id, serial in pairs]
    sold = (await db.execute(
        select(InvoiceDetail.product_id, InvoiceDetail.serial_number)
        .join(Invoice, Invoice.id == InvoiceDetail.invoice_id)
        .where(
            Invoice.store_id == store_id,
            Invoice.status.in_((InvoiceStatus.PENDING_PAYMENT.value, InvoiceStatus.COMPLETED.value)),
            tuple_(InvoiceDetail.product_id, func.lower(InvoiceDetail.serial_number)).in_(lowered),
            InvoiceDetail.returned_quantity < InvoiceDetail.quantity,
        )
    )).first()
    if sold is not None:
        raise AppError(
            "SERIAL_ALREADY_SOLD", f"Serial {sold.serial_number} đã được bán.", 409,
            {"product_id": str(sold.product_id), "serial": sold.serial_number},
        )


async def sellable_quantities(
    db: AsyncSession, store_id: uuid.UUID, product_ids: Iterable[uuid.UUID], today: date
) -> dict[uuid.UUID, Optional[Decimal]]:
    """
    What a checkout would accept right now for each product of the store, read without locks: for display in the
    product picker only, the checkout checks again under lock. None = no stock limit (service, combo of services).
    Same rules as the checkout: expired batches do not count (M5-R4), and a product or combo component that cannot be
    sold gives 0 (BR-PRD-08). Ids of other stores are left out.
    """
    requested = list(dict.fromkeys(product_ids))
    components = await combo_components(db, requested)
    ids = set(requested) | {c.component_product_id for cs in components.values() for c in cs}
    products = {p.id: p for p in (await db.execute(
        select(Product).where(Product.id.in_(ids), Product.store_id == store_id))).scalars()}
    expiry_ids = [p.id for p in products.values() if p.track_expiry]
    batch_stock = dict((await db.execute(
        select(InventoryBatch.product_id, func.sum(InventoryBatch.quantity))
        .where(InventoryBatch.store_id == store_id, InventoryBatch.product_id.in_(expiry_ids),
               InventoryBatch.quantity > 0, InventoryBatch.expiry_date >= today)
        .group_by(InventoryBatch.product_id))).all()) if expiry_ids else {}

    def sellable(product: Product) -> bool:
        return not product.is_deleted and product.business_status == ProductBusinessStatus.ON_SALE.value

    def own(product: Product) -> Optional[Decimal]:
        if not product.is_inventory_tracked:
            return None
        quantity = batch_stock.get(product.id, Decimal("0")) if product.track_expiry else product.stock_quantity
        return quantity.quantize(QUANTITY_SCALE)

    def combo(product: Product) -> Optional[Decimal]:
        parts = components.get(product.id, [])
        if not parts:
            return Decimal("0.000")
        sets: Optional[Decimal] = None
        for part in parts:
            item = products.get(part.component_product_id)
            if item is None or not sellable(item) or item.track_warranty:
                return Decimal("0.000")  # the checkout refuses the whole combo
            stock = own(item)
            if stock is not None:
                whole = (stock / part.quantity).to_integral_value(rounding=ROUND_FLOOR).quantize(QUANTITY_SCALE)
                sets = whole if sets is None else min(sets, whole)
        return sets

    out: dict[uuid.UUID, Optional[Decimal]] = {}
    for product_id in requested:
        product = products.get(product_id)
        if product is None:
            continue
        if not sellable(product):
            out[product_id] = Decimal("0.000")
        elif product.product_type == ProductType.COMBO.value:
            out[product_id] = combo(product)
        else:
            out[product_id] = own(product)
    return out

