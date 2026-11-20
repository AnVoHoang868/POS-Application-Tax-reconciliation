"""M13 Module 3: the real data tools read the database, return exact figures, and never cross stores.

Store A buys stock on credit, sells, takes a return, leaves one invoice pending; store B makes one sale.
Every figure below is derived by hand from those steps (prices in VND).
"""
import unicodedata
import uuid
from datetime import date, datetime, timedelta
from zoneinfo import ZoneInfo

import pytest
from sqlalchemy.ext.asyncio import AsyncSession, create_async_engine
from sqlalchemy.pool import NullPool

from app.core.config import settings
from app.modules.ai.data_tools import DATA_TOOL_RUNNERS
from app.modules.ai.tools import (
    BreakdownParams, ComparePeriodsParams, InventoryParams, NoParams, PeriodParams, ProductStatusParams,
    SupplierDebtParams, ToolContext, TopProductsParams, vn_date,
)
from tests.helpers import db_execute
from tests.m3_helpers import create_receipt, create_supplier, line, receipt_payload
from tests.pos.pos_helpers import (
    balance_of, checkout, checkout_body, item, make_batched_product, make_product, new_shop, pay, sell,
)
from tests.returns.return_helpers import do_return, rline


def vn_today() -> date:
    return datetime.now(ZoneInfo("Asia/Ho_Chi_Minh")).date()


async def run_tools(shop: dict, product_name: str) -> dict:
    """Every tool once for this store, as the graph's `execute` node would call it."""
    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    async with AsyncSession(engine) as db:
        ctx = ToolContext(store_id=uuid.UUID(shop["store_id"]), user_id=uuid.UUID(shop["admin_id"]),
                          today=vn_today(), db=db)
        r = {name: await DATA_TOOL_RUNNERS[name](ctx, NoParams()) for name in (
            "get_today_overview", "get_low_stock_and_near_expiry", "get_account_balances",
            "get_pending_invoices", "get_current_tax_preview")}
        run = lambda name, params: DATA_TOOL_RUNNERS[name](ctx, params)  # noqa: E731
        r["get_supplier_debt"] = await run("get_supplier_debt", SupplierDebtParams())
        r["compare"] = await run("compare_revenue_periods",
                                 ComparePeriodsParams(period="today", compare_to="previous_period"))
        r["by_day"] = await run("get_revenue_breakdown", BreakdownParams(period="this_month", group_by="day"))
        r["slow"] = await run("get_top_products", TopProductsParams(period="this_month", order="bottom"))
        r["inventory"] = await run("get_inventory_overview", InventoryParams())
        r["product"] = await run("get_product_status", ProductStatusParams(product_query=product_name))
        r["product_no_accents"] = await run("get_product_status", ProductStatusParams(
            product_query=product_name.lower().replace("hàng", "hang")))
        r["this_month"] = await DATA_TOOL_RUNNERS["get_revenue_by_period"](ctx, PeriodParams(period="this_month"))
        r["last_month"] = await DATA_TOOL_RUNNERS["get_revenue_by_period"](ctx, PeriodParams(period="last_month"))
        r["top"] = await DATA_TOOL_RUNNERS["get_top_products"](ctx, TopProductsParams(period="today", limit=5))
    await engine.dispose()
    return r


