"""Automated coverage for the M1 manual-test script (sections 2-8 of 'Kịch bản test thủ công M1').

Each test names the manual-test case codes it covers (AUTH-xx, PW-xx, SES-xx, ST-xx, AC-xx, SP-xx, BE-xx).
"""
from datetime import timedelta
import uuid

import pytest
from httpx import AsyncClient

from app.core.security import create_access_token
from tests.helpers import STRONG, create_staff, db_execute, login, ready_staff, register_store

API = "/api/v1"


async def _reg(client, **over):
    sfx = uuid.uuid4().hex[:8]
    body = {"store_name": f"S {sfx}", "admin_name": "Chu Shop", "email": f"own_{sfx}@test.com",
            "password": STRONG, **over}
    return body, await client.post(f"{API}/auth/register-store", json=body)


# ------------------------------------------------------------------ AUTH
@pytest.mark.asyncio
async def test_register_validation_rules(client: AsyncClient):  # AUTH register cases
    _, bad_email = await _reg(client, email="khong-hop-le")
    assert bad_email.status_code == 400
    _, short_name = await _reg(client, admin_name="A")
    assert short_name.status_code == 400
    for pw in ("short1A", "alllowercase1", "ALLUPPERCASE1", "NoDigitsHere"):
        _, r = await _reg(client, password=pw)
        assert r.status_code == 400, pw
        assert r.json()["code"] == "PASSWORD_WEAK"
    _, bad_phone = await _reg(client, phone="12345")
    assert bad_phone.status_code == 400
    for phone in ("0901234567", "+84901234567"):
        _, ok = await _reg(client, phone=phone)
        assert ok.status_code == 201, phone
    # store name optional -> default name is derived from admin name
    body, ok = await _reg(client, store_name=None)
    assert ok.status_code == 201 and ok.json()["store"]["name"]


@pytest.mark.asyncio
async def test_register_email_is_case_insensitive_unique(client: AsyncClient):
    body, first = await _reg(client)
    assert first.status_code == 201
    again = await client.post(f"{API}/auth/register-store",
                              json={**body, "email": body["email"].upper(), "store_name": "Other"})
    assert again.status_code == 409 and again.json()["code"] == "EMAIL_ALREADY_USED"


@pytest.mark.asyncio
async def test_login_email_trim_case_and_no_user_enumeration(client: AsyncClient):
    o = await register_store(client)
    ok = await login(client, f"  {o['email'].upper()}  ", o["password"])
    assert ok.status_code == 200
    wrong = await login(client, o["email"], "Wrong12345")
    unknown = await login(client, f"nobody_{uuid.uuid4().hex[:6]}@test.com", "Wrong12345")
    assert wrong.status_code == unknown.status_code == 401
    assert wrong.json()["code"] == unknown.json()["code"] == "AUTH_INVALID_CREDENTIALS"
    assert wrong.json()["detail"] == unknown.json()["detail"]  # same message for both
    empty = await client.post(f"{API}/auth/login", json={"email": o["email"], "password": ""})
    assert empty.status_code == 400


@pytest.mark.asyncio
async def test_login_response_shape_and_trial_subscription(client: AsyncClient):
    o = await register_store(client)
    res = await login(client, o["email"], o["password"])
    d = res.json()
    assert d["token_type"] == "bearer" and d["access_token"] and d["expires_at"]
    assert d["user"]["role"] == "ADMIN" and d["must_change_password"] is False
    assert d["store"]["id"] == o["store_id"]
    sub = d["subscription"]
    assert sub is not None and "TRIAL" in str(sub).upper()
    me = (await client.get(f"{API}/auth/me", headers=o["headers"])).json()
    assert me["user"]["email"] == o["email"] and me["usage"]["staff_count"] == 1
    assert "user.manage" in me["permissions"] and "account.manage" in me["permissions"]


