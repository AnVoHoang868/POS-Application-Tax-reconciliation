import pytest
from httpx import AsyncClient


@pytest.mark.asyncio
async def test_setup_initial_admin(client: AsyncClient):
    admin_payload = {
        "store_id": 1,
        "full_name": "Nguyen Van Chu Quan",
        "username": "admin_pos_test",
        "phone_number": "0988111222",
        "email": "chuquan@test.com",
        "password": "Password123!",
        "role": "ADMIN",
    }
    res = await client.post("/api/v1/auth/setup-initial-admin", json=admin_payload)
    assert res.status_code == 201
    data = res.json()
    assert "access_token" in data
    assert data["token_type"] == "bearer"
    assert data["user"]["username"] == "admin_pos_test"
    assert data["user"]["role"] == "ADMIN"
    assert data["user"]["status"] == "ACTIVE"


@pytest.mark.asyncio
async def test_login_and_auth_me_guard(client: AsyncClient):
    # 1. Login with username
    login_res = await client.post(
        "/api/v1/auth/login",
        json={"username_or_phone": "admin_pos_test", "password": "Password123!"},
    )
    assert login_res.status_code == 200
    token = login_res.json()["access_token"]

    # 2. Access /auth/me with Bearer token
    headers = {"Authorization": f"Bearer {token}"}
    me_res = await client.get("/api/v1/auth/me", headers=headers)
    assert me_res.status_code == 200
    me_data = me_res.json()
    assert me_data["username"] == "admin_pos_test"
    assert me_data["role"] == "ADMIN"
    assert me_data["last_login_at"] is not None

    # 3. Access /auth/me without token -> 401
    unauth_res = await client.get("/api/v1/auth/me")
    assert unauth_res.status_code == 401

    # 4. Access /auth/me with invalid token -> 401
    fake_res = await client.get("/api/v1/auth/me", headers={"Authorization": "Bearer fake_token"})
    assert fake_res.status_code == 401


@pytest.mark.asyncio
async def test_admin_registers_staff_and_rbac_enforcement(client: AsyncClient):
    # 1. Admin login to get admin token
    admin_login = await client.post(
        "/api/v1/auth/login",
        json={"username_or_phone": "admin_pos_test", "password": "Password123!"},
    )
    assert admin_login.status_code == 200
    admin_token = admin_login.json()["access_token"]
    admin_headers = {"Authorization": f"Bearer {admin_token}"}

    # 2. Admin creates a new STAFF user
    staff_payload = {
        "store_id": 1,
        "full_name": "Tran Thi Thu Ngan",
        "username": "cashier_staff_01",
        "phone_number": "0911333444",
        "email": "thungan@test.com",
        "password": "StaffPassword123!",
        "role": "STAFF",
    }
    create_staff_res = await client.post(
        "/api/v1/auth/register-staff",
        json=staff_payload,
        headers=admin_headers,
    )
    assert create_staff_res.status_code == 201
    staff_data = create_staff_res.json()
    assert staff_data["username"] == "cashier_staff_01"
    assert staff_data["role"] == "STAFF"

    # 3. Staff logs in with phone number
    staff_login = await client.post(
        "/api/v1/auth/login",
        json={"username_or_phone": "0911333444", "password": "StaffPassword123!"},
    )
    assert staff_login.status_code == 200
    staff_token = staff_login.json()["access_token"]
    staff_headers = {"Authorization": f"Bearer {staff_token}"}

    # 4. Staff accesses /auth/me -> 200 OK
    staff_me = await client.get("/api/v1/auth/me", headers=staff_headers)
    assert staff_me.status_code == 200
    assert staff_me.json()["role"] == "STAFF"

    # 5. RBAC Guard: Staff attempts to create another staff -> 403 Forbidden!
    another_staff = {
        "store_id": 1,
        "full_name": "Illegal Staff",
        "username": "illegal_staff",
        "password": "Password123!",
        "role": "STAFF",
    }
    forbidden_res = await client.post(
        "/api/v1/auth/register-staff",
        json=another_staff,
        headers=staff_headers,
    )
    assert forbidden_res.status_code == 403
    assert "Không đủ quyền" in forbidden_res.json()["detail"]
