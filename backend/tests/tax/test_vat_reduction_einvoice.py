"""Điều kiện bắt buộc của S4 (ADR 6): `is_vat_reduced_20` chỉ true khi dòng `vat_reduction_eligible` VÀ hóa đơn gốc có
hóa đơn điện tử ORIGINAL ISSUED với `vat_reduction_noted`. Dòng trả theo cờ của hóa đơn gốc."""
import uuid
from decimal import Decimal

import pytest

from app.modules.tax.collector import collect_revenue_buckets
from tests.tax.source_helpers import (
    Y, add_einvoice, make_product, return_at, revenue_of, sell_at, shop_with_cash, vn,
)

PRODUCTS = "/api/v1/products"


async def _eligible_product(client, shop, price: int = 100_000):
    product = await make_product(client, shop["admin"], price=price, stock="20")
    res = await client.patch(f"{PRODUCTS}/{product['id']}", headers=shop["admin"],
                             json={"vat_reduction_status": "ELIGIBLE"})
    assert res.status_code == 200, res.text
    return product


async def _buckets(db_session, shop):
    return await collect_revenue_buckets(db_session, uuid.UUID(shop["store_id"]), Y, 4)


@pytest.mark.parametrize("einvoice", [
    pytest.param(None, id="chua-co-hoa-don-dien-tu"),
    pytest.param(("PENDING", True), id="PENDING"),
    pytest.param(("FAILED", True), id="FAILED"),
    pytest.param(("CANCELLED", True), id="CANCELLED"),
    pytest.param(("ISSUED", False), id="ISSUED-khong-ghi-chu-giam"),
])
async def test_eligible_line_is_not_reduced_without_issued_noted_einvoice(client, db_session, einvoice):
    shop = await shop_with_cash(client)
    product = await _eligible_product(client, shop)
    invoice = await sell_at(client, shop, product, vn(11, 11), quantity="2")
    if einvoice is not None:
        await add_einvoice(shop, invoice, status=einvoice[0], noted=einvoice[1])

    buckets = await _buckets(db_session, shop)

    assert revenue_of(buckets, reduced=True) == Decimal(0)
    assert revenue_of(buckets, reduced=False) == Decimal(200_000)


async def test_eligible_line_with_issued_noted_einvoice_is_reduced(client, db_session):
    shop = await shop_with_cash(client)
    product = await _eligible_product(client, shop)
    invoice = await sell_at(client, shop, product, vn(11, 11), quantity="2")
    await add_einvoice(shop, invoice, status="ISSUED", noted=True)

    buckets = await _buckets(db_session, shop)

    assert revenue_of(buckets, quarter=4, reduced=True) == Decimal(200_000)
    assert revenue_of(buckets, reduced=False) == Decimal(0)


async def test_noted_einvoice_does_not_reduce_a_non_eligible_line(client, db_session):
    shop = await shop_with_cash(client)
    plain = await make_product(client, shop["admin"], price=100_000, stock="5")
    invoice = await sell_at(client, shop, plain, vn(11, 11))
    await add_einvoice(shop, invoice, status="ISSUED", noted=True)

    buckets = await _buckets(db_session, shop)

    assert revenue_of(buckets, reduced=True) == Decimal(0) and revenue_of(buckets, reduced=False) == Decimal(100_000)


async def test_mixed_lines_split_by_flag_and_einvoice_of_each_invoice(client, db_session):
    shop = await shop_with_cash(client)
    product = await _eligible_product(client, shop)
    with_einvoice = await sell_at(client, shop, product, vn(11, 11))
    await sell_at(client, shop, product, vn(11, 12), quantity="3")          # cùng sản phẩm nhưng chưa có hóa đơn điện tử
    await add_einvoice(shop, with_einvoice, status="ISSUED", noted=True)

    buckets = await _buckets(db_session, shop)

    assert revenue_of(buckets, reduced=True) == Decimal(100_000)
    assert revenue_of(buckets, reduced=False) == Decimal(300_000)


async def test_return_line_follows_flag_of_original_invoice(client, db_session):
    shop = await shop_with_cash(client)
    product = await _eligible_product(client, shop)
    reduced_invoice = await sell_at(client, shop, product, vn(10, 5), quantity="2")
    await add_einvoice(shop, reduced_invoice, status="ISSUED", noted=True)
    plain_invoice = await sell_at(client, shop, product, vn(10, 6), quantity="2")           # chưa có hóa đơn điện tử
    await return_at(client, shop, reduced_invoice, vn(11, 20))
    await return_at(client, shop, plain_invoice, vn(11, 21))

    buckets = await _buckets(db_session, shop)

    assert revenue_of(buckets, quarter=4, reduced=True) == Decimal(100_000)     # 200.000 bán - 100.000 trả
    assert revenue_of(buckets, quarter=4, reduced=False) == Decimal(100_000)    # 200.000 bán - 100.000 trả


async def test_einvoice_of_another_store_never_reduces_my_line(client, db_session):
    shop, other = await shop_with_cash(client), await shop_with_cash(client)
    product = await _eligible_product(client, shop)
    await sell_at(client, shop, product, vn(11, 11))
    other_product = await _eligible_product(client, other)
    theirs = await sell_at(client, other, other_product, vn(11, 11))
    await add_einvoice(other, theirs, status="ISSUED", noted=True)

    assert revenue_of(await _buckets(db_session, shop), reduced=True) == Decimal(0)
    assert revenue_of(await _buckets(db_session, other), reduced=True) == Decimal(100_000)


async def test_adjustment_and_replacement_einvoices_do_not_duplicate_or_change_flags(client, db_session):
    shop = await shop_with_cash(client)
    product = await _eligible_product(client, shop)
    invoice = await sell_at(client, shop, product, vn(10, 5), quantity="2")
    original = await add_einvoice(shop, invoice, status="ISSUED", noted=True)
    ret = await return_at(client, shop, invoice, vn(11, 20))
    await add_einvoice(shop, invoice, kind="ADJUSTMENT", original_id=original, return_order_id=ret["id"],
                       amount=-100_000, noted=False)                                   # điều chỉnh ISSUED, KHÔNG ghi chú
    await add_einvoice(shop, invoice, kind="REPLACEMENT", original_id=original, status="PENDING", noted=False)

    buckets = await _buckets(db_session, shop)

    assert revenue_of(buckets, quarter=4, reduced=True) == Decimal(100_000)      # bán 200.000 đúng một lần, trả 100.000 đúng một lần
    assert revenue_of(buckets, reduced=False) == Decimal(0)
    assert sum(b.revenue for b in buckets) == Decimal(100_000)                   # không nhân đôi do JOIN


async def test_original_flag_unaffected_when_only_adjustment_is_issued_and_original_is_failed(client, db_session):
    shop = await shop_with_cash(client)
    product = await _eligible_product(client, shop)
    invoice = await sell_at(client, shop, product, vn(10, 5))
    original = await add_einvoice(shop, invoice, status="FAILED", noted=True)
    await add_einvoice(shop, invoice, kind="REPLACEMENT", original_id=original, status="ISSUED", noted=True)

    assert revenue_of(await _buckets(db_session, shop), reduced=True) == Decimal(0)   # chỉ bản ORIGINAL ISSUED mới tính
