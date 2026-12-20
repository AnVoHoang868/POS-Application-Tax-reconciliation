"""Baseline hardening headers (security/hardening): present on success and error responses, API responses not cacheable."""
import pytest
from httpx import AsyncClient

from tests.helpers import register_store


@pytest.mark.asyncio
async def test_api_responses_carry_security_headers_and_are_not_cacheable(client: AsyncClient):
    o = await register_store(client)
    ok = await client.get("/api/v1/auth/me", headers=o["headers"])
    assert ok.status_code == 200
    assert ok.headers["x-content-type-options"] == "nosniff"
    assert ok.headers["referrer-policy"] == "no-referrer"
    assert ok.headers["x-frame-options"] == "DENY"
    assert ok.headers["cache-control"] == "no-store"


@pytest.mark.asyncio
async def test_error_responses_also_carry_the_headers(client: AsyncClient):
    bad = await client.get("/api/v1/auth/me")  # no token -> 401 envelope
    assert bad.status_code == 401
    assert bad.headers["x-content-type-options"] == "nosniff"
    assert bad.headers["cache-control"] == "no-store"
