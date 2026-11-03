"""M10 round B2b, group 1: plan feature BANK_RECONCILIATION (M12 `ensure_feature`, ADR P-05, spec 7.7, 11, AC-M10-10, 52).

Matrix (SYSTEM_SPECIFICATION 3.4, `[NHAP]`): TRIAL, STANDARD, PRO have the feature, BASIC does not. Guard order:
401 -> 403 PERMISSION_DENIED -> 403 ENTITLEMENT_REQUIRED -> 403 SUBSCRIPTION_READ_ONLY (writes) -> 400 -> business.
"""
from __future__ import annotations

import uuid

import pytest

from app.core.config import settings
from app.services import subscription
from tests.helpers import ready_staff, register_store

from m10_b2b_helpers import RECON, BANK_TXNS, set_plan
from m10_helpers import counts, upload
from statement_builders import mb_grid, to_xlsx

RANDOM = "00000000-0000-7000-8000-000000000001"
READS = [
    ("GET", f"{RECON}/dashboard"), ("GET", RECON), ("GET", f"{RECON}/unverified-payments"),
    ("GET", f"{RECON}/{RANDOM}"), ("GET", BANK_TXNS),
]


async def call(client, method: str, path: str, headers, shop, *, valid: bool = False):
    account = shop[1]["id"]
    if (method, path) == ("GET", f"{RECON}/import-mapping"):
        return await client.get(path, headers=headers, params={"account_id": account})
    if method == "GET":
        return await client.get(path, headers=headers)
    if path.endswith("/imports"):
        data = to_xlsx(mb_grid(account=shop[2]))
        return await upload(client, headers, account, data, dry_run="true" if valid == "dry" else "false",
                            import_batch_id=uuid.uuid4())
    if path == BANK_TXNS:
        return await client.post(path, headers=headers, json={})          # invalid body: the guard must come first
    if path.endswith("/rematch"):
        return await client.post(path, headers=headers, json={})
    if path.endswith("/resolve"):
        return await client.post(path, headers=headers, json={"action": "IGNORE", "note": "ghi chu thu"})
    if path.endswith("/import-mapping"):
        return await client.put(path, headers=headers, json={"account_id": account, "mapping": {}})
    raise AssertionError(path)


WRITES = [
    ("POST", f"{RECON}/imports"), ("POST", BANK_TXNS), ("POST", f"{RECON}/rematch"),
    ("POST", f"{RECON}/{RANDOM}/resolve"), ("PUT", f"{RECON}/import-mapping"),
]
ALL = READS + [("GET", f"{RECON}/import-mapping")] + WRITES


class TestFeatureMatrix:
    def test_matrix_is_the_ss_matrix(self):
        feature = subscription.BANK_RECONCILIATION
        assert feature == "BANK_RECONCILIATION"
        assert [subscription.plan_features(p) >= {feature} for p in ("TRIAL", "BASIC", "STANDARD", "PRO")] == \
               [True, False, True, True]
        assert subscription.plan_features("UNKNOWN_PLAN") == frozenset()      # unknown plan: refused

    @pytest.mark.parametrize("method,path", ALL)
    async def test_basic_plan_gets_entitlement_required(self, client, shop, method, path):
        await set_plan(shop[0]["store_id"], "BASIC", "ACTIVE")
        before = await counts()
        res = await call(client, method, path, shop[0]["headers"], shop)
        assert res.status_code == 403 and res.json()["code"] == "ENTITLEMENT_REQUIRED", res.text
        assert res.json()["details"] == {"feature": "BANK_RECONCILIATION"}
        assert await counts() == before

    async def test_dry_run_is_blocked_too_for_basic(self, client, shop):
        await set_plan(shop[0]["store_id"], "BASIC", "ACTIVE")
        res = await call(client, "POST", f"{RECON}/imports", shop[0]["headers"], shop, valid="dry")
        assert res.status_code == 403 and res.json()["code"] == "ENTITLEMENT_REQUIRED"

    @pytest.mark.parametrize("plan,status", [("TRIAL", "TRIAL"), ("TRIAL", "ACTIVE"), ("STANDARD", "ACTIVE"),
                                             ("PRO", "ACTIVE")])
    async def test_plans_with_the_feature_are_allowed(self, client, shop, plan, status):
        await set_plan(shop[0]["store_id"], plan, status)
        for method, path in READS:
            res = await call(client, method, path, shop[0]["headers"], shop)
            assert res.status_code != 403, (path, res.text)
        res = await call(client, "GET", f"{RECON}/import-mapping", shop[0]["headers"], shop)
        assert res.status_code == 200 and res.json() is None
        res = await call(client, "POST", f"{RECON}/imports", shop[0]["headers"], shop, valid="dry")
        assert res.status_code == 200, res.text

    async def test_unknown_plan_and_missing_subscription_are_refused(self, client, shop):
        await set_plan(shop[0]["store_id"], "WEIRD", "ACTIVE")
        res = await client.get(f"{RECON}/dashboard", headers=shop[0]["headers"])
        assert res.status_code == 403 and res.json()["code"] == "ENTITLEMENT_REQUIRED"
        from tests.helpers import db_execute
        await db_execute("DELETE FROM store_subscriptions WHERE store_id = CAST(:s AS uuid)", s=shop[0]["store_id"])
        res = await client.get(f"{RECON}/dashboard", headers=shop[0]["headers"])
        assert res.status_code == 403 and res.json()["code"] == "ENTITLEMENT_REQUIRED"

    async def test_default_store_has_the_feature(self, client):
        """A store registered through the API starts on TRIAL, which includes the feature (no old test breaks)."""
        owner = await register_store(client, "m10plan")
        res = await client.get(f"{RECON}/dashboard", headers=owner["headers"])
        assert res.status_code == 200, res.text

    async def test_plan_of_another_store_does_not_leak(self, client, shop):
        other = await register_store(client, "m10other")
        await set_plan(other["store_id"], "BASIC", "ACTIVE")
        res = await client.get(f"{RECON}/dashboard", headers=shop[0]["headers"])
        assert res.status_code == 200                                      # my store is untouched
        res = await client.get(f"{RECON}/dashboard", headers=other["headers"])
        assert res.status_code == 403


