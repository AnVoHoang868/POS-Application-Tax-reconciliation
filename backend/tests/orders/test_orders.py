import uuid
import pytest
from httpx import AsyncClient


def random_sku(prefix: str = "ORDER_TEST") -> str:
    return f"{prefix}_{uuid.uuid4().hex[:8].upper()}"


@pytest.mark.asyncio
async def test_health_check(client: AsyncClient):
    res = await client.get("/health")
    assert res.status_code == 200
    assert res.json()["status"] == "healthy"


@pytest.mark.asyncio
async def test_product_and_order_flow(client: AsyncClient):
    # 1. Create product
    sku = random_sku("COFFEE")
    prod_res = await client.post(
        "/api/v1/products/",
        json={
            "sku": sku,
            "name": "Cà phê Robusta Buôn Ma Thuột",
            "price": 250000,
            "tax_category_id": "DISTRIBUTION_GOODS",
        },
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
