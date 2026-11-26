"""Buoc 0 cua M11: route /tax/* cu (khong xac thuc, khong loc cua hang) khong duoc mount.

S5: GET/POST /tax/declarations la route moi (co xac thuc, loc cua hang) nen khong con nam trong danh sach nay."""
import pytest
from httpx import AsyncClient


@pytest.mark.parametrize(
    "method,path",
    [
        ("GET", "/api/v1/tax/categories"),
        ("GET", "/api/v1/tax/calculate?period=2026-Q3"),
        ("GET", "/api/v1/tax/declarations/00000000-0000-0000-0000-000000000000/xml"),
    ],
)
async def test_legacy_tax_routes_not_mounted(client: AsyncClient, method: str, path: str):
    res = await client.request(method, path)
    assert res.status_code == 404
