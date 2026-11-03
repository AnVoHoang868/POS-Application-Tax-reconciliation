import uuid

import pytest
from httpx import AsyncClient

from tests.helpers import STRONG, create_staff, db_execute, login, ready_staff, register_store


@pytest.mark.asyncio
async def test_admin_creates_lists_and_reads_staff(client: AsyncClient):
    o = await register_store(client)
    m = await create_staff(client, o["headers"], "MANAGER", "mgr")
    s = await create_staff(client, o["headers"], "STAFF", "st")
    assert m["user"]["role"] == "MANAGER" and "cashbook.write" in m["user"]["permissions"]
    assert "product.write" not in s["user"]["permissions"]

    page = await client.get("/api/v1/users?limit=2", headers=o["headers"])
    assert page.status_code == 200
    d = page.json()
    assert len(d["items"]) == 2 and d["next_cursor"] and d["total"] == 3
    rest = await client.get(f"/api/v1/users?limit=2&cursor={d['next_cursor']}", headers=o["headers"])
    assert len(rest.json()["items"]) == 1 and rest.json()["next_cursor"] is None

    only_staff = await client.get("/api/v1/users?role=STAFF&q=st_", headers=o["headers"])
    assert [u["id"] for u in only_staff.json()["items"]] == [s["id"]]
    one = await client.get(f"/api/v1/users/{s['id']}", headers=o["headers"])
    assert one.json()["email"] == s["email"]


@pytest.mark.asyncio
async def test_user_management_requires_user_manage_flag(client: AsyncClient):
    o = await register_store(client)
    mgr = await ready_staff(client, o["headers"], "MANAGER", "mgr")
    staff = await ready_staff(client, o["headers"], "STAFF", "st")
    for h in (mgr["headers"], staff["headers"]):
        for method, path, body in [("get", "/api/v1/users", None),
                                   ("post", "/api/v1/users", {"full_name": "Zed Zed", "email": "z@test.com",
                                                              "username": "zed", "password": STRONG})]:
            r = await getattr(client, method)(path, headers=h, **({"json": body} if body else {}))
            assert r.status_code == 403 and r.json()["code"] == "PERMISSION_DENIED"
    assert (await client.get("/api/v1/users", headers=o["headers"])).status_code == 200


@pytest.mark.asyncio
async def test_admin_is_protected(client: AsyncClient):
    o = await register_store(client)
    admin_id = o["user"]["id"]
    for path in (f"/api/v1/users/{admin_id}/lock",):
        r = await client.post(path, headers=o["headers"])
        assert r.status_code == 422 and r.json()["code"] == "STAFF_PROTECTED"
    assert (await client.delete(f"/api/v1/users/{admin_id}", headers=o["headers"])).json()["code"] == "STAFF_PROTECTED"
    demote = await client.patch(f"/api/v1/users/{admin_id}", headers=o["headers"], json={"role": "STAFF"})
    assert demote.json()["code"] == "STAFF_PROTECTED"
    second = await client.post("/api/v1/users", headers=o["headers"], json={
        "full_name": "Second Admin", "email": f"a2_{uuid.uuid4().hex[:6]}@test.com",
        "username": "admin2", "role": "ADMIN", "password": STRONG})
    assert second.status_code == 422 and second.json()["code"] == "STAFF_PROTECTED"


@pytest.mark.asyncio
async def test_create_user_validation(client: AsyncClient):
    o = await register_store(client)
    weak = await client.post("/api/v1/users", headers=o["headers"], json={
        "full_name": "Weak One", "email": "weak@test.com", "username": "weak1", "password": "abc"})
    assert weak.json()["code"] == "PASSWORD_WEAK"
    bad_flag = await client.post("/api/v1/users", headers=o["headers"], json={
        "full_name": "Flag One", "email": "flag@test.com", "username": "flag1", "password": STRONG,
        "permissions": {"grant": ["user.manage"]}})
    assert bad_flag.status_code == 400 and bad_flag.json()["code"] == "VALIDATION_FAILED"
    unknown = await client.post("/api/v1/users", headers=o["headers"], json={
        "full_name": "Flag Two", "email": "flag2@test.com", "username": "flag2", "password": STRONG,
        "permissions": {"grant": ["no.such.flag"]}})
    assert unknown.status_code == 400


@pytest.mark.asyncio
async def test_permission_overrides_and_role_change_revoke_tokens(client: AsyncClient):
    o = await register_store(client)
    s = await ready_staff(client, o["headers"], "STAFF", "deleg")
    me = (await client.get("/api/v1/auth/me", headers=s["headers"])).json()
    assert "import.create" not in me["permissions"]

    upd = await client.patch(f"/api/v1/users/{s['id']}", headers=o["headers"],
                             json={"permissions": {"grant": ["import.create"], "revoke": ["return.create"]}})
    assert upd.status_code == 200
    assert "import.create" in upd.json()["permissions"] and "return.create" not in upd.json()["permissions"]
    # permission change bumps token_version: the old token is dead, a fresh login sees new flags
    assert (await client.get("/api/v1/auth/me", headers=s["headers"])).json()["code"] == "AUTH_TOKEN_REVOKED"
    again = await login(client, s["email"], s["password"])
    assert "import.create" in again.json()["user"]["permissions"]

    promote = await client.patch(f"/api/v1/users/{s['id']}", headers=o["headers"], json={"role": "MANAGER"})
    assert promote.json()["role"] == "MANAGER" and "product.write" in promote.json()["permissions"]


