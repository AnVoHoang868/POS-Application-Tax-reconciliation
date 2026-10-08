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


@pytest.mark.asyncio
async def test_account_creation_cash_bank_ewallet_and_listing(client: AsyncClient):
    """
    Test tạo mới các loại tài khoản sổ quỹ (CASH, BANK, E_WALLET) và truy vấn danh sách theo prefix chuẩn /api/v1/accounts.
    """
    merchant = await register_merchant(client, "Chu Cua Hang 1")
    headers = merchant["headers"]

    # 1. Tạo két tiền mặt (CASH)
    cash_payload = {
        "name": "Két tiền mặt quầy thu ngân",
        "account_type": "CASH",
        "initial_balance": 5_000_000,
        "is_default": True,
        "description": "Két tiền mặt đặt tại quầy 1",
    }
    cash_res = await client.post("/api/v1/accounts/", json=cash_payload, headers=headers)
    assert cash_res.status_code == 201, cash_res.text
    cash_data = cash_res.json()["data"]
    assert cash_data["name"] == "Két tiền mặt quầy thu ngân"
    assert cash_data["account_type"] == "CASH"
    assert cash_data["initial_balance"] == 5_000_000
    assert cash_data["current_balance"] == 5_000_000
    assert cash_data["is_default"] is True
    assert cash_data["status"] == "ACTIVE"
    cash_id = cash_data["id"]

    # 2. Tạo tài khoản ngân hàng (BANK)
    bank_payload = {
        "name": "Tài khoản MB Bank Cửa Hàng",
        "account_type": "BANK",
        "bank_name": "MB",
        "account_number": "0987654321",
        "branch": "Hội sở chính",
        "account_holder_name": "HO KINH DOANH AN VO",
        "initial_balance": 20_000_000,
        "is_default": True,
        "description": "Tài khoản nhận tiền chuyển khoản VietQR",
    }
    bank_res = await client.post("/api/v1/accounts/", json=bank_payload, headers=headers)
    assert bank_res.status_code == 201, bank_res.text
    bank_data = bank_res.json()["data"]
    assert bank_data["account_type"] == "BANK"
    assert bank_data["bank_name"] == "MB"
    assert bank_data["account_number"] == "0987654321"
    assert bank_data["account_holder_name"] == "HO KINH DOANH AN VO"
    assert bank_data["initial_balance"] == 20_000_000
    assert bank_data["current_balance"] == 20_000_000
    bank_id = bank_data["id"]

    # 3. Tạo ví điện tử (E_WALLET)
    ewallet_payload = {
        "name": "Ví MoMo Kinh Doanh",
        "account_type": "E_WALLET",
        "account_number": "0901234567",
        "initial_balance": 1_000_000,
        "is_default": False,
    }
    ewallet_res = await client.post("/api/v1/accounts/", json=ewallet_payload, headers=headers)
    assert ewallet_res.status_code == 201, ewallet_res.text
    ewallet_data = ewallet_res.json()["data"]
    assert ewallet_data["account_type"] == "E_WALLET"
    assert ewallet_data["current_balance"] == 1_000_000

    # 4. Lấy danh sách qua /api/v1/accounts
    list_res = await client.get("/api/v1/accounts/", headers=headers)
    assert list_res.status_code == 200
    accounts = list_res.json()["data"]
    assert len(accounts) == 3

    # 5. Lọc theo account_type
    cash_filter_res = await client.get("/api/v1/accounts/?account_type=CASH", headers=headers)
    assert cash_filter_res.status_code == 200
    assert len(cash_filter_res.json()["data"]) == 1
    assert cash_filter_res.json()["data"][0]["id"] == cash_id

    bank_filter_res = await client.get("/api/v1/accounts/?account_type=BANK", headers=headers)
    assert bank_filter_res.status_code == 200
    assert len(bank_filter_res.json()["data"]) == 1
    assert bank_filter_res.json()["data"][0]["id"] == bank_id

    # 6. Xem chi tiết tài khoản theo ID
    detail_res = await client.get(f"/api/v1/accounts/{bank_id}", headers=headers)
    assert detail_res.status_code == 200
    assert detail_res.json()["data"]["name"] == "Tài khoản MB Bank Cửa Hàng"


