"""Fixes of the independent review of M11 (commit c8ca0ef): bounded BK-HTK, opening inventory response, xlsx slot
release, the `_flush_unique_draft` path, and the flag-off (PROFIT_BASED switched off) branches of spec 16 point 51."""
import asyncio
import io
import time
from datetime import date, datetime, timezone
from decimal import Decimal

import pytest
from openpyxl import load_workbook

import app.modules.tax.service.declarations as declarations_service
from app.core.config import settings
from app.core.ids import new_uuid7
from app.modules.tax.api import books_controller
from app.modules.tax.books.bk_forms import build_bk_htk
from app.modules.tax.books.types import BookContext
from app.modules.tax.collector.books_cash import MAX_OPENING_DAYS
from app.modules.tax.collector.books_types import (
    OpeningInventoryBook, OpeningInventoryRow, OpeningItemType, OpeningTotals, StoreHeader,
)
from tests.helpers import db_execute, ready_staff
from tests.tax.books_helpers import get_book, rows_of
from tests.tax.declaration_api_helpers import (
    DEC_15, DECL, JAN_10, UNIT, body, create, draft_and_finalize, finalize, freeze_clock, preview, put_profile,
    quarter, seed_case_b, sell_units,
)
from tests.tax.declaration_helpers import PERCENT, PROFIT, insert_declaration
from tests.tax.source_helpers import make_product, shop_with_cash

PROFILE = "/api/v1/tax/profiles/{}"
OPENING = "/api/v1/tax/opening-inventory/{}"
OVER_3B = 3_500_000_000
FIRST_DAY = date(2025, 1, 1)


def _flag(monkeypatch, value: bool) -> None:
    monkeypatch.setattr(settings, "TAX_PROFIT_METHOD_ENABLED", value)


# ================================================================================ S1: BK-HTK is bounded
async def _bulk_items(store_id, days: int, per_day: int) -> None:
    """`per_day` INVENTORY rows on each of `days` consecutive days from FIRST_DAY; quantity 1, unit value 1..per_day."""
    await db_execute(
        "INSERT INTO tax_opening_inventory_items (id, store_id, as_of_date, item_name, unit, quantity, unit_value, "
        "type) SELECT gen_random_uuid(), :s, CAST(:first AS date) + d, 'Hang ' || lpad(n::text, 5, '0'), 'cai', 1, n, "
        "'INVENTORY' FROM generate_series(0, :last) d, generate_series(1, :per) n",
        s=store_id, first=FIRST_DAY, last=days - 1, per=per_day)


async def test_bk_htk_many_days_many_rows_is_cut_by_limit_and_totals_stay_exact(client):
    shop = await shop_with_cash(client)
    await _bulk_items(shop["store_id"], 400, 100)                       # 40,000 rows over 400 days

    started = time.perf_counter()
    res = await get_book(client, shop["admin"], "BK_HTK")               # no from/to: the Android contract is unchanged
    elapsed = time.perf_counter() - started

    assert res.status_code == 200, res.text
    assert elapsed < 5, f"BK_HTK took {elapsed:.1f}s"
    assert res.json()["truncated"] is True
    assert len(rows_of(res, "DATA")) == 1000                            # the default limit
    oldest_read = FIRST_DAY.toordinal() + 400 - MAX_OPENING_DAYS        # only the 366 most recent days are read
    first_section = rows_of(res, "SECTION")[0]["description"]
    assert date.fromordinal(oldest_read).isoformat() in first_section
    subtotals = rows_of(res, "SUBTOTAL")
    assert subtotals[0]["value"] == 5050 and subtotals[0]["quantity"] == "100.000"   # whole day, not only listed rows
    assert rows_of(res, "TOTAL")[0]["value"] == 5050


