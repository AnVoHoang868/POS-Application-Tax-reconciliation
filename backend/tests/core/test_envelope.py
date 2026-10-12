import pytest
from httpx import AsyncClient

from tests.helpers import register_store


@pytest.mark.asyncio
async def test_success_and_error_envelope_shape(client: AsyncClient):
    o = await register_store(client)
    ok = await client.get("/api/v1/auth/me", headers=o["headers"])
    env = ok.envelope
    assert set(env) == {"success", "data", "message", "error", "request_id"}
    assert env["success"] is True and env["error"] is None and env["request_id"]
    assert ok.headers["x-request-id"] == env["request_id"]

    bad = await client.get("/api/v1/auth/me")
    env = bad.envelope
    assert env["success"] is False and env["data"] is None
    assert env["error"]["code"] == "AUTH_TOKEN_INVALID" and env["message"]
    assert env["request_id"]


@pytest.mark.asyncio
async def test_unknown_route_and_validation_use_envelope(client: AsyncClient):
    nf = await client.get("/api/v1/does-not-exist")
    assert nf.status_code == 404 and nf.envelope["error"]["code"] == "NOT_FOUND"
    o = await register_store(client)
    bad_uuid = await client.get("/api/v1/accounts/1", headers=o["headers"])
    assert bad_uuid.status_code == 400
    assert bad_uuid.envelope["error"]["code"] == "VALIDATION_FAILED"
    assert bad_uuid.envelope["error"]["details"]["fields"]


@pytest.mark.asyncio
async def test_health_is_not_wrapped(client: AsyncClient):
    res = await client.get("/health")
    assert res.status_code == 200 and res.envelope is None


@pytest.mark.asyncio
async def test_cursor_pagination_is_opaque_and_walks_all_rows(client: AsyncClient):
    o = await register_store(client)
    for i in range(5):
        r = await client.post("/api/v1/products", headers=o["headers"],
                              json={"sku": f"P{i}_{o['store_id'][:6]}", "name": f"Item {i}", "selling_price": 1000})
        assert r.status_code == 201
    seen, cursor = [], None
    for _ in range(10):
        url = "/api/v1/products?limit=2" + (f"&cursor={cursor}" if cursor else "")
        page = (await client.get(url, headers=o["headers"])).json()
        seen += [p["id"] for p in page["items"]]
        cursor = page["next_cursor"]
        if not cursor:
            break
    assert len(seen) == 5 and len(set(seen)) == 5
    bad = await client.get("/api/v1/products?cursor=%%%", headers=o["headers"])
    assert bad.status_code == 400