@pytest.mark.asyncio
async def test_accounts_rbac_and_dod_enforcement(client: AsyncClient):
    """
    Tiêu chuẩn hoàn thành (DoD) Module 1:
    - Đăng nhập tài khoản với quyền STAFF thì không truy cập được màn hình cấu hình hệ thống hay báo cáo tài chính (HTTP 403).
    - MANAGER được xem danh sách sổ quỹ, nhưng không được tạo/xóa tài khoản cấu hình hệ thống.
    - ADMIN có toàn quyền cấu hình, tạo mới, chỉnh sửa và đóng tài khoản.
    """
    merchant = await register_merchant(client, "Store Boss")
    admin_headers = merchant["headers"]
    store_id = merchant["store_id"]

    # 1. Admin tạo trước 1 tài khoản két tiền
    acc_res = await client.post(
        "/api/v1/accounts/",
        json={"name": "Két thu ngân", "account_type": "CASH", "initial_balance": 2_000_000},
        headers=admin_headers,
    )
    assert acc_res.status_code == 201
    account_id = acc_res.json()["data"]["id"]

    # 2. Tạo nhân viên STAFF
    staff_suffix = uuid.uuid4().hex[:6]
    staff_res = await client.post(
        "/api/v1/auth/register-staff",
        json={
            "store_id": store_id,
            "full_name": "Nguyen Van Staff",
            "username": f"staff_{staff_suffix}",
            "phone_number": f"092{random.randint(1000000, 9999999)}",
            "email": f"staff_{staff_suffix}@test.com",
            "password": "StaffPassword123!",
            "role": "STAFF",
        },
        headers=admin_headers,
    )
    assert staff_res.status_code == 201

    staff_login = await client.post(
        "/api/v1/auth/login",
        json={"username_or_phone": f"staff_{staff_suffix}", "password": "StaffPassword123!"},
    )
    assert staff_login.status_code == 200
    staff_headers = {"Authorization": f"Bearer {staff_login.json()["data"]['access_token']}"}

    # 3. Tạo Quản lý MANAGER
    manager_suffix = uuid.uuid4().hex[:6]
    manager_res = await client.post(
        "/api/v1/auth/register-staff",
        json={
            "store_id": store_id,
            "full_name": "Tran Van Manager",
            "username": f"manager_{manager_suffix}",
            "phone_number": f"093{random.randint(1000000, 9999999)}",
            "email": f"manager_{manager_suffix}@test.com",
            "password": "ManagerPassword123!",
            "role": "MANAGER",
        },
        headers=admin_headers,
    )
    assert manager_res.status_code == 201

    manager_login = await client.post(
        "/api/v1/auth/login",
        json={"username_or_phone": f"manager_{manager_suffix}", "password": "ManagerPassword123!"},
    )
    assert manager_login.status_code == 200
    manager_headers = {"Authorization": f"Bearer {manager_login.json()["data"]['access_token']}"}

    # 4. Kiểm tra quyền của STAFF (Phải bị chặn 403 Forbidden)
    staff_get = await client.get("/api/v1/accounts/", headers=staff_headers)
    assert staff_get.status_code == 403, "STAFF không được phép xem danh sách sổ quỹ"

    staff_post = await client.post(
        "/api/v1/accounts/",
        json={"name": "Két trái phép", "account_type": "CASH"},
        headers=staff_headers,
    )
    assert staff_post.status_code == 403, "STAFF không được phép tạo tài khoản"

    staff_summary = await client.get("/api/v1/accounts/summary", headers=staff_headers)
    assert staff_summary.status_code == 403, "STAFF không được phép xem tổng hợp số dư sổ quỹ"

    staff_detail = await client.get(f"/api/v1/accounts/{account_id}", headers=staff_headers)
    assert staff_detail.status_code == 403

    # 5. Kiểm tra quyền của MANAGER (Được xem danh sách và báo cáo, nhưng không được tạo/cấu hình)
    mgr_get = await client.get("/api/v1/accounts/", headers=manager_headers)
    assert mgr_get.status_code == 200
    assert len(mgr_get.json()["data"]) == 1

    mgr_summary = await client.get("/api/v1/accounts/summary", headers=manager_headers)
    assert mgr_summary.status_code == 200
    assert mgr_summary.json()["data"]["cash_balance"] == 2_000_000

    mgr_detail = await client.get(f"/api/v1/accounts/{account_id}", headers=manager_headers)
    assert mgr_detail.status_code == 200

    # MANAGER cố tình tạo hoặc xóa tài khoản -> 403 Forbidden
    mgr_post = await client.post(
        "/api/v1/accounts/",
        json={"name": "Tài khoản phụ", "account_type": "CASH"},
        headers=manager_headers,
    )
    assert mgr_post.status_code == 403, "MANAGER không được phép cấu hình tài khoản mới"

    mgr_delete = await client.delete(f"/api/v1/accounts/{account_id}", headers=manager_headers)
    assert mgr_delete.status_code == 403, "MANAGER không được phép đóng/xóa tài khoản"


