import uuid
import random
import pytest
from httpx import AsyncClient


def random_vn_phone() -> str:
    """Generate a valid 10-digit Vietnamese mobile phone number."""
    return f"09{random.randint(10000000, 99999999)}"


@pytest.mark.asyncio
async def test_setup_initial_admin(client: AsyncClient):
    suffix = uuid.uuid4().hex[:6]
    admin_payload = {
        "store_id": 1,
        "full_name": "Nguyen Van Chu Quan",
        "username": f"admin_{suffix}",
        "phone_number": random_vn_phone(),
        "email": f"admin_{suffix}@test.com",
        "password": "Password123!",
        "role": "ADMIN",
    }
    res = await client.post("/api/v1/auth/setup-initial-admin", json=admin_payload)
    assert res.status_code == 201
    data = res.json()["data"]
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
        "phone_number": random_vn_phone(),
        "email": f"merchant_{suffix}@test.com",
        "store_name": "Tap Hoa An Binh",
    }
    res = await client.post("/api/v1/auth/register", json=payload)
    assert res.status_code == 201
    data = res.json()["data"]
    assert "access_token" in data
    assert data["user"]["username"] == f"merchant_{suffix}"
    assert data["user"]["role"] == "ADMIN"
    assert data["user"]["status"] == "ACTIVE"
    assert data["user"]["store_id"] is not None

    # Test duplicate username rejection
    dup_res = await client.post("/api/v1/auth/register", json=payload)
    assert dup_res.status_code == 400
    assert "đã được sử dụng" in dup_res.json()["message"]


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
            "phone_number": random_vn_phone(),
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
    token = login_res.json()["data"]["access_token"]

    # 2. Access /auth/me with Bearer token
    headers = {"Authorization": f"Bearer {token}"}
    me_res = await client.get("/api/v1/auth/me", headers=headers)
    assert me_res.status_code == 200
    me_data = me_res.json()["data"]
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
    admin_token = admin_login.json()["data"]["access_token"]
    admin_headers = {"Authorization": f"Bearer {admin_token}"}

    # 2. Admin creates a new STAFF user directly
    staff_suffix = uuid.uuid4().hex[:6]
    staff_username = f"staff_{staff_suffix}"
    staff_phone = random_vn_phone()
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
    staff_data = create_staff_res.json()["data"]
    assert staff_data["username"] == staff_username
    assert staff_data["role"] == "STAFF"

    # 3. Staff logs in with phone number
    staff_login = await client.post(
        "/api/v1/auth/login",
        json={"username_or_phone": staff_phone, "password": "StaffPassword123!"},
    )
    assert staff_login.status_code == 200
    staff_token = staff_login.json()["data"]["access_token"]
    staff_headers = {"Authorization": f"Bearer {staff_token}"}

    # 4. Staff accesses /auth/me -> 200 OK
    staff_me = await client.get("/api/v1/auth/me", headers=staff_headers)
    assert staff_me.status_code == 200
    assert staff_me.json()["data"]["role"] == "STAFF"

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
    assert "Không đủ quyền" in forbidden_res.json()["message"]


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
    admin_token = admin_res.json()["data"]["access_token"]
    admin_headers = {"Authorization": f"Bearer {admin_token}"}

    # 2. Admin invites staff
    staff_suffix = uuid.uuid4().hex[:6]
    staff_username = f"staff_{staff_suffix}"
    staff_phone = random_vn_phone()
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
    invite_data = invite_res.json()["data"]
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
    assert "chưa được kích hoạt" in login_attempt.json()["message"]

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
            "activation_token": "invalid_token_xyz_12345",
            "new_password": "StrongPassword2026!",
        },
    )
    assert bad_token_res.status_code == 400
    assert "Mã kích hoạt không hợp lệ" in bad_token_res.json()["message"]

    # 6. Attempt activation with valid token and strong password -> 200 OK
    valid_res = await client.post(
        "/api/v1/auth/activate",
        json={
            "username_or_phone": staff_username,
            "activation_token": activation_token,
            "new_password": "StrongPassword2026!",
        },
    )
    assert valid_res.status_code == 200
    activated_data = valid_res.json()["data"]
    assert activated_data["user"]["status"] == "ACTIVE"
    assert "access_token" in activated_data

    # 7. Re-using the activation token must fail -> 400
    reuse_res = await client.post(
        "/api/v1/auth/activate",
        json={
            "username_or_phone": staff_username,
            "activation_token": activation_token,
            "new_password": "AnotherPassword999!",
        },
    )
    assert reuse_res.status_code == 400
    assert "Mã kích hoạt không hợp lệ" in reuse_res.json()["message"]

    # 8. Staff logs in with new permanent password -> 200 OK
    normal_login = await client.post(
        "/api/v1/auth/login",
        json={"username_or_phone": staff_username, "password": "StrongPassword2026!"},
    )
    assert normal_login.status_code == 200
    assert normal_login.json()["data"]["user"]["username"] == staff_username


