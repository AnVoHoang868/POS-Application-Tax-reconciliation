"""M11 `/reports/*`: permissions, range validation, store isolation, and agreement with the AI data tools."""
import uuid
from datetime import date, datetime, timedelta
from zoneinfo import ZoneInfo

import pytest
from sqlalchemy.ext.asyncio import AsyncSession, create_async_engine
from sqlalchemy.pool import NullPool

from app.core.config import settings
from app.modules.ai.data_tools import DATA_TOOL_RUNNERS
from app.modules.ai.tools import InventoryParams, NoParams, PeriodParams, SupplierDebtParams, ToolContext, TopProductsParams
from tests.helpers import db_execute
from tests.m3_helpers import create_receipt, create_supplier, line, receipt_payload
from tests.pos.pos_helpers import checkout, checkout_body, item, make_product, new_shop, pay, sell
from tests.returns.return_helpers import add_manager, do_return, rline
from tests.reports.reports_helpers import get, ok, set_cost
from tests.helpers import ready_staff

ENDPOINTS = ["overview", "revenue", "top-products", "profit-loss", "cashflow", "inventory-valuation"]


@pytest.mark.asyncio
@pytest.mark.parametrize("path", ENDPOINTS)
async def test_only_report_view_holders_may_read(client, path):
    shop = await new_shop(client)
    await add_manager(client, shop)
    assert (await get(client, shop["admin"], path)).status_code == 200
    for who in ("manager", "staff"):
        res = await get(client, shop[who], path)
        assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED", (who, res.text)
        assert res.json()["details"] == {"required": ["report.view"]}
    assert (await get(client, {}, path)).status_code == 401


@pytest.mark.asyncio
async def test_report_view_is_a_flag_not_a_role_and_profit_needs_cost_permission(client):
    shop = await new_shop(client)
    p = await make_product(client, shop["admin"], price=100_000, stock="5")
    await set_cost(p, 60_000)
    await sell(client, shop["staff"], [item(p)], [pay("CASH", shop["cash"], 100_000)])
    # a STAFF granted report.view, without product.write (cost price): sees figures but no profit
    granted = await ready_staff(client, shop["admin"], "STAFF", "rv", permissions={"grant": ["report.view"], "revoke": []})
    h = granted["headers"]
    items = (await ok(client, h, "top-products"))["items"]
    assert items[0]["revenue"] == 100_000 and items[0]["profit"] is None
    res = await get(client, h, "top-products", by="profit")
    assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED"
    admin_items = (await ok(client, shop["admin"], "top-products", by="profit"))["items"]
    assert admin_items[0]["profit"] == 40_000


@pytest.mark.asyncio
async def test_range_validation(client):
    shop = await new_shop(client)
    h = shop["admin"]
    for path in ("overview", "revenue", "top-products", "profit-loss", "cashflow"):
        too_long = await get(client, h, path, **{"from": "2025-01-01", "to": "2026-01-02"})  # 367 days
        assert too_long.status_code == 400 and too_long.json()["code"] == "REPORT_RANGE_TOO_LARGE", path
        backwards = await get(client, h, path, **{"from": "2026-03-02", "to": "2026-03-01"})
        assert backwards.status_code == 400 and backwards.json()["code"] == "VALIDATION_FAILED", path
    longest = await get(client, h, "revenue", **{"from": "2025-01-01", "to": "2026-01-01"})  # 366 days: allowed
    assert longest.status_code == 200 and len(longest.json()["points"]) == 366
    for path, params in [("revenue", {"group_by": "year"}), ("top-products", {"limit": 51}), ("top-products", {"by": "x"}),
                         ("overview", {"from": "not-a-date"}), ("inventory-valuation", {"limit": 0}),
                         ("revenue", {"payment_method": "BARTER"})]:
        res = await get(client, h, path, **params)
        assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED", (path, params)


@pytest.mark.asyncio
async def test_stores_never_see_each_others_figures(client):
    a, b = await new_shop(client), await new_shop(client)
    pa = await make_product(client, a["admin"], price=100_000, stock="5")
    pb = await make_product(client, b["admin"], price=700_000, stock="5")
    await sell(client, a["staff"], [item(pa)], [pay("CASH", a["cash"], 100_000)])
    await sell(client, b["staff"], [item(pb)], [pay("CASH", b["cash"], 700_000)])
    for shop, revenue, name in ((a, 100_000, pa["name"]), (b, 700_000, pb["name"])):
        assert (await ok(client, shop["admin"], "overview"))["revenue_net"] == revenue
        assert (await ok(client, shop["admin"], "revenue"))["total_revenue"] == revenue
        assert [i["name"] for i in (await ok(client, shop["admin"], "top-products"))["items"]] == [name]
        assert [i["name"] for i in (await ok(client, shop["admin"], "inventory-valuation"))["items"]] == [name]
        assert (await ok(client, shop["admin"], "cashflow"))["total_received"] == revenue
        assert (await ok(client, shop["admin"], "profit-loss"))["net_revenue"] == revenue
    # another store's user id as a filter finds nothing (it is not an error and leaks nothing)
    assert (await ok(client, a["admin"], "revenue", created_by=b["staff_id"]))["total_revenue"] == 0


