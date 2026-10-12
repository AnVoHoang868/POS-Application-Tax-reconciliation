import uuid

import pytest
from httpx import AsyncClient

from tests.helpers import STRONG, create_staff, db_execute, login, ready_staff, register_store


@pytest.mark.asyncio
async def test_register_store_creates_store_admin_and_cash_account(client: AsyncClient):
    o = await register_store(client)
    assert o["user"]["role"] == "ADMIN"
    assert o["user"]["must_change_password"] is False
    assert "user.manage" in o["user"]["permissions"]
    assert uuid.UUID(o["store_id"]).version == 7
    accounts = await client.get("/api/v1/accounts", headers=o["headers"])
    assert accounts.status_code == 200
    cash = accounts.json()
    assert len(cash) == 1 and cash[0]["account_type"] == "CASH" and cash[0]["is_default"] is True
    assert cash[0]["current_balance"] == 0


@pytest.mark.asyncio
async def test_register_store_rejects_duplicate_email_weak_password_and_bad_input(client: AsyncClient):
    o = await register_store(client)
    dup = await client.post("/api/v1/auth/register-store", json={
        "admin_name": "Other", "email": o["email"].upper(), "password": STRONG})
    assert dup.status_code == 409 and dup.json()["code"] == "EMAIL_ALREADY_USED"

    weak = await client.post("/api/v1/auth/register-store", json={
        "admin_name": "Weak", "email": f"w_{uuid.uuid4().hex[:6]}@test.com", "password": "alllowercase1"})
    assert weak.status_code == 400 and weak.json()["code"] == "PASSWORD_WEAK"

    bad = await client.post("/api/v1/auth/register-store", json={
        "admin_name": "Bad", "email": "not-an-email", "password": STRONG, "phone": "123"})
    assert bad.status_code == 400 and bad.json()["code"] == "VALIDATION_FAILED"
    fields = {f["field"] for f in bad.json()["details"]["fields"]}
    assert {"email", "phone"} <= fields


@pytest.mark.asyncio
async def test_login_by_email_and_me(client: AsyncClient):
    o = await register_store(client)
    res = await login(client, o["email"].upper(), o["password"])  # case-insensitive email
    assert res.status_code == 200
    body = res.json()
    assert body["token_type"] == "bearer" and body["expires_at"]
    assert body["user"]["email"] == o["email"]

    wrong = await login(client, o["email"], "WrongPass123")
    assert wrong.status_code == 401 and wrong.json()["code"] == "AUTH_INVALID_CREDENTIALS"
    unknown = await login(client, "nobody@test.com", STRONG)
    assert unknown.status_code == 401 and unknown.json()["code"] == "AUTH_INVALID_CREDENTIALS"
    # the old username/phone login field is gone
    legacy = await client.post("/api/v1/auth/login", json={"username_or_phone": "x", "password": "y"})
    assert legacy.status_code == 400

    me = await client.get("/api/v1/auth/me", headers={"Authorization": f"Bearer {body['access_token']}"})
    assert me.status_code == 200
    d = me.json()
    assert d["user"]["id"] == o["user"]["id"] and "sale.create" in d["permissions"]
    assert d["store"]["id"] == o["store_id"] and d["usage"]["staff_count"] == 1


@pytest.mark.asyncio
async def test_missing_and_garbage_tokens(client: AsyncClient):
    none = await client.get("/api/v1/auth/me")
    assert none.status_code == 401 and none.json()["code"] == "AUTH_TOKEN_INVALID"
    junk = await client.get("/api/v1/auth/me", headers={"Authorization": "Bearer abc.def.ghi"})
    assert junk.status_code == 401 and junk.json()["code"] == "AUTH_TOKEN_INVALID"


@pytest.mark.asyncio
async def test_temporary_lock_after_five_failures_then_recovery(client: AsyncClient):
    o = await register_store(client)
    for _ in range(5):
        r = await login(client, o["email"], "WrongPass123")
        assert r.status_code == 401
    # correct password is refused while locked
    locked = await login(client, o["email"], o["password"])
    assert locked.status_code == 403 and locked.json()["code"] == "AUTH_ACCOUNT_LOCKED"
    # time passes
    await db_execute("UPDATE users SET locked_until = now() - interval '1 minute' WHERE email = :e",
                     e=o["email"])
    ok = await login(client, o["email"], o["password"])
    assert ok.status_code == 200
    count = await db_execute("SELECT failed_login_count FROM users WHERE email = :e", e=o["email"])
    assert count[0][0] == 0