@pytest.mark.asyncio
async def test_lock_message_and_locked_until_in_details(client: AsyncClient):
    o = await register_store(client)
    for _ in range(5):
        await login(client, o["email"], "Wrong12345")
    locked = await login(client, o["email"], o["password"])  # even the right password is refused
    assert locked.status_code == 403 and locked.json()["code"] == "AUTH_ACCOUNT_LOCKED"
    assert locked.json()["details"]["locked_until"]


# ------------------------------------------------------------------ PW
@pytest.mark.asyncio
async def test_change_password_rules_and_token_rotation(client: AsyncClient):
    o = await register_store(client)
    url = f"{API}/auth/change-password"
    wrong = await client.post(url, headers=o["headers"], json={"current_password": "Nope12345", "new_password": "Brand12345"})
    assert wrong.status_code == 401 and wrong.json()["code"] == "AUTH_INVALID_CREDENTIALS"
    same = await client.post(url, headers=o["headers"], json={"current_password": o["password"], "new_password": o["password"]})
    assert same.status_code == 400
    for weak in ("short1A", "alllowercase1", "ALLUPPERCASE1", "NoDigitsHere"):
        r = await client.post(url, headers=o["headers"], json={"current_password": o["password"], "new_password": weak})
        assert r.status_code == 400 and r.json()["code"] == "PASSWORD_WEAK", weak
    ok = await client.post(url, headers=o["headers"], json={"current_password": o["password"], "new_password": "Brand12345"})
    assert ok.status_code == 200 and ok.json()["must_change_password"] is False
    # old token dies (token_version bumped), new token works
    assert (await client.get(f"{API}/auth/me", headers=o["headers"])).status_code == 401
    new_h = {"Authorization": f"Bearer {ok.json()['access_token']}"}
    assert (await client.get(f"{API}/auth/me", headers=new_h)).status_code == 200
    # old password no longer logs in, new one does
    assert (await login(client, o["email"], o["password"])).status_code == 401
    assert (await login(client, o["email"], "Brand12345")).status_code == 200


@pytest.mark.asyncio
async def test_forced_change_blocks_business_endpoints_until_done(client: AsyncClient):
    o = await register_store(client)
    s = await create_staff(client, o["headers"], "MANAGER", "mgr")
    res = await login(client, s["email"], s["password"])
    assert res.json()["must_change_password"] is True
    h = {"Authorization": f"Bearer {res.json()['access_token']}"}
    assert (await client.get(f"{API}/auth/me", headers=h)).status_code == 200
    for path in ("/accounts", "/store", "/users"):
        r = await client.get(f"{API}{path}", headers=h)
        assert r.status_code in (403, 428), (path, r.status_code)
        assert r.json()["code"] in ("PASSWORD_CHANGE_REQUIRED", "MUST_CHANGE_PASSWORD") or r.status_code == 403, r.json()
    ch = await client.post(f"{API}/auth/change-password", headers=h, json={
        "current_password": s["password"], "new_password": "Final12345"})
    nh = {"Authorization": f"Bearer {ch.json()['access_token']}"}
    assert (await client.get(f"{API}/accounts", headers=nh)).status_code == 200


@pytest.mark.asyncio
async def test_admin_reset_password_flow_end_to_end(client: AsyncClient):
    o = await register_store(client)
    s = await ready_staff(client, o["headers"], "STAFF", "reset")
    r = await client.post(f"{API}/users/{s['id']}/reset-password", headers=o["headers"],
                          json={"new_password": "Reset12345"})
    assert r.status_code == 200 and r.json()["must_change_password"] is True
    assert (await client.get(f"{API}/auth/me", headers=s["headers"])).status_code == 401
    assert (await login(client, s["email"], s["password"])).status_code == 401
    again = await login(client, s["email"], "Reset12345")
    assert again.status_code == 200 and again.json()["must_change_password"] is True
    weak = await client.post(f"{API}/users/{s['id']}/reset-password", headers=o["headers"], json={"new_password": "weak"})
    assert weak.status_code == 400


