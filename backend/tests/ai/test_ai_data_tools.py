"""M13 Module 3: the real data tools read the database, return exact figures, and never cross stores.

Store A buys stock on credit, sells, takes a return, leaves one invoice pending; store B makes one sale.
Every figure below is derived by hand from those steps (prices in VND).
"""
import json
import re
import unicodedata
import uuid
from datetime import date, datetime, timedelta
from zoneinfo import ZoneInfo

import pytest
from sqlalchemy.ext.asyncio import AsyncSession, create_async_engine
from sqlalchemy.pool import NullPool

from app.core.config import settings
from app.modules.ai import pii
from app.modules.ai.app_guide import APP_GUIDES, ETAX_NOTICE_GUIDE
from app.modules.tax.engine.periods import due_date, quarter_last_day, quarter_of
from app.modules.ai.data_tools import CODE_LABELS, DATA_TOOL_RUNNERS, INTERNAL_CODES, _warning_text
from app.modules.ai.tools import (
    AppGuideParams, BreakdownParams, ComparePeriodsParams, InventoryParams, NoParams, PeriodParams, ProductStatusParams,
    ReconciliationIssuesParams, SupplierDebtParams, TaxYearParams, ToolContext, TopProductsParams, resolve_period,
    vn_date,
)
from app.modules.reports.service import ReportService
from tests.helpers import db_execute
from tests.m3_helpers import create_receipt, create_supplier, line, receipt_payload
from tests.reconciliation import m10_helpers as m10
from tests.reconciliation.test_m10_webhook import deliver, enable_webhook, sepay_body
from tests.tax.declaration_api_helpers import put_profile
from tests.tax.declaration_helpers import insert_declaration
from tests.pos.pos_helpers import (
    balance_of, checkout, checkout_body, item, make_batched_product, make_product, new_shop, pay, sell,
)
from tests.returns.return_helpers import do_return, rline


def vn_today() -> date:
    return datetime.now(ZoneInfo("Asia/Ho_Chi_Minh")).date()


def _keys(value) -> set:
    """Every key at any depth of a tool result: what the PII allowlist must let through to the model."""
    if isinstance(value, dict):
        return set(value).union(*(_keys(v) for v in value.values()))
    if isinstance(value, list):
        return set().union(*(_keys(v) for v in value))
    return set()


async def run_tools(shop: dict, product_name: str) -> dict:
    """Every tool once for this store, as the graph's `execute` node would call it."""
    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    async with AsyncSession(engine) as db:
        ctx = ToolContext(store_id=uuid.UUID(shop["store_id"]), user_id=uuid.UUID(shop["admin_id"]),
                          today=vn_today(), db=db)
        r = {name: await DATA_TOOL_RUNNERS[name](ctx, NoParams()) for name in (
            "get_today_overview", "get_low_stock_and_near_expiry", "get_account_balances",
            "get_pending_invoices")}
        run = lambda name, params: DATA_TOOL_RUNNERS[name](ctx, params)  # noqa: E731
        r["get_current_tax_preview"] = await run("get_current_tax_preview", TaxYearParams())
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
        r["report"] = await run("get_sales_report", PeriodParams(period="this_month"))
        r["report_last_month"] = await run("get_sales_report", PeriodParams(period="last_month"))
        r["cashflow"] = await ReportService.cashflow(db, ctx.store_id, *resolve_period(PeriodParams(period="this_month"),
                                                                                         ctx.today))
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
    # made by the owner: a return made by staff waits for approval and does not reduce revenue yet
    await do_return(client, a["admin"], sale, [rline(sale["lines"][0]["id"], "1", restock=True)], a["cash"])
    pending = await checkout(client, a["staff"], checkout_body(
        [item(p1, "1")], [pay("CASH", a["cash"], 30_000), pay("VIETQR", a["bank"], 70_000)]))
    assert pending.json()["status"] == "PENDING_PAYMENT", pending.text

    b = await new_shop(client)
    p_b = await make_product(client, b["admin"], price=300_000, stock="5")
    await sell(client, b["staff"], [item(p_b, "1")], [pay("CASH", b["cash"], 300_000)])

    ra = await run_tools(a, p1["name"])
    # a key missing from the allowlist is dropped before the model sees it (the app guide once lost its steps)
    assert _keys([v for k, v in ra.items() if k != "cashflow"]) - pii.ALLOWED_KEYS == set()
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
    tax = ra["get_current_tax_preview"]  # M11 engine on the same sale: 200,000 sold, 100,000 refunded, no profile yet
    assert (tax["tax_year"], tax["revenue_cumulative"], tax["revenue_group"], tax["profile_exists"]) == (
        vn_today().year, 100_000, "chưa vượt ngưỡng miễn thuế", False)
    assert tax["current_quarter"]["is_running"] is True and tax["current_quarter"]["tax_incomplete"] is False
    assert tax["einvoice_status"] == "chưa bắt buộc dùng hóa đơn điện tử"

    report = ra["report"]  # the composite report is exactly its parts, so it can never disagree with them
    assert {k: report[k] for k in ra["this_month"]} == ra["this_month"]
    assert report["breakdown"] == {k: ra["by_day"][k] for k in ("group_by", "rows", "best", "worst", "average_revenue")}
    assert report["top_products"] == [sold]
    assert report["payments_received"] == {"cash": ra["cashflow"].total_cash, "transfer": ra["cashflow"].total_transfer,
                                           "fees": ra["cashflow"].total_fees}
    assert report["payments_received"]["cash"] >= 200_000  # the completed cash sale is in it
    assert ra["report_last_month"] is None  # nothing sold before the first sale today

    rb = await run_tools(b, p1["name"])  # store B sees only its own sale, none of A's stock, debts or pending invoices
    assert rb["get_today_overview"]["revenue"] == 300_000 and rb["get_today_overview"]["invoice_count"] == 1
    assert [(i["product_name"], i["quantity"], i["revenue"]) for i in rb["top"]["items"]] == [(p_b["name"], 1, 300_000)]
    assert [i["product_name"] for i in rb["slow"]["items"]] == [p_b["name"]]
    assert rb["product"] is None and rb["product_no_accents"] is None  # store A's product is invisible by name
    assert rb["inventory"]["sku_count"] == 1 and rb["compare"]["current"]["revenue"] == 300_000
    assert rb["get_supplier_debt"]["debts"] == []
    assert rb["get_supplier_debt"]["total_remain"] == 0 and rb["get_supplier_debt"]["top_suppliers"] == []
    assert rb["get_pending_invoices"]["count"] == 0
    assert rb["report"]["revenue"] == 300_000 and [i["product_name"] for i in rb["report"]["top_products"]] == [p_b["name"]]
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