@pytest.mark.asyncio
async def test_data_tools_return_exact_figures_per_store(client):
    a = await new_shop(client, cash_opening=1_000_000)
    supplier = await create_supplier(client, a["admin"])
    p1 = await make_product(client, a["admin"], price=100_000, stock=None, min_stock_alert="5")
    # buy 6 × 60,000 on credit → debt 360,000, cost 60,000/unit; made overdue below
    receipt = await create_receipt(client, a["admin"], receipt_payload(supplier["id"], [line(p1["id"], "6", 60_000)]))
    await db_execute("UPDATE supplier_debts SET due_date = :d WHERE import_receipt_id = :r",
                     d=vn_today() - timedelta(days=1), r=uuid.UUID(receipt["id"]))
    # a batched item: 3 × 10,000 on credit from another supplier, expiring in 5 days
    batched = await make_batched_product(client, a["admin"], [("L1", "3", 5)])

    sale = await sell(client, a["staff"], [item(p1, "2")], [pay("CASH", a["cash"], 200_000)])
    await do_return(client, a["staff"], sale, [rline(sale["lines"][0]["id"], "1", restock=True)], a["cash"])
    pending = await checkout(client, a["staff"], checkout_body(
        [item(p1, "1")], [pay("CASH", a["cash"], 30_000), pay("VIETQR", a["bank"], 70_000)]))
    assert pending.json()["status"] == "PENDING_PAYMENT", pending.text

    b = await new_shop(client)
    p_b = await make_product(client, b["admin"], price=300_000, stock="5")
    await sell(client, b["staff"], [item(p_b, "1")], [pay("CASH", b["cash"], 300_000)])

    ra = await run_tools(a, p1["name"])
    # 200,000 sold − 100,000 refunded; the pending invoice is not revenue
    assert ra["get_today_overview"] == {"period_label": "hôm nay", "revenue": 100_000, "invoice_count": 1,
                                        "gross_profit": 40_000}  # (2 − 1) × (100,000 − 60,000)
    # the store's first sale is today, so this month has one active day and is still running
    assert ra["this_month"] == {
        "period_label": "tháng này", "revenue": 100_000, "invoice_count": 1, "gross_profit": 40_000,
        "average_invoice_value": 100_000, "active_days": 1, "daily_average_revenue": 100_000, "is_partial": True,
        "refund_amount": 100_000, "return_count": 1, "cancelled_count": 0}
    assert ra["last_month"]["revenue"] == 0 and ra["last_month"]["invoice_count"] == 0
    assert ra["last_month"]["active_days"] == 0 and ra["last_month"]["is_partial"] is False
    sold = {"product_name": p1["name"], "quantity": 1, "revenue": 100_000, "gross_profit": 40_000, "stock": 4}
    assert ra["top"]["items"] == [sold]
    # slow sellers: the batched item never sold, so it ranks before the one that did
    assert ra["slow"]["order"] == "bottom" and ra["slow"]["items"] == [
        {"product_name": batched["name"], "quantity": 0, "revenue": 0, "gross_profit": 0, "stock": 3}, sold]

    compare = ra["compare"]  # today against an empty yesterday: no base for a percentage, totals not like for like
    assert compare["current"]["revenue"] == 100_000 and compare["previous"]["revenue"] == 0
    assert compare["previous"]["period_label"] == f"ngày {vn_date(vn_today() - timedelta(days=1))}"
    assert (compare["revenue_change"], compare["revenue_change_percent"], compare["comparable"]) == (100_000, None, False)

    day = {"label": vn_date(vn_today()), "revenue": 100_000}  # days before the first sale are not listed
    assert ra["by_day"]["rows"] == [{**day, "invoice_count": 1, "is_partial": True}]
    assert (ra["by_day"]["best"], ra["by_day"]["worst"], ra["by_day"]["average_revenue"]) == (day, day, 100_000)

    assert ra["inventory"] == {  # 4 × 60,000 + 3 × 10,000 at cost
        "sort_by": "value", "total_stock_value": 270_000, "sku_count": 2, "out_of_stock_count": 0,
        "items": [{"product_name": p1["name"], "stock": 4, "stock_value": 240_000},
                  {"product_name": batched["name"], "stock": 3, "stock_value": 30_000}],
        "expired_stock": {"batch_count": 0, "quantity": 0, "stock_value": 0}}
    assert ra["product_no_accents"] == ra["product"]  # "hang_…" typed without accents finds "Hàng_…"
    assert ra["product"] == {"period_label": "tháng này", "match_count": 1, "matches": [
        {"product_name": p1["name"], "selling_price": 100_000, "stock": 4, "sellable_stock": 4, "min_stock": 5,
         "sold_quantity": 1, "sold_revenue": 100_000}]}

    stock = ra["get_low_stock_and_near_expiry"]
    assert {"product_name": p1["name"], "stock": 4.0, "min_stock": 5.0} in stock["low_stock"]  # 6 − 2 + 1 − 1
    assert stock["near_expiry"] == [{"product_name": batched["name"], "quantity": 3.0,
                                     "expiry_date": (date.today() + timedelta(days=5)).isoformat(),
                                     "is_expired": False, "days_to_expiry": 5}]

    debt = ra["get_supplier_debt"]
    assert (debt["total_remain"], debt["overdue_remain"], debt["supplier_count"]) == (390_000, 360_000, 2)
    assert debt["top_suppliers"][0] == {"supplier_name": supplier["name"], "remain": 360_000}
    assert debt["overdue_count"] == 1 and debt["debts"][0] == {  # earliest due date first
        "receipt_code": receipt["receipt_code"], "supplier_name": supplier["name"], "remain": 360_000,
        "due_date": (vn_today() - timedelta(days=1)).isoformat(), "days_overdue": 1}

    balances = ra["get_account_balances"]
    by_name = {acc["account_name"]: acc["balance"] for acc in balances["accounts"]}
    for account in (a["cash"], a["bank"]):  # the tool agrees with the accounts API
        assert by_name[account["name"]] == await balance_of(client, a["admin"], account)
    assert balances["total_balance"] == sum(by_name.values())

    assert ra["get_pending_invoices"]["count"] == 1 and ra["get_pending_invoices"]["total_amount"] == 100_000
    assert ra["get_current_tax_preview"] is None  # no store-scoped tax calculation until M11

    rb = await run_tools(b, p1["name"])  # store B sees only its own sale, none of A's stock, debts or pending invoices
    assert rb["get_today_overview"]["revenue"] == 300_000 and rb["get_today_overview"]["invoice_count"] == 1
    assert [(i["product_name"], i["quantity"], i["revenue"]) for i in rb["top"]["items"]] == [(p_b["name"], 1, 300_000)]
    assert [i["product_name"] for i in rb["slow"]["items"]] == [p_b["name"]]
    assert rb["product"] is None and rb["product_no_accents"] is None  # store A's product is invisible by name
    assert rb["inventory"]["sku_count"] == 1 and rb["compare"]["current"]["revenue"] == 300_000
    assert rb["get_supplier_debt"]["debts"] == []
    assert rb["get_supplier_debt"]["total_remain"] == 0 and rb["get_supplier_debt"]["top_suppliers"] == []
    assert rb["get_pending_invoices"]["count"] == 0
    assert all(row["product_name"] != p1["name"] for row in rb["get_low_stock_and_near_expiry"]["low_stock"])