async def _run(shop: dict, name: str, params):
    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    today = datetime.now(ZoneInfo("Asia/Ho_Chi_Minh")).date()
    async with AsyncSession(engine) as db:
        ctx = ToolContext(store_id=uuid.UUID(shop["store_id"]), user_id=uuid.UUID(shop["admin_id"]), today=today, db=db)
        result = await DATA_TOOL_RUNNERS[name](ctx, params)
    await engine.dispose()
    return result


@pytest.mark.asyncio
async def test_reports_match_the_ai_tools_on_the_same_data(client):
    shop = await new_shop(client, cash_opening=1_000_000)
    h = shop["admin"]
    supplier = await create_supplier(client, h)
    p1 = await make_product(client, h, price=100_000, stock=None, min_stock_alert="5")
    receipt = await create_receipt(client, h, receipt_payload(supplier["id"], [line(p1["id"], "6", 60_000)]))
    await db_execute("UPDATE supplier_debts SET due_date = :d WHERE import_receipt_id = :r",
                     d=date.today() - timedelta(days=1), r=uuid.UUID(receipt["id"]))
    p2 = await make_product(client, h, price=250_000, stock="3")
    await set_cost(p2, 150_000)
    sale = await sell(client, shop["staff"], [item(p1, "2"), item(p2, "1")], [pay("CASH", shop["cash"], 450_000)])
    await do_return(client, h, sale, [rline(sale["lines"][0]["id"], "1")], shop["cash"])
    assert (await checkout(client, shop["staff"], checkout_body(
        [item(p1, "1")], [pay("CASH", shop["cash"], 30_000), pay("VIETQR", shop["bank"], 70_000)]))).json()["status"] == "PENDING_PAYMENT"

    ov = await ok(client, h, "overview")
    today_ai = await _run(shop, "get_today_overview", NoParams())
    assert (ov["revenue_net"], ov["gross_profit"], ov["order_count"]) == (
        today_ai["revenue"], today_ai["gross_profit"], today_ai["invoice_count"])
    assert ov["revenue_net"] == 450_000 - 100_000  # one unit of p1 came back

    pl = await ok(client, h, "profit-loss")
    month_ai = await _run(shop, "get_revenue_by_period", PeriodParams(period="today"))
    assert (pl["net_revenue"], pl["gross_profit"]) == (month_ai["revenue"], month_ai["gross_profit"])
    assert pl["gross_profit"] == ov["gross_profit"]

    top_ai = await _run(shop, "get_top_products", TopProductsParams(period="today", limit=5, sort_by="revenue"))
    top = (await ok(client, h, "top-products", by="revenue"))["items"]
    assert [(t["name"], t["revenue"], t["profit"]) for t in top] == [
        (t["product_name"], t["revenue"], t["gross_profit"]) for t in top_ai["items"]]
    assert [float(t["quantity"]) for t in top] == [float(t["quantity"]) for t in top_ai["items"]]

    inv_ai = await _run(shop, "get_inventory_overview", InventoryParams())
    inv = await ok(client, h, "inventory-valuation")
    assert inv["total_value"] == inv_ai["total_stock_value"] == ov["inventory_value"]
    assert [(i["name"], i["value"]) for i in inv["items"]] == [(i["product_name"], i["stock_value"]) for i in inv_ai["items"]]

    stock_ai = await _run(shop, "get_low_stock_and_near_expiry", NoParams())
    assert ov["low_stock_count"] == len(stock_ai["low_stock"]) == 1  # p1: 6 - 2 + 1 - 1 (pending) = 4, at or under its alert of 5
    debt_ai = await _run(shop, "get_supplier_debt", SupplierDebtParams())
    assert (ov["supplier_debt_total"], ov["supplier_debt_overdue_count"]) == (
        debt_ai["total_remain"], debt_ai["overdue_count"]) == (360_000, 1)
    pending_ai = await _run(shop, "get_pending_invoices", NoParams())
    assert ov["pending_invoice_count"] == pending_ai["count"] == 1
