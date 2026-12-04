import re
from unittest.mock import AsyncMock, patch

import pytest
from httpx import AsyncClient

from tests.helpers import create_staff, db_execute, login, register_store

SEND = "app.modules.auth.service.EmailService.send_mail"
NEW_PASSWORD = "NewPass123!"


async def _request_code(client: AsyncClient, email: str) -> str:
    with patch(SEND, new=AsyncMock()) as send:
        r = await client.post("/api/v1/auth/forgot-password", json={"email": email})
        assert r.status_code == 200
        send.assert_awaited_once()
        body = send.call_args.args[2]
    return re.search(r"\b(\d{6})\b", body).group(1)


async def _reset(client: AsyncClient, email: str, code: str, password: str = NEW_PASSWORD):
    return await client.post("/api/v1/auth/reset-password",
                             json={"email": email, "code": code, "new_password": password})


@pytest.mark.asyncio
async def test_reset_password_with_emailed_code_logs_out_old_sessions(client: AsyncClient):
    o = await register_store(client)
    code = await _request_code(client, o["email"].upper())

    # Mã lưu dạng băm, không lưu bản rõ.
    rows = await db_execute("select code_hash from password_reset_codes")
    assert all(code not in r[0] for r in rows)

    ok = await _reset(client, o["email"], code)
    assert ok.status_code == 200, ok.text

    assert (await login(client, o["email"], NEW_PASSWORD)).status_code == 200
    assert (await login(client, o["email"], o["password"])).status_code == 401
    # token cũ mất hiệu lực (token_version tăng)
    assert (await client.get("/api/v1/auth/me", headers=o["headers"])).status_code == 401
    # mã dùng một lần
    again = await _reset(client, o["email"], code, "Another123!")
    assert again.status_code == 400 and again.json()["code"] == "AUTH_RESET_CODE_INVALID"


@pytest.mark.asyncio
async def test_forgot_password_is_silent_for_unknown_staff_and_resend(client: AsyncClient):
    o = await register_store(client)
    staff = await create_staff(client, o["headers"])

    with patch(SEND, new=AsyncMock()) as send:
        for email in ("nobody@test.com", staff["email"]):
            r = await client.post("/api/v1/auth/forgot-password", json={"email": email})
            assert r.status_code == 200
        send.assert_not_awaited()  # email lạ và nhân viên: cùng câu trả lời, không gửi mail

    await _request_code(client, o["email"])
    with patch(SEND, new=AsyncMock()) as send:  # gửi lại trong 60 giây: im lặng
        assert (await client.post("/api/v1/auth/forgot-password", json={"email": o["email"]})).status_code == 200
        send.assert_not_awaited()

    # nhân viên không đặt lại được kể cả khi biết một mã hợp lệ của người khác
    r = await _reset(client, staff["email"], "123456")
    assert r.status_code == 400 and r.json()["code"] == "AUTH_RESET_CODE_INVALID"


@pytest.mark.asyncio
async def test_wrong_code_attempts_are_limited_and_expired_code_rejected(client: AsyncClient):
    o = await register_store(client)
    code = await _request_code(client, o["email"])
    wrong = "000000" if code != "000000" else "111111"

    for _ in range(5):
        r = await _reset(client, o["email"], wrong)
        assert r.status_code == 400 and r.json()["code"] == "AUTH_RESET_CODE_INVALID"
    # đủ 5 lần sai thì mã đúng cũng bị từ chối
    assert (await _reset(client, o["email"], code)).status_code == 400
    assert (await login(client, o["email"], o["password"])).status_code == 200  # mật khẩu cũ còn nguyên

    await db_execute("delete from password_reset_codes")
    await db_execute("update audit_logs set executed_at = now() - interval '2 hours' where action_type = 'REQUEST_PASSWORD_RESET'")
    code = await _request_code(client, o["email"])
    await db_execute("update password_reset_codes set expires_at = now() - interval '1 minute'")
    assert (await _reset(client, o["email"], code)).status_code == 400


@pytest.mark.asyncio
async def test_weak_new_password_keeps_the_code_usable(client: AsyncClient):
    o = await register_store(client)
    code = await _request_code(client, o["email"])

    weak = await _reset(client, o["email"], code, "abc")
    assert weak.status_code == 400 and weak.json()["code"] == "PASSWORD_WEAK"
    ok = await _reset(client, o["email"], code)
    assert ok.status_code == 200, ok.text

    bad_format = await client.post("/api/v1/auth/reset-password",
                                   json={"email": o["email"], "code": "12ab56", "new_password": NEW_PASSWORD})
    assert bad_format.status_code == 400 and bad_format.json()["code"] == "VALIDATION_FAILED"
