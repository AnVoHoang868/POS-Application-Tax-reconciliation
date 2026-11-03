"""M10-1 (security review): `reconciliation.manage` is ADMIN-only and cannot be delegated (ADR-M10-0001 D-11).

A permission override that grants it (an old row, or a direct DB edit) must not give MANAGER / STAFF access.
"""
from __future__ import annotations

import json

import pytest

from app.core.permissions import ADMIN_ONLY, ALL_FLAGS, ROLE_DEFAULTS, effective_permissions, validate_overrides
from tests.helpers import db_execute, ready_staff, register_store

from m10_helpers import counts, upload
from statement_builders import mb_grid, to_xlsx

FLAG = "reconciliation.manage"


class TestFlagRules:
    def test_flag_is_admin_only(self):
        assert FLAG in ADMIN_ONLY and FLAG in ALL_FLAGS

    def test_admin_keeps_it(self):
        assert FLAG in effective_permissions("ADMIN", None)
        assert FLAG in effective_permissions("ADMIN", {"revoke": [FLAG]})   # ADMIN always keeps everything

    @pytest.mark.parametrize("role", ["MANAGER", "STAFF"])
    def test_role_defaults_do_not_include_it(self, role):
        assert FLAG not in ROLE_DEFAULTS[role]

    @pytest.mark.parametrize("role", ["MANAGER", "STAFF"])
    def test_a_grant_override_is_ignored(self, role):
        assert FLAG not in effective_permissions(role, {"grant": [FLAG], "revoke": []})

    def test_new_overrides_cannot_grant_it(self):
        with pytest.raises(ValueError):
            validate_overrides({"grant": [FLAG]})
        assert validate_overrides({"revoke": [FLAG]}) == {"grant": [], "revoke": [FLAG]}


@pytest.mark.parametrize("role", ["MANAGER", "STAFF"])
async def test_users_api_refuses_to_grant_it(client, role):
    owner = await register_store(client, "m10perm")
    user = await ready_staff(client, owner["headers"], role=role, label=role.lower())
    res = await client.patch(f"/api/v1/users/{user['id']}", headers=owner["headers"],
                             json={"permissions": {"grant": [FLAG]}})
    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"


@pytest.mark.parametrize("role", ["MANAGER", "STAFF"])
async def test_granted_by_an_old_row_still_gets_403(client, shop, role):
    store, account, number = shop
    user = await ready_staff(client, store["headers"], role=role, label=role.lower())
    await db_execute("UPDATE users SET permissions = CAST(:p AS jsonb) WHERE id = CAST(:id AS uuid)",
                     p=json.dumps({"grant": [FLAG], "revoke": []}), id=user["id"])
    me = (await client.get("/api/v1/auth/me", headers=user["headers"])).json()
    assert FLAG not in me["permissions"]
    before = await counts()
    res = await upload(client, user["headers"], account["id"], to_xlsx(mb_grid(account=number)))
    assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED"
    assert await counts() == before
