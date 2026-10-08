import uuid
import random
from decimal import Decimal
from datetime import date, timedelta
import pytest
from httpx import AsyncClient


def random_vn_phone() -> str:
    """Generate a valid 10-digit Vietnamese mobile phone number."""
    return f"09{random.randint(10000000, 99999999)}"


def unique_code(prefix: str) -> str:
    return f"{prefix}_{uuid.uuid4().hex[:8].upper()}"


@pytest.mark.asyncio
async def test_admin_creates_product_with_barcode_and_tax(client: AsyncClient):
    """
    TC01: Admin creates product with full fields (barcode, price, cost_price, tax_category).
    """
    suffix = uuid.uuid4().hex[:6]
    # Register Admin & Store
    reg_res = await client.post(
        "/api/v1/auth/register",
        json={
            "full_name": "Admin Store 1",
            "username": f"admin_prod_{suffix}",
            "password": "Password123!",
            "phone_number": random_vn_phone(),
            "store_name": f"Store {suffix}",
        },
    )
    assert reg_res.status_code == 201
    admin_token = reg_res.json()["data"]["access_token"]
    admin_headers = {"Authorization": f"Bearer {admin_token}"}

    sku = unique_code("SKU")
    barcode = unique_code("893")
    payload = {
        "sku": sku,
        "barcode": barcode,
        "name": "Nước tăng lực Redbull 250ml",
        "unit": "lon",
        "cost_price": 10000,
        "price": 15000,
        "stock_quantity": "100.000",
        "status": "ACTIVE",
        "tax_category_id": "DISTRIBUTION_GOODS",
    }
    create_res = await client.post("/api/v1/products/", json=payload, headers=admin_headers)
    assert create_res.status_code == 201
    data = create_res.json()["data"]
    assert data["sku"] == sku
    assert data["barcode"] == barcode
    assert data["name"] == "Nước tăng lực Redbull 250ml"
    assert data["price"] == 15000
    assert data["cost_price"] == 10000
    assert data["unit"] == "lon"
    assert data["is_deleted"] is False
    assert data["tax_category"]["id"] == "DISTRIBUTION_GOODS"


@pytest.mark.asyncio
async def test_duplicate_sku_and_barcode_rejected(client: AsyncClient):
    """
    TC02: System rejects duplicate SKU or Barcode in the same store.
    """
    suffix = uuid.uuid4().hex[:6]
    reg_res = await client.post(
        "/api/v1/auth/register",
        json={
            "full_name": "Admin Dup Test",
            "username": f"admin_dup_{suffix}",
            "password": "Password123!",
            "phone_number": random_vn_phone(),
        },
    )
    admin_headers = {"Authorization": f"Bearer {reg_res.json()["data"]['access_token']}"}

    sku = unique_code("DUP_SKU")
    barcode = unique_code("DUP_BAR")
    payload = {
        "sku": sku,
        "barcode": barcode,
        "name": "Sản phẩm thử nghiệm",
        "price": 50000,
    }
    # First create: OK
    res1 = await client.post("/api/v1/products/", json=payload, headers=admin_headers)
    assert res1.status_code == 201

    # Duplicate SKU: 400
    dup_sku_payload = {
        "sku": sku,
        "barcode": unique_code("DIFF_BAR"),
        "name": "Sản phẩm trùng SKU",
        "price": 60000,
    }
    res_dup_sku = await client.post("/api/v1/products/", json=dup_sku_payload, headers=admin_headers)
    assert res_dup_sku.status_code == 400
    assert "đã tồn tại" in res_dup_sku.json()["message"]

    # Duplicate Barcode: 400
    dup_bar_payload = {
        "sku": unique_code("DIFF_SKU"),
        "barcode": barcode,
        "name": "Sản phẩm trùng Barcode",
        "price": 70000,
    }
    res_dup_bar = await client.post("/api/v1/products/", json=dup_bar_payload, headers=admin_headers)
    assert res_dup_bar.status_code == 400
    assert "Mã vạch" in res_dup_bar.json()["message"]