@pytest.mark.asyncio
async def test_change_password_flow(client: AsyncClient):
    suffix = uuid.uuid4().hex[:6]
    username = f"user_{suffix}"
    old_password = "OldPassword123!"
    new_password = "NewPassword456!"

    # Setup user
    await client.post(
        "/api/v1/auth/setup-initial-admin",
        json={
            "store_id": 1,
            "full_name": "Change Pass User",
            "username": username,
            "password": old_password,
            "role": "ADMIN",
        },
    )

    # 1. Login to get token
    login_res = await client.post(
        "/api/v1/auth/login",
        json={"username_or_phone": username, "password": old_password},
    )
    assert login_res.status_code == 200
    token = login_res.json()["data"]["access_token"]
    headers = {"Authorization": f"Bearer {token}"}

    # 2. Change password without auth header -> 401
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
    assert "Mật khẩu hiện tại không chính xác" in wrong_pw_res.json()["message"]

    # 4. Change password with same password -> 400
    same_pw_res = await client.post(
        "/api/v1/auth/change-password",
        headers=headers,
        json={"current_password": old_password, "new_password": old_password},
    )
    assert same_pw_res.status_code == 400
    assert "Mật khẩu mới không được trùng" in same_pw_res.json()["message"]

    # 5. Change password with weak new password (no uppercase or too short) -> 400 or 422
    weak_pw_res = await client.post(
        "/api/v1/auth/change-password",
        headers=headers,
        json={"current_password": old_password, "new_password": "weakpassword1"},
    )
    assert weak_pw_res.status_code in [400, 422]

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
    assert new_login.json()["data"]["user"]["username"] == username

    # 9. Test PUT alias for change-password
    new_token = new_login.json()["data"]["access_token"]
    put_headers = {"Authorization": f"Bearer {new_token}"}
    another_password = "AnotherPassword789!"
    put_res = await client.put(
        "/api/v1/auth/change-password",
        headers=put_headers,
        json={"current_password": new_password, "new_password": another_password},
    )
    assert put_res.status_code == 200
    assert "Đổi mật khẩu thành công" in put_res.json()["message"]


@pytest.mark.asyncio
async def test_validation_email_format(client: AsyncClient):
    """Test invalid email format rejection on registration."""
    invalid_email_payload = {
        "full_name": "Test User",
        "username": f"user_{uuid.uuid4().hex[:6]}",
        "password": "ValidPassword123!",
        "phone_number": random_vn_phone(),
        "email": "voan07082",  # Invalid email format (missing @domain.com)
    }
    res = await client.post("/api/v1/auth/register", json=invalid_email_payload)
    assert res.status_code == 400
    err_body = res.json()
    assert err_body["success"] is False
    assert err_body["error"]["code"] == "VALIDATION_FAILED"
    assert any(f["field"] == "email" for f in err_body["error"]["details"]["fields"])


@pytest.mark.asyncio
async def test_validation_phone_format(client: AsyncClient):
    """Test Vietnamese phone number format validation."""
    # Invalid phone format
    invalid_phone_payload = {
        "full_name": "Test User",
        "username": f"user_{uuid.uuid4().hex[:6]}",
        "password": "ValidPassword123!",
        "phone_number": "123456",  # Invalid format
        "email": "valid@test.com",
    }
    res = await client.post("/api/v1/auth/register", json=invalid_phone_payload)
    assert res.status_code == 400
    assert any(f["field"] == "phone_number" for f in res.json()["error"]["details"]["fields"])

    # Valid Vietnamese phone formats
    suffix = uuid.uuid4().hex[:6]
    valid_phone = random_vn_phone()
    valid_payload = {
        "full_name": "Valid Phone Merchant",
        "username": f"phone_user_{suffix}",
        "password": "ValidPassword123!",
        "phone_number": valid_phone,
        "email": f"phone_{suffix}@test.com",
    }
    valid_res = await client.post("/api/v1/auth/register", json=valid_payload)
    assert valid_res.status_code == 201
    assert valid_res.json()["data"]["user"]["phone_number"] == valid_phone


@pytest.mark.asyncio
async def test_validation_password_strength(client: AsyncClient):
    """Test password strength complexity requirements (BR-SEC-03)."""
    weak_passwords = [
        "123456",          # < 8 chars, no uppercase/lowercase
        "short1!",         # < 8 chars
        "nouppercase123!", # No uppercase
        "NOLOWERCASE123!", # No lowercase
        "NoDigitsAtAll!",  # No digits
    ]
    for weak_pw in weak_passwords:
        payload = {
            "full_name": "Weak Pass User",
            "username": f"weak_{uuid.uuid4().hex[:6]}",
            "password": weak_pw,
            "phone_number": random_vn_phone(),
            "email": f"weak_{uuid.uuid4().hex[:6]}@test.com",
        }
        res = await client.post("/api/v1/auth/register", json=payload)
        assert res.status_code == 400, f"Expected 400 for weak password '{weak_pw}', got {res.status_code}"