@pytest.mark.asyncio
async def test_new_staff_must_change_password_before_anything_else(client: AsyncClient):
    o = await register_store(client)
    s = await create_staff(client, o["headers"], "STAFF", "newbie")
    assert s["user"]["must_change_password"] is True

    res = await login(client, s["email"], s["password"])
    assert res.json()["must_change_password"] is True
    h = {"Authorization": f"Bearer {res.json()['access_token']}"}

    blocked = await client.get("/api/v1/products", headers=h)
    assert blocked.status_code == 403 and blocked.json()["code"] == "AUTH_MUST_CHANGE_PASSWORD"
    me = await client.get("/api/v1/auth/me", headers=h)
    assert me.status_code == 200

    weak = await client.post("/api/v1/auth/change-password", headers=h,
                             json={"current_password": s["password"], "new_password": "short"})
    assert weak.json()["code"] == "PASSWORD_WEAK"
    wrong = await client.post("/api/v1/auth/change-password", headers=h,
                              json={"current_password": "Nope12345", "new_password": "Brand12345"})
    assert wrong.status_code == 401
    same = await client.post("/api/v1/auth/change-password", headers=h,
                             json={"current_password": s["password"], "new_password": s["password"]})
    assert same.status_code == 400

    ch = await client.post("/api/v1/auth/change-password", headers=h,
                           json={"current_password": s["password"], "new_password": "Brand12345"})
    assert ch.status_code == 200 and ch.json()["must_change_password"] is False
    new_h = {"Authorization": f"Bearer {ch.json()['access_token']}"}
    assert (await client.get("/api/v1/products", headers=new_h)).status_code == 200
    # the pre-change token is revoked (token_version bumped)
    old = await client.get("/api/v1/auth/me", headers=h)
    assert old.status_code == 401 and old.json()["code"] == "AUTH_TOKEN_REVOKED"
    assert (await login(client, s["email"], "Brand12345")).status_code == 200
    assert (await login(client, s["email"], s["password"])).status_code == 401


@pytest.mark.asyncio
async def test_lock_revokes_live_sessions_and_unlock_restores(client: AsyncClient):
    o = await register_store(client)
    s = await ready_staff(client, o["headers"], "STAFF", "temp")
    assert (await client.get("/api/v1/auth/me", headers=s["headers"])).status_code == 200

    lock = await client.post(f"/api/v1/users/{s['id']}/lock", headers=o["headers"], json={"reason": "nghỉ việc"})
    assert lock.status_code == 200 and lock.json()["status"] == "LOCKED"
    gone = await client.get("/api/v1/auth/me", headers=s["headers"])
    assert gone.status_code == 401 and gone.json()["code"] == "AUTH_TOKEN_REVOKED"
    refused = await login(client, s["email"], s["password"])
    assert refused.status_code == 403 and refused.json()["code"] == "AUTH_ACCOUNT_LOCKED"

    assert (await client.post(f"/api/v1/users/{s['id']}/unlock", headers=o["headers"])).status_code == 200
    assert (await login(client, s["email"], s["password"])).status_code == 200


@pytest.mark.asyncio
async def test_username_unique_per_store_email_unique_globally(client: AsyncClient):
    a = await register_store(client, "a")
    b = await register_store(client, "b")
    sfx = uuid.uuid4().hex[:6]
    body = {"full_name": "Same Name", "username": f"same_{sfx}", "role": "STAFF", "password": "Temp12345"}
    r1 = await client.post("/api/v1/users", headers=a["headers"], json={**body, "email": f"x1_{sfx}@test.com"})
    r2 = await client.post("/api/v1/users", headers=b["headers"], json={**body, "email": f"x2_{sfx}@test.com"})
    assert r1.status_code == 201 and r2.status_code == 201  # same username, different stores
    dup_user = await client.post("/api/v1/users", headers=a["headers"], json={**body, "email": f"x3_{sfx}@test.com"})
    assert dup_user.status_code == 409 and dup_user.json()["code"] == "USERNAME_ALREADY_USED"
    dup_mail = await client.post("/api/v1/users", headers=b["headers"],
                                 json={**body, "username": f"other_{sfx}", "email": f"x1_{sfx}@test.com"})
    assert dup_mail.status_code == 409 and dup_mail.json()["code"] == "EMAIL_ALREADY_USED"


@pytest.mark.asyncio
@pytest.mark.parametrize("method,path", [
    ("post", "/api/v1/auth/invite-staff"), ("post", "/api/v1/auth/activate"),
    ("post", "/api/v1/auth/register-staff"), ("post", "/api/v1/auth/setup-initial-admin"),
    ("post", "/api/v1/auth/register"),
])
async def test_legacy_onboarding_endpoints_are_gone(client: AsyncClient, method, path):
    res = await getattr(client, method)(path, json={})
    assert res.status_code in (404, 405)


@pytest.mark.asyncio
async def test_register_creates_trial_subscription_returned_by_login_and_me(client: AsyncClient):
    sfx = uuid.uuid4().hex[:8]
    email = f"trial_{sfx}@test.com"
    res = await client.post("/api/v1/auth/register-store", json={
        "admin_name": "Trial Owner", "email": email, "password": STRONG})
    assert res.status_code == 201
    sub = res.json()["subscription"]
    assert sub["status"] == "TRIAL" and sub["plan_code"] == "TRIAL" and sub["read_only"] is False
    assert sub["trial_ends_at"]

    token = res.json()["access_token"]
    me = await client.get("/api/v1/auth/me", headers={"Authorization": f"Bearer {token}"})
    assert me.json()["subscription"]["status"] == "TRIAL"
    lg = await login(client, email, STRONG)
    assert lg.json()["subscription"]["status"] == "TRIAL"

    # I-12: exactly one subscription per store
    rows = await db_execute("SELECT count(*) FROM store_subscriptions WHERE store_id = CAST(:s AS uuid)",
                            s=res.json()["user"]["store_id"])
    assert rows[0][0] == 1