class TestGuardOrder:
    @pytest.mark.parametrize("method,path", ALL)
    async def test_no_token_is_401(self, client, shop, method, path):
        res = await call(client, method, path, {}, shop)
        assert res.status_code == 401

    @pytest.mark.parametrize("role", ["MANAGER", "STAFF"])
    @pytest.mark.parametrize("method,path", ALL)
    async def test_permission_comes_before_entitlement(self, client, shop, role, method, path):
        user = await ready_staff(client, shop[0]["headers"], role=role, label=role.lower())
        await set_plan(shop[0]["store_id"], "BASIC", "ACTIVE")
        before = await counts()
        res = await call(client, method, path, user["headers"], shop)
        assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED", res.text
        assert await counts() == before

    async def test_entitlement_comes_before_input_validation(self, client, shop):
        body = {"unknown": 1}
        ok = await client.post(BANK_TXNS, headers=shop[0]["headers"], json=body)
        assert ok.status_code == 400 and ok.json()["code"] == "VALIDATION_FAILED"
        await set_plan(shop[0]["store_id"], "BASIC", "ACTIVE")
        res = await client.post(BANK_TXNS, headers=shop[0]["headers"], json=body)
        assert res.status_code == 403 and res.json()["code"] == "ENTITLEMENT_REQUIRED"

    async def test_basic_beats_expired(self, client, shop, monkeypatch):
        monkeypatch.setattr(settings, "ENFORCE_SUBSCRIPTION_READ_ONLY", True)
        await set_plan(shop[0]["store_id"], "BASIC", "EXPIRED")
        res = await call(client, "POST", f"{RECON}/rematch", shop[0]["headers"], shop)
        assert res.status_code == 403 and res.json()["code"] == "ENTITLEMENT_REQUIRED"


class TestExpiredSubscription:
    """AC-M10-52: reads stay open, every write (and the dry run) is stopped, nothing is written."""

    @pytest.fixture
    async def expired(self, client, shop, monkeypatch):
        monkeypatch.setattr(settings, "ENFORCE_SUBSCRIPTION_READ_ONLY", True)
        await set_plan(shop[0]["store_id"], "TRIAL", "EXPIRED")
        return shop

    @pytest.mark.parametrize("method,path", READS)
    async def test_reads_still_work(self, client, expired, method, path):
        res = await call(client, method, path, expired[0]["headers"], expired)
        assert res.status_code in (200, 404), res.text
        assert res.status_code == 200 or path.endswith(RANDOM)             # only the random id is a legal 404

    async def test_mapping_get_still_works(self, client, expired):
        res = await call(client, "GET", f"{RECON}/import-mapping", expired[0]["headers"], expired)
        assert res.status_code == 200 and res.json() is None

    @pytest.mark.parametrize("method,path", WRITES)
    async def test_writes_are_blocked(self, client, expired, method, path):
        before = await counts()
        res = await call(client, method, path, expired[0]["headers"], expired)
        assert res.status_code == 403 and res.json()["code"] == "SUBSCRIPTION_READ_ONLY", res.text
        assert await counts() == before

    async def test_dry_run_is_blocked(self, client, expired):
        res = await call(client, "POST", f"{RECON}/imports", expired[0]["headers"], expired, valid="dry")
        assert res.status_code == 403 and res.json()["code"] == "SUBSCRIPTION_READ_ONLY"

    async def test_manager_expired_gets_permission_denied_first(self, client, expired):
        manager = await ready_staff(client, expired[0]["headers"], role="MANAGER", label="mgr")
        res = await call(client, "POST", f"{RECON}/rematch", manager["headers"], expired)
        assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED"

    async def test_cancelled_is_read_only_too(self, client, shop, monkeypatch):
        monkeypatch.setattr(settings, "ENFORCE_SUBSCRIPTION_READ_ONLY", True)
        await set_plan(shop[0]["store_id"], "STANDARD", "CANCELLED")
        assert (await client.get(f"{RECON}/dashboard", headers=shop[0]["headers"])).status_code == 200
        res = await call(client, "POST", f"{RECON}/rematch", shop[0]["headers"], shop)
        assert res.status_code == 403 and res.json()["code"] == "SUBSCRIPTION_READ_ONLY"