async def test_bk_htk_reads_at_most_366_days_and_says_truncated(client):
    shop = await shop_with_cash(client)
    await _bulk_items(shop["store_id"], 400, 1)

    res = await get_book(client, shop["admin"], "BK_HTK", limit=5000)

    assert res.status_code == 200
    assert len(rows_of(res, "DATA")) == MAX_OPENING_DAYS and res.json()["truncated"] is True
    assert date.fromordinal(FIRST_DAY.toordinal() + 400 - MAX_OPENING_DAYS).isoformat() in \
        rows_of(res, "SECTION")[0]["description"]


async def test_bk_htk_within_limits_is_not_truncated(client):
    shop = await shop_with_cash(client)
    await _bulk_items(shop["store_id"], 3, 5)

    res = await get_book(client, shop["admin"], "BK_HTK", limit=15)

    assert res.json()["truncated"] is False and len(rows_of(res, "DATA")) == 15
    assert [r["value"] for r in rows_of(res, "TOTAL")] == [15, 15, 15]


async def test_bk_htk_xlsx_is_cut_at_max_xlsx_rows(client, monkeypatch):
    shop = await shop_with_cash(client)
    await _bulk_items(shop["store_id"], 1, 60)
    monkeypatch.setattr(books_controller, "MAX_XLSX_ROWS", 20)

    res = await get_book(client, shop["admin"], "BK_HTK", "2025-01-01", "2025-01-01", format="xlsx")

    assert res.status_code == 200, res.text[:200]
    cells = [c for row in load_workbook(io.BytesIO(res.content)).worksheets[0].iter_rows(values_only=True)
             for c in row if c is not None]
    assert sum(1 for c in cells if isinstance(c, str) and c.startswith("Hang ")) == 20
    assert any(isinstance(c, str) and "DỮ LIỆU BỊ CẮT" in c for c in cells)
    assert 1830 in cells                                                 # the total (sum of 1..60) covers all rows


def test_bk_htk_builder_is_linear_in_rows():
    """20,000 rows over 400 days must not go quadratic (the old builder re-filtered every row per date and type)."""
    days = [date.fromordinal(FIRST_DAY.toordinal() + i) for i in range(400)]
    rows = tuple(OpeningInventoryRow(day, f"Hang {n:03d}", "cai", Decimal(1), Decimal(n), OpeningItemType.INVENTORY)
                 for day in days for n in range(50))
    totals = {(day, OpeningItemType.INVENTORY): OpeningTotals(Decimal(50), sum(range(50))) for day in days}
    ctx = BookContext(StoreHeader("Shop", None, None), None, None, 50000)

    started = time.perf_counter()
    book = build_bk_htk(ctx, OpeningInventoryBook(rows, totals, False))
    elapsed = time.perf_counter() - started

    assert elapsed < 1.5 and len([r for r in book.rows if r["row_type"] == "DATA"]) == 20000


# ================================================================================ S2: PUT answers with what was written
async def test_put_response_comes_from_the_request_not_from_stored_rows(client):
    shop = await shop_with_cash(client)
    secret = {"id": str(new_uuid7()), "item_name": "Hàng cũ", "unit": "kg", "quantity": "1.000",
              "unit_value": 777_777, "type": "INVENTORY"}
    assert (await client.put(OPENING.format("2026-01-01"), headers=shop["admin"], json={"items": [secret]})
            ).status_code == 200
    staff = await ready_staff(client, shop["admin"], permissions={"grant": ["tax.manage"], "revoke": []})
    mine = {"id": str(new_uuid7()), "item_name": "Hàng mới", "unit": "cái", "quantity": "2.000", "unit_value": 5_000,
            "type": "MACHINE"}

    res = await client.put(OPENING.format("2026-01-01"), headers=staff["headers"], json={"items": [mine]})
    again = await client.put(OPENING.format("2026-01-01"), headers=staff["headers"], json={"items": [mine]})

    assert res.status_code == again.status_code == 200, res.text
    assert "777777" not in res.text and "Hàng cũ" not in res.text           # tax.manage only: no stored cost data
    assert res.json() == again.json()                                         # the unchanged replay answers the same
    assert [(i["item_name"], i["unit_value"], i["amount"], i["type"]) for i in res.json()["items"]] == [
        ("Hàng mới", 5_000, 10_000, "MACHINE")]
    assert (res.json()["total_inventory"], res.json()["total_machine"], res.json()["total_amount"]) == (0, 10_000, 10_000)
    got = await client.get(OPENING.format("2026-01-01"), headers=shop["admin"])      # and it is what was stored
    assert got.json()["items"] == res.json()["items"]


