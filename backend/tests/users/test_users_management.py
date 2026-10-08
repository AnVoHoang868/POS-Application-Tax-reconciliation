import uuid
import random
import pytest
from httpx import AsyncClient


async def register_merchant(client: AsyncClient, name_prefix: str = "Merchant"):
    suffix = uuid.uuid4().hex[:6]
    username = f"admin_{suffix}"
    password = "AdminPassword123!"
    payload = {
        "full_name": f"{name_prefix} {suffix}",
        "username": username,
        "password": password,
        "phone_number": f"097{random.randint(1000000, 9999999)}",
        "email": f"merchant_{suffix}@test.com",
        "store_name": f"Store {suffix}",
    }
    res = await client.post("/api/v1/auth/register", json=payload)
    assert res.status_code == 201, res.text
    token = res.json()["data"]["access_token"]
    user_info = res.json()["data"]["user"]
    return {
        "token": token,
        "headers": {"Authorization": f"Bearer {token}"},
        "user": user_info,
        "username": username,
        "password": password,
        "store_id": user_info["store_id"],
    }


async def create_staff(client: AsyncClient, admin_headers: dict, role: str = "STAFF", password: str = None):
    suffix = uuid.uuid4().hex[:6]
    username = f"user_{suffix}"
    payload = {
        "full_name": f"Nhan Vien {suffix}",
        "username": username,
        "phone_number": f"091{random.randint(1000000, 9999999)}",
        "email": f"staff_{suffix}@test.com",
        "role": role,
    }
    if password:
        payload["password"] = password

    res = await client.post("/api/v1/users/", json=payload, headers=admin_headers)
    assert res.status_code == 201, res.text
    data = res.json()["data"]
    user_data = data["user"]
    temp_pwd = data["temporary_password"]
    actual_pwd = password or temp_pwd

    # Login to obtain staff token
    login_res = await client.post(
        "/api/v1/auth/login",
        json={"username_or_phone": username, "password": actual_pwd},
    )
    assert login_res.status_code == 200, login_res.text
    token = login_res.json()["data"]["access_token"]

    return {
        "user": user_data,
        "username": username,
        "password": actual_pwd,
        "token": token,
        "headers": {"Authorization": f"Bearer {token}"},
    }


@pytest.mark.asyncio
async def test_user_creation_and_listing(client: AsyncClient):
    """
    Test Admin tạo nhân sự mới (Staff & Manager), tự sinh mật khẩu và phân trang/lọc danh sách.
    """
    merchant = await register_merchant(client, "Owner Boss")
    admin_headers = merchant["headers"]

    # 1. Tạo STAFF với mật khẩu tự sinh
    staff_suffix = uuid.uuid4().hex[:6]
    create_staff_res = await client.post(
        "/api/v1/users/",
        json={
            "full_name": f"Nguyen Van A {staff_suffix}",
            "username": f"staff_{staff_suffix}",
            "role": "STAFF",
        },
        headers=admin_headers,
    )
    assert create_staff_res.status_code == 201
    staff_res_data = create_staff_res.json()["data"]
    assert staff_res_data["user"]["role"] == "STAFF"
    assert staff_res_data["user"]["status"] == "ACTIVE"
    assert staff_res_data["temporary_password"] is not None
    assert len(staff_res_data["temporary_password"]) == 12

    # 2. Tạo MANAGER với mật khẩu chỉ định
    mgr_suffix = uuid.uuid4().hex[:6]
    create_mgr_res = await client.post(
        "/api/v1/users/",
        json={
            "full_name": f"Tran Cua Hang Truong {mgr_suffix}",
            "username": f"mgr_{mgr_suffix}",
            "password": "ManagerPass123!",
            "role": "MANAGER",
        },
        headers=admin_headers,
    )
    assert create_mgr_res.status_code == 201
    mgr_res_data = create_mgr_res.json()["data"]
    assert mgr_res_data["user"]["role"] == "MANAGER"
    assert mgr_res_data["temporary_password"] is None

    # 3. Chặn tạo ADMIN qua endpoint này
    bad_admin_res = await client.post(
        "/api/v1/users/",
        json={
            "full_name": "Fake Admin",
            "username": f"admin_fake_{staff_suffix}",
            "role": "ADMIN",
        },
        headers=admin_headers,
    )
    assert bad_admin_res.status_code == 400

    # 4. Lấy danh sách nhân sự
    list_res = await client.get("/api/v1/users/", headers=admin_headers)
    assert list_res.status_code == 200
    list_data = list_res.json()["data"]
    assert list_data["total"] >= 3  # Admin, Staff, Manager
    assert any(u["username"] == f"staff_{staff_suffix}" for u in list_data["items"])
    assert any(u["username"] == f"mgr_{mgr_suffix}" for u in list_data["items"])

    # 5. Lọc theo role=MANAGER
    filter_role_res = await client.get("/api/v1/users/?role=MANAGER", headers=admin_headers)
    assert filter_role_res.status_code == 200
    mgr_items = filter_role_res.json()["data"]["items"]
    assert all(u["role"] == "MANAGER" for u in mgr_items)

    # 6. Tìm kiếm theo username
    search_res = await client.get(f"/api/v1/users/?search=mgr_{mgr_suffix}", headers=admin_headers)
    assert search_res.status_code == 200
    search_items = search_res.json()["data"]["items"]
    assert len(search_items) == 1
    assert search_items[0]["username"] == f"mgr_{mgr_suffix}"


