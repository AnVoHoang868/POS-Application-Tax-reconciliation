import uuid
import pytest
from httpx import AsyncClient

from tests.helpers import ready_staff


def random_sku(prefix: str = "ORDER_TEST") -> str:
    return f"{prefix}_{uuid.uuid4().hex[:8].upper()}"


@pytest.mark.asyncio
async def test_health_check(client: AsyncClient):
    res = await client.get("/health")
    assert res.status_code == 200
    assert res.json()["status"] == "healthy"


@pytest.mark.asyncio
async def test_product_and_order_flow(client: AsyncClient):
    # Setup admin to get auth header
    admin_suffix = uuid.uuid4().hex[:6]
    admin_setup = await client.post(
        "/api/v1/auth/register-store",
        json={
            "admin_name": "Admin Order Flow",
            "email": f"admin_order_{admin_suffix}@test.com",
            "password": "Password123!",
        },
    )
    admin_token = admin_setup.json()["access_token"]
    admin_headers = {"Authorization": f"Bearer {admin_token}"}

    # 1. Create product as ADMIN
    sku = random_sku("COFFEE")
    prod_res = await client.post(
        "/api/v1/products/",
        json={
            "sku": sku,
            "name": "Cà phê Robusta Buôn Ma Thuột",
            "selling_price": 250000,
            "tax_category_code": "DISTRIBUTION_GOODS",
        },
        headers=admin_headers,
    )
    assert prod_res.status_code == 201, prod_res.text
    product = prod_res.json()
    product_id = product["id"]

    # 2. Create POS order
    order_payload = {
        "items": [{"product_id": product_id, "quantity": 2}],
        "discount_amount": 50000,
        "source_platform": "POS",
    }
    order_res = await client.post("/api/v1/orders/", json=order_payload)
    assert order_res.status_code == 201
    order_data = order_res.json()
    order_id = order_data["id"]
    order_code = order_data["order_code"]
    assert order_data["gross_amount"] == 500000
    assert order_data["net_payable"] == 450000
    assert order_data["status"] == "PENDING"

    # 3. VietQR generation
    qr_res = await client.get(f"/api/v1/orders/{order_id}/vietqr")
    assert qr_res.status_code == 200
    qr_data = qr_res.json()
    assert qr_data["amount"] == 450000
    assert qr_data["order_code"] == order_code
    assert "img.vietqr.io" in qr_data["qr_url"]


@pytest.mark.asyncio
async def test_product_crud_lifecycle(client: AsyncClient):
    suffix = uuid.uuid4().hex[:6]

    # Setup 1: Register ADMIN
    admin_reg = await client.post(
        "/api/v1/auth/register-store",
        json={
            "admin_name": "Admin Owner",
            "email": f"admin_prod_{suffix}@test.com",
            "password": "AdminPassword123!",
            "store_name": "Product Store Test",
        },
    )
    assert admin_reg.status_code == 201
    admin_token = admin_reg.json()["access_token"]
    admin_headers = {"Authorization": f"Bearer {admin_token}"}

    # Setup 2/3: Admin creates a MANAGER and a STAFF (forced password change completed)
    mgr_headers = (await ready_staff(client, admin_headers, "MANAGER", "mgr"))["headers"]
    staff_headers = (await ready_staff(client, admin_headers, "STAFF", "staff"))["headers"]

    # 1. Create product
    sku = random_sku("TEA")
    create_res = await client.post(
        "/api/v1/products/",
        json={
            "sku": sku,
            "name": "Trà Shan Tuyết Cổ Thụ",
            "selling_price": 320000,
            "unit": "hộp",
            "tax_category_code": "DISTRIBUTION_GOODS",
        },
        headers=admin_headers,
    )
    assert create_res.status_code == 201
    prod = create_res.json()
    product_id = prod["id"]
    assert prod["name"] == "Trà Shan Tuyết Cổ Thụ"
    assert prod["unit"] == "hộp"
    assert prod["business_status"] == "ON_SALE"

    # 2. Read single product
    get_res = await client.get(f"/api/v1/products/{product_id}", headers=admin_headers)
    assert get_res.status_code == 200
    assert get_res.json()["sku"] == sku

    # 3. RBAC Enforcement: Unauthenticated cannot update/delete -> 401
    unauth_put = await client.patch(
        f"/api/v1/products/{product_id}",
        json={"name": "Hacked Product", "selling_price": 1000},
    )
    assert unauth_put.status_code == 401

    unauth_del = await client.delete(f"/api/v1/products/{product_id}")
    assert unauth_del.status_code == 401

    # 4. RBAC Enforcement: STAFF cannot update/delete -> 403
    staff_put = await client.patch(
        f"/api/v1/products/{product_id}",
        headers=staff_headers,
        json={"name": "Staff updated", "selling_price": 1000},
    )
    assert staff_put.status_code == 403
    assert "không có quyền" in staff_put.json()["detail"]

    staff_del = await client.delete(
        f"/api/v1/products/{product_id}",
        headers=staff_headers,
    )
    assert staff_del.status_code == 403

    # 5. MANAGER updates product (PUT) -> 200 OK
    put_res = await client.patch(
        f"/api/v1/products/{product_id}",
        headers=mgr_headers,
        json={
            "name": "Trà Shan Tuyết Hà Giang Đặc Biệt",
            "selling_price": 350000,
            "purchase_price": 200000,
            "unit": "gói",
        },
    )
    assert put_res.status_code == 200
    updated_prod = put_res.json()
    assert updated_prod["name"] == "Trà Shan Tuyết Hà Giang Đặc Biệt"
    assert updated_prod["selling_price"] == 350000
    assert updated_prod["purchase_price"] == 200000
    assert updated_prod["unit"] == "gói"

    # 6. ADMIN partially updates product (PATCH) -> 200 OK
    patch_res = await client.patch(
        f"/api/v1/products/{product_id}",
        headers=admin_headers,
        json={"selling_price": 360000},
    )
    assert patch_res.status_code == 200
    assert patch_res.json()["selling_price"] == 360000
    assert patch_res.json()["name"] == "Trà Shan Tuyết Hà Giang Đặc Biệt"

    # 7. Invalid tax category on update -> 400
    invalid_tax_res = await client.patch(
        f"/api/v1/products/{product_id}",
        headers=mgr_headers,
        json={"tax_category_code": "NON_EXISTENT_CATEGORY"},
    )
    assert invalid_tax_res.status_code == 422

    # 8. Duplicate SKU on update -> 400
    sku_other = random_sku("OTHER")
    await client.post(
        "/api/v1/products/",
        json={"sku": sku_other, "name": "Sản phẩm khác", "selling_price": 100000},
        headers=admin_headers,
    )
    dup_sku_res = await client.patch(
        f"/api/v1/products/{product_id}",
        headers=mgr_headers,
        json={"sku": sku_other},
    )
    assert dup_sku_res.status_code == 409

    # 9. MANAGER deletes product (DELETE) -> 204 No Content
    del_res = await client.delete(
        f"/api/v1/products/{product_id}",
        headers=mgr_headers,
    )
    assert del_res.status_code == 204

    # 10. Get deleted product -> 404
    get_del_res = await client.get(f"/api/v1/products/{product_id}", headers=admin_headers)
    assert get_del_res.status_code == 404

    # 11. List products does not include soft-deleted product
    list_res = await client.get("/api/v1/products/?limit=100", headers=admin_headers)
    assert list_res.status_code == 200
    items = list_res.json()
    item_ids = [p["id"] for p in items["items"]] if isinstance(items, dict) and "items" in items else [p["id"] for p in items]
    assert product_id not in item_ids