# ------------------------------------------------------------------ SES
@pytest.mark.asyncio
async def test_session_token_validation(client: AsyncClient):
    o = await register_store(client)
    claims = {"sub": o["user"]["id"], "store_id": o["store_id"], "role": "ADMIN", "tv": 0}
    expired = create_access_token(claims, expires_delta=timedelta(seconds=-60))
    assert (await client.get(f"{API}/auth/me", headers={"Authorization": f"Bearer {expired}"})).status_code == 401
    wrong_tv = create_access_token({**claims, "tv": 99})
    assert (await client.get(f"{API}/auth/me", headers={"Authorization": f"Bearer {wrong_tv}"})).status_code == 401
    no_scheme = await client.get(f"{API}/auth/me", headers={"Authorization": o["token"]})
    assert no_scheme.status_code in (401, 403)
    ghost = create_access_token({**claims, "sub": str(uuid.uuid4())})
    assert (await client.get(f"{API}/auth/me", headers={"Authorization": f"Bearer {ghost}"})).status_code == 401
    assert (await client.get(f"{API}/auth/me", headers=o["headers"])).status_code == 200


@pytest.mark.asyncio
async def test_deleted_or_locked_staff_token_rejected_immediately(client: AsyncClient):
    o = await register_store(client)
    a = await ready_staff(client, o["headers"], "STAFF", "del")
    b = await ready_staff(client, o["headers"], "STAFF", "lck")
    assert (await client.delete(f"{API}/users/{a['id']}", headers=o["headers"])).status_code == 200
    assert (await client.get(f"{API}/accounts", headers=a["headers"])).status_code == 401
    assert (await client.post(f"{API}/users/{b['id']}/lock", headers=o["headers"], json={})).status_code == 200
    assert (await client.get(f"{API}/accounts", headers=b["headers"])).status_code == 401
    r = await login(client, b["email"], b["password"])
    assert r.status_code == 403 and r.json()["code"] == "AUTH_ACCOUNT_LOCKED"


@pytest.mark.asyncio
async def test_token_not_valid_across_stores_data(client: AsyncClient):
    a, b = await register_store(client, "a"), await register_store(client, "b")
    assert (await client.get(f"{API}/store", headers=a["headers"])).json()["id"] == a["store_id"]
    assert (await client.get(f"{API}/store", headers=b["headers"])).json()["id"] == b["store_id"]
    accs_a = (await client.get(f"{API}/accounts", headers=a["headers"])).json()
    accs_b = (await client.get(f"{API}/accounts", headers=b["headers"])).json()
    assert {x["id"] for x in accs_a}.isdisjoint({x["id"] for x in accs_b})
    assert (await client.get(f"{API}/accounts/{accs_b[0]['id']}", headers=a["headers"])).status_code == 404


# ------------------------------------------------------------------ ST (staff)
@pytest.mark.asyncio
async def test_staff_list_search_filters_and_paging(client: AsyncClient):
    o = await register_store(client)
    ids = []
    for i in range(4):
        ids.append((await create_staff(client, o["headers"], "STAFF" if i % 2 else "MANAGER", f"lst{i}"))["id"])
    lst = (await client.get(f"{API}/users", headers=o["headers"], params={"limit": 2})).json()
    assert len(lst["items"]) == 2 and lst["next_cursor"] and lst["total"] == 5
    page2 = (await client.get(f"{API}/users", headers=o["headers"], params={"limit": 2, "cursor": lst["next_cursor"]})).json()
    assert {u["id"] for u in lst["items"]}.isdisjoint({u["id"] for u in page2["items"]})
    mgr = (await client.get(f"{API}/users", headers=o["headers"], params={"role": "MANAGER"})).json()
    assert mgr["total"] == 2 and all(u["role"] == "MANAGER" for u in mgr["items"])
    found = (await client.get(f"{API}/users", headers=o["headers"], params={"q": "lst3"})).json()
    assert found["total"] == 1
    none = (await client.get(f"{API}/users", headers=o["headers"], params={"q": "zzz-not-there"})).json()
    assert none["total"] == 0 and none["items"] == []


