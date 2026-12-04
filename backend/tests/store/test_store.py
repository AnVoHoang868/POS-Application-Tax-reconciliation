import pytest
from httpx import AsyncClient

from tests.helpers import ready_staff, register_store


@pytest.mark.asyncio
async def test_store_profile_read_update_and_secrets_hidden(client: AsyncClient):
    o = await register_store(client)
    staff = await ready_staff(client, o["headers"], "STAFF", "viewer")
    got = await client.get("/api/v1/store", headers=staff["headers"])
    assert got.status_code == 200 and got.json()["id"] == o["store_id"]
    assert "webhook_key" not in got.json() and "webhook_secret_hash" not in got.json()

    upd = await client.patch("/api/v1/store", headers=o["headers"], json={
        "name": "Tạp hóa An Vỡ", "tax_code": "0312345678", "business_type": "RETAIL",
        "tax_filing_period": "QUARTER"})
    assert upd.status_code == 200 and upd.json()["tax_filing_period"] == "QUARTER"
    monthly = await client.patch("/api/v1/store", headers=o["headers"], json={"tax_filing_period": "MONTH"})
    assert monthly.status_code == 400  # only quarterly filing is supported
    denied = await client.patch("/api/v1/store", headers=staff["headers"], json={"name": "Hacked"})
    assert denied.status_code == 403
    bad = await client.patch("/api/v1/store", headers=o["headers"], json={"tax_filing_period": "YEAR"})
    assert bad.status_code == 400


@pytest.mark.asyncio
async def test_store_settings_defaults_validation_and_merge(client: AsyncClient):
    o = await register_store(client)
    base = await client.get("/api/v1/store/settings", headers=o["headers"])
    assert base.json()["pending_payment_timeout_minutes"] == 15
    assert base.json()["refund_approval_threshold"] == 0

    ok = await client.put("/api/v1/store/settings", headers=o["headers"],
                          json={"near_expiry_days": 45, "invoice_code_format": "HD{000000}"})
    assert ok.status_code == 200 and ok.json()["near_expiry_days"] == 45
    again = await client.get("/api/v1/store/settings", headers=o["headers"])
    assert again.json()["invoice_code_format"] == "HD{000000}" and again.json()["pending_payment_timeout_minutes"] == 15

    bad = await client.put("/api/v1/store/settings", headers=o["headers"],
                           json={"near_expiry_days": -1, "mystery": 1, "receipt": "not-a-dict"})
    assert bad.status_code == 400
    assert {f["field"] for f in bad.json()["details"]["fields"]} == {"near_expiry_days", "mystery", "receipt"}

    staff = await ready_staff(client, o["headers"], "STAFF", "nope")
    assert (await client.put("/api/v1/store/settings", headers=staff["headers"], json={"near_expiry_days": 1})).status_code == 403
    assert (await client.get("/api/v1/store/settings", headers=staff["headers"])).status_code == 200
