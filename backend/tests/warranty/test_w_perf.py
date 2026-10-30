"""M6 hiệu năng và kế hoạch truy vấn trên 10.000 dòng (AC-M6-53, BR-M6-23).

Đánh dấu `perf`: loại khỏi bộ mặc định (pytest.ini: addopts = -m "not perf"), chạy riêng bằng
    python -m pytest -p no:cacheprovider -q -m perf tests/warranty/test_w_perf.py
EXPLAIN chạy trên CÂU LỆNH THẬT do `service.search_statement` / `service.list_statement` sinh ra (biên dịch bằng
dialect postgresql, literal_binds), không phải SQL viết tay.
"""
import time
import uuid
from datetime import timedelta

import pytest
from sqlalchemy.dialects import postgresql

from app.modules.warranty import service
from app.modules.warranty.rules import WarrantyStatus
from tests.helpers import db_execute
from tests.warranty.w_helpers import API, NOW, SEARCH, Shop, bulk_devices, freeze

pytestmark = [pytest.mark.asyncio, pytest.mark.perf]


def sql_of(statement) -> str:
    return str(statement.compile(dialect=postgresql.dialect(), compile_kwargs={"literal_binds": True}))


async def explain(statement) -> str:
    rows = await db_execute("EXPLAIN " + sql_of(statement).replace(":", "\\:"))
    return "\n".join(r[0] for r in rows)


@pytest.fixture
async def big_shop(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p = await shop.product()
    await bulk_devices(shop, p, 10_000, start=NOW - timedelta(days=1), per_tick=2)  # khách lẻ
    for phone, prefix in (("0912345678", "K1"), ("0987654321", "K2")):
        k = await shop.customer(f"Khách {prefix}", phone)
        await bulk_devices(shop, p, 20, start=NOW - timedelta(days=2), serial_prefix=prefix, customer_id=k["id"])
    for table in ("invoice_details", "invoices", "customers"):
        await db_execute(f"ANALYZE {table}")
    return shop


async def test_search_plan_uses_indexes_never_seq_scans_invoice_details(big_shop):
    store = uuid.UUID(big_shop.store_id)
    serial_plan = await explain(service.search_statement(store, "BULK-77", limit=50))
    assert "Seq Scan on invoice_details" not in serial_plan, serial_plan
    assert "ix_invoice_details_serial_lower" in serial_plan, serial_plan
    assert "ix_invoices_store_code_lower" in serial_plan, serial_plan  # nhánh mã hóa đơn của cùng câu lệnh
    # khách có ít hóa đơn (20 trên 10.000): nhánh SĐT đi theo ix_invoices_store_customer, không quét invoice_details
    phone_plan = await explain(service.search_statement(store, "+84 987 654 321", limit=50))
    assert "Seq Scan on invoice_details" not in phone_plan, phone_plan
    assert "ix_invoices_store_customer" in phone_plan, phone_plan


async def test_list_plan_first_page_walks_completed_at_index(big_shop):
    """Trang đầu không lọc / lọc ACTIVE: đi theo ix_invoices_store_completed (top-N theo ngày bán), không quét
    invoice_details. Các trạng thái chọn lọc cao (EXPIRING, EXPIRED, ...) để bộ lập kế hoạch tự chọn (có thể quét
    tuần tự khi gần như không dòng nào khớp), chỉ kiểm câu lệnh chạy được."""
    store = uuid.UUID(big_shop.store_id)
    for status in (None, WarrantyStatus.ACTIVE):
        plan = await explain(service.list_statement(store, status=status, today=NOW.date(), limit=50))
        assert "Seq Scan on invoice_details" not in plan, (status, plan)
        assert "ix_invoices_store_completed" in plan, (status, plan)
    for status in (WarrantyStatus.EXPIRING, WarrantyStatus.EXPIRED, WarrantyStatus.RETURNED, WarrantyStatus.NO_WARRANTY):
        assert "Limit" in await explain(service.list_statement(store, status=status, today=NOW.date(), limit=50))


async def test_response_time_p95(big_shop):
    async def p95(url, params, n=30):
        times = []
        for _ in range(n):
            t0 = time.perf_counter()
            res = await big_shop.client.get(url, params=params, headers=big_shop.admin)
            times.append(time.perf_counter() - t0)
            assert res.status_code == 200
        return sorted(times)[int(n * 0.95) - 1]

    assert await p95(SEARCH, {"q": "BULK-77"}) <= 0.5
    assert await p95(SEARCH, {"q": "0912345678", "limit": 50}) <= 0.5
    assert await p95(SEARCH, {"q": "BK-nothing"}) <= 0.5
    assert await p95(API, {"status": "ACTIVE", "limit": 50}) <= 1.0
