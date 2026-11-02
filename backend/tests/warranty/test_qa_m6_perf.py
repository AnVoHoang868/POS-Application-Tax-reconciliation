"""QA M6 hiệu năng (AC-M6-53): 10.000 dòng serial, 100 lần mỗi truy vấn, in p50/p95/max. Chạy: pytest -m perf -s."""
import time
from datetime import timedelta

import pytest

from tests.helpers import db_execute
from tests.warranty.w_helpers import API, NOW, SEARCH, Shop, bulk_devices, freeze

pytestmark = [pytest.mark.asyncio, pytest.mark.perf]


@pytest.fixture
async def shop10k(client, monkeypatch):
    freeze(monkeypatch)
    shop = await Shop.create(client, roles=False)
    p = await shop.product()
    await bulk_devices(shop, p, 10_000, start=NOW - timedelta(days=1), per_tick=2)
    k = await shop.customer("Khách QA perf", "0912345678")
    await bulk_devices(shop, p, 50, start=NOW - timedelta(days=2), serial_prefix="KP", customer_id=k["id"])
    for t in ("invoice_details", "invoices", "customers"):
        await db_execute(f"ANALYZE {t}")
    return shop


async def test_m6_br_23_p95_100_runs(shop10k):
    async def run(name, url, params, limit_s, n=100):
        ts = []
        for _ in range(n):
            t0 = time.perf_counter()
            r = await shop10k.client.get(url, params=params, headers=shop10k.admin)
            ts.append(time.perf_counter() - t0)
            assert r.status_code == 200
        ts.sort()
        p50, p95, mx = ts[n // 2], ts[int(n * .95) - 1], ts[-1]
        print(f"PERF {name}: p50={p50*1000:.1f}ms p95={p95*1000:.1f}ms max={mx*1000:.1f}ms (nguong {limit_s*1000:.0f}ms)")
        assert p95 <= limit_s, name
    await run("search serial", SEARCH, {"q": "BULK-77"}, 0.5)
    await run("search serial lower", SEARCH, {"q": "bulk-5000"}, 0.5)
    await run("search ma hoa don", SEARCH, {"q": "bk-nothing"}, 0.5)
    await run("search SDT (50 may)", SEARCH, {"q": "+84 912 345 678", "limit": 50}, 0.5)
    await run("search khong co", SEARCH, {"q": "NOPE-0000"}, 0.5)
    await run("list ACTIVE 50", API, {"status": "ACTIVE", "limit": 50}, 1.0)
    await run("list EXPIRING 50", API, {"status": "EXPIRING", "limit": 50}, 1.0)
    await run("list EXPIRED 50", API, {"status": "EXPIRED", "limit": 50}, 1.0)
    await run("list RETURNED", API, {"status": "RETURNED", "limit": 50}, 1.0)
    await run("list khong status limit 200", API, {"limit": 200}, 1.0)
    await run("list tu-den ngay", API, {"from": "2026-10-01", "to": "2026-10-31", "limit": 50}, 1.0)