@pytest.mark.asyncio
async def test_accounts_multi_tenant_isolation(client: AsyncClient):
    """
    Kiểm tra cô lập dữ liệu đa chi nhánh / cửa hàng (Multi-Tenant Isolation).
    Dữ liệu cửa hàng A tuyệt đối không bị nhìn thấy hoặc thao tác bởi cửa hàng B.
    """
    merchant_a = await register_merchant(client, "Cua Hang A")
    merchant_b = await register_merchant(client, "Cua Hang B")

    # Store A tạo tài khoản
    res_a = await client.post(
        "/api/v1/accounts/",
        json={"name": "Két riêng của A", "account_type": "CASH", "initial_balance": 10_000_000},
        headers=merchant_a["headers"],
    )
    assert res_a.status_code == 201
    account_a_id = res_a.json()["data"]["id"]

    # Store B tạo tài khoản
    res_b = await client.post(
        "/api/v1/accounts/",
        json={"name": "Két riêng của B", "account_type": "CASH", "initial_balance": 5_000_000},
        headers=merchant_b["headers"],
    )
    assert res_b.status_code == 201
    account_b_id = res_b.json()["data"]["id"]

    # Store A chỉ thấy tài khoản của mình
    list_a = await client.get("/api/v1/accounts/", headers=merchant_a["headers"])
    assert list_a.status_code == 200
    ids_a = [acc["id"] for acc in list_a.json()["data"]]
    assert account_a_id in ids_a
    assert account_b_id not in ids_a

    # Store B chỉ thấy tài khoản của mình
    list_b = await client.get("/api/v1/accounts/", headers=merchant_b["headers"])
    assert list_b.status_code == 200
    ids_b = [acc["id"] for acc in list_b.json()["data"]]
    assert account_b_id in ids_b
    assert account_a_id not in ids_b

    # Store B cố tình truy cập tài khoản của Store A -> 404 Not Found
    attack_get = await client.get(f"/api/v1/accounts/{account_a_id}", headers=merchant_b["headers"])
    assert attack_get.status_code == 404

    # Store B cố tình cập nhật tài khoản của Store A -> 404 Not Found
    attack_put = await client.put(
        f"/api/v1/accounts/{account_a_id}",
        json={"name": "Tấn công đổi tên"},
        headers=merchant_b["headers"],
    )
    assert attack_put.status_code == 404

    # Store B cố tình điều chỉnh số dư của Store A -> 404 Not Found
    attack_adjust = await client.post(
        f"/api/v1/accounts/{account_a_id}/adjust",
        json={"adjusted_balance": 0, "reason": "Tấn công rút ruột"},
        headers=merchant_b["headers"],
    )
    assert attack_adjust.status_code == 404


@pytest.mark.asyncio
async def test_accounts_summary_and_balance_adjustment(client: AsyncClient):
    """
    Test tính năng tổng hợp số dư (Cashbook Summary) và điều chỉnh số dư (Audit balance).
    """
    merchant = await register_merchant(client, "Chu Cua Hang Tong Hop")
    headers = merchant["headers"]

    # Khởi tạo 2 két tiền mặt và 1 tài khoản ngân hàng
    await client.post(
        "/api/v1/accounts/",
        json={"name": "Két quầy 1", "account_type": "CASH", "initial_balance": 3_000_000},
        headers=headers,
    )
    res_cash2 = await client.post(
        "/api/v1/accounts/",
        json={"name": "Két quầy 2", "account_type": "CASH", "initial_balance": 7_000_000},
        headers=headers,
    )
    cash2_id = res_cash2.json()["data"]["id"]

    await client.post(
        "/api/v1/accounts/",
        json={
            "name": "Techcombank Công ty",
            "account_type": "BANK",
            "bank_name": "Techcombank",
            "account_number": "19033334444",
            "initial_balance": 50_000_000,
        },
        headers=headers,
    )

    # Xem tổng hợp
    summary_res = await client.get("/api/v1/accounts/summary", headers=headers)
    assert summary_res.status_code == 200
    summary = summary_res.json()["data"]
    assert summary["cash_balance"] == 10_000_000
    assert summary["bank_balance"] == 50_000_000
    assert summary["e_wallet_balance"] == 0
    assert summary["total_balance"] == 60_000_000
    assert summary["total_accounts"] == 3

    # Kiểm kê phát hiện két 2 thiếu 500k -> Điều chỉnh số dư còn 6.500.000
    adjust_res = await client.post(
        f"/api/v1/accounts/{cash2_id}/adjust",
        json={
            "adjusted_balance": 6_500_000,
            "reason": "Kiểm kê két cuối ca 2 phát hiện thiếu hụt tiền lẻ",
        },
        headers=headers,
    )
    assert adjust_res.status_code == 200
    assert adjust_res.json()["data"]["current_balance"] == 6_500_000

    # Kiểm tra lại tổng hợp số dư sau khi điều chỉnh
    summary_after = (await client.get("/api/v1/accounts/summary", headers=headers)).json()["data"]
    assert summary_after["cash_balance"] == 9_500_000
    assert summary_after["total_balance"] == 59_500_000


