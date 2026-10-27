"""Kiểm tra CHỈ ĐỌC: có sản phẩm (chưa xóa) trùng SKU hoặc barcode khác hoa thường trong cùng cửa hàng không.

Chạy TRƯỚC khi áp dụng migration `h2c4e6a8b0d1` (chỉ mục unique không phân biệt hoa thường, BR-PRD-04).
Chỉ chạy lệnh SELECT, không ghi gì vào cơ sở dữ liệu.

Usage:  python check_product_code_duplicates.py
Mã thoát: 0 = không trùng (có thể migrate); 1 = còn trùng (xem danh sách, xử lý rồi kiểm tra lại).
"""
from __future__ import annotations

import asyncio
import sys

from sqlalchemy import text
from sqlalchemy.ext.asyncio import create_async_engine
from sqlalchemy.pool import NullPool

from app.core.config import settings

_QUERY = """
SELECT p.store_id::text AS store_id, lower(p.{col}) AS code, p.id::text AS product_id, p.name,
       p.{col} AS value, p.created_at
FROM products p
JOIN (
    SELECT store_id, lower({col}) AS code
    FROM products
    WHERE is_deleted = false{extra}
    GROUP BY store_id, lower({col})
    HAVING count(*) > 1
) d ON d.store_id = p.store_id AND d.code = lower(p.{col})
WHERE p.is_deleted = false
ORDER BY p.store_id, lower(p.{col}), p.created_at, p.id
"""


async def _duplicates(conn, col: str, extra: str = "") -> list:
    rows = await conn.execute(text(_QUERY.format(col=col, extra=extra)))
    return rows.fetchall()


def _print(kind: str, rows: list) -> None:
    groups = {(r.store_id, r.code) for r in rows}
    print(f"\n{kind}: {len(groups)} nhóm trùng, {len(rows)} sản phẩm")
    current = None
    for r in rows:
        if (r.store_id, r.code) != current:
            current = (r.store_id, r.code)
            print(f"  cửa hàng {r.store_id}, mã '{r.code}':")
        print(f"    {r.product_id}  {r.value!r}  {r.name!r}  tạo lúc {r.created_at:%Y-%m-%d %H:%M}")


async def main() -> int:
    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    try:
        async with engine.connect() as conn:
            sku = await _duplicates(conn, "sku")
            barcode = await _duplicates(conn, "barcode", " AND barcode IS NOT NULL")
    finally:
        await engine.dispose()
    if not sku and not barcode:
        print("Không có SKU hoặc barcode trùng khác hoa/thường. Có thể chạy migration.")
        return 0
    if sku:
        _print("SKU", sku)
    if barcode:
        _print("Barcode", barcode)
    print("\nXử lý (đổi mã hoặc xóa mềm bản thừa) rồi chạy lại script này trước khi migrate.")
    return 1


if __name__ == "__main__":
    sys.exit(asyncio.run(main()))
