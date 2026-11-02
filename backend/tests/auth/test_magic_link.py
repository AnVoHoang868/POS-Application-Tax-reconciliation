from unittest.mock import AsyncMock, patch

import pytest
from httpx import AsyncClient

from tests.helpers import register_store

SEND = "app.modules.auth.service.EmailService.send_mail"


@pytest.mark.asyncio
async def test_magic_link_login_is_single_use(client: AsyncClient):
    o = await register_store(client)
    with patch(SEND, new=AsyncMock()) as send:
        r = await client.post("/api/v1/auth/magic-link", json={"email": o["email"].upper()})
        assert r.status_code == 200
        send.assert_awaited_once()
        body = send.call_args.args[2]
    assert "/api/v1/auth/magic-link/open?token=" in body
    token = body.split("token=")[1].split()[0]

    # Email lạ: cùng câu trả lời, không gửi mail (không lộ danh sách tài khoản)
    with patch(SEND, new=AsyncMock()) as send:
        r = await client.post("/api/v1/auth/magic-link", json={"email": "nobody@test.com"})
        assert r.status_code == 200
        send.assert_not_awaited()

    # token trong link không dùng được như access token
    as_bearer = await client.get("/api/v1/auth/me", headers={"Authorization": f"Bearer {token}"})
    assert as_bearer.status_code == 401 and as_bearer.json()["code"] == "AUTH_TOKEN_INVALID"
    # gửi lại trong vòng 60 giây: không gửi mail
    with patch(SEND, new=AsyncMock()) as send:
        r = await client.post("/api/v1/auth/magic-link", json={"email": o["email"]})
        assert r.status_code == 200
        send.assert_not_awaited()

    ok = await client.post("/api/v1/auth/magic-link/verify", json={"token": token})
    assert ok.status_code == 200, ok.text
    assert ok.json()["user"]["email"] == o["email"]
    me = await client.get("/api/v1/auth/me", headers={"Authorization": f"Bearer {ok.json()['access_token']}"})
    assert me.status_code == 200

    again = await client.post("/api/v1/auth/magic-link/verify", json={"token": token})
    assert again.status_code == 401 and again.json()["code"] == "AUTH_MAGIC_LINK_INVALID"
    # access token thường không được dùng làm link đăng nhập
    wrong = await client.post("/api/v1/auth/magic-link/verify", json={"token": o["token"]})
    assert wrong.status_code == 401 and wrong.json()["code"] == "AUTH_MAGIC_LINK_INVALID"
    junk = await client.post("/api/v1/auth/magic-link/verify", json={"token": "abc"})
    assert junk.status_code == 401


@pytest.mark.asyncio
async def test_magic_link_open_page_redirects_to_app(client: AsyncClient):
    page = await client.get("/api/v1/auth/magic-link/open", params={"token": "x.y"})
    assert page.status_code == 200 and "text/html" in page.headers["content-type"]
    assert 'url=postax://login?token=x.y' in page.text
