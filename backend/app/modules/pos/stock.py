"""Kho khi bán: khóa dòng, xuất theo lô FEFO (BR-PRD-07) và kiểm tra serial (BR-PRD-09)."""
from __future__ import annotations

import uuid
from datetime import date
from decimal import Decimal
from typing import Iterable, Optional

from sqlalchemy import func, select, tuple_
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError
from app.db.enum import InvoiceStatus
from app.db.models.invoice import Invoice, InvoiceDetail
from app.db.models.product import ComboComponent, InventoryBatch, Product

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
