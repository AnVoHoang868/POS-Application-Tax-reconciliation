"""M13 Module 3: the real data tools read the database, return exact figures, and never cross stores.

Store A buys stock on credit, sells, takes a return, leaves one invoice pending; store B makes one sale.
Every figure below is derived by hand from those steps (prices in VND).
"""
import uuid
from datetime import date, datetime, timedelta
from zoneinfo import ZoneInfo

import pytest
from sqlalchemy.ext.asyncio import AsyncSession, create_async_engine
from sqlalchemy.pool import NullPool

from app.core.config import settings
from app.modules.ai.data_tools import DATA_TOOL_RUNNERS
from app.modules.ai.tools import NoParams, PeriodParams, ToolContext, TopProductsParams
from tests.helpers import db_execute
from tests.m3_helpers import create_receipt, create_supplier, line, receipt_payload
from tests.pos.pos_helpers import (
    balance_of, checkout, checkout_body, item, make_batched_product, make_product, new_shop, pay, sell,
)
from tests.returns.return_helpers import do_return, rline


def vn_today() -> date:
    return datetime.now(ZoneInfo("Asia/Ho_Chi_Minh")).date()


async def run_tools(shop: dict) -> dict:
    """Every tool once for this store, as the graph's `execute` node would call it."""
    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    async with AsyncSession(engine) as db:
        ctx = ToolContext(store_id=uuid.UUID(shop["store_id"]), user_id=uuid.UUID(shop["admin_id"]),
                          today=vn_today(), db=db)
        r = {name: await DATA_TOOL_RUNNERS[name](ctx, NoParams()) for name in (
            "get_today_overview", "get_low_stock_and_near_expiry", "get_supplier_debt", "get_account_balances",
            "get_pending_invoices", "get_current_tax_preview")}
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

    ra = await run_tools(a)
    # 200,000 sold − 100,000 refunded; the pending invoice is not revenue
    assert ra["get_today_overview"] == {"period_label": "hôm nay", "revenue": 100_000, "invoice_count": 1,
                                        "gross_profit": 40_000}  # (2 − 1) × (100,000 − 60,000)
    assert ra["this_month"]["revenue"] == 100_000 and ra["this_month"]["invoice_count"] == 1
    assert ra["last_month"]["revenue"] == 0 and ra["last_month"]["invoice_count"] == 0
    assert ra["top"]["items"] == [{"product_name": p1["name"], "quantity": 1.0, "revenue": 100_000}]

    stock = ra["get_low_stock_and_near_expiry"]
    assert {"product_name": p1["name"], "stock": 4.0, "min_stock": 5.0} in stock["low_stock"]  # 6 − 2 + 1 − 1
    assert stock["near_expiry"] == [{"product_name": batched["name"], "quantity": 3.0,
                                     "expiry_date": (date.today() + timedelta(days=5)).isoformat()}]

    debt = ra["get_supplier_debt"]
    assert (debt["total_remain"], debt["overdue_remain"], debt["supplier_count"]) == (390_000, 360_000, 2)
    assert debt["top_suppliers"][0] == {"supplier_name": supplier["name"], "remain": 360_000}

    balances = ra["get_account_balances"]
    by_name = {acc["account_name"]: acc["balance"] for acc in balances["accounts"]}
    for account in (a["cash"], a["bank"]):  # the tool agrees with the accounts API
        assert by_name[account["name"]] == await balance_of(client, a["admin"], account)
    assert balances["total_balance"] == sum(by_name.values())

    assert ra["get_pending_invoices"]["count"] == 1 and ra["get_pending_invoices"]["total_amount"] == 100_000
    assert ra["get_current_tax_preview"] is None  # no store-scoped tax calculation until M11

    rb = await run_tools(b)  # store B sees only its own sale, none of A's stock, debts or pending invoices
    assert rb["get_today_overview"]["revenue"] == 300_000 and rb["get_today_overview"]["invoice_count"] == 1
    assert rb["top"]["items"] == [{"product_name": p_b["name"], "quantity": 1.0, "revenue": 300_000}]
    assert rb["get_supplier_debt"]["total_remain"] == 0 and rb["get_supplier_debt"]["top_suppliers"] == []
    assert rb["get_pending_invoices"]["count"] == 0
    assert all(row["product_name"] != p1["name"] for row in rb["get_low_stock_and_near_expiry"]["low_stock"])