async def _m10_m11_tools(shop: dict) -> dict:
    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    async with AsyncSession(engine) as db:
        ctx = ToolContext(store_id=uuid.UUID(shop["store_id"]), user_id=uuid.UUID(shop["admin_id"]),
                          today=vn_today(), db=db)
        run = lambda name, params: DATA_TOOL_RUNNERS[name](ctx, params)  # noqa: E731
        r = {
            "tax": await run("get_current_tax_preview", TaxYearParams()),
            "declarations": await run("get_tax_declarations", TaxYearParams()),
            "einvoice": await run("get_einvoice_status", NoParams()),
            "overview": await run("get_reconciliation_overview", NoParams()),
            "pending": await run("get_reconciliation_issues", ReconciliationIssuesParams()),
            "underpaid": await run("get_reconciliation_issues", ReconciliationIssuesParams(kind="underpaid")),
            "overpaid": await run("get_reconciliation_issues", ReconciliationIssuesParams(kind="overpaid")),
            "unverified": await run("get_reconciliation_issues", ReconciliationIssuesParams(kind="unverified")),
            "pending_this_month": await run("get_reconciliation_issues",
                                            ReconciliationIssuesParams(period="this_month")),
            "pending_last_month": await run("get_reconciliation_issues",
                                            ReconciliationIssuesParams(period="last_month")),
            "guides": {topic: await run("get_app_guide", AppGuideParams(topic=topic)) for topic in APP_GUIDES},
        }
    await engine.dispose()
    return r