@pytest.mark.asyncio
async def test_accounts_update_and_soft_close(client: AsyncClient):
    """
    Test cập nhật metadata tài khoản và đóng tài khoản (soft-close).
    """
    merchant = await register_merchant(client, "Chu Shop Update")
    headers = merchant["headers"]

    create_res = await client.post(
        "/api/v1/accounts/",
        json={
            "name": "Két tạm",
            "account_type": "CASH",
            "initial_balance": 1_000_000,
            "description": "Két thử nghiệm",
        },
        headers=headers,
    )
    acc_id = create_res.json()["data"]["id"]

    # Cập nhật tên và ghi chú
    patch_res = await client.patch(
        f"/api/v1/accounts/{acc_id}",
        json={"name": "Két chính thức quầy 3", "description": "Đã đổi thành két chính thức"},
        headers=headers,
    )
    assert patch_res.status_code == 200
    assert patch_res.json()["data"]["name"] == "Két chính thức quầy 3"
    assert patch_res.json()["data"]["description"] == "Đã đổi thành két chính thức"

    # Đóng tài khoản
    delete_res = await client.delete(f"/api/v1/accounts/{acc_id}", headers=headers)
    assert delete_res.status_code == 200
    assert delete_res.json()["data"]["status"] == "CLOSED"

    # Đóng lần 2 -> Báo lỗi 400 Bad Request
    dup_delete = await client.delete(f"/api/v1/accounts/{acc_id}", headers=headers)
    assert dup_delete.status_code == 400


@pytest.mark.asyncio
async def test_accounts_validation(client: AsyncClient):
    """
    Test các ràng buộc kiểm tra hợp lệ dữ liệu:
    - Trùng tên tài khoản trong cùng 1 cửa hàng.
    - Số dư ban đầu không được âm.
    - Loại tài khoản không hợp lệ.
    """
    merchant = await register_merchant(client, "Chu Shop Validation")
    headers = merchant["headers"]

    # 1. Tạo tài khoản hợp lệ
    await client.post(
        "/api/v1/accounts/",
        json={"name": "Két duy nhất", "account_type": "CASH", "initial_balance": 500_000},
        headers=headers,
    )

    # 2. Tạo trùng tên trong cùng cửa hàng -> 400
    dup_res = await client.post(
        "/api/v1/accounts/",
        json={"name": "Két duy nhất", "account_type": "BANK"},
        headers=headers,
    )
    assert dup_res.status_code == 400
    assert "đã tồn tại" in dup_res.json()["message"]

    # 3. Số dư âm -> 400 VALIDATION_FAILED
    neg_res = await client.post(
        "/api/v1/accounts/",
        json={"name": "Két âm tiền", "account_type": "CASH", "initial_balance": -100_000},
        headers=headers,
    )
    assert neg_res.status_code == 400
    assert neg_res.json()["error"]["code"] == "VALIDATION_FAILED"

    # 4. Loại tài khoản không hợp lệ -> 400 VALIDATION_FAILED
    invalid_type = await client.post(
        "/api/v1/accounts/",
        json={"name": "Két ảo", "account_type": "CRYPTO_BITCOIN"},
        headers=headers,
    )
    assert invalid_type.status_code == 400
    assert invalid_type.json()["error"]["details"]["fields"][0]["field"] == "account_type"
