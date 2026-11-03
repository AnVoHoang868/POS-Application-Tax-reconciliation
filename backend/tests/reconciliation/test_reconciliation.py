"""Bước 0 của M10 (ADR adr-m10-0001, BR-SEC-04, BR-REC-07).

Route đối soát và webhook SePay cũ đã bị gỡ khỏi ứng dụng: chúng không có đăng nhập, không lọc
theo cửa hàng, và webhook bỏ qua xác thực khi dùng khóa mặc định. Các test cũ kiểm hành vi đó
nên được thay bằng test khẳng định các đường dẫn không còn tồn tại.
"""
import uuid

import pytest
from httpx import AsyncClient

LEGACY_ROUTES = [
    ("POST", "/api/v1/webhooks/sepay"),
    ("GET", "/api/v1/reconciliation/ledgers"),
    ("GET", "/api/v1/reconciliation/exceptions"),
    ("POST", f"/api/v1/reconciliation/exceptions/{uuid.uuid4()}/resolve"),
]


@pytest.mark.asyncio
@pytest.mark.parametrize("method,path", LEGACY_ROUTES)
async def test_m10_step0_legacy_route_is_gone(client: AsyncClient, method: str, path: str):
    res = await client.request(method, path, json={} if method == "POST" else None)
    assert res.status_code == 404, f"{method} {path} -> {res.status_code}"
