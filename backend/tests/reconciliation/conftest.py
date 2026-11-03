import random

import pytest

from tests.helpers import register_store
from m10_helpers import make_bank_account


@pytest.fixture
async def shop(client):
    """A fresh store (ADMIN headers) with one BANK account carrying a random fake number."""
    store = await register_store(client, "m10")
    number = "".join(random.choices("0123456789", k=13))
    account = await make_bank_account(client, store, number)
    return store, account, number


@pytest.fixture
async def rs(client):
    """POS shop of the M5 helpers (cash + bank account with QR data, ADMIN, STAFF) with a cheap product."""
    from tests.pos.pos_helpers import make_product, new_shop
    shop = await new_shop(client)
    shop["product"] = await make_product(client, shop["admin"], price=1_000, stock="1000000")
    shop["number"] = shop["bank"]["account_number"]
    return shop
