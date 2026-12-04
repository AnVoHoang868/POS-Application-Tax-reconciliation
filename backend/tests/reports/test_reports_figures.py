"""M11 `/reports/*`: figures per the roadmap acceptance example, VN day boundaries, buckets and filters.

Acceptance example (6.11 section 10): three invoices 1,000,000 / 2,000,000 / 500,000 and a 500,000 return → net 3,000,000.
Product: price 500,000, captured cost 300,000. A = 2 units, B = 4 units, C = 1 unit; one unit of B comes back.
"""
import uuid
from decimal import Decimal

import pytest

from tests.helpers import db_execute
from tests.pos.pos_helpers import checkout, checkout_body, item, make_combo, make_product, new_shop, pay, sell
from tests.reconciliation.m10_helpers import imported, line
from tests.returns.return_helpers import do_return, rline
from tests.reports.reports_helpers import move_invoice, move_return, ok, set_cost, vn

PERIOD = {"from": "2026-03-10", "to": "2026-03-20"}


async def acceptance_shop(client):
    shop = await new_shop(client, cash_opening=10_000_000)
    p = await make_product(client, shop["admin"], price=500_000, stock="20")
    await set_cost(p, 300_000)
    a = await sell(client, shop["staff"], [item(p, "2")], [pay("CASH", shop["cash"], 1_000_000)])
    b = await sell(client, shop["staff"], [item(p, "4")], [pay("CASH", shop["cash"], 2_000_000)])
    c = await sell(client, shop["staff"], [item(p, "1")], [pay("CASH", shop["cash"], 500_000)])
    ret = await do_return(client, shop["admin"], b, [rline(b["lines"][0]["id"], "1")], shop["cash"])
    await move_invoice(a, vn(2026, 3, 10, 10))
    await move_invoice(b, vn(2026, 3, 11, 0, 30))  # 00:30 on the 11th, Vietnam time (17:30 UTC on the 10th)
    await move_invoice(c, vn(2026, 3, 12, 12))
    await move_return(ret, vn(2026, 3, 20, 9))
    shop["product"] = p
    return shop


@pytest.mark.asyncio
async def test_acceptance_example_net_revenue_profit_and_cashflow(client):
    shop = await acceptance_shop(client)
    h = shop["admin"]
    ov = await ok(client, h, "overview", **PERIOD)
    assert (ov["from"], ov["to"]) == ("2026-03-10", "2026-03-20")
    assert ov["revenue_net"] == 3_000_000 and ov["order_count"] == 3
    assert ov["gross_profit"] == 3_000_000 - 6 * 300_000  # 7 units sold, one came back
    assert ov["cash_received"] == 3_500_000 and ov["transfer_received"] == 0
    assert ov["net_received"] == 3_000_000  # 3,500,000 received - 500,000 refunded
    assert ov["prev_period"] == {"revenue_net": 0, "gross_profit": 0}
    assert ov["inventory_value"] == 14 * 300_000  # 20 - 7 sold + 1 restocked
    pl = await ok(client, h, "profit-loss", **PERIOD)
    assert pl["sales_amount"] == 3_500_000 and pl["refund_amount"] == 500_000 and pl["net_revenue"] == 3_000_000
    assert (pl["cost_of_goods"], pl["gross_profit"]) == (1_800_000, 1_200_000)
    assert (pl["operating_expense"], pl["payment_fees"], pl["shrinkage"], pl["net_profit"]) == (0, 0, 0, 1_200_000)


