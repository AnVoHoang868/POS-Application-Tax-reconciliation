"""Ảnh chụp đọc nhất quán cho endpoint GET (trang, total, tổng hợp cùng một thời điểm)."""
from __future__ import annotations

from sqlalchemy import text
from sqlalchemy.ext.asyncio import AsyncSession


async def begin_snapshot(db: AsyncSession) -> None:
    """
    Một giao dịch REPEATABLE READ chỉ đọc cho các truy vấn cùng ảnh chụp (ADR M9 6.4, 8.2).
    Giao dịch đã mở bởi bước xác thực chỉ có SELECT: kiểm tra không có đối tượng mới/đã sửa/đã xóa rồi ROLLBACK
    (không phải commit, để một GET không bao giờ ghi gì). Rollback làm hết hiệu lực các đối tượng đã nạp, nên
    người gọi phải đọc store_id... từ `user` TRƯỚC khi gọi hàm này.
    """
    if db.new or db.dirty or db.deleted:
        raise RuntimeError("begin_snapshot: the session has pending writes; a read endpoint must not write")
    await db.rollback()
    await db.execute(text("SET TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY"))