# ================================================================================ S4: xlsx slot is released
async def test_xlsx_slot_is_released_when_the_request_is_cancelled(client, monkeypatch):
    """A cancelled handler (what the server does when the client disconnects) must give back both slots.
    The real socket disconnect cannot be driven through the in-process ASGI transport, so the handler task is
    cancelled while the worker-thread step is pending; `finally` of `_xlsx_slot` is what is under test."""
    shop = await shop_with_cash(client)
    real_build = books_controller._build_xlsx
    started, never = asyncio.Event(), asyncio.Event()

    async def hang(spec):
        started.set()
        await never.wait()

    monkeypatch.setattr(books_controller, "_build_xlsx", hang)
    task = asyncio.create_task(get_book(client, shop["admin"], "S1A", "2026-01-01", "2026-01-31", format="xlsx"))
    await asyncio.wait_for(started.wait(), 20)
    assert books_controller._running_xlsx == 1 and len(books_controller._running_by_store) == 1

    task.cancel()
    with pytest.raises(asyncio.CancelledError):
        await task

    assert books_controller._running_xlsx == 0 and books_controller._running_by_store == {}
    monkeypatch.setattr(books_controller, "_build_xlsx", real_build)
    assert (await get_book(client, shop["admin"], "S1A", "2026-01-01", "2026-01-31", format="xlsx")).status_code == 200


async def test_xlsx_slot_is_released_when_the_export_fails(client, monkeypatch):
    shop = await shop_with_cash(client)

    async def boom(spec):
        raise RuntimeError("render failed")

    monkeypatch.setattr(books_controller, "_build_xlsx", boom)
    with pytest.raises(RuntimeError):
        await get_book(client, shop["admin"], "S1A", "2026-01-01", "2026-01-31", format="xlsx")

    assert books_controller._running_xlsx == 0 and books_controller._running_by_store == {}


# ================================================================================ flag-off helpers
async def _finalized_profit_declaration(client, monkeypatch, shop) -> dict:
    """A FINALIZED PROFIT_BASED quarter made while the flag was on; the flag is switched off afterwards."""
    freeze_clock(monkeypatch, DEC_15)
    _flag(monkeypatch, True)
    await put_profile(client, shop, PROFIT)
    done = await draft_and_finalize(client, shop, quarter(1))
    assert done["pit_method"] == "PROFIT_BASED" and done["status"] == "FINALIZED"
    _flag(monkeypatch, False)
    return done


# ================================================================================ Q2 (a)-(c): stored PROFIT_BASED, flag off
async def test_amend_of_profit_based_declaration_is_unsupported_when_flag_off(client, monkeypatch):
    shop = await shop_with_cash(client)
    done = await _finalized_profit_declaration(client, monkeypatch, shop)
    audits_before = (await db_execute("SELECT count(*) FROM audit_logs WHERE store_id = :s", s=shop["store_id"]))[0][0]

    res = await client.post(f"{DECL}/{done['id']}/amend", headers=shop["admin"])

    assert res.status_code == 422 and res.json()["code"] == "TAX_PROFIT_METHOD_UNSUPPORTED", res.text
    assert (await db_execute("SELECT count(*) FROM tax_declarations WHERE store_id = :s", s=shop["store_id"]))[0][0] == 1
    assert (await db_execute("SELECT count(*) FROM audit_logs WHERE store_id = :s", s=shop["store_id"]))[0][0] \
        == audits_before