@pytest.mark.asyncio
async def test_staff_reads_and_searches_and_scans_barcode(client: AsyncClient):
    """
    TC03: Staff reads list, searches keyword, and scans barcode successfully.
    """
    suffix = uuid.uuid4().hex[:6]
    # Admin setup
    admin_res = await client.post(
        "/api/v1/auth/register",
        json={
            "full_name": "Admin Boss",
            "username": f"admin_scan_{suffix}",
            "password": "Password123!",
            "phone_number": random_vn_phone(),
        },
    )
    admin_headers = {"Authorization": f"Bearer {admin_res.json()["data"]['access_token']}"}

    # Admin creates staff
    staff_username = f"cashier_{suffix}"
    staff_pass = "StaffPass123!"
    staff_create = await client.post(
        "/api/v1/auth/register-staff",
        json={
            "full_name": "Thu Ngan A",
            "username": staff_username,
            "password": staff_pass,
            "role": "STAFF",
        },
        headers=admin_headers,
    )
    assert staff_create.status_code == 201

    # Staff login
    staff_login = await client.post(
        "/api/v1/auth/login",
        json={"username_or_phone": staff_username, "password": staff_pass},
    )
    staff_headers = {"Authorization": f"Bearer {staff_login.json()["data"]['access_token']}"}

    # Admin adds 2 products
    bar1 = unique_code("BAR_A")
    sku1 = unique_code("SKU_A")
    await client.post(
        "/api/v1/products/",
        json={"sku": sku1, "barcode": bar1, "name": "Bánh mì Pate", "price": 20000, "cost_price": 12000},
        headers=admin_headers,
    )
    sku2 = unique_code("SKU_B")
    await client.post(
        "/api/v1/products/",
        json={"sku": sku2, "name": "Trà sữa Trân châu", "price": 35000, "cost_price": 18000},
        headers=admin_headers,
    )

    # 1. Staff lists products
    list_res = await client.get("/api/v1/products/", headers=staff_headers)
    assert list_res.status_code == 200
    list_data = list_res.json()["data"]
    assert list_data["total"] >= 2
    assert len(list_data["items"]) >= 2

    # Staff price masking: cost_price must be 0 for STAFF
    for item in list_data["items"]:
        assert item["cost_price"] == 0

    # 2. Staff searches by keyword "Bánh mì"
    search_res = await client.get("/api/v1/products/?keyword=Bánh+mì", headers=staff_headers)
    assert search_res.status_code == 200
    search_data = search_res.json()["data"]
    assert search_data["total"] == 1
    assert search_data["items"][0]["name"] == "Bánh mì Pate"

    # 3. Staff scans barcode
    scan_res = await client.get(f"/api/v1/products/barcode/{bar1}", headers=staff_headers)
    assert scan_res.status_code == 200
    assert scan_res.json()["data"]["sku"] == sku1
    assert scan_res.json()["data"]["name"] == "Bánh mì Pate"
    assert scan_res.json()["data"]["cost_price"] == 0  # Masked for Staff


@pytest.mark.asyncio
async def test_rbac_staff_cannot_mutate_products(client: AsyncClient):
    """
    TC04: RBAC Guard - Staff receives 403 Forbidden when attempting Create, Update, or Delete.
    """
    suffix = uuid.uuid4().hex[:6]
    # Admin setup
    admin_res = await client.post(
        "/api/v1/auth/register",
        json={
            "full_name": "Admin RBAC",
            "username": f"admin_rbac_{suffix}",
            "password": "Password123!",
            "phone_number": random_vn_phone(),
        },
    )
    admin_headers = {"Authorization": f"Bearer {admin_res.json()["data"]['access_token']}"}

    # Staff setup
    staff_username = f"staff_deny_{suffix}"
    staff_pass = "StaffPass123!"
    await client.post(
        "/api/v1/auth/register-staff",
        json={
            "full_name": "Thu Ngan Deny",
            "username": staff_username,
            "password": staff_pass,
            "role": "STAFF",
        },
        headers=admin_headers,
    )
    staff_login = await client.post(
        "/api/v1/auth/login",
        json={"username_or_phone": staff_username, "password": staff_pass},
    )
    staff_headers = {"Authorization": f"Bearer {staff_login.json()["data"]['access_token']}"}

    # Admin creates 1 product
    prod = (
        await client.post(
            "/api/v1/products/",
            json={"sku": unique_code("SKU"), "name": "Kem Tràng Tiền", "price": 12000},
            headers=admin_headers,
        )
    ).json()["data"]
    product_id = prod["id"]

    # 1. Staff attempts Create -> 403
    create_fail = await client.post(
        "/api/v1/products/",
        json={"sku": unique_code("SKU_FAIL"), "name": "Illegal Item", "price": 1000},
        headers=staff_headers,
    )
    assert create_fail.status_code == 403
    assert "Không đủ quyền" in create_fail.json()["message"]

    # 2. Staff attempts Update -> 403
    update_fail = await client.put(
        f"/api/v1/products/{product_id}",
        json={"price": 50000},
        headers=staff_headers,
    )
    assert update_fail.status_code == 403

    # 3. Staff attempts Delete -> 403
    delete_fail = await client.delete(f"/api/v1/products/{product_id}", headers=staff_headers)
    assert delete_fail.status_code == 403

    # 4. Staff attempts Restore -> 403
    restore_fail = await client.post(
        f"/api/v1/products/{product_id}/restore", headers=staff_headers
    )
    assert restore_fail.status_code == 403