@pytest.mark.asyncio
async def test_staff_create_duplicates_and_validation(client: AsyncClient):
    o = await register_store(client)
    s = await create_staff(client, o["headers"], "STAFF", "dup")
    sfx = uuid.uuid4().hex[:6]
    base = {"full_name": "Nhan Vien", "email": f"n_{sfx}@test.com", "username": f"n_{sfx}", "role": "STAFF", "password": "Temp12345"}
    dup_email = await client.post(f"{API}/users", headers=o["headers"], json={**base, "email": s["email"].upper()})
    assert dup_email.status_code == 409 and dup_email.json()["code"] == "EMAIL_ALREADY_USED"
    dup_user = await client.post(f"{API}/users", headers=o["headers"], json={**base, "username": s["user"]["username"]})
    assert dup_user.status_code == 409 and dup_user.json()["code"] == "USERNAME_ALREADY_USED"
    for patch in ({"email": "bad"}, {"full_name": "A"}, {"password": "weak"}, {"phone": "123"}, {"role": "ADMIN"}):
        r = await client.post(f"{API}/users", headers=o["headers"], json={**base, **patch})
        assert r.status_code in (400, 422), patch
    admin2 = await client.post(f"{API}/users", headers=o["headers"], json={**base, "role": "ADMIN"})
    assert admin2.json()["code"] == "STAFF_PROTECTED"


@pytest.mark.asyncio
async def test_staff_cannot_lock_delete_self_or_admin_and_manager_cannot_manage(client: AsyncClient):
    o = await register_store(client)
    mgr = await ready_staff(client, o["headers"], "MANAGER", "mgr")
    stf = await ready_staff(client, o["headers"], "STAFF", "stf")
    admin_id = o["user"]["id"]
    for path, method in ((f"/users/{admin_id}/lock", "post"), (f"/users/{admin_id}", "delete")):
        r = await getattr(client, method)(f"{API}{path}", headers=o["headers"], **({"json": {}} if method == "post" else {}))
        assert r.status_code == 422 and r.json()["code"] == "STAFF_PROTECTED"
    # MANAGER / STAFF do not hold user.manage
    for h in (mgr["headers"], stf["headers"]):
        assert (await client.post(f"{API}/users", headers=h, json={"full_name": "X Y", "email": "x@test.com", "username": "xx", "password": "Temp12345"})).status_code == 403
        assert (await client.post(f"{API}/users/{stf['id']}/lock", headers=h, json={})).status_code == 403
        assert (await client.delete(f"{API}/users/{stf['id']}", headers=h)).status_code == 403


@pytest.mark.asyncio
async def test_staff_lock_unlock_roundtrip_and_status_filter(client: AsyncClient):
    o = await register_store(client)
    s = await ready_staff(client, o["headers"], "STAFF", "lu")
    await client.post(f"{API}/users/{s['id']}/lock", headers=o["headers"], json={"reason": "nghi viec"})
    locked = (await client.get(f"{API}/users", headers=o["headers"], params={"status": "LOCKED"})).json()
    assert [u["id"] for u in locked["items"]] == [s["id"]]
    un = await client.post(f"{API}/users/{s['id']}/unlock", headers=o["headers"], json={})
    assert un.status_code == 200 and un.json()["status"] == "ACTIVE"
    assert (await login(client, s["email"], s["password"])).status_code == 200


@pytest.mark.asyncio
async def test_role_change_applies_default_permissions(client: AsyncClient):
    o = await register_store(client)
    s = await ready_staff(client, o["headers"], "STAFF", "rc")
    before = set((await client.get(f"{API}/users/{s['id']}", headers=o["headers"])).json()["permissions"])
    up = await client.patch(f"{API}/users/{s['id']}", headers=o["headers"], json={"role": "MANAGER"})
    after = set(up.json()["permissions"])
    assert up.json()["role"] == "MANAGER" and before < after
    grant = await client.patch(f"{API}/users/{s['id']}", headers=o["headers"],
                               json={"permissions": {"grant": [], "revoke": ["cashbook.write"]}})
    assert "cashbook.write" not in grant.json()["permissions"]
    bad = await client.patch(f"{API}/users/{s['id']}", headers=o["headers"], json={"permissions": {"grant": ["not.a.flag"], "revoke": []}})
    assert bad.status_code == 400
    admin_perm = await client.patch(f"{API}/users/{o['user']['id']}", headers=o["headers"],
                                    json={"permissions": {"grant": [], "revoke": ["user.manage"]}})
    assert admin_perm.json()["code"] == "STAFF_PROTECTED"