async def test_submitted_of_finalized_profit_based_declaration_still_works_when_flag_off(client, monkeypatch):
    shop = await shop_with_cash(client)
    done = await _finalized_profit_declaration(client, monkeypatch, shop)

    res = await client.post(f"{DECL}/{done['id']}/submitted", headers=shop["admin"],
                            json={"submitted_at": DEC_15.isoformat(), "submission_ref": "TK-001"})

    assert res.status_code == 200, res.text
    assert res.json()["status"] == "SUBMITTED" and res.json()["submission_ref"] == "TK-001"
    assert res.json()["pit_method"] == "PROFIT_BASED"


async def test_detail_and_export_of_finalized_profit_based_declaration_do_not_fail_when_flag_off(client, monkeypatch):
    shop = await shop_with_cash(client)
    done = await _finalized_profit_declaration(client, monkeypatch, shop)

    detail = await client.get(f"{DECL}/{done['id']}", headers=shop["admin"])
    export = await client.get(f"{DECL}/{done['id']}/export", headers=shop["admin"])
    listing = await client.get(DECL, headers=shop["admin"])

    assert detail.status_code == 200, detail.text
    assert detail.json()["source_changed"] is None and detail.json()["pit_method"] == "PROFIT_BASED"
    assert export.status_code == 200 and export.content[:2] == b"PK"
    assert listing.status_code == 200 and [i["id"] for i in listing.json()["items"]] == [done["id"]]


# ================================================================================ Q2 (d): FORCED_OVER_3B
async def test_finalize_and_amend_are_out_of_scope_when_prior_year_over_3b(client, monkeypatch):
    freeze_clock(monkeypatch, JAN_10)
    shop = await shop_with_cash(client)
    saved = await client.put(PROFILE.format(2026), headers=shop["admin"], json={**PERCENT, "prior_year_revenue": OVER_3B})
    assert saved.status_code == 200, saved.text
    draft = await insert_declaration(shop, status="DRAFT", period_no=1)
    closed = await insert_declaration(shop, status="FINALIZED", period_no=2)

    done = await finalize(client, shop["admin"], draft, "a" * 64)
    amended = await client.post(f"{DECL}/{closed}/amend", headers=shop["admin"])

    for res in (done, amended):
        assert res.status_code == 422, res.text
        assert res.json()["code"] == "TAX_OUT_OF_SCOPE" and res.json()["details"]["reason"] == "FORCED_OVER_3B"
    assert (await db_execute("SELECT count(*) FROM tax_declarations WHERE store_id = :s", s=shop["store_id"]))[0][0] == 2


# ================================================================================ Q2 (e): year Y+1 locked by the choice of year Y
async def test_next_year_is_locked_by_the_profit_choice_of_this_year(client, monkeypatch):
    shop = await shop_with_cash(client)
    _flag(monkeypatch, True)
    assert (await client.put(PROFILE.format(2026), headers=shop["admin"],
                             json={**PROFIT, "prior_year_revenue": 0})).status_code == 200

    locked = await client.put(PROFILE.format(2027), headers=shop["admin"], json={**PERCENT, "prior_year_revenue": 0})
    assert locked.status_code == 422 and locked.json()["code"] == "TAX_METHOD_LOCKED"
    assert locked.json()["details"]["reason"] == "LOCKED" and locked.json()["details"]["locked_until_year"] == 2027

    _flag(monkeypatch, False)                                           # current behavior with the flag off
    year_two = await client.get(PROFILE.format(2027), headers=shop["admin"])
    blocked = await preview(client, shop["admin"], quarter(1, 2027))
    assert year_two.status_code == 200 and year_two.json()["exists"] is False
    assert (year_two.json()["scope_status"], year_two.json()["scope_reason"]) == ("OUT_OF_SCOPE", "LOCKED")
    assert year_two.json()["available_types"] == []
    assert blocked.status_code == 422 and blocked.json()["code"] == "TAX_PROFIT_METHOD_UNSUPPORTED"