@pytest.mark.asyncio
async def test_reset_password_forces_change_and_kills_sessions(client: AsyncClient):
    o = await register_store(client)
    s = await ready_staff(client, o["headers"], "STAFF", "forgot")
    r = await client.post(f"/api/v1/users/{s['id']}/reset-password", headers=o["headers"],
                          json={"new_password": "Reset12345"})
    assert r.status_code == 200 and r.json()["must_change_password"] is True
    assert (await client.get("/api/v1/auth/me", headers=s["headers"])).json()["code"] == "AUTH_TOKEN_REVOKED"
    assert (await login(client, s["email"], s["password"])).status_code == 401
    ok = await login(client, s["email"], "Reset12345")
    assert ok.status_code == 200 and ok.json()["must_change_password"] is True
    weak = await client.post(f"/api/v1/users/{s['id']}/reset-password", headers=o["headers"],
                             json={"new_password": "weak"})
    assert weak.json()["code"] == "PASSWORD_WEAK"


@pytest.mark.asyncio
async def test_soft_delete_blocks_login_and_frees_email(client: AsyncClient):
    o = await register_store(client)
    s = await create_staff(client, o["headers"], "STAFF", "leaver")
    assert (await client.delete(f"/api/v1/users/{s['id']}", headers=o["headers"])).json() == {"deleted": True}
    assert (await login(client, s["email"], s["password"])).status_code == 401
    assert (await client.get(f"/api/v1/users/{s['id']}", headers=o["headers"])).status_code == 404
    # email is reusable once the previous holder is deleted
    again = await client.post("/api/v1/users", headers=o["headers"], json={
        "full_name": "Rehire", "email": s["email"], "username": "rehire", "password": "Temp12345"})
    assert again.status_code == 201


@pytest.mark.asyncio
async def test_tenant_isolation_returns_not_found(client: AsyncClient):
    a = await register_store(client, "a")
    b = await register_store(client, "b")
    victim = await create_staff(client, b["headers"], "STAFF", "victim")
    for method, path in [("get", f"/api/v1/users/{victim['id']}"),
                         ("post", f"/api/v1/users/{victim['id']}/lock"),
                         ("post", f"/api/v1/users/{victim['id']}/unlock"),
                         ("delete", f"/api/v1/users/{victim['id']}")]:
        r = await getattr(client, method)(path, headers=a["headers"])
        assert r.status_code == 404 and r.json()["code"] == "NOT_FOUND"
    assert victim["id"] not in [u["id"] for u in (await client.get("/api/v1/users", headers=a["headers"])).json()["items"]]


@pytest.mark.asyncio
async def test_operations_are_audited(client: AsyncClient):
    o = await register_store(client)
    s = await create_staff(client, o["headers"], "STAFF", "aud")
    await client.post(f"/api/v1/users/{s['id']}/lock", headers=o["headers"], json={"reason": "test"})
    rows = await db_execute(
        "SELECT action_type FROM audit_logs WHERE store_id = :sid AND function_module = 'USER' ORDER BY id",
        sid=o["store_id"])
    assert [r[0] for r in rows] == ["CREATE", "LOCK"]


@pytest.mark.asyncio
async def test_admin_can_change_staff_email_with_uniqueness(client: AsyncClient):
    o = await register_store(client)
    a = await create_staff(client, o["headers"], "STAFF", "a")
    b = await create_staff(client, o["headers"], "STAFF", "b")
    new_email = f"real_{uuid.uuid4().hex[:6]}@test.com"
    ok = await client.patch(f"/api/v1/users/{a['id']}", json={"email": new_email.upper()}, headers=o["headers"])
    assert ok.status_code == 200 and ok.json()["email"] == new_email
    dup = await client.patch(f"/api/v1/users/{a['id']}", json={"email": b["email"]}, headers=o["headers"])
    assert dup.status_code == 409 and dup.json()["code"] == "EMAIL_ALREADY_USED"
    bad = await client.patch(f"/api/v1/users/{a['id']}", json={"email": "nope"}, headers=o["headers"])
    assert bad.status_code == 400
    assert (await login(client, new_email, "Temp12345")).status_code == 200


@pytest.mark.asyncio
async def test_permission_catalog_is_admin_only_and_matches_defaults(client: AsyncClient):
    o = await register_store(client)
    res = await client.get("/api/v1/users/permission-catalog", headers=o["headers"])
    assert res.status_code == 200
    d = res.json()
    assert "sale.create" in d["flags"] and set(d["admin_only"]) == {"user.manage", "account.manage", "reconciliation.manage"}
    assert "product.write" in d["role_defaults"]["MANAGER"]
    assert "product.write" not in d["role_defaults"]["STAFF"]
    ready = await ready_staff(client, o["headers"], "STAFF", "cat")
    denied = await client.get("/api/v1/users/permission-catalog", headers=ready["headers"])
    assert denied.status_code == 403