@pytest.mark.asyncio
async def test_return_is_subtracted_in_the_period_it_happens_and_day_buckets(client):
    shop = await acceptance_shop(client)
    h = shop["admin"]
    rev = await ok(client, h, "revenue", **PERIOD, group_by="day")
    by_day = {p["bucket_start"]: p for p in rev["points"]}
    assert len(rev["points"]) == 11  # empty days are present as zero
    assert by_day["2026-03-10"]["revenue"] == 1_000_000  # the 00:30 invoice is NOT on the 10th
    assert by_day["2026-03-11"]["revenue"] == 2_000_000 and by_day["2026-03-11"]["order_count"] == 1
    assert by_day["2026-03-13"] == {"bucket_start": "2026-03-13", "bucket_end": "2026-03-13", "label": "13/03/2026",
                                    "revenue": 0, "order_count": 0, "refund_amount": 0, "net_revenue": 0}
    assert by_day["2026-03-20"]["refund_amount"] == 500_000 and by_day["2026-03-20"]["net_revenue"] == -500_000
    assert (rev["total_revenue"], rev["total_orders"], rev["total_refund_amount"], rev["total_net_revenue"]) == (
        3_500_000, 3, 500_000, 3_000_000)
    # the return belongs to a later period: the sale period keeps its full revenue, the later one goes negative
    assert (await ok(client, h, "overview", **{"from": "2026-03-10", "to": "2026-03-12"}))["revenue_net"] == 3_500_000
    assert (await ok(client, h, "overview", **{"from": "2026-03-13", "to": "2026-03-20"}))["revenue_net"] == -500_000
    # VN midnight: the 00:30 invoice of the 11th is not in a window that ends on the 10th
    assert (await ok(client, h, "overview", **{"from": "2026-03-10", "to": "2026-03-10"}))["revenue_net"] == 1_000_000
    assert (await ok(client, h, "overview", **{"from": "2026-03-11", "to": "2026-03-11"}))["revenue_net"] == 2_000_000


@pytest.mark.asyncio
async def test_captured_cost_does_not_follow_current_cost(client):
    shop = await acceptance_shop(client)
    await set_cost(shop["product"], 450_000)  # cost changes after the sales
    pl = await ok(client, shop["admin"], "profit-loss", **PERIOD)
    assert (pl["cost_of_goods"], pl["gross_profit"]) == (1_800_000, 1_200_000)
    inv = await ok(client, shop["admin"], "inventory-valuation")  # stock, on the other hand, is valued at today's cost
    assert inv["items"][0]["average_cost"] == 450_000


@pytest.mark.asyncio
async def test_week_and_month_buckets_start_monday_and_fill_gaps(client):
    shop = await new_shop(client)
    p = await make_product(client, shop["admin"], price=100_000, stock="10")
    sunday = await sell(client, shop["staff"], [item(p)], [pay("CASH", shop["cash"], 100_000)])
    monday = await sell(client, shop["staff"], [item(p, "2")], [pay("CASH", shop["cash"], 200_000)])
    april = await sell(client, shop["staff"], [item(p)], [pay("CASH", shop["cash"], 100_000)])
    await move_invoice(sunday, vn(2026, 3, 1))  # a Sunday: belongs to the week of Monday 23/02
    await move_invoice(monday, vn(2026, 3, 2))
    await move_invoice(april, vn(2026, 4, 15))
    h = shop["admin"]
    weeks = await ok(client, h, "revenue", **{"from": "2026-02-23", "to": "2026-04-30", "group_by": "week"})
    starts = [x["bucket_start"] for x in weeks["points"]]
    assert starts[:3] == ["2026-02-23", "2026-03-02", "2026-03-09"] and len(starts) == 10  # no gaps
    assert [x["revenue"] for x in weeks["points"][:2]] == [100_000, 200_000]
    assert weeks["points"][0]["bucket_end"] == "2026-03-01"
    assert weeks["points"][-1]["bucket_end"] == "2026-04-30"  # the last week is cut at `to`
    months = await ok(client, h, "revenue", **{"from": "2026-02-23", "to": "2026-04-30", "group_by": "month"})
    assert [(x["label"], x["revenue"], x["order_count"]) for x in months["points"]] == [
        ("Tháng 2/2026", 0, 0), ("Tháng 3/2026", 300_000, 2), ("Tháng 4/2026", 100_000, 1)]
    assert months["points"][0]["bucket_start"] == "2026-02-23"  # first bucket cut at `from`
    assert months["total_revenue"] == 400_000