# ================================================================================ Q2 (f) / S3: `_flush_unique_draft`
async def _hide_drafts(monkeypatch) -> None:
    """Make `_lock_period` miss every DRAFT, so the write goes on to the flush where the unique index is the guard."""
    real = declarations_service._lock_period

    async def without_drafts(db, store_id, spec):
        return [v for v in await real(db, store_id, spec) if v.status != "DRAFT"]

    monkeypatch.setattr(declarations_service, "_lock_period", without_drafts)


async def test_save_draft_unique_index_is_reported_as_draft_exists_per_store(client, monkeypatch):
    freeze_clock(monkeypatch, DEC_15)
    mine, other = await shop_with_cash(client), await shop_with_cash(client)
    for shop in (mine, other):
        await put_profile(client, shop)
    my_draft = await insert_declaration(mine, status="DRAFT", period_no=1)
    their_draft = await insert_declaration(other, status="DRAFT", period_no=1)
    await _hide_drafts(monkeypatch)

    res = await create(client, mine["admin"], quarter(1))
    again = await create(client, other["admin"], quarter(1))

    assert res.status_code == again.status_code == 409, res.text
    assert res.json()["code"] == "TAX_DRAFT_EXISTS" and res.json()["details"] == {"declaration_id": my_draft}
    assert again.json()["details"] == {"declaration_id": their_draft}      # never the other store's draft
    for shop, draft in ((mine, my_draft), (other, their_draft)):
        rows = await db_execute("SELECT id FROM tax_declarations WHERE store_id = :s", s=shop["store_id"])
        assert [str(r[0]) for r in rows] == [draft]                         # the failed insert left nothing behind


async def test_amend_unique_index_is_reported_as_draft_exists(client, monkeypatch):
    freeze_clock(monkeypatch, DEC_15)
    shop, other = await shop_with_cash(client), await shop_with_cash(client)
    await put_profile(client, shop)
    closed = await insert_declaration(shop, status="FINALIZED", period_no=1)
    draft = await insert_declaration(shop, status="DRAFT", period_no=1, amendment_no=1, supersedes_id=closed)
    await insert_declaration(other, status="DRAFT", period_no=1)
    await _hide_drafts(monkeypatch)

    res = await client.post(f"{DECL}/{closed}/amend", headers=shop["admin"])

    assert res.status_code == 409 and res.json()["code"] == "TAX_DRAFT_EXISTS", res.text
    assert res.json()["details"] == {"declaration_id": draft}


# ================================================================================ Q1: end to end with the flag off
async def test_revenue_percent_flow_works_end_to_end_with_flag_off(client, monkeypatch):
    freeze_clock(monkeypatch, DEC_15)
    assert settings.TAX_PROFIT_METHOD_ENABLED is False
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    await seed_case_b(client, shop)

    first = await draft_and_finalize(client, shop, quarter(1))               # create -> finalize
    amended = await client.post(f"{DECL}/{first['id']}/amend", headers=shop["admin"])      # amend
    second = await draft_and_finalize(client, shop, quarter(2))
    submitted = await client.post(f"{DECL}/{second['id']}/submitted", headers=shop["admin"],
                                  json={"submitted_at": DEC_15.isoformat(), "submission_ref": "TK-Q2"})

    assert (first["status"], first["pit_method"], first["revenue_total"]) == ("FINALIZED", "REVENUE_PERCENT", 400_000_000)
    assert amended.status_code == 201 and amended.json()["amendment_no"] == 1 and amended.json()["status"] == "DRAFT"
    assert submitted.status_code == 200 and submitted.json()["status"] == "SUBMITTED"
    assert submitted.json()["total_payable"] == submitted.json()["vat_payable"] + submitted.json()["pit_payable"]


async def test_annual_notice_preview_works_with_flag_off(client, monkeypatch):
    freeze_clock(monkeypatch, JAN_10)
    assert settings.TAX_PROFIT_METHOD_ENABLED is False
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    product = await make_product(client, shop["admin"], price=UNIT, stock="5")
    await sell_units(client, shop, product, 2, 1)                            # 100M: below the 1B exempt line

    res = await preview(client, shop["admin"], body("ANNUAL_NOTICE", 0))

    assert res.status_code == 200, res.text
    assert res.json()["form_code"] == "01/TKN-CNKD" and res.json()["pit_method"] == "REVENUE_PERCENT"
    assert res.json()["revenue_total"] == UNIT