@pytest.mark.asyncio
async def test_rbac_permissions(client: AsyncClient):
    """
    Test ma trận phân quyền:
    - STAFF bị chặn 403 Forbidden với mọi API quản lý nhân sự.
    - MANAGER có quyền xem danh sách và chi tiết, nhưng không được tạo/xóa nhân viên.
    - ADMIN có toàn quyền.
    """
    merchant = await register_merchant(client, "Store Boss")
    admin_headers = merchant["headers"]

    staff = await create_staff(client, admin_headers, role="STAFF")
    manager = await create_staff(client, admin_headers, role="MANAGER")

    # 1. STAFF cố gắng xem danh sách -> 403
    staff_list_res = await client.get("/api/v1/users/", headers=staff["headers"])
    assert staff_list_res.status_code == 403

    # 2. STAFF cố gắng xem chi tiết -> 403
    staff_detail_res = await client.get(f"/api/v1/users/{staff['user']['id']}", headers=staff["headers"])
    assert staff_detail_res.status_code == 403

    # 3. MANAGER xem danh sách -> 200
    mgr_list_res = await client.get("/api/v1/users/", headers=manager["headers"])
    assert mgr_list_res.status_code == 200

    # 4. MANAGER xem chi tiết STAFF -> 200
    mgr_detail_res = await client.get(f"/api/v1/users/{staff['user']['id']}", headers=manager["headers"])
    assert mgr_detail_res.status_code == 200

    # 5. MANAGER cố gắng tạo mới nhân sự -> 403 (Admin only)
    mgr_create_res = await client.post(
        "/api/v1/users/",
        json={"full_name": "Newbie", "username": f"newbie_{uuid.uuid4().hex[:4]}", "role": "STAFF"},
        headers=manager["headers"],
    )
    assert mgr_create_res.status_code == 403

    # 6. MANAGER cố gắng xóa STAFF -> 403 (Admin only)
    mgr_del_res = await client.delete(f"/api/v1/users/{staff['user']['id']}", headers=manager["headers"])
    assert mgr_del_res.status_code == 403