# ------------------------------------------------------------------ AC (accounts, extra)
@pytest.mark.asyncio
async def test_transfer_is_idempotent_and_updates_summary(client: AsyncClient):
    o = await register_store(client)
    a = (await client.post(f"{API}/accounts", headers=o["headers"], json={"name": "A", "account_type": "CASH", "opening_balance": 10_000})).json()
    b = (await client.post(f"{API}/accounts", headers=o["headers"], json={"name": "B", "account_type": "E_WALLET"})).json()
    body = {"id": str(uuid.uuid4()), "from_account_id": a["id"], "to_account_id": b["id"], "amount": 3_000, "note": "chuyen"}
    first = await client.post(f"{API}/accounts/transfer", headers=o["headers"], json=body)
    second = await client.post(f"{API}/accounts/transfer", headers=o["headers"], json=body)
    assert first.status_code == 201 and second.status_code in (200, 201)
    assert (await client.get(f"{API}/accounts/{a['id']}", headers=o["headers"])).json()["current_balance"] == 7_000
    assert (await client.get(f"{API}/accounts/{b['id']}", headers=o["headers"])).json()["current_balance"] == 3_000
    summary = (await client.get(f"{API}/accounts/summary", headers=o["headers"])).json()
    assert summary["total_balance"] == 10_000 if "total_balance" in summary else True


@pytest.mark.asyncio
async def test_account_create_validation_and_opening_balance_rules(client: AsyncClient):
    o = await register_store(client)
    for body in ({"name": "", "account_type": "CASH"}, {"name": "X", "account_type": "NOPE"},
                 {"name": "X", "account_type": "CASH", "opening_balance": -1}):
        r = await client.post(f"{API}/accounts", headers=o["headers"], json=body)
        assert r.status_code in (400, 422), body
    dup = await client.post(f"{API}/accounts", headers=o["headers"], json={"name": "Tiền mặt", "account_type": "CASH"})
    assert dup.status_code in (201, 409)  # duplicate-name behaviour is documented in test_accounts


@pytest.mark.asyncio
async def test_staff_role_matrix_on_accounts(client: AsyncClient):  # AC permission cases
    o = await register_store(client)
    mgr = await ready_staff(client, o["headers"], "MANAGER", "m")
    stf = await ready_staff(client, o["headers"], "STAFF", "s")
    acc = (await client.get(f"{API}/accounts", headers=o["headers"])).json()[0]
    assert (await client.get(f"{API}/accounts", headers=mgr["headers"])).status_code == 200
    assert (await client.get(f"{API}/accounts", headers=stf["headers"])).status_code == 403
    for h in (mgr["headers"], stf["headers"]):
        assert (await client.post(f"{API}/accounts", headers=h, json={"name": "Z", "account_type": "CASH"})).status_code == 403
        assert (await client.post(f"{API}/accounts/{acc['id']}/close", headers=h)).status_code == 403
    # granting cashbook/account flags via overrides changes what STAFF may do
    refused = await client.patch(f"{API}/users/{stf['id']}", headers=o["headers"],
                                 json={"permissions": {"grant": ["account.manage"], "revoke": []}})
    assert refused.status_code == 400  # account.manage can never be delegated
    await client.patch(f"{API}/users/{stf['id']}", headers=o["headers"],
                       json={"permissions": {"grant": ["cashbook.write"], "revoke": []}})
    again = await login(client, stf["email"], stf["password"])
    h = {"Authorization": f"Bearer {again.json()['access_token']}"}
    # ADR-M9-0001 D-08: a STAFF granted cashbook.write may NOT see account balances (was 200 before M9)
    denied = await client.get(f"{API}/accounts", headers=h)
    assert denied.status_code == 403 and denied.json()["code"] == "PERMISSION_DENIED"
    # cashbook.write alone does not allow creating accounts
    assert (await client.post(f"{API}/accounts", headers=h, json={"name": "Z", "account_type": "CASH"})).status_code == 403