@pytest.mark.asyncio
async def test_product_lookup_matches_names_typed_without_diacritics(client):
    shop = await new_shop(client, with_staff=False)
    tag = uuid.uuid4().hex[:6]  # keeps the names unique to this run
    oil = (await make_product(client, shop["admin"], stock=None, name=f"Dầu ăn chai 1L {tag}"))["name"]
    soy = (await make_product(client, shop["admin"], stock=None, name=f"Sữa đậu nành hộp {tag}"))["name"]

    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    async with AsyncSession(engine) as db:
        ctx = ToolContext(store_id=uuid.UUID(shop["store_id"]), user_id=uuid.UUID(shop["admin_id"]),
                          today=vn_today(), db=db)

        async def found(query: str) -> list[str]:
            result = await DATA_TOOL_RUNNERS["get_product_status"](ctx, ProductStatusParams(product_query=query))
            return sorted(m["product_name"] for m in result["matches"]) if result else []

        assert await found("dầu ăn") == [oil]                 # typed with accents: exact, "đậu" is not "dầu"
        assert await found("dau an") == [oil]                 # no accents; "an" inside "nành" does not count
        assert await found("DAU AN chai") == [oil]
        assert await found("dấu ăn") == [oil]                 # accents put back wrongly → falls back
        assert await found(unicodedata.normalize("NFD", "dầu ăn")) == [oil]   # combining marks (some keyboards)
        assert await found("sua dau nanh") == [soy]
        assert await found("dau") == [oil, soy]               # ambiguous without accents: both are offered
        assert await found("nuoc mam") == []
    await engine.dispose()