@pytest.mark.asyncio
async def test_status_management_and_suspended_lockout(client: AsyncClient):
    """
    Test tính năng cốt lõi: Thay đổi trạng thái ACTIVE, INACTIVE, SUSPENDED
    và xác minh hiệu lực khóa ngay lập tức (cả token hiện hữu và đăng nhập mới).
    """
    merchant = await register_merchant(client, "Boss Status")
    admin_headers = merchant["headers"]

    staff = await create_staff(client, admin_headers, role="STAFF", password="StaffPassword123!")
    staff_id = staff["user"]["id"]
    staff_headers = staff["headers"]

    # 1. Staff gọi /auth/me thành công khi ACTIVE
    me_res = await client.get("/api/v1/auth/me", headers=staff_headers)
    assert me_res.status_code == 200
    assert me_res.json()["data"]["status"] == "ACTIVE"

    # 2. Admin đổi trạng thái sang SUSPENDED (Tạm khóa nhân viên vi phạm)
    suspend_res = await client.patch(
        f"/api/v1/users/{staff_id}/status",
        json={"status": "SUSPENDED", "reason": "Tạm khóa do phát hiện lệch quỹ quầy thu ngân"},
        headers=admin_headers,
    )
    assert suspend_res.status_code == 200
    assert suspend_res.json()["data"]["status"] == "SUSPENDED"

    # 3. Token hiện tại của Staff lập tức bị chặn (HTTP 403 Forbidden)
    locked_res = await client.get("/api/v1/auth/me", headers=staff_headers)
    assert locked_res.status_code == 403
    assert "SUSPENDED" in locked_res.text

    # 4. Staff cố gắng đăng nhập lại -> Bị từ chối HTTP 403
    relogin_res = await client.post(
        "/api/v1/auth/login",
        json={"username_or_phone": staff["username"], "password": "StaffPassword123!"},
    )
    assert relogin_res.status_code == 403
    assert "đang bị khóa" in relogin_res.text

    # 5. Manager cũng có quyền chuyển trạng thái STAFF sang ACTIVE trở lại
    manager = await create_staff(client, admin_headers, role="MANAGER", password="ManagerPassword123!")
    activate_res = await client.patch(
        f"/api/v1/users/{staff_id}/status",
        json={"status": "ACTIVE", "reason": "Đã đối soát xong két, mở khóa làm việc"},
        headers=manager["headers"],
    )
    assert activate_res.status_code == 200
    assert activate_res.json()["data"]["status"] == "ACTIVE"

    # 6. Staff đăng nhập lại thành công
    active_login_res = await client.post(
        "/api/v1/auth/login",
        json={"username_or_phone": staff["username"], "password": "StaffPassword123!"},
    )
    assert active_login_res.status_code == 200


@pytest.mark.asyncio
async def test_anti_lockout_and_admin_protection(client: AsyncClient):
    """
    Test các ràng buộc an toàn:
    - Không thể tự khóa chính mình.
    - Không thể tự xóa chính mình.
    - Không thể thay đổi trạng thái của ADMIN.
    - Manager không thể can thiệp vào tài khoản ADMIN hoặc MANAGER khác.
    """
    merchant = await register_merchant(client, "Super Boss")
    admin_headers = merchant["headers"]
    admin_id = merchant["user"]["id"]

    manager = await create_staff(client, admin_headers, role="MANAGER")
    mgr_id = manager["user"]["id"]
    mgr_headers = manager["headers"]

    # 1. Admin tự khóa chính mình -> 400 Bad Request
    self_suspend_res = await client.patch(
        f"/api/v1/users/{admin_id}/status",
        json={"status": "SUSPENDED"},
        headers=admin_headers,
    )
    assert self_suspend_res.status_code == 400
    assert "Không thể tự thay đổi" in self_suspend_res.text

    # 2. Admin tự xóa chính mình -> 400 Bad Request
    self_del_res = await client.delete(f"/api/v1/users/{admin_id}", headers=admin_headers)
    assert self_del_res.status_code == 400

    # 3. Manager cố gắng khóa ADMIN -> 403 Forbidden
    mgr_lock_admin_res = await client.patch(
        f"/api/v1/users/{admin_id}/status",
        json={"status": "SUSPENDED"},
        headers=mgr_headers,
    )
    assert mgr_lock_admin_res.status_code == 403

    # 4. Manager khác cố khóa Manager này -> 403 Forbidden
    manager2 = await create_staff(client, admin_headers, role="MANAGER")
    mgr2_lock_mgr1 = await client.patch(
        f"/api/v1/users/{mgr_id}/status",
        json={"status": "SUSPENDED"},
        headers=manager2["headers"],
    )
    assert mgr2_lock_mgr1.status_code == 403


