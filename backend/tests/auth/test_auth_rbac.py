import uuid
import pytest
from httpx import AsyncClient


@pytest.mark.asyncio
async def test_setup_initial_admin(client: AsyncClient):
    suffix = uuid.uuid4().hex[:6]
    admin_payload = {
        "store_id": 1,
        "full_name": "Nguyen Van Chu Quan",
        "username": f"admin_{suffix}",
        "phone_number": f"098{suffix[:7]}",
        "email": f"admin_{suffix}@test.com",
        "password": "Password123!",
        "role": "ADMIN",
    }
    res = await client.post("/api/v1/auth/setup-initial-admin", json=admin_payload)
    assert res.status_code == 201
    data = res.json()
    assert "access_token" in data
    assert data["token_type"] == "bearer"
    assert data["user"]["username"] == f"admin_{suffix}"
    assert data["user"]["role"] == "ADMIN"
    assert data["user"]["status"] == "ACTIVE"


@pytest.mark.asyncio
async def test_public_user_registration(client: AsyncClient):
    """
    Test public endpoint POST /api/v1/auth/register for business merchants
    """
    suffix = uuid.uuid4().hex[:6]
    payload = {
        "full_name": "Hoang Van Chu Cua Hang",
        "username": f"merchant_{suffix}",
        "password": "MerchantPassword123!",
        "phone_number": f"097{suffix[:7]}",
        "email": f"merchant_{suffix}@test.com",
        "store_name": "Tap Hoa An Binh",
    }
    res = await client.post("/api/v1/auth/register", json=payload)
    assert res.status_code == 201
    data = res.json()
    assert "access_token" in data
    assert data["user"]["username"] == f"merchant_{suffix}"
    assert data["user"]["role"] == "ADMIN"
    assert data["user"]["status"] == "ACTIVE"
    assert data["user"]["store_id"] is not None

    # Test duplicate username rejection
    dup_res = await client.post("/api/v1/auth/register", json=payload)
    assert dup_res.status_code == 400
    assert "đã được sử dụng" in dup_res.json()["detail"]