@pytest.mark.asyncio
async def test_revenue_filters_by_payment_method_and_creator(client):
    shop = await new_shop(client)
    p = await make_product(client, shop["admin"], price=100_000, stock="10")
    await sell(client, shop["staff"], [item(p)], [pay("CASH", shop["cash"], 100_000)])
    await sell(client, shop["admin"], [item(p, "2")], [pay("CARD", shop["bank"], 200_000)])
    h = shop["admin"]
    assert (await ok(client, h, "revenue"))["total_revenue"] == 300_000
    cash = await ok(client, h, "revenue", payment_method="CASH")
    assert (cash["total_revenue"], cash["total_orders"]) == (100_000, 1)
    card = await ok(client, h, "revenue", payment_method="CARD")
    assert (card["total_revenue"], card["total_orders"]) == (200_000, 1)
    assert (await ok(client, h, "revenue", created_by=shop["admin_id"]))["total_revenue"] == 200_000
    assert (await ok(client, h, "revenue", created_by=shop["staff_id"]))["total_revenue"] == 100_000
    cf = await ok(client, h, "cashflow")  # cash flow splits cash and non-cash receipts
    assert (cf["total_cash"], cf["total_transfer"], cf["total_received"]) == (100_000, 200_000, 300_000)


@pytest.mark.asyncio
async def test_combo_counts_child_lines_only_and_default_range_is_today(client):
    shop = await new_shop(client)
    a = await make_product(client, shop["admin"], price=100_000, stock="5")
    b = await make_product(client, shop["admin"], price=200_000, stock="5")
    combo = await make_combo(client, shop["admin"], 300_000, [(a, "1"), (b, "1")])
    await sell(client, shop["staff"], [item(combo)], [pay("CASH", shop["cash"], 300_000)])
    h = shop["admin"]
    assert (await ok(client, h, "overview"))["revenue_net"] == 300_000  # no dates: today
    rows = (await ok(client, h, "top-products", by="revenue"))["items"]
    assert sorted(r["name"] for r in rows) == sorted([a["name"], b["name"]])  # the children, never the combo
    assert sum(r["revenue"] for r in rows) == 300_000  # not 600,000
    line_sum = await db_execute(
        "SELECT SUM(d.amount) FROM invoice_details d JOIN invoices i ON i.id = d.invoice_id "
        "WHERE i.store_id = :s AND d.line_type IN ('NORMAL','COMBO_CHILD')", s=uuid.UUID(shop["store_id"]))
    assert line_sum[0][0] == 300_000  # payment_amount (what the reports sum) equals the revenue-line sum


@pytest.mark.asyncio
async def test_top_products_three_rankings(client):
    shop = await new_shop(client)
    many = await make_product(client, shop["admin"], price=10_000, stock="50")    # most units, little money
    big = await make_product(client, shop["admin"], price=900_000, stock="5")     # most revenue
    lucky = await make_product(client, shop["admin"], price=100_000, stock="10")  # most profit
    await set_cost(many, 9_000)
    await set_cost(big, 880_000)
    await set_cost(lucky, 10_000)
    await sell(client, shop["staff"], [item(many, "10"), item(big, "1"), item(lucky, "3")],
               [pay("CASH", shop["cash"], 100_000 + 900_000 + 300_000)])
    h = shop["admin"]
    names = lambda r: [i["name"] for i in r["items"]]  # noqa: E731
    by_qty = await ok(client, h, "top-products", by="quantity")
    by_rev = await ok(client, h, "top-products", by="revenue")
    by_profit = await ok(client, h, "top-products", by="profit")
    assert names(by_qty) == [many["name"], lucky["name"], big["name"]]
    assert names(by_rev) == [big["name"], lucky["name"], many["name"]]
    assert names(by_profit) == [lucky["name"], big["name"], many["name"]]  # 270,000 / 20,000 / 10,000
    top = by_qty["items"][0]
    assert Decimal(top["quantity"]) == 10 and top["revenue"] == 100_000 and top["profit"] == 10_000
    assert top["sku"] == many["sku"]
    assert len((await ok(client, h, "top-products", limit=2))["items"]) == 2


