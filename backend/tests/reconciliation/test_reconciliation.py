import uuid
import pytest
from httpx import AsyncClient


async def new_store_id(client) -> str:
    """Create a real store (UUIDv7) via public registration and return its id."""
    import random as _r
    sfx = uuid.uuid4().hex[:8]
    res = await client.post(
        "/api/v1/auth/register-store",
        json={
            "admin_name": f"Owner {sfx}",
            "email": f"owner_{sfx}@test.com",
            "password": "Password123!",
            "phone": f"09{_r.randint(10000000, 99999999)}",
            "store_name": f"Store {sfx}",
        },
    )
    assert res.status_code == 201, res.text
    return res.json()["user"]["store_id"]



def random_sku(prefix: str = "RECON") -> str:
    return f"{prefix}_{uuid.uuid4().hex[:8].upper()}"


async def get_admin_headers(client: AsyncClient) -> dict:
    suffix = uuid.uuid4().hex[:6]
    res = await client.post(
        "/api/v1/auth/register-store",
        json={
            "admin_name": "Admin Recon",
            "email": f"admin_recon_{suffix}@test.com",
            "password": "Password123!",
        },
    )
    token = res.json()["access_token"]
    return {"Authorization": f"Bearer {token}"}


@pytest.mark.asyncio
async def test_sepay_webhook_exact_match(client: AsyncClient):
    admin_headers = await get_admin_headers(client)
    sku = random_sku("BANHMI")
    prod_res = await client.post(
        "/api/v1/products/",
        json={
            "sku": sku,
            "name": "Bánh mì Hội An",
            "selling_price": 35000,
            "tax_category_code": "DISTRIBUTION_GOODS",
        },
        headers=admin_headers,
    )
    assert prod_res.status_code == 201
    product_id = prod_res.json()["id"]

    order_res = await client.post(
        "/api/v1/orders/",
        json={
            "items": [{"product_id": product_id, "quantity": 1}],
            "discount_amount": 0,
        },
    )
    order_data = order_res.json()
    order_code = order_data["order_code"]
    order_id = order_data["id"]

    webhook_payload = {
        "id": int(uuid.uuid4().int % 10000000),
        "gateway": "MBBank",
        "accountNumber": "0987654321",
        "content": f"Thanh toan don hang {order_code}",
        "transferAmount": 35000,
        "referenceCode": f"FT_EXACT_{order_code}",
    }
    wh_res = await client.post("/api/v1/webhooks/sepay", json=webhook_payload)
    assert wh_res.status_code == 200
    wh_data = wh_res.json()
    assert wh_data["status"] == "MATCHED"
    assert wh_data["matched_order_code"] == order_code
    assert wh_data["reconciled"] is True
    assert wh_data["exception"] is None

    # Verify Order is PAID
    order_check = await client.get(f"/api/v1/orders/{order_id}")
    assert order_check.json()["status"] == "PAID"
    assert order_check.json()["completed_at"] is not None


@pytest.mark.asyncio
async def test_sepay_webhook_discrepancy_and_resolve(client: AsyncClient):
    admin_headers = await get_admin_headers(client)
    sku = random_sku("TEA")
    prod_res = await client.post(
        "/api/v1/products/",
        json={
            "sku": sku,
            "name": "Trà sen Tây Hồ",
            "selling_price": 100000,
            "tax_category_code": "DISTRIBUTION_GOODS",
        },
        headers=admin_headers,
    )
    assert prod_res.status_code == 201
    product_id = prod_res.json()["id"]

    order_res = await client.post(
        "/api/v1/orders/",
        json={
            "items": [{"product_id": product_id, "quantity": 1}],
            "discount_amount": 0,
        },
    )
    order_code = order_res.json()["order_code"]

    # Customer underpays (80,000 instead of 100,000)
    webhook_payload = {
        "id": int(uuid.uuid4().int % 10000000),
        "gateway": "MBBank",
        "accountNumber": "0987654321",
        "content": f"Chuyen khoan {order_code}",
        "transferAmount": 80000,
        "referenceCode": f"FT_UNDER_{order_code}",
    }
    wh_res = await client.post("/api/v1/webhooks/sepay", json=webhook_payload)
    assert wh_res.status_code == 200
    wh_data = wh_res.json()
    assert wh_data["status"] == "DISCREPANCY"
    assert wh_data["reconciled"] is False
    assert wh_data["exception"] is not None
    assert wh_data["exception"]["type"] == "UNDER_PAID"
    assert wh_data["exception"]["amount_difference"] == -20000
    exc_id = wh_data["exception"]["id"]

    # Resolve exception
    resolve_res = await client.post(
        f"/api/v1/reconciliation/exceptions/{exc_id}/resolve",
        json={
            "status": "RESOLVED",
            "note": "Khách hàng đã nộp bổ sung 20k tiền mặt tại quầy",
        },
    )
    assert resolve_res.status_code == 200
    resolved_data = resolve_res.json()
    assert resolved_data["status"] == "RESOLVED"
    assert "Khách hàng đã nộp bổ sung 20k" in resolved_data["note"]


@pytest.mark.asyncio
async def test_sepay_webhook_syntax_error(client: AsyncClient):
    webhook_payload = {
        "id": int(uuid.uuid4().int % 10000000),
        "gateway": "MBBank",
        "accountNumber": "0987654321",
        "content": "Nguyen Van A chuyen tien mua hang",
        "transferAmount": 50000,
        "referenceCode": f"FT_SYNTAX_{uuid.uuid4().hex[:6]}",
    }
    wh_res = await client.post("/api/v1/webhooks/sepay", json=webhook_payload)
    assert wh_res.status_code == 200
    wh_data = wh_res.json()
    assert wh_data["status"] == "UNMATCHED"
    assert wh_data["reconciled"] is False
    assert wh_data["exception"] is not None
    assert wh_data["exception"]["type"] == "SYNTAX_ERROR"