@pytest.mark.asyncio
async def test_tax_and_reconciliation_tools_read_m11_and_m10(client):
    """The five M10/M11 tools return the engine's and the dashboard's own figures, only for the calling store."""
    year = vn_today().year
    shop = await new_shop(client)
    await put_profile(client, shop, year=year)  # REVENUE_PERCENT, prior-year revenue 0
    product = await make_product(client, shop["admin"], price=379_000)
    await sell(client, shop["staff"], [item(product)], [pay("CASH", shop["cash"], 379_000)])  # taxable revenue
    invoice = await m10.transfer_invoice(client, shop, product, 379_000, cash=100_000)   # 279,000 waits for a transfer
    code = m10.transfer_of(invoice)["transfer_code"]
    # statement: the transfer arrives 20,000 short, plus a 50,000 line that matches no invoice
    await m10.imported(client, shop["admin"], shop["bank"], m10.line(259_000, code), m10.line(50_000, "chuyen khoan"))
    await insert_declaration(shop, status="SUBMITTED", period_no=1, year=year)
    await insert_declaration(shop, status="DRAFT", period_no=2, year=year)  # the helper's due date 30/04 has passed

    r = await _m10_m11_tools(shop)
    assert _keys([*(v for k, v in r.items() if k != "guides"), *r["guides"].values()]) - pii.ALLOWED_KEYS == set()
    # the model reads meanings, never a code it could echo back ("revenue_group là UP_TO_EXEMPT")
    assert not set(re.findall(r"\w+", json.dumps(r, ensure_ascii=False, default=str))) & INTERNAL_CODES
    tax = r["tax"]
    assert (tax["tax_year"], tax["revenue_cumulative"], tax["revenue_group"], tax["pit_method"]) == (
        year, 379_000, "chưa vượt ngưỡng miễn thuế", "thuế TNCN tính theo tỷ lệ trên doanh thu")
    assert tax["profile_exists"] and tax["current_quarter"]["quarter"] == (vn_today().month - 1) // 3 + 1
    assert tax["einvoice_status"] == "chưa bắt buộc dùng hóa đơn điện tử" and tax["unsupported_products"] == []
    assert tax["year_end_type"] == "cuối năm chỉ cần thông báo doanh thu năm (Mẫu 01/TKN-CNKD)" and tax["annual_notice_deadline"] == vn_date(due_date(year, "ANNUAL_NOTICE", 0))
    assert tax["started_this_year"] is False and tax["months_active"] == vn_today().month
    assert tax["declared_quarters"] == [{"period": f"quý 1/{year}", "status": "đã nộp", "total_payable": 0}]
    # warnings reach the model in the engine's words, never as bare codes
    q = tax["current_quarter"]["quarter"]
    assert any(w.startswith(f"Quý {q}: Doanh thu lũy kế năm chưa vượt 1 tỷ") and "01/TKN-CNKD" in w
               for w in tax["warnings"]), tax["warnings"]

    d = r["declarations"]
    assert (d["count"], d["submitted_count"], d["draft_count"], d["overdue_count"]) == (2, 1, 1, 1)
    assert d["next_due"]["period"] == f"quý 2/{year}" and d["next_due"]["is_overdue"]
    assert d["next_due"]["days_to_due"] == (date(year, 4, 30) - vn_today()).days < 0
    assert [x["status"] for x in d["declarations"]] == ["nháp", "đã nộp"]  # newest period first

    e = r["einvoice"]
    assert (e["registration_status"], e["einvoice_status"], e["missing_count"], e["missing"]) == (
        "chưa đăng ký", "chưa bắt buộc dùng hóa đơn điện tử", 0, [])

    o = r["overview"]
    assert (o["pending_count"], o["pending_amount"], o["unverified_payment_count"]) == (2, 309_000, 0)
    assert {(c["result"], c["count"]) for c in o["results"]} == {("thiếu tiền", 1), ("không khớp", 1)}
    assert [a["account_name"] for a in o["accounts"]] == [shop["bank"]["name"]]
    assert o["accounts"][0]["book_balance"] == 0 and o["accounts"][0]["statement_balance"] is None

    assert r["pending"]["count"] == 2 and r["pending"]["total_amount"] == 309_000
    assert r["underpaid"]["items"] == [{
        "invoice_code": invoice["invoice_code"], "result": "thiếu tiền", "processing_status": "chờ xử lý",
        "expected_amount": 279_000, "actual_amount": 259_000, "difference_amount": -20_000,
        "discrepancy_reason": None, "source": "nhập sao kê", "transaction_date": vn_date(vn_today())}]
    # the period filters by transaction date; without one the list is every unhandled line
    assert r["pending"]["period_label"] is None and r["pending_last_month"] is None
    assert (r["pending_this_month"]["period_label"], r["pending_this_month"]["count"]) == ("tháng này", 2)
    assert o["auto_sync"] == {"enabled": False, "last_received": None}  # SePay does not push for this store

    g = r["guides"]  # fixed steps plus where this store stands
    # this store is under the threshold, so eTax Mobile means the annual notice, not the quarterly return
    assert all(g[t]["title"] == (ETAX_NOTICE_GUIDE if t == "etax_mobile" else APP_GUIDES[t])["title"] and g[t]["steps"]
               for t in APP_GUIDES)
    assert g["etax_mobile"]["current_status"]["next_due"]["period"] == f"thông báo cả năm {year}"
    assert g["einvoice_sepay"]["current_status"]["connection_status"] in CODE_LABELS["setup_status"].values()
    assert g["statement_import"]["current_status"] == {"bank_account_count": 1}
    assert g["resolve_reconciliation"]["current_status"]["pending_count"] == 2
    assert g["bank_auto_sync"]["current_status"] == {"auto_sync": {"enabled": False, "last_received": None}}
    assert r["overpaid"] is None and r["unverified"]["count"] == 0
    assert "description" not in str(r["pending"])  # the payer's name and account stay out of the model's view

    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    async with AsyncSession(engine) as db:
        ctx = ToolContext(store_id=uuid.UUID(shop["store_id"]), user_id=uuid.UUID(shop["admin_id"]),
                          today=vn_today(), db=db)
        by_code = await DATA_TOOL_RUNNERS["get_reconciliation_issues"](
            ctx, ReconciliationIssuesParams(invoice_code=invoice["invoice_code"].lower()))
        assert by_code["count"] == 1 and by_code["items"][0]["result"] == "thiếu tiền"
    await engine.dispose()

    other = await _m10_m11_tools(await new_shop(client))  # another store sees none of it
    assert other["tax"]["revenue_cumulative"] == 0 and other["declarations"]["count"] == 0
    assert other["overview"]["pending_count"] == 0 and other["pending"] is None and other["underpaid"] is None


