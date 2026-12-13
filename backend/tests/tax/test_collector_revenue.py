"""Collector doanh thu (spec 10.2.1-10.2.4, 3.3): múi giờ, trạng thái, combo, giảm giá, cách ly store_id, trả hàng."""
import uuid
from datetime import datetime, timedelta, timezone
from decimal import Decimal

import pytest

from app.modules.tax.collector import collect_cogs, collect_expense_groups, collect_revenue_buckets
from tests.helpers import db_execute
from tests.returns.return_helpers import RET, add_manager, set_settings
from tests.tax.source_helpers import (
    NONCASH_MIN, Y, make_product, make_category, return_at, revenue_of, sell, sell_at, shop_with_cash, spend, vn,
)
from tests.pos.pos_helpers import API, item, make_combo, pay

DISTRIBUTION = "DISTRIBUTION"


async def _buckets(db, shop, through_quarter=4):
    return await collect_revenue_buckets(db, uuid.UUID(shop["store_id"]), Y, through_quarter)


@pytest.mark.asyncio
async def test_timezone_boundaries_follow_vietnam_calendar(client, db_session):
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=100_000, stock="20")
    await sell_at(client, shop, product, vn(3, 31, 23, 59, 59))             # Q1 (còn 1 giây)
    await sell_at(client, shop, product, vn(4, 1, 0, 0, 0), quantity="2")   # Q2 (đúng 00:00:00)
    await sell_at(client, shop, product, vn(12, 31, 23, 59, 59), quantity="3")  # Q4
    await sell_at(client, shop, product, vn(1, 1, 0, 0, 0, year=Y + 1), quantity="4")  # năm sau: ngoài kỳ
    await sell_at(client, shop, product, vn(12, 31, 23, 59, 59, year=Y - 1), quantity="5")  # năm trước: ngoài kỳ

    buckets = await _buckets(db_session, shop)

    assert {(b.quarter, b.revenue) for b in buckets} == {
        (1, Decimal(100_000)), (2, Decimal(200_000)), (4, Decimal(300_000))}
    assert all(b.industry_code == DISTRIBUTION and not b.is_vat_reduced_20 for b in buckets)
    assert revenue_of(await _buckets(db_session, shop, through_quarter=1)) == Decimal(100_000)


@pytest.mark.asyncio
async def test_only_completed_invoices_count(client, db_session):
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=100_000, stock="20")
    await sell_at(client, shop, product, vn(2, 10))
    pending = await sell(client, shop["staff"], [item(product)], [pay("VIETQR", shop["bank"], 100_000)])
    cancelled = await sell(client, shop["staff"], [item(product)], [pay("VIETQR", shop["bank"], 100_000)])
    res = await client.post(f"{API}/invoices/{cancelled['id']}/cancel-pending", headers=shop["staff"],
                            json={"reason": "Khách đổi ý"})
    assert res.status_code == 200 and res.json()["status"] == "CANCELLED"
    # Ép cả hai có completed_at trong kỳ để chỉ còn `status` loại chúng ra
    for invoice in (pending, cancelled):
        await db_execute("UPDATE invoices SET completed_at = :t WHERE id = :i", t=vn(2, 11), i=invoice["id"])

    assert revenue_of(await _buckets(db_session, shop)) == Decimal(100_000)


@pytest.mark.asyncio
async def test_combo_parent_is_not_counted_and_revenue_equals_payment_after_discounts(client, db_session):
    shop = await shop_with_cash(client)
    a = await make_product(client, shop["admin"], price=200_000, stock="5")
    b = await make_product(client, shop["admin"], price=100_000, stock="5")
    combo = await make_combo(client, shop["admin"], 300_000, [(a, "1"), (b, "1")])
    combo_invoice = await sell_at(client, shop, combo, vn(5, 5))
    other = await make_product(client, shop["admin"], price=50_000, stock="5")
    discounted = await sell(client, shop["admin"], [item(other, "2")], [pay("CASH", shop["cash"], 85_000)],
                            manual_discount={"amount": 15_000, "reason": "Khách quen"})
    await db_execute("UPDATE invoices SET completed_at = :t WHERE id = :i", t=vn(5, 6), i=discounted["id"])

    buckets = await _buckets(db_session, shop)

    assert combo_invoice["payment_amount"] == 300_000 and discounted["payment_amount"] == 85_000
    assert revenue_of(buckets) == Decimal(300_000 + 85_000)  # = tổng thanh toán, không cộng cha combo, đã trừ giảm giá


@pytest.mark.asyncio
async def test_other_store_data_never_leaks(client, db_session):
    mine, theirs = await shop_with_cash(client), await shop_with_cash(client)
    my_product = await make_product(client, mine["admin"], price=100_000, stock="5", purchase_price=40_000)
    their_product = await make_product(client, theirs["admin"], price=700_000, stock="5", purchase_price=500_000)
    await sell_at(client, mine, my_product, vn(6, 6))
    their_invoice = await sell_at(client, theirs, their_product, vn(6, 6), quantity="2")
    await return_at(client, theirs, their_invoice, vn(6, 7))
    category = await make_category(client, theirs)
    await spend(client, theirs, category, 1_000_000, when=vn(6, 8))

    assert revenue_of(await _buckets(db_session, mine)) == Decimal(100_000)
    assert revenue_of(await _buckets(db_session, theirs)) == Decimal(1_400_000 - 700_000)
    store = uuid.UUID(mine["store_id"])
    mine_expenses = await collect_expense_groups(db_session, store, Y, NONCASH_MIN)
    assert all(total == 0 for total in mine_expenses.groups.values()) and mine_expenses.excluded == ()
    assert mine_expenses.duplicate_document_refs == ()
    assert await collect_cogs(db_session, store, Y) == Decimal(40_000)   # chỉ giá vốn của cửa hàng mình
    assert await collect_cogs(db_session, uuid.UUID(theirs["store_id"]), Y) == Decimal(2 * 500_000 - 500_000)