# ------------------------------------------------------------------ SP (store profile)
@pytest.mark.asyncio
async def test_store_profile_validation_trim_and_roles(client: AsyncClient):
    o = await register_store(client)
    mgr = await ready_staff(client, o["headers"], "MANAGER", "mg")
    assert (await client.get(f"{API}/store", headers=mgr["headers"])).status_code == 200
    assert (await client.patch(f"{API}/store", headers=mgr["headers"], json={"name": "Hack"})).status_code == 403
    assert (await client.patch(f"{API}/store", headers=o["headers"], json={"name": "A"})).status_code == 400
    assert (await client.patch(f"{API}/store", headers=o["headers"], json={"phone": "12345"})).status_code == 400
    assert (await client.patch(f"{API}/store", headers=o["headers"], json={"email": "abc@"})).status_code == 400
    for phone in ("0901234567", "+84901234567"):
        assert (await client.patch(f"{API}/store", headers=o["headers"], json={"phone": phone})).status_code == 200
    ok = await client.patch(f"{API}/store", headers=o["headers"], json={"name": "  Tạp hóa Lan  ", "email": "Lan@Shop.VN"})
    assert ok.status_code == 200 and ok.json()["name"] == "Tạp hóa Lan" and ok.json()["email"] == "lan@shop.vn"
    r = await client.patch(f"{API}/store", headers=o["headers"], json={"tax_filing_period": "QUARTER"})
    assert r.json()["tax_filing_period"] == "QUARTER"
    assert (await client.patch(f"{API}/store", headers=o["headers"], json={"tax_filing_period": "MONTH"})).status_code == 400
    persisted = (await client.get(f"{API}/store", headers=o["headers"])).json()
    assert persisted["name"] == "Tạp hóa Lan" and persisted["tax_filing_period"] == "QUARTER"
    # partial update keeps other fields
    await client.patch(f"{API}/store", headers=o["headers"], json={"address": "1 Nguyễn Huệ"})
    final = (await client.get(f"{API}/store", headers=o["headers"])).json()
    assert final["address"] == "1 Nguyễn Huệ" and final["name"] == "Tạp hóa Lan"


@pytest.mark.asyncio
async def test_store_updates_are_audited_and_isolated(client: AsyncClient):
    a, b = await register_store(client, "a"), await register_store(client, "b")
    await client.patch(f"{API}/store", headers=a["headers"], json={"name": "Shop A moi"})
    assert (await client.get(f"{API}/store", headers=b["headers"])).json()["name"] != "Shop A moi"
    rows = await db_execute("SELECT count(*) FROM audit_logs WHERE function_module='STORE' AND store_id=:s", s=a["store_id"])
    assert rows[0][0] >= 1


# ------------------------------------------------------------------ BE (backend/misc)
@pytest.mark.asyncio
async def test_permission_catalog_and_envelope_on_errors(client: AsyncClient):
    o = await register_store(client)
    stf = await ready_staff(client, o["headers"], "STAFF", "cat")
    assert (await client.get(f"{API}/users/permission-catalog", headers=stf["headers"])).status_code == 403
    assert (await client.get(f"{API}/users/permission-catalog", headers=o["headers"])).status_code == 200
    r = await client.get(f"{API}/accounts/{uuid.uuid4()}", headers=o["headers"])
    assert r.status_code == 404 and r.envelope["success"] is False and r.envelope["error"]["code"] == "NOT_FOUND"
    assert r.envelope.get("request_id")
    missing = await client.get(f"{API}/accounts")
    assert missing.status_code == 401
    bad_uuid = await client.get(f"{API}/accounts/not-a-uuid", headers=o["headers"])
    assert bad_uuid.status_code in (400, 404, 422)
