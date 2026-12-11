"""Buyer block of a sale (company invoice request): validation, storage, replay and the e-invoice document."""
import pytest
from httpx import AsyncClient

from tests.pos.pos_helpers import checkout, checkout_body, get_invoice, item, make_product, new_shop, pay, sell

COMPANY = {"type": "company", "name": "CÔNG TY TNHH THỬ NGHIỆM", "tax_code": "0102030405",
           "address": "1 Lê Lợi, Quận 1, TP HCM", "email": "ketoan@example.com"}


@pytest.mark.asyncio
async def test_company_buyer_is_stored_and_returned(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=100_000, stock="5")

    inv = await sell(client, shop["staff"], [item(product)], [pay("CASH", shop["cash"], 100_000)], buyer=COMPANY)

    assert inv["buyer"] == COMPANY
    again = await get_invoice(client, shop["staff"], inv["id"])
    assert again["buyer"] == COMPANY


@pytest.mark.asyncio
async def test_retail_sale_has_no_buyer(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=100_000, stock="5")

    inv = await sell(client, shop["staff"], [item(product)], [pay("CASH", shop["cash"], 100_000)])

    assert inv["buyer"] is None


@pytest.mark.asyncio
@pytest.mark.parametrize("buyer", [
    {"type": "company", "name": "Công ty A"},                                   # tax code missing
    {"type": "company", "name": "Công ty A", "tax_code": "12345"},              # wrong length
    {"type": "company", "name": "Công ty A", "tax_code": "01020304AB"},         # not digits
    {"type": "company", "name": "Công ty A", "tax_code": "0102030405", "email": "khong-co-a-cong"},
    {"type": "organization", "name": "Công ty A", "tax_code": "0102030405"},    # unknown type
    {"type": "company", "name": "  ", "tax_code": "0102030405"},                # blank name
])
async def test_invalid_buyer_is_rejected(client: AsyncClient, buyer: dict):
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=100_000, stock="5")

    res = await checkout(client, shop["staff"], checkout_body(
        [item(product)], [pay("CASH", shop["cash"], 100_000)], buyer=buyer))

    assert res.status_code == 400 or res.status_code == 422


@pytest.mark.asyncio
async def test_tax_code_with_branch_hyphen_is_normalized(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=100_000, stock="5")
    buyer = {**COMPANY, "tax_code": "0102030405-001"}

    inv = await sell(client, shop["staff"], [item(product)], [pay("CASH", shop["cash"], 100_000)], buyer=buyer)

    assert inv["buyer"]["tax_code"] == "0102030405001"


@pytest.mark.asyncio
async def test_personal_buyer_needs_only_a_name(client: AsyncClient):
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=100_000, stock="5")

    inv = await sell(client, shop["staff"], [item(product)], [pay("CASH", shop["cash"], 100_000)],
                     buyer={"type": "personal", "name": "Nguyễn Văn A"})

    assert inv["buyer"]["type"] == "personal" and inv["buyer"]["tax_code"] is None