@pytest.mark.asyncio
async def test_return_is_deducted_in_return_quarter_not_sale_quarter(client, db_session):
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=500_000, stock="10")
    invoice = await sell_at(client, shop, product, vn(3, 20), quantity="2")
    await return_at(client, shop, invoice, vn(4, 2))   # trả hàng kỳ sau

    buckets = await _buckets(db_session, shop)

    assert revenue_of(buckets, quarter=1) == Decimal(1_000_000)   # kỳ bán giữ nguyên
    assert revenue_of(buckets, quarter=2) == Decimal(-500_000)    # trừ vào quý trả
    assert revenue_of(await _buckets(db_session, shop, through_quarter=1)) == Decimal(1_000_000)


@pytest.mark.asyncio
async def test_pending_return_counts_only_after_approval_with_reset_time(client, db_session):
    shop = await add_manager(client, await shop_with_cash(client))
    await set_settings(client, shop, refund_approval_threshold=100_000)
    product = await make_product(client, shop["admin"], price=300_000, stock="5")
    invoice = await sell_at(client, shop, product, vn(2, 2))
    ret = await return_at(client, shop, invoice, vn(2, 3))
    assert ret["status"] == "PENDING_APPROVAL"
    assert revenue_of(await _buckets(db_session, shop)) == Decimal(300_000)   # phiếu chờ duyệt chưa trừ

    approved = await client.post(f"{RET}/{ret['id']}/approve", headers=shop["manager"])
    assert approved.status_code == 200 and approved.json()["status"] == "COMPLETED"
    (return_time,) = (await db_execute("SELECT return_time FROM return_orders WHERE id = :i", i=ret["id"]))[0]
    assert abs(return_time - datetime.now(timezone.utc)) < timedelta(minutes=5)   # ADR 12.1 dòng 6: duyệt đặt lại return_time = now
    await db_execute("UPDATE return_orders SET return_time = :t WHERE id = :i", t=vn(11, 3), i=ret["id"])

    buckets = await _buckets(db_session, shop)
    assert revenue_of(buckets, quarter=1) == Decimal(300_000) and revenue_of(buckets, quarter=4) == Decimal(-300_000)


@pytest.mark.asyncio
async def test_other_industries_are_collected_for_the_engine_to_flag(client, db_session):
    shop = await shop_with_cash(client)
    goods = await make_product(client, shop["admin"], price=100_000, stock="5")
    service = await make_product(client, shop["admin"], price=40_000, stock="5",
                                 tax_category_code="SERVICES_CONSTRUCTION")
    await sell_at(client, shop, goods, vn(7, 7))
    await sell_at(client, shop, service, vn(7, 8), quantity="2")

    buckets = await _buckets(db_session, shop)

    assert revenue_of(buckets, industry=DISTRIBUTION) == Decimal(100_000)
    assert revenue_of(buckets, industry="SERVICE_NO_MATERIAL") == Decimal(80_000)


async def _other_income(client, shop, category: dict, amount: int, when: datetime) -> dict:
    """Other-income slip through the API, then moved back to `when` (M9 refuses a slip older than 30 days)."""
    body = {"id": str(uuid.uuid4()), "category_id": category["id"], "account_id": shop["cash"]["id"],
            "amount": amount}
    res = await client.post("/api/v1/expenses", headers=shop["admin"], json=body)
    assert res.status_code == 201, res.text
    expense = res.json()
    await db_execute("UPDATE expenses SET expense_time = :t WHERE id = :i", t=when, i=expense["id"])
    return expense


@pytest.mark.asyncio
async def test_other_income_of_a_category_with_a_tax_group_is_revenue_of_that_group(client, db_session):
    """Kế hoạch M10+M11 6.2 / T7: thu khác 5tr ngày 15/09 làm doanh thu nhóm phân phối Q3 tăng đúng 5tr."""
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=100_000, stock="20")
    await sell_at(client, shop, product, vn(9, 1))
    res = await client.post("/api/v1/expense-categories", headers=shop["admin"], json={
        "name": "Bán hàng ngoài POS", "type": "OTHER_INCOME", "is_tax_deductible": False,
        "tax_category_code": "DISTRIBUTION_GOODS"})  # a tax category of the DISTRIBUTION industry
    assert res.status_code == 201, res.text
    classified = res.json()
    unclassified = await make_category(client, shop, type_="OTHER_INCOME")

    await _other_income(client, shop, classified, 5_000_000, vn(9, 15))
    await _other_income(client, shop, classified, 2_000_000, vn(10, 2))          # Q4
    voided = await _other_income(client, shop, classified, 9_000_000, vn(9, 20))
    res = await client.post(f"/api/v1/expenses/{voided['id']}/void", headers=shop["admin"], json={"reason": "nhầm"})
    assert res.status_code == 200, res.text
    await _other_income(client, shop, unclassified, 7_000_000, vn(9, 16))       # no tax group: not revenue

    buckets = await _buckets(db_session, shop)
    assert {(b.quarter, b.revenue) for b in buckets} == {(3, Decimal(5_100_000)), (4, Decimal(2_000_000))}
    assert all(b.industry_code == DISTRIBUTION and not b.is_vat_reduced_20 for b in buckets)
