"""Stock ledger summary for the S2d book (spec 7: source is `stock_movements`, written by `post_stock_movement`).

Per product: opening quantity and value (everything before the window), receipts (positive movements) and issues
(negative movements) inside the window. Value of a movement is `quantity x unit_cost`: receipts carry the purchase
cost and issues carry the system moving-average cost at that time (the same cost the sale stored in
`invoice_details.cost_price`), so the signed sum is the book value of the stock and the closing of one window is the
opening of the next. Every product with activity is returned (no SQL limit): the book rounds each product and totals
all of them before it cuts the rows.
"""
from __future__ import annotations

import uuid
from datetime import datetime
from decimal import Decimal

from sqlalchemy import Numeric, cast, func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.db.models.product import Product, StockMovement
from app.modules.tax.collector.books_types import StockBook, StockLine
from app.modules.tax.collector.window import sum_if


async def collect_stock_book(db: AsyncSession, store_id: uuid.UUID, start: datetime, end: datetime) -> StockBook:
    qty, cost = StockMovement.quantity, cast(StockMovement.unit_cost, Numeric(30, 3))
    before, inside = StockMovement.occurred_at < start, StockMovement.occurred_at >= start
    opening_qty, opening_value = sum_if(before, qty), sum_if(before, qty * cost)
    in_qty, in_value = sum_if(inside & (qty > 0), qty), sum_if(inside & (qty > 0), qty * cost)
    out_qty, out_value = sum_if(inside & (qty < 0), -qty), sum_if(inside & (qty < 0), -qty * cost)
    stmt = (
        select(Product.id, Product.sku, Product.name, func.coalesce(Product.unit, ""),
               opening_qty, opening_value, in_qty, in_value, out_qty, out_value)
        .select_from(StockMovement).join(Product, (Product.id == StockMovement.product_id)
                                         & (Product.store_id == store_id))
        .where(StockMovement.store_id == store_id, StockMovement.occurred_at < end)
        .group_by(Product.id, Product.sku, Product.name, Product.unit)
        .having((opening_qty != 0) | (in_qty != 0) | (out_qty != 0))
        .order_by(Product.name, Product.id))
    return StockBook(lines=tuple(StockLine(r[0], r[1], r[2], r[3], *(Decimal(v) for v in r[4:]))
                                 for r in (await db.execute(stmt)).all()))