@pytest.mark.asyncio
async def test_cashflow_fees_refunds_and_filled_days(client):
    shop = await new_shop(client, cash_opening=1_000_000)
    p = await make_product(client, shop["admin"], price=100_000, stock="20")
    cash_sale = await sell(client, shop["staff"], [item(p, "3")], [pay("CASH", shop["cash"], 300_000)])
    card_sale = await sell(client, shop["staff"], [item(p, "2")], [pay("CARD", shop["bank"], 200_000)])
    ret = await do_return(client, shop["admin"], cash_sale, [rline(cash_sale["lines"][0]["id"], "1")], shop["cash"])
    await move_invoice(cash_sale, vn(2026, 5, 4, 9))
    await move_invoice(card_sale, vn(2026, 5, 5, 9))
    await db_execute("UPDATE invoice_payments SET payment_fee = 5000 WHERE invoice_id = :i",
                     i=uuid.UUID(card_sale["id"]))
    await move_return(ret, vn(2026, 5, 6, 9))
    cf = await ok(client, shop["admin"], "cashflow", **{"from": "2026-05-04", "to": "2026-05-07"})
    assert cf["by_day"] == [
        {"date": "2026-05-04", "cash": 300_000, "transfer": 0, "fees": 0, "refunded": 0, "net": 300_000},
        {"date": "2026-05-05", "cash": 0, "transfer": 200_000, "fees": 5_000, "refunded": 0, "net": 195_000},
        {"date": "2026-05-06", "cash": 0, "transfer": 0, "fees": 0, "refunded": 100_000, "net": -100_000},
        {"date": "2026-05-07", "cash": 0, "transfer": 0, "fees": 0, "refunded": 0, "net": 0}]
    assert (cf["total_received"], cf["total_fees"], cf["total_refunded"], cf["net"]) == (500_000, 5_000, 100_000, 395_000)
    pl = await ok(client, shop["admin"], "profit-loss", **{"from": "2026-05-04", "to": "2026-05-07"})
    assert pl["payment_fees"] == 5_000


@pytest.mark.asyncio
async def test_profit_loss_expense_shrinkage_and_overview_warnings(client):
    shop = await new_shop(client, cash_opening=1_000_000)
    h = shop["admin"]
    p = await make_product(client, h, price=100_000, stock="10", min_stock_alert="20")  # below its alert level
    await set_cost(p, 40_000)
    sale = await sell(client, shop["staff"], [item(p, "2")], [pay("CASH", shop["cash"], 200_000)])
    # one unit comes back NOT restocked: RETURN_IN then WRITE_OFF, so the 40,000 loss lands in shrinkage once
    await do_return(client, h, sale, [rline(sale["lines"][0]["id"], "1", restock=False)], shop["cash"])
    pending = await checkout(client, shop["staff"], checkout_body(
        [item(p, "1")], [pay("CASH", shop["cash"], 30_000), pay("VIETQR", shop["bank"], 70_000)]))
    assert pending.json()["status"] == "PENDING_PAYMENT"
    cat = (await client.post("/api/v1/expense-categories", headers=h, json={
        "name": "Điện nước", "type": "EXPENSE", "is_tax_deductible": True})).json()
    exp = await client.post("/api/v1/expenses", headers=h, json={
        "id": str(uuid.uuid4()), "category_id": cat["id"], "account_id": shop["cash"]["id"], "amount": 25_000})
    assert exp.status_code == 201, exp.text
    pl = await ok(client, h, "profit-loss")
    assert pl["net_revenue"] == 100_000 and pl["cost_of_goods"] == 40_000 and pl["gross_profit"] == 60_000
    assert pl["operating_expense"] == 25_000 and pl["shrinkage"] == 40_000
    assert pl["net_profit"] == 60_000 - 25_000 - 40_000
    ov = await ok(client, h, "overview")
    assert ov["expense_total"] == 25_000 and ov["pending_invoice_count"] == 1
    assert ov["low_stock_count"] == 1 and ov["near_expiry_count"] == 0
    assert (ov["supplier_debt_total"], ov["supplier_debt_overdue_count"]) == (0, 0)
    assert ov["unmatched_reconciliation_count"] == 0 and ov["failed_einvoice_count"] == 0