@pytest.mark.asyncio
async def test_admin_updates_and_soft_deletes_and_restores(client: AsyncClient):
    """
    TC05 & TC06 & TC07: Admin updates product, soft deletes it, and restores it.
    """
    suffix = uuid.uuid4().hex[:6]
    admin_res = await client.post(
        "/api/v1/auth/register",
        json={
            "full_name": "Admin LifeCycle",
            "username": f"admin_life_{suffix}",
            "password": "Password123!",
            "phone_number": random_vn_phone(),
        },
    )
    admin_headers = {"Authorization": f"Bearer {admin_res.json()["data"]['access_token']}"}

    # 1. Create product
    sku = unique_code("LIFE_SKU")
    created = (
        await client.post(
            "/api/v1/products/",
            json={"sku": sku, "name": "Thuốc lá Thăng Long", "price": 15000, "cost_price": 12000},
            headers=admin_headers,
        )
    ).json()["data"]
    product_id = created["id"]

    # 2. Update price and stock
    update_res = await client.put(
        f"/api/v1/products/{product_id}",
        json={"price": 18000, "stock_quantity": "50.000", "unit": "bao"},
        headers=admin_headers,
    )
    assert update_res.status_code == 200
    updated_data = update_res.json()["data"]
    assert updated_data["price"] == 18000
    assert updated_data["unit"] == "bao"
    assert updated_data["updated_at"] is not None

    # 3. Soft Delete
    del_res = await client.delete(f"/api/v1/products/{product_id}", headers=admin_headers)
    assert del_res.status_code == 200
    assert del_res.json()["data"] is None

    # 4. Normal list hides deleted product
    list_res = await client.get("/api/v1/products/", headers=admin_headers)
    found_in_list = any(p["id"] == product_id for p in list_res.json()["data"]["items"])
    assert not found_in_list

    # 5. Direct get returns 404
    get_res = await client.get(f"/api/v1/products/{product_id}", headers=admin_headers)
    assert get_res.status_code == 404

    # 6. Admin can list with include_deleted=True
    list_del_res = await client.get("/api/v1/products/?include_deleted=true", headers=admin_headers)
    assert any(p["id"] == product_id for p in list_del_res.json()["data"]["items"])

    # 7. Restore product
    restore_res = await client.post(f"/api/v1/products/{product_id}/restore", headers=admin_headers)
    assert restore_res.status_code == 200
    assert restore_res.json()["data"]["is_deleted"] is False

    # 8. Product is active again
    get_active = await client.get(f"/api/v1/products/{product_id}", headers=admin_headers)
    assert get_active.status_code == 200


@pytest.mark.asyncio
async def test_multi_tenancy_product_isolation(client: AsyncClient):
    """
    TC08: Multi-tenancy - Products created in Store A cannot be viewed, updated, or deleted by Store B.
    """
    suffix_a = uuid.uuid4().hex[:6]
    suffix_b = uuid.uuid4().hex[:6]

    # Register Store A
    res_a = await client.post(
        "/api/v1/auth/register",
        json={"full_name": "Owner A", "username": f"admin_a_{suffix_a}", "password": "Password123!"},
    )
    headers_a = {"Authorization": f"Bearer {res_a.json()["data"]['access_token']}"}

    # Register Store B
    res_b = await client.post(
        "/api/v1/auth/register",
        json={"full_name": "Owner B", "username": f"admin_b_{suffix_b}", "password": "Password123!"},
    )
    headers_b = {"Authorization": f"Bearer {res_b.json()["data"]['access_token']}"}

    # Store A creates Product A
    prod_a = (
        await client.post(
            "/api/v1/products/",
            json={"sku": unique_code("SKU_A"), "name": "Bí mật Cửa hàng A", "price": 99000},
            headers=headers_a,
        )
    ).json()["data"]
    prod_a_id = prod_a["id"]

    # Store B lists products -> Does NOT contain Product A
    list_b = await client.get("/api/v1/products/", headers=headers_b)
    assert not any(p["id"] == prod_a_id for p in list_b.json()["data"]["items"])

    # Store B attempts to GET Product A -> 404 Not Found
    get_b = await client.get(f"/api/v1/products/{prod_a_id}", headers=headers_b)
    assert get_b.status_code == 404

    # Store B attempts to UPDATE Product A -> 404 Not Found
    put_b = await client.put(f"/api/v1/products/{prod_a_id}", json={"price": 1000}, headers=headers_b)
    assert put_b.status_code == 404

    # Store B attempts to DELETE Product A -> 404 Not Found
    del_b = await client.delete(f"/api/v1/products/{prod_a_id}", headers=headers_b)
    assert del_b.status_code == 404