@pytest.mark.asyncio
async def test_login_and_auth_me_guard(client: AsyncClient):
    suffix = uuid.uuid4().hex[:6]
    username = f"admin_{suffix}"
    password = "Password123!"

    # Setup admin
    await client.post(
        "/api/v1/auth/setup-initial-admin",
        json={
            "store_id": 1,
            "full_name": "Admin Guard Test",
            "username": username,
            "phone_number": f"096{suffix[:7]}",
            "password": password,
            "role": "ADMIN",
        },
    )

    # 1. Login with username
    login_res = await client.post(
        "/api/v1/auth/login",
        json={"username_or_phone": username, "password": password},
    )
    assert login_res.status_code == 200
    token = login_res.json()["access_token"]

    # 2. Access /auth/me with Bearer token
    headers = {"Authorization": f"Bearer {token}"}
    me_res = await client.get("/api/v1/auth/me", headers=headers)
    assert me_res.status_code == 200
    me_data = me_res.json()
    assert me_data["username"] == username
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
    admin_suffix = uuid.uuid4().hex[:6]
    admin_username = f"admin_{admin_suffix}"
    admin_pass = "Password123!"

    # Create admin
    await client.post(
        "/api/v1/auth/setup-initial-admin",
        json={
            "store_id": 1,
            "full_name": "Admin Boss",
            "username": admin_username,
            "password": admin_pass,
            "role": "ADMIN",
        },
    )

    # 1. Admin login to get admin token
    admin_login = await client.post(
        "/api/v1/auth/login",
        json={"username_or_phone": admin_username, "password": admin_pass},
    )
    assert admin_login.status_code == 200
    admin_token = admin_login.json()["access_token"]
    admin_headers = {"Authorization": f"Bearer {admin_token}"}

    # 2. Admin creates a new STAFF user directly
    staff_suffix = uuid.uuid4().hex[:6]
    staff_username = f"staff_{staff_suffix}"
    staff_phone = f"091{staff_suffix[:7]}"
    staff_payload = {
        "store_id": 1,
        "full_name": "Tran Thi Thu Ngan",
        "username": staff_username,
        "phone_number": staff_phone,
        "email": f"staff_{staff_suffix}@test.com",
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
    assert staff_data["username"] == staff_username
    assert staff_data["role"] == "STAFF"

    # 3. Staff logs in with phone number
    staff_login = await client.post(
        "/api/v1/auth/login",
        json={"username_or_phone": staff_phone, "password": "StaffPassword123!"},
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
        "username": f"illegal_{uuid.uuid4().hex[:6]}",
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


@pytest.mark.asyncio
async def test_two_phase_staff_invitation_and_activation(client: AsyncClient):
    """
    Test 2-Phase Onboarding Plan:
    1. Admin invites staff -> INACTIVE status, temporary password, activation token (TTL 24h).
    2. Inactive staff attempts direct login -> 403 Forbidden ("Tài khoản chưa được kích hoạt").
    3. Staff activates with weak password -> 400 / 422 Bad Request.
    4. Staff activates with invalid token -> 400 Bad Request.
    5. Staff activates with valid token and strong password -> 200 OK, becomes ACTIVE.
    6. Re-using the token fails -> 400 Bad Request.
    7. Staff logs in normally with new permanent password -> 200 OK.
    """
    admin_suffix = uuid.uuid4().hex[:6]
    admin_username = f"admin_{admin_suffix}"
    admin_pass = "Password123!"

    # 1. Setup Admin & Login
    await client.post(
        "/api/v1/auth/setup-initial-admin",
        json={
            "store_id": 1,
            "full_name": "Admin Inviter",
            "username": admin_username,
            "password": admin_pass,
            "role": "ADMIN",
        },
    )
    admin_res = await client.post(
        "/api/v1/auth/login",
        json={"username_or_phone": admin_username, "password": admin_pass},
    )
    admin_token = admin_res.json()["access_token"]
    admin_headers = {"Authorization": f"Bearer {admin_token}"}

    # 2. Admin invites staff
    staff_suffix = uuid.uuid4().hex[:6]
    staff_username = f"staff_{staff_suffix}"
    staff_phone = f"093{staff_suffix[:7]}"
    invite_payload = {
        "full_name": "Pham Van Nhan Vien Moi",
        "username": staff_username,
        "phone_number": staff_phone,
        "email": f"staff_{staff_suffix}@test.com",
    }
    invite_res = await client.post(
        "/api/v1/auth/invite-staff",
        json=invite_payload,
        headers=admin_headers,
    )
    assert invite_res.status_code == 201
    invite_data = invite_res.json()
    assert invite_data["user"]["status"] == "INACTIVE"
    temp_password = invite_data["temporary_password"]
    activation_token = invite_data["activation_token"]
    assert temp_password is not None
    assert activation_token is not None

    # 3. Attempt direct login while INACTIVE -> 403
    login_attempt = await client.post(
        "/api/v1/auth/login",
        json={"username_or_phone": staff_username, "password": temp_password},
    )
    assert login_attempt.status_code == 403
    assert "chưa được kích hoạt" in login_attempt.json()["detail"]

    # 4. Attempt activation with weak password (< 8 chars) -> 400 or 422
    weak_res = await client.post(
        "/api/v1/auth/activate",
        json={
            "username_or_phone": staff_username,
            "activation_token": activation_token,
            "new_password": "weak",
        },
    )
    assert weak_res.status_code in [400, 422]

    # 5. Attempt activation with invalid token -> 400
    bad_token_res = await client.post(
        "/api/v1/auth/activate",
        json={
            "username_or_phone": staff_username,
            "activation_token": "invalid_fake_token",
            "new_password": "StrongPassword2026!",
        },
    )
    assert bad_token_res.status_code == 400
    assert "Mã kích hoạt không hợp lệ" in bad_token_res.json()["detail"]

    # 6. Valid activation -> 200 OK & active token issued
    activate_res = await client.post(
        "/api/v1/auth/activate",
        json={
            "username_or_phone": staff_username,
            "activation_token": activation_token,
            "new_password": "StrongPassword2026!",
        },
    )
    assert activate_res.status_code == 200
    activated_data = activate_res.json()
    assert activated_data["user"]["status"] == "ACTIVE"
    assert "access_token" in activated_data

    # 7. Reusing consumed activation token fails -> 400
    reuse_res = await client.post(
        "/api/v1/auth/activate",
        json={
            "username_or_phone": staff_username,
            "activation_token": activation_token,
            "new_password": "AnotherPassword2026!",
        },
    )
    assert reuse_res.status_code == 400

    # 8. Staff logs in with permanent password -> 200 OK
    staff_login_res = await client.post(
        "/api/v1/auth/login",
        json={"username_or_phone": staff_username, "password": "StrongPassword2026!"},
    )
    assert staff_login_res.status_code == 200
    assert staff_login_res.json()["user"]["status"] == "ACTIVE"


@pytest.mark.asyncio
async def test_change_password_flow(client: AsyncClient):
    suffix = uuid.uuid4().hex[:6]
    username = f"user_cp_{suffix}"
    old_password = "OldPassword123!"
    new_password = "NewPassword456!"

    # 1. Create and login user
    reg_res = await client.post(
        "/api/v1/auth/register",
        json={
            "full_name": "Change Password Test User",
            "username": username,
            "password": old_password,
            "email": f"{username}@test.com",
            "store_name": "Test Store CP",
        },
    )
    assert reg_res.status_code == 201
    token = reg_res.json()["access_token"]
    headers = {"Authorization": f"Bearer {token}"}

    # 2. Change password without token -> 401
    unauth_res = await client.post(
        "/api/v1/auth/change-password",
        json={"current_password": old_password, "new_password": new_password},
    )
    assert unauth_res.status_code == 401

    # 3. Change password with incorrect current password -> 400
    wrong_pw_res = await client.post(
        "/api/v1/auth/change-password",
        headers=headers,
        json={"current_password": "WrongPassword999!", "new_password": new_password},
    )
    assert wrong_pw_res.status_code == 400
    assert "Mật khẩu hiện tại không chính xác" in wrong_pw_res.json()["detail"]

    # 4. Change password with same password -> 400
    same_pw_res = await client.post(
        "/api/v1/auth/change-password",
        headers=headers,
        json={"current_password": old_password, "new_password": old_password},
    )
    assert same_pw_res.status_code == 400
    assert "Mật khẩu mới không được trùng" in same_pw_res.json()["detail"]

    # 5. Change password with weak new password (no uppercase or too short) -> 400
    weak_pw_res = await client.post(
        "/api/v1/auth/change-password",
        headers=headers,
        json={"current_password": old_password, "new_password": "weakpassword1"},
    )
    assert weak_pw_res.status_code == 400

    # 6. Change password successfully (POST)
    success_res = await client.post(
        "/api/v1/auth/change-password",
        headers=headers,
        json={"current_password": old_password, "new_password": new_password},
    )
    assert success_res.status_code == 200
    assert "Đổi mật khẩu thành công" in success_res.json()["message"]

    # 7. Old password no longer works -> 401
    old_login = await client.post(
        "/api/v1/auth/login",
        json={"username_or_phone": username, "password": old_password},
    )
    assert old_login.status_code == 401

    # 8. New password works -> 200
    new_login = await client.post(
        "/api/v1/auth/login",
        json={"username_or_phone": username, "password": new_password},
    )
    assert new_login.status_code == 200
    assert new_login.json()["user"]["username"] == username

    # 9. Test PUT alias for change-password
    new_token = new_login.json()["access_token"]
    put_headers = {"Authorization": f"Bearer {new_token}"}
    another_password = "AnotherPassword789!"
    put_res = await client.put(
        "/api/v1/auth/change-password",
        headers=put_headers,
        json={"current_password": new_password, "new_password": another_password},
    )
    assert put_res.status_code == 200
    assert "Đổi mật khẩu thành công" in put_res.json()["message"]

