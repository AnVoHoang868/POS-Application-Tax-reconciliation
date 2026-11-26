"""GET /api/v1/tax/rule-sets/current: quyền (tax.view, tax.manage), 401, nội dung, ngày ngoài hiệu lực; cờ quyền M11."""
import pytest
from httpx import AsyncClient

from app.core.permissions import ADMIN_ONLY, ALL_FLAGS, ROLE_DEFAULTS, effective_permissions
from app.services import entitlements
from app.core.errors import AppError
from tests.helpers import ready_staff, register_store

URL = "/api/v1/tax/rule-sets/current"


def test_tax_flags_default_to_admin_and_are_delegable():
    assert "tax.view" in ALL_FLAGS
    assert {"tax.view", "tax.manage"} <= ROLE_DEFAULTS["ADMIN"]
    for role in ("MANAGER", "STAFF"):
        assert not {"tax.view", "tax.manage"} & ROLE_DEFAULTS[role]
    assert not {"tax.view", "tax.manage"} & ADMIN_ONLY
    assert "tax.view" in effective_permissions("MANAGER", {"grant": ["tax.view"]})


async def test_admin_reads_current_rule_set_with_sources(client: AsyncClient):
    owner = await register_store(client)

    res = await client.get(URL, headers=owner["headers"])

    assert res.status_code == 200, res.text
    body = res.json()
    assert body["code"] == "HKD_2026_V1" and body["status"] == "ACTIVE"
    assert len(body["industries"]) == 6 and len(body["parameters"]) == 8 and len(body["reduction_programs"]) == 2
    assert all(i["pit_source_ref"] and i["verification"] for i in body["industries"])
    assert {i["industry_code"] for i in body["industries"] if i["supported_v1"]} == {"DISTRIBUTION"}
    assert all(p["source_ref"] for p in body["parameters"] + body["reduction_programs"])
    threshold = next(p for p in body["parameters"] if p["code"] == "EXEMPT_THRESHOLD")
    assert threshold["value"] == 1_000_000_000 and threshold["unit"] == "VND"


async def test_explicit_date_selects_rule_set_and_out_of_range_is_404(client: AsyncClient):
    owner = await register_store(client)

    ok = await client.get(URL, params={"date": "2026-03-31"}, headers=owner["headers"])
    assert ok.status_code == 200 and ok.json()["code"] == "HKD_2026_V1"

    bad = await client.get(URL, params={"date": "2025-12-31"}, headers=owner["headers"])
    assert bad.status_code == 404 and bad.json()["code"] == "TAX_RULE_SET_NOT_FOUND"
    assert bad.json()["details"] == {"date": "2025-12-31"}


@pytest.mark.parametrize("role", ["MANAGER", "STAFF"])
async def test_role_without_flag_gets_permission_denied(client: AsyncClient, role: str):
    owner = await register_store(client)
    staff = await ready_staff(client, owner["headers"], role=role)

    res = await client.get(URL, headers=staff["headers"])

    assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED"


@pytest.mark.parametrize("flag", ["tax.view", "tax.manage"])
async def test_manager_delegated_flag_can_read(client: AsyncClient, flag: str):
    owner = await register_store(client)
    manager = await ready_staff(client, owner["headers"], role="MANAGER", permissions={"grant": [flag]})

    res = await client.get(URL, headers=manager["headers"])

    assert res.status_code == 200, res.text


async def test_missing_token_is_401(client: AsyncClient):
    res = await client.get(URL)
    assert res.status_code == 401


async def test_ensure_feature_passes_until_subscription_core_exists():
    await entitlements.ensure_feature(None, None, "TAX_EXPORT")


async def test_ensure_feature_denies_when_plan_lacks_feature(monkeypatch):
    async def basic_plan(db, store_id):
        return frozenset({"POS"})

    monkeypatch.setattr(entitlements, "plan_features", basic_plan)

    with pytest.raises(AppError) as err:
        await entitlements.ensure_feature(None, None, "TAX_EXPORT")
    assert (err.value.code, err.value.status_code, err.value.details) == (
        "ENTITLEMENT_REQUIRED", 403, {"feature": "TAX_EXPORT"})


async def test_ensure_feature_is_fail_closed_when_no_plan_is_found(monkeypatch):
    async def no_plan(db, store_id):
        return frozenset()

    monkeypatch.setattr(entitlements, "plan_features", no_plan)

    with pytest.raises(AppError) as err:
        await entitlements.ensure_feature(None, None, "TAX_EXPORT")
    assert err.value.code == "ENTITLEMENT_REQUIRED" and err.value.status_code == 403