@pytest.mark.asyncio
async def test_category_crud_and_empty_check(client: AsyncClient):
    """
    Test flat category CRUD and check that deleting category with products fails (CATEGORY_NOT_EMPTY).
    """
    suffix = uuid.uuid4().hex[:6]
    admin_res = await client.post(
        "/api/v1/auth/register",
        json={
            "full_name": "Category Boss",
            "username": f"admin_cat_{suffix}",
            "password": "Password123!",
            "phone_number": random_vn_phone(),
        },
    )
    admin_headers = {"Authorization": f"Bearer {admin_res.json()["data"]['access_token']}"}

    # 1. Create Category
    cat_payload = {"name": f"Nước giải khát {suffix}", "description": "Các loại nước ngọt và bia"}
    cat_res = await client.post("/api/v1/categories", json=cat_payload, headers=admin_headers)
    assert cat_res.status_code == 201
    cat_id = cat_res.json()["data"]["id"]
    assert cat_res.json()["data"]["name"] == f"Nước giải khát {suffix}"

    # 2. List Categories
    cats_res = await client.get("/api/v1/categories", headers=admin_headers)
    assert cats_res.status_code == 200
    assert any(c["id"] == cat_id for c in cats_res.json()["data"]["items"])

    # 3. Create Product under this Category
    prod_res = await client.post(
        "/api/v1/products/",
        json={
            "sku": unique_code("SKU_CAT"),
            "name": "Coca Cola 330ml",
            "price": 10000,
            "category_id": cat_id,
        },
        headers=admin_headers,
    )
    assert prod_res.status_code == 201

    # 4. Attempt to delete non-empty category -> 422 CATEGORY_NOT_EMPTY
    del_cat_fail = await client.delete(f"/api/v1/categories/{cat_id}", headers=admin_headers)
    assert del_cat_fail.status_code == 422
    assert del_cat_fail.json()["error"]["code"] == "BUSINESS_RULE_VIOLATION"
    assert "Không thể xóa danh mục" in del_cat_fail.json()["message"]


@pytest.mark.asyncio
async def test_stock_movement_and_delta_sync(client: AsyncClient):
    """
    Test StockMovement initialization on product creation with stock, and Catalog Delta Sync API.
    """
    suffix = uuid.uuid4().hex[:6]
    admin_res = await client.post(
        "/api/v1/auth/register",
        json={
            "full_name": "Sync Boss",
            "username": f"admin_sync_{suffix}",
            "password": "Password123!",
            "phone_number": random_vn_phone(),
        },
    )
    admin_headers = {"Authorization": f"Bearer {admin_res.json()["data"]['access_token']}"}

    # Create Product with initial stock
    sku = unique_code("SYNC_PROD")
    prod = (
        await client.post(
            "/api/v1/products/",
            json={"sku": sku, "name": "Sản phẩm Delta Sync", "price": 25000, "stock_quantity": "10.000"},
            headers=admin_headers,
        )
    ).json()["data"]
    prod_id = prod["id"]

    # Verify StockMovement ledger entry exists
    movements_res = await client.get(
        f"/api/v1/products/{prod_id}/stock-movements",
        headers=admin_headers,
    )
    assert movements_res.status_code == 200
    assert movements_res.json()["data"]["total"] >= 1
    movement = movements_res.json()["data"]["items"][0]
    assert float(movement["quantity"]) == 10.0
    assert float(movement["balance_after"]) == 10.0

    # Delta Sync
    sync_res = await client.get("/api/v1/sync/catalog", headers=admin_headers)
    assert sync_res.status_code == 200
    sync_data = sync_res.json()["data"]
    assert any(p["id"] == prod_id for p in sync_data["products"])