@pytest.mark.asyncio
async def test_role_update_and_password_reset(client: AsyncClient):
    """
    Test Admin thăng/giáng vai trò (STAFF <-> MANAGER) và đặt lại mật khẩu nhân sự.
    """
    merchant = await register_merchant(client, "Role Boss")
    admin_headers = merchant["headers"]

    staff = await create_staff(client, admin_headers, role="STAFF")
    staff_id = staff["user"]["id"]

    # 1. Thăng cấp STAFF lên MANAGER
    promote_res = await client.patch(
        f"/api/v1/users/{staff_id}/role",
        json={"role": "MANAGER"},
        headers=admin_headers,
    )
    assert promote_res.status_code == 200
    assert promote_res.json()["data"]["role"] == "MANAGER"

    # 2. Giáng cấp MANAGER về STAFF
    demote_res = await client.patch(
        f"/api/v1/users/{staff_id}/role",
        json={"role": "STAFF"},
        headers=admin_headers,
    )
    assert demote_res.status_code == 200
    assert demote_res.json()["data"]["role"] == "STAFF"

    # 3. Reset password ngẫu nhiên
    reset_auto_res = await client.post(
        f"/api/v1/users/{staff_id}/reset-password",
        json={},
        headers=admin_headers,
    )
    assert reset_auto_res.status_code == 200
    new_temp_pwd = reset_auto_res.json()["data"]["temporary_password"]
    assert new_temp_pwd is not None

    # Đăng nhập bằng mật khẩu mới
    new_login_res = await client.post(
        "/api/v1/auth/login",
        json={"username_or_phone": staff["username"], "password": new_temp_pwd},
    )
    assert new_login_res.status_code == 200

    # 4. Reset password chỉ định
    explicit_pwd = "ExplicitPass2026!"
    reset_exp_res = await client.post(
        f"/api/v1/users/{staff_id}/reset-password",
        json={"new_password": explicit_pwd},
        headers=admin_headers,
    )
    assert reset_exp_res.status_code == 200
    assert reset_exp_res.json()["data"]["temporary_password"] is None

    # Đăng nhập bằng mật khẩu chỉ định
    exp_login_res = await client.post(
        "/api/v1/auth/login",
        json={"username_or_phone": staff["username"], "password": explicit_pwd},
    )
    assert exp_login_res.status_code == 200


@pytest.mark.asyncio
async def test_tenant_isolation_and_soft_delete(client: AsyncClient):
    """
    Test cô lập dữ liệu đa chi nhánh (Tenant Isolation) và xóa mềm (Soft delete).
    """
    store1 = await register_merchant(client, "Store 1")
    store2 = await register_merchant(client, "Store 2")

    staff1 = await create_staff(client, store1["headers"], role="STAFF")
    staff1_id = staff1["user"]["id"]

    # 1. Store 2 không thể xem Staff của Store 1 -> 404
    view_cross_res = await client.get(f"/api/v1/users/{staff1_id}", headers=store2["headers"])
    assert view_cross_res.status_code == 404

    # 2. Store 2 không thể khóa Staff của Store 1 -> 404
    lock_cross_res = await client.patch(
        f"/api/v1/users/{staff1_id}/status",
        json={"status": "SUSPENDED"},
        headers=store2["headers"],
    )
    assert lock_cross_res.status_code == 404

    # 3. Store 1 xóa mềm Staff 1 -> 200
    del_res = await client.delete(f"/api/v1/users/{staff1_id}", headers=store1["headers"])
    assert del_res.status_code == 200

    # 4. Truy vấn lại Staff 1 -> 404 (đã bị xóa mềm)
    get_del_res = await client.get(f"/api/v1/users/{staff1_id}", headers=store1["headers"])
    assert get_del_res.status_code == 404

    # 5. Danh sách của Store 1 không còn chứa Staff 1
    list1_res = await client.get("/api/v1/users/", headers=store1["headers"])
    assert list1_res.status_code == 200
    assert not any(u["id"] == staff1_id for u in list1_res.json()["data"]["items"])
