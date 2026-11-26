"""GET /api/v1/tax/summary: quyền (tax.view, tax.manage), 401, thuê bao EXPIRED chỉ đọc, năm không hợp lệ."""
import pytest

from app.core.config import settings
from tests.helpers import db_execute, ready_staff, register_store

URL = "/api/v1/tax/summary"


@pytest.mark.parametrize("role", ["MANAGER", "STAFF"])
async def test_role_without_flag_is_denied(client, role):
    owner = await register_store(client)
    staff = await ready_staff(client, owner["headers"], role=role)

    res = await client.get(URL, params={"year": 2026}, headers=staff["headers"])

    assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED"


@pytest.mark.parametrize("flag", ["tax.view", "tax.manage"])
async def test_delegated_flag_reads_summary(client, flag):
    owner = await register_store(client)
    staff = await ready_staff(client, owner["headers"], role="STAFF", permissions={"grant": [flag]})

    assert (await client.get(URL, params={"year": 2026}, headers=staff["headers"])).status_code == 200


async def test_missing_token_is_401(client):
    assert (await client.get(URL, params={"year": 2026})).status_code == 401


async def test_expired_subscription_can_still_read_summary(client, monkeypatch):
    monkeypatch.setattr(settings, "ENFORCE_SUBSCRIPTION_READ_ONLY", True)
    owner = await register_store(client)
    await db_execute("UPDATE store_subscriptions SET status = 'EXPIRED' WHERE store_id = :s", s=owner["store_id"])

    assert (await client.get(URL, params={"year": 2026}, headers=owner["headers"])).status_code == 200


@pytest.mark.parametrize("params, status, code", [
    ({"year": 2025}, 400, "TAX_PERIOD_INVALID"),
    ({"year": 2101}, 400, "TAX_PERIOD_INVALID"),
    ({"year": "abc"}, 400, "VALIDATION_FAILED"),
    ({}, 400, "VALIDATION_FAILED"),
])
async def test_invalid_year_is_rejected(client, params, status, code):
    owner = await register_store(client)

    res = await client.get(URL, params=params, headers=owner["headers"])

    assert res.status_code == status and res.json()["code"] == code
