import pytest
from httpx import AsyncClient

ENVELOPE_KEYS = {"success", "data", "message", "error", "requestId"}


@pytest.mark.asyncio
async def test_success_envelope_and_request_id_echo(client: AsyncClient):
    res = await client.get("/health", headers={"X-Request-ID": "req-abc-123"})
    assert res.status_code == 200
    body = res.json()
    assert set(body) == ENVELOPE_KEYS
    assert body["success"] is True
    assert body["error"] is None
    assert body["data"]["status"] == "healthy"
    assert body["requestId"] == "req-abc-123"
    assert res.headers["X-Request-ID"] == "req-abc-123"


@pytest.mark.asyncio
async def test_generated_request_id_when_missing(client: AsyncClient):
    res = await client.get("/health")
    body = res.json()
    assert body["requestId"]
    assert res.headers["X-Request-ID"] == body["requestId"]


@pytest.mark.asyncio
async def test_auth_required_error_envelope(client: AsyncClient):
    res = await client.get("/api/v1/products")
    assert res.status_code == 401
    body = res.json()
    assert set(body) == ENVELOPE_KEYS
    assert body["success"] is False
    assert body["data"] is None
    assert body["error"]["code"] == "AUTH_REQUIRED"


@pytest.mark.asyncio
async def test_invalid_token_error_code(client: AsyncClient):
    res = await client.get("/api/v1/products", headers={"Authorization": "Bearer not-a-jwt"})
    assert res.status_code == 401
    assert res.json()["error"]["code"] == "AUTH_TOKEN_INVALID"


@pytest.mark.asyncio
async def test_validation_error_envelope(client: AsyncClient):
    res = await client.post("/api/v1/auth/login", json={"username_or_phone": "someone"})
    assert res.status_code == 400
    body = res.json()
    assert body["error"]["code"] == "VALIDATION_FAILED"
    fields = body["error"]["details"]["fields"]
    assert fields == [
        {"field": "password", "location": "body", "message": "Trường này là bắt buộc.", "type": "missing"}
    ]
    assert body["message"] == "password: Trường này là bắt buộc."


@pytest.mark.asyncio
async def test_invalid_credentials_error_code(client: AsyncClient):
    res = await client.post(
        "/api/v1/auth/login",
        json={"username_or_phone": "khong_ton_tai_xyz", "password": "Password123!"},
    )
    assert res.status_code == 401
    assert res.json()["error"]["code"] == "AUTH_INVALID_CREDENTIALS"


@pytest.mark.asyncio
async def test_unknown_route_not_found_envelope(client: AsyncClient):
    res = await client.get("/api/v1/khong-ton-tai")
    assert res.status_code == 404
    body = res.json()
    assert body["error"]["code"] == "NOT_FOUND"
    assert body["message"] == "Không tìm thấy dữ liệu yêu cầu."