# ================================================================================ current behavior, owner decisions pending
# These record what the code does today for four open business points; they are not a statement of the intended rule.
async def test_pending_scope_reason_stored_profit_based_for_a_row_without_chosen_lock(client, monkeypatch):
    """A stored PROFIT_BASED row that no CHOSEN lock covers reports STORED_PROFIT_BASED (a locked one reports LOCKED)."""
    shop = await shop_with_cash(client)
    _flag(monkeypatch, True)
    assert (await client.put(PROFILE.format(2026), headers=shop["admin"], json={**PROFIT, "prior_year_revenue": 0})
            ).status_code == 200
    await db_execute("UPDATE tax_profiles SET method_source = 'FORCED_OVER_3B' WHERE store_id = :s", s=shop["store_id"])
    _flag(monkeypatch, False)

    res = await client.get(PROFILE.format(2026), headers=shop["admin"])

    assert (res.json()["scope_status"], res.json()["scope_reason"]) == ("OUT_OF_SCOPE", "STORED_PROFIT_BASED")


async def test_pending_next_year_stays_out_of_scope_even_after_saving_percent(client, monkeypatch):
    shop = await shop_with_cash(client)
    _flag(monkeypatch, True)
    await client.put(PROFILE.format(2026), headers=shop["admin"], json={**PROFIT, "prior_year_revenue": 0})
    _flag(monkeypatch, False)

    saved = await client.put(PROFILE.format(2027), headers=shop["admin"], json={**PERCENT, "prior_year_revenue": 0})
    after = await client.get(PROFILE.format(2027), headers=shop["admin"])
    blocked = await preview(client, shop["admin"], quarter(1, 2027))

    assert saved.status_code == 200 and saved.json()["pit_method"] == "REVENUE_PERCENT"      # the save is accepted
    assert (after.json()["scope_status"], after.json()["scope_reason"]) == ("OUT_OF_SCOPE", "LOCKED")
    assert blocked.status_code == 422 and blocked.json()["code"] == "TAX_PROFIT_METHOD_UNSUPPORTED"


@pytest.mark.parametrize("period_type", ["ANNUAL_NOTICE", "ANNUAL_SETTLEMENT"])
async def test_pending_closed_annual_declaration_also_locks_the_opening_inventory(client, period_type):
    shop = await shop_with_cash(client)
    old = {"id": str(new_uuid7()), "item_name": "Cũ", "unit": "kg", "quantity": "1.000", "unit_value": 1_000,
           "type": "INVENTORY"}
    url = OPENING.format("2026-01-01")
    assert (await client.put(url, headers=shop["admin"], json={"items": [old]})).status_code == 200
    await insert_declaration(shop, status="FINALIZED", period_type=period_type, period_no=0)

    res = await client.put(url, headers=shop["admin"], json={"items": []})

    assert res.status_code == 409 and res.json()["code"] == "TAX_PERIOD_FINALIZED"


async def test_pending_is_overdue_counts_superseded_and_amended_versions(client, monkeypatch):
    shop = await shop_with_cash(client)
    first = await insert_declaration(shop, status="FINALIZED", period_no=1)
    amendment = await insert_declaration(shop, status="DRAFT", period_no=1, amendment_no=1, supersedes_id=first)
    freeze_clock(monkeypatch, datetime(2026, 6, 1, 5, tzinfo=timezone.utc))                  # after the 2026-04-30 due date

    res = await client.get(DECL, headers=shop["admin"])

    flags = {i["id"]: (i["is_latest"], i["is_overdue"]) for i in res.json()["items"]}
    assert flags == {first: (False, True), amendment: (True, True)}        # the replaced version is still "overdue"