@pytest.mark.asyncio
async def test_inventory_valuation_sorted_paginated_and_include_zero(client):
    shop = await new_shop(client)
    h = shop["admin"]
    products = []
    for qty, cost in [(2, 100_000), (5, 10_000), (1, 30_000)]:  # values 200,000 / 50,000 / 30,000
        p = await make_product(client, h, price=1_000_000, stock=str(qty))
        await set_cost(p, cost)
        products.append(p)
    empty = await make_product(client, h, price=1_000, stock=None)
    first = await ok(client, h, "inventory-valuation", limit=2)
    assert [i["value"] for i in first["items"]] == [200_000, 50_000]
    assert (first["total_value"], first["product_count"]) == (280_000, 3)  # totals cover every page
    assert Decimal(first["total_quantity"]) == 8 and first["next_cursor"]
    assert first["items"][0] == {"product_id": products[0]["id"], "name": products[0]["name"], "sku": products[0]["sku"],
                                 "quantity": "2.000", "average_cost": 100_000, "value": 200_000,
                                 "min_stock_alert": "0.000"}
    second = await ok(client, h, "inventory-valuation", limit=2, cursor=first["next_cursor"])
    assert [i["value"] for i in second["items"]] == [30_000] and second["next_cursor"] is None
    everything = await ok(client, h, "inventory-valuation", include_zero=True)
    assert everything["product_count"] == 4 and empty["id"] in [i["product_id"] for i in everything["items"]]
    assert (await ok(client, h, "overview"))["inventory_value"] == 280_000
    bad = await client.get("/api/v1/reports/inventory-valuation", headers=h, params={"cursor": "###"})
    assert bad.status_code == 400 and bad.json()["code"] == "VALIDATION_FAILED"


@pytest.mark.asyncio
async def test_unmatched_reconciliation_is_counted(client):
    shop = await new_shop(client)
    await imported(client, shop["admin"], shop["bank"], line(123_000, "khong ro nguon"))
    assert (await ok(client, shop["admin"], "overview"))["unmatched_reconciliation_count"] == 1


@pytest.mark.asyncio
async def test_inventory_stock_filter_and_search(client):
    shop = await new_shop(client)
    h = shop["admin"]
    ok_item = await make_product(client, h, price=100_000, stock="20", min_stock_alert="5")
    low = await make_product(client, h, price=100_000, stock="3", min_stock_alert="5")
    out = await make_product(client, h, price=100_000, stock="0", min_stock_alert="5", name="Hang het XYZ")
    for p in (ok_item, low):
        await set_cost(p, 1_000)

    def ids(res):
        return {i["product_id"] for i in res["items"]}

    assert ids(await ok(client, h, "inventory-valuation")) == {ok_item["id"], low["id"]}
    res = await ok(client, h, "inventory-valuation", stock_filter="low")
    assert ids(res) == {low["id"]} and res["product_count"] == 1
    assert res["items"][0]["min_stock_alert"] == "5.000"
    assert ids(await ok(client, h, "inventory-valuation", stock_filter="out")) == {out["id"]}
    # the search narrows the rows but not the totals of the chosen scope
    res = await ok(client, h, "inventory-valuation", include_zero="true", search="xyz")
    assert ids(res) == {out["id"]} and res["product_count"] == 3
    assert ids(await ok(client, h, "inventory-valuation", search="100%")) == set()