def test_tax_warning_codes_become_the_engine_wording():
    """The model never has to guess a code: REVENUE_BACK_UNDER_EXEMPT carries the engine's own conclusion
    (returns pulled the year back under 1 billion, tax paid earlier is refunded through form 01/TKN-CNKD)."""
    text = _warning_text({"code": "REVENUE_BACK_UNDER_EXEMPT", "quarter": 4})
    assert text.startswith("Quý 4: Do trả hàng") and "01/TKN-CNKD" in text and "REVENUE_BACK" not in text
    assert _warning_text({"code": "PROFILE_MISSING", "quarter": None}) == "Chưa có hồ sơ thuế của năm"
    assert _warning_text({"code": "SOME_NEW_CODE", "quarter": None}) == "SOME_NEW_CODE"  # no label yet: keep the code


@pytest.mark.asyncio
async def test_lines_sepay_pushes_show_their_source_and_auto_sync_is_on(client):
    """A transfer SePay pushes is labelled as such, and the overview says money arrives on its own."""
    shop = await new_shop(client)
    hook = await enable_webhook(client, shop["admin"])
    res = await deliver(client, hook, sepay_body(shop["bank"], 50_000, "chuyen tien khong ma"))
    assert res.status_code == 200, res.text

    r = await _m10_m11_tools(shop)
    sync = r["overview"]["auto_sync"]
    assert sync["enabled"] is True and sync["last_received"]  # "HH:MM dd/mm/yyyy", Vietnam time
    assert [(i["result"], i["source"]) for i in r["pending"]["items"]] == [("không khớp", "SePay tự báo khi tiền về")]
    assert r["guides"]["bank_auto_sync"]["current_status"]["auto_sync"] == sync


@pytest.mark.asyncio
async def test_etax_guide_names_the_form_period_and_deadline_the_store_files_next(client):
    """Over the threshold: the quarterly return of the quarter still open for filing, also after New Year, when this
    year's revenue is back to zero and would wrongly suggest the annual notice."""
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=1_200_000_000)
    await sell(client, shop["staff"], [item(product)], [pay("CASH", shop["cash"], 1_200_000_000)])
    today = vn_today()
    year, quarter = today.year, quarter_of(today)
    end, due = quarter_last_day(year, quarter), due_date(year, "QUARTER", quarter)

    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    async with AsyncSession(engine) as db:
        async def guide(day: date) -> dict:
            ctx = ToolContext(store_id=uuid.UUID(shop["store_id"]), user_id=uuid.UUID(shop["admin_id"]), today=day, db=db)
            return await DATA_TOOL_RUNNERS["get_app_guide"](ctx, AppGuideParams(topic="etax_mobile"))
        running, filing, last_day = await guide(today), await guide(end + timedelta(days=10)), await guide(due)
    await engine.dispose()

    assert _keys(running) <= pii.ALLOWED_KEYS
    assert not set(re.findall(r"\w+", json.dumps(running, ensure_ascii=False))) & INTERNAL_CODES
    for g in (running, filing, last_day):
        assert g["title"] == APP_GUIDES["etax_mobile"]["title"]
        assert g["current_status"]["revenue_group"] == "đã vượt ngưỡng miễn thuế"
        assert g["current_status"]["next_due"]["period"] == f"quý {quarter}/{year}"
        assert g["current_status"]["next_due"]["due_date"] == vn_date(due)
        # the first quarter over the threshold is taxed on the whole year's revenue: the owner is told to ask
        assert bool(g["current_status"]["warnings"]) == (quarter > 1)
    assert running["current_status"]["next_due"]["status"] == f"chưa hết kỳ, khai được từ {vn_date(end + timedelta(days=1))}"
    assert filing["current_status"]["next_due"]["status"] == "đã hết kỳ, khai được ngay"
    assert last_day["current_status"]["next_due"]["days_to_due"] == 0
