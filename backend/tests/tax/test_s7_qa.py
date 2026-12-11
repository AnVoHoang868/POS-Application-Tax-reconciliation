"""QA độc lập lát S7 của M11 (sổ sách, bảng kê, Excel đối chiếu, cảnh báo Q-I), hộp đen.

Kỳ vọng tự tính tay từ frontend/doc/specs/m11-spec.md (3.3, 3.6, 3.8, 5.3, 7, 16 điểm 11, 14, 15, 33-35) và ADR 7.3
TRƯỚC khi đọc mã nguồn S7. Dữ liệu dựng bằng API thật (bán, trả, nhập kho, chi, chuyển tiền); chỉ dời mốc thời gian của
bản ghi đã tạo (completed_at, return_time, expense_time, stock_movements.occurred_at, account_transactions.occurred_at)
bằng UPDATE để thử biên ngày VN.

Nhóm: A doanh thu các sổ khớp engine | B biên ngày VN/UTC, hàng trả, loại trừ | C S2c | D S2d | E S2e | F BK-STK, BK-HTK
| G quyền, cách ly, gói | H tham số yêu cầu | I xlsx (khớp JSON, injection, ký tự điều khiển, tên file)
| J export tờ khai | K cảnh báo Q-I | L S2a/S2b so với tờ khai.
Test KHÔNG sửa mã nghiệp vụ; test đỏ là bằng chứng lỗi (xem báo cáo QA).
"""
import io
import uuid
from datetime import date, datetime, timedelta, timezone
from decimal import Decimal

import pytest
from openpyxl import load_workbook

import app.modules.tax.api.controller as tax_controller
from app.core.config import settings
from app.core.ids import new_uuid7
from app.services.ledger import utcnow, vn_date
from tests.helpers import db_execute, ready_staff, register_store
from tests.m3_helpers import create_account, create_receipt, create_supplier, line, receipt_payload
from tests.pos.pos_helpers import API, item, make_combo, pay, sell
from tests.tax.books_helpers import get_book, rows_of, total_of
from tests.tax.declaration_api_helpers import (
    DECL, JAN_10, PERCENT, PROFIT, body, clock, create, finalize, freeze_clock, preview, put_profile, quarter,
    seed_case_b,
)
from tests.tax.source_helpers import (
    VN, make_category, make_product, return_at, sell_at, shop_with_cash, spend, vn,
)

__all__ = ["clock"]
M = 1_000_000
S2C_PIT = ("4. Thuế TNCN tính theo tỷ lệ (4) = (3) x thuế suất "
           "(tham khảo, chưa xét ngưỡng miễn thuế 1 tỷ, khoản trừ và giảm thuế)")
XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
PERIOD_CODES = ("S1A", "S2A", "S2B", "S2C", "S2D", "S2E")
ALL_CODES = (*PERIOD_CODES, "BK_STK", "BK_HTK")
DANGEROUS = ("=", "+", "-", "@", "\t", "\r")


# ------------------------------------------------------------------------------------------------ helpers
@pytest.fixture(autouse=True)
def today(monkeypatch):
    monkeypatch.setattr(tax_controller, "_today", lambda: date(2026, 12, 15))


def _utc(y, mo, d, h=0, mi=0, s=0, us=0) -> datetime:
    return datetime(y, mo, d, h, mi, s, us, tzinfo=timezone.utc)


def _vn(mo, d, h=12, mi=0, s=0, us=0, y=2026) -> datetime:
    return datetime(y, mo, d, h, mi, s, us, tzinfo=VN)


def _figures(res) -> dict:
    """Description -> amount of every SUBTOTAL and TOTAL row (the last one wins on a repeated label)."""
    return {r["description"]: r.get("amount") for r in res.json()["rows"] if r["row_type"] in ("SUBTOTAL", "TOTAL")}


def _around_now() -> tuple[str, str]:
    today_vn = vn_date(utcnow())
    return (today_vn - timedelta(days=1)).isoformat(), (today_vn + timedelta(days=1)).isoformat()


async def _any_book(client, headers, code: str, fmt: str | None = None):
    extra = {"format": fmt} if fmt else {}
    if code in PERIOD_CODES:
        return await get_book(client, headers, code, "2026-01-01", "2026-03-31", **extra)
    return await get_book(client, headers, code, **extra)


async def _retime(table: str, where_col: str, key: str, times: list[datetime], order: str) -> list[str]:
    """Move the n rows of `key` (in `order`) to `times`; returns the row ids so a test can assert what it moved."""
    ids = [str(r[0]) for r in await db_execute(
        f"SELECT id FROM {table} WHERE {where_col} = :k ORDER BY {order}", k=key)]
    assert len(ids) == len(times), f"{table}: expected {len(times)} rows, found {len(ids)}"
    for row_id, moment in zip(ids, times):
        await db_execute(f"UPDATE {table} SET occurred_at = :t WHERE id = :i", t=moment, i=row_id)
    return ids


def _sheet_rows(content: bytes) -> list[tuple]:
    return list(load_workbook(io.BytesIO(content)).worksheets[0].iter_rows(values_only=True))


def _escaped(value):
    """Owner decision: a formula-looking text keeps its exact value (stored as a string with quotePrefix), so the
    cell value equals the JSON value; the guard is checked in i2 through `cell.data_type` and `cell.quotePrefix`."""
    return value


async def _grant(client, owner_headers: dict, *flags: str, role: str = "STAFF") -> dict:
    staff = await ready_staff(client, owner_headers, role=role, permissions={"grant": list(flags)})
    return staff["headers"]


# ================================================================================ A. revenue ties to the engine
async def test_s7qa_a1_case_b_every_revenue_book_total_equals_engine_and_summary(client):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    await seed_case_b(client, shop)                                    # Q1 400, Q2 500, Q3 600, Q4 500 million
    summary = (await client.get("/api/v1/tax/summary", params={"year": 2026}, headers=shop["admin"])).json()
    cum = [q["revenue_cum"] for q in summary["quarters"]]
    assert cum == [400 * M, 900 * M, 1_500 * M, 2_000 * M]             # spec 3.8 case B, hand numbers

    quarters = {1: ("2026-01-01", "2026-03-31", 400 * M), 2: ("2026-04-01", "2026-06-30", 500 * M),
                3: ("2026-07-01", "2026-09-30", 600 * M), 4: ("2026-10-01", "2026-12-31", 500 * M)}
    for no, (start, end, expected) in quarters.items():
        s1a = await get_book(client, shop["admin"], "S1A", start, end)
        s2a = await get_book(client, shop["admin"], "S2A", start, end)
        s2b = await get_book(client, shop["admin"], "S2B", start, end)
        s2c = await get_book(client, shop["admin"], "S2C", start, end)
        declared = (await preview(client, shop["admin"], quarter(no))).json()["revenue_total"]
        got = (total_of(s1a), _figures(s2a)["Tổng cộng (1)"], _figures(s2b)["Tổng cộng (1)"],
               _figures(s2c)["Tổng doanh thu (1)"], declared)
        assert got == (expected,) * 5, (no, got)
    year = await get_book(client, shop["admin"], "S1A", "2026-01-01", "2026-12-31")
    assert total_of(year) == cum[3] == 2_000 * M


async def test_s7qa_a2_two_industries_in_one_invoice_split_in_s2a_and_sum_in_s1a(client):
    shop = await shop_with_cash(client)
    goods = await make_product(client, shop["admin"], price=100_000, stock="5")
    service = await make_product(client, shop["admin"], price=200_000, stock="5",
                                 tax_category_code="SERVICES_CONSTRUCTION")
    invoice = await sell(client, shop["staff"], [item(goods), item(service)], [pay("CASH", shop["cash"], 300_000)])
    await db_execute("UPDATE invoices SET completed_at = :t WHERE id = :i", t=vn(5, 5), i=invoice["id"])

    s1a = await get_book(client, shop["admin"], "S1A", "2026-05-05", "2026-05-05")
    s2a = await get_book(client, shop["admin"], "S2A", "2026-05-05", "2026-05-05")
    sections = [r for r in s2a.json()["rows"] if r["row_type"] == "SECTION"]
    amounts = sorted(r["amount"] for r in rows_of(s2a, "DATA"))

    assert [r["amount"] for r in rows_of(s1a, "DATA")] == [300_000] and total_of(s1a) == 300_000
    assert len(sections) == 2 and amounts == [100_000, 200_000]
    assert sum(r["amount"] for r in s2a.json()["rows"] if r["row_type"] == "SUBTOTAL"
               and r["description"].startswith("Tổng cộng (")) == 300_000


async def test_s7qa_a3_pending_cancelled_and_combo_parent_do_not_enter_books(client):
    shop = await shop_with_cash(client)
    a = await make_product(client, shop["admin"], price=100_000, stock="20")
    b = await make_product(client, shop["admin"], price=150_000, stock="20")
    combo = await make_combo(client, shop["admin"], 240_000, [(a, "1"), (b, "1")])
    await sell_at(client, shop, a, vn(5, 5))                                                     # 100.000
    await sell_at(client, shop, combo, vn(5, 5))                                                 # 240.000, not 240+250
    pending = await sell(client, shop["staff"], [item(a)], [pay("VIETQR", shop["bank"], 100_000)])
    cancelled = await sell(client, shop["staff"], [item(a, "2")], [pay("VIETQR", shop["bank"], 200_000)])
    res = await client.post(f"{API}/invoices/{cancelled['id']}/cancel-pending", headers=shop["staff"],
                            json={"reason": "Khách đổi ý"})
    assert res.status_code == 200 and res.json()["status"] == "CANCELLED"
    for invoice in (pending, cancelled):                       # force both inside the window: only status may exclude
        await db_execute("UPDATE invoices SET completed_at = :t WHERE id = :i", t=vn(5, 5), i=invoice["id"])

    for code in ("S1A", "S2A", "S2B", "S2C"):
        res = await get_book(client, shop["admin"], code, "2026-05-05", "2026-05-05")
        rev = total_of(res) if code == "S1A" else _figures(res)["Tổng cộng (1)" if code != "S2C" else "Tổng doanh thu (1)"]
        assert rev == 340_000, (code, rev)
    assert sorted(r["amount"] for r in rows_of(await get_book(client, shop["admin"], "S1A", "2026-05-05", "2026-05-05"),
                                               "DATA")) == [100_000, 240_000]


# ================================================================================ B. day edges, returns
async def test_s7qa_b1_vn_midnight_and_utc_edges_decide_the_day(client):
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=1_000, stock="40")
    plan = [(_vn(3, 31, 23, 59, 59, 999_999), 1),    # last microsecond of 31/3 VN
            (_vn(4, 1, 0, 0, 0), 2),                 # first instant of 1/4 VN
            (_utc(2026, 3, 31, 17, 0, 0), 3),        # = 1/4 00:00:00 VN
            (_utc(2026, 3, 31, 16, 59, 59, 999_999), 4),   # = 31/3 23:59:59.999999 VN
            (_vn(12, 31, 23, 59, 59, 999_999), 5), (_vn(1, 1, 0, 0, 0, y=2027), 6),
            (_utc(2026, 12, 31, 17, 0, 0), 7)]       # = 1/1/2027 00:00 VN
    for moment, units in plan:
        await sell_at(client, shop, product, moment, quantity=str(units))

    async def total(start, end):
        return total_of(await get_book(client, shop["admin"], "S1A", start, end))

    assert await total("2026-03-31", "2026-03-31") == (1 + 4) * 1_000
    assert await total("2026-04-01", "2026-04-01") == (2 + 3) * 1_000
    assert await total("2026-01-01", "2026-03-31") == 5_000
    assert await total("2026-12-31", "2026-12-31") == 5_000
    assert await total("2027-01-01", "2027-01-01") == (6 + 7) * 1_000
    assert await total("2026-01-01", "2026-12-31") == 15_000                       # 2027 sales excluded
    dates = [r["date"] for r in rows_of(await get_book(client, shop["admin"], "S1A", "2026-03-31", "2026-04-01"),
                                        "DATA")]
    assert dates == ["2026-03-31", "2026-03-31", "2026-04-01", "2026-04-01"]      # row date is the VN day, not UTC


async def test_s7qa_b2_return_reduces_the_return_day_even_across_quarters(client):
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=100_000, stock="20")
    sale = await sell_at(client, shop, product, vn(3, 15), quantity="3")                       # Q1 +300.000
    await return_at(client, shop, sale, _vn(5, 31, 23, 59, 59, 999_999), quantity="1")          # May
    await return_at(client, shop, sale, _vn(6, 1, 0, 0, 0), quantity="1")                       # first instant of June

    async def total(code, start, end):
        res = await get_book(client, shop["admin"], code, start, end)
        return total_of(res) if code == "S1A" else _figures(res)["Tổng cộng (1)"]

    assert await total("S1A", "2026-01-01", "2026-03-31") == 300_000                           # sale quarter unchanged
    assert await total("S1A", "2026-05-31", "2026-05-31") == -100_000
    assert await total("S1A", "2026-06-01", "2026-06-01") == -100_000
    assert await total("S2A", "2026-04-01", "2026-06-30") == -200_000
    summary = (await client.get("/api/v1/tax/summary", params={"year": 2026}, headers=shop["admin"])).json()
    assert [q["revenue_cum"] for q in summary["quarters"]][:2] == [300_000, 100_000]
    returns = [r for r in rows_of(await get_book(client, shop["admin"], "S1A", "2026-04-01", "2026-06-30"), "DATA")]
    assert [r["amount"] for r in returns] == [-100_000, -100_000] and all("trả" in r["description"] for r in returns)


async def test_s7qa_b3_other_store_data_never_leaks_into_any_book(client):
    one, two = await shop_with_cash(client), await shop_with_cash(client)
    p1 = await make_product(client, one["admin"], price=100_000, stock="5")
    p2 = await make_product(client, two["admin"], price=700_000, stock="5")
    await sell_at(client, one, p1, vn(5, 5))
    await sell_at(client, two, p2, vn(5, 5))
    await db_execute("UPDATE accounts SET account_holder = :h WHERE id = :a", h="CHU-TK-CUA-HANG-HAI", a=two["bank"]["id"])
    secrets = [x for x in (p2["name"], p2["sku"], "CHU-TK-CUA-HANG-HAI", two["bank"].get("account_number")) if x]

    for code in PERIOD_CODES:
        text = (await get_book(client, one["admin"], code, "2026-01-01", "2026-12-31")).text
        assert not any(s in text for s in secrets), code
    assert total_of(await get_book(client, one["admin"], "S1A", "2026-05-05", "2026-05-05")) == 100_000
    assert "CHU-TK-CUA-HANG-HAI" not in (await get_book(client, one["admin"], "BK_STK")).text
    xlsx = await get_book(client, one["admin"], "BK_STK", format="xlsx")
    assert b"CHU-TK-CUA-HANG-HAI" not in xlsx.content and "CHU-TK-CUA-HANG-HAI" not in str(_sheet_rows(xlsx.content))


# ================================================================================ C. S2c
@pytest.mark.usefixtures("profit_method_on")
async def test_s7qa_c1_s2c_hand_computed_with_returns_and_expense_edges(client, monkeypatch):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PROFIT)
    product = await make_product(client, shop["admin"], price=100 * M, stock="5", purchase_price=60 * M)
    sale = await sell_at(client, shop, product, vn(8, 8), quantity="2")                         # revenue 200M, COGS 120M
    await return_at(client, shop, sale, vn(8, 20), quantity="1")                                # net 100M, COGS 60M
    bank = await create_account(client, shop["admin"], account_type="BANK", opening_balance=100 * M)
    category = await make_category(client, shop)
    await spend(client, shop, category, 20 * M, account=bank, when=_vn(9, 30, 23, 59, 59, 999_999), group="D")
    await spend(client, shop, category, 10 * M, account=bank, when=_vn(10, 1, 0, 0, 0), group="D")   # Q4: outside Q3
    await spend(client, shop, category, 3 * M, account=bank, when=_vn(7, 1, 0, 0, 0), group="E")     # first instant of Q3
    await spend(client, shop, category, 5 * M, account=bank, when=_vn(6, 30, 23, 59, 59, 999_999), group="E")  # Q2

    q3 = _figures(await get_book(client, shop["admin"], "S2C", "2026-07-01", "2026-09-30"))
    assert q3["Tổng doanh thu (1)"] == 100 * M
    assert q3["a) Chi phí nguyên liệu, vật liệu, nhiên liệu, năng lượng, hàng hóa"] == 60 * M
    assert q3["d) Chi phí dịch vụ mua ngoài"] == 20 * M
    assert q3["e) Các khoản chi khác phục vụ trực tiếp hoạt động kinh doanh"] == 3 * M
    assert (q3["Tổng chi phí hợp lý (2)"], q3["3. Chênh lệch (3) = (1) - (2)"]) == (83 * M, 17 * M)
    assert q3[S2C_PIT] == 2_550_000                               # 17M x 15%

    year = _figures(await get_book(client, shop["admin"], "S2C", "2026-01-01", "2026-12-31"))
    freeze_clock(monkeypatch, JAN_10)
    st = (await preview(client, shop["admin"], body("ANNUAL_SETTLEMENT"))).json()["result"]["settlement"]
    assert (year["Tổng doanh thu (1)"], year["Tổng chi phí hợp lý (2)"]) == (st["l09"], st["l10"]) == (100 * M, 98 * M)


@pytest.mark.usefixtures("profit_method_on")
async def test_s7qa_c3_s2c_pit_line_equals_settlement_l13_above_1b(client, monkeypatch):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, {**PROFIT, "pit_reduction_enabled": True})
    product = await make_product(client, shop["admin"], price=1_000 * M, stock="5", purchase_price=400 * M)
    await sell_at(client, shop, product, vn(5, 5), quantity="2")                              # revenue 2B, COGS 800M
    bank = await create_account(client, shop["admin"], account_type="BANK", opening_balance=300 * M)
    await spend(client, shop, await make_category(client, shop), 200 * M, account=bank, when=vn(6, 1), group="D")
    freeze_clock(monkeypatch, JAN_10)

    book = _figures(await get_book(client, shop["admin"], "S2C", "2026-01-01", "2026-12-31"))
    st = (await preview(client, shop["admin"], body("ANNUAL_SETTLEMENT", pit_provisional_paid=0))).json()["result"]["settlement"]

    assert (st["l09"], st["l10"], st["l11"], st["l13"]) == (2_000 * M, 1_000 * M, 1_000 * M, 150 * M)   # hand
    assert book["3. Chênh lệch (3) = (1) - (2)"] == 1_000 * M
    assert book[S2C_PIT] == st["l13"]


@pytest.mark.usefixtures("profit_method_on")
async def test_s7qa_c4_s2c_pit_line_is_a_reference_figure_and_the_declaration_stays_zero_under_1b(client, monkeypatch):
    """Spec 3.6.3: year revenue <= 1B owes 0 PIT (l13 = 0); the book line is labelled as a reference, not as payable."""
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PROFIT)
    product = await make_product(client, shop["admin"], price=100 * M, stock="5", purchase_price=40 * M)
    await sell_at(client, shop, product, vn(5, 5), quantity="2")                              # revenue 200M, COGS 80M
    freeze_clock(monkeypatch, JAN_10)

    book = _figures(await get_book(client, shop["admin"], "S2C", "2026-01-01", "2026-12-31"))
    st = (await preview(client, shop["admin"], body("ANNUAL_SETTLEMENT"))).json()["result"]["settlement"]

    assert st["l13"] == 0 and book["3. Chênh lệch (3) = (1) - (2)"] == 120 * M
    # Owner decision: line 4 is a reference figure (difference x rate, no 1B rule); the declaration stays 0 up to 1B.
    assert book[S2C_PIT] == 18 * M == 120 * M * 15 // 100, book                              # hand: 120M x 15%
    assert "tham khảo" in S2C_PIT and not any("phải nộp" in key for key in book)


async def test_s7qa_c2_s2c_expense_above_revenue_gives_negative_difference_and_zero_tax(client):
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=100 * M, stock="5")
    await sell_at(client, shop, product, vn(5, 5))
    bank = await create_account(client, shop["admin"], account_type="BANK", opening_balance=500 * M)
    await spend(client, shop, await make_category(client, shop), 300 * M, account=bank, when=vn(6, 1), group="D")

    figures = _figures(await get_book(client, shop["admin"], "S2C", "2026-04-01", "2026-06-30"))

    assert figures["3. Chênh lệch (3) = (1) - (2)"] == -200 * M
    assert figures[S2C_PIT] == 0


# ================================================================================ D. S2d
async def _stock_scenario(client):
    """Hand figures (all integer unit costs, so the ledger is exact):
    03/15 import 10 @100k; 31/3 23:59:59.999999 sell 4; 01/4 00:00:00 import 14 @200k; 10/4 sell 10; 01/5 import 10 @300k;
    30/6 23:59:59.999999 sell 5; 01/7 00:00:00 sell 1."""
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=1 * M, stock=None)
    supplier = await create_supplier(client, shop["admin"])

    async def buy(qty, cost):
        await create_receipt(client, shop["admin"], receipt_payload(supplier["id"], [line(product["id"], qty, cost)]))

    await buy("10", 100_000)
    await sell_at(client, shop, product, vn(3, 31), quantity="4")
    await buy("14", 200_000)
    await sell_at(client, shop, product, vn(4, 10), quantity="10")
    await buy("10", 300_000)
    await sell_at(client, shop, product, vn(6, 30), quantity="5")
    await sell_at(client, shop, product, vn(7, 1), quantity="1")
    await _retime("stock_movements", "product_id", product["id"], [
        _vn(3, 15), _vn(3, 31, 23, 59, 59, 999_999), _vn(4, 1, 0, 0, 0), _vn(4, 10), _vn(5, 1),
        _vn(6, 30, 23, 59, 59, 999_999), _vn(7, 1, 0, 0, 0)], "seq")
    return shop, product


async def _s2d_line(client, shop, start, end):
    res = await get_book(client, shop["admin"], "S2D", start, end)
    assert res.status_code == 200, res.text
    (row,) = rows_of(res, "DATA")
    return row


async def test_s7qa_d1_moving_average_hand_computed_with_boundary_movements(client):
    shop, _ = await _stock_scenario(client)

    q1 = await _s2d_line(client, shop, "2026-01-01", "2026-03-31")
    q2 = await _s2d_line(client, shop, "2026-04-01", "2026-06-30")

    assert (q1["opening_qty"], q1["in_qty"], q1["out_qty"], q1["close_qty"]) == ("0.000", "10.000", "4.000", "6.000")
    assert (q1["in_value"], q1["unit_price"], q1["out_value"], q1["close_value"]) == (1 * M, 100_000, 400_000, 600_000)
    # Owner decision: issue price = system moving average, not the period average. Hand figures:
    # 15/3 import 10 @100k; 31/3 sell 4 @100k (out 400k, stock 6 = 600k); 1/4 import 14 @200k (stock 20 = 3,4M, avg 170k);
    # 10/4 sell 10 @170k = 1,7M (stock 10 = 1,7M); 1/5 import 10 @300k (stock 20 = 4,7M, avg 235k);
    # 30/6 sell 5 @235k = 1,175M (stock 15 = 3,525M).
    # Q2: opening 6 / 600k; in 14 + 10 = 24 / 2,8M + 3M = 5,8M; out 10 + 5 = 15 / 1,7M + 1,175M = 2,875M;
    # close 15 / 600k + 5,8M - 2,875M = 3,525M; average issue price 2,875M / 15 = 191.666,67 -> 191.667.
    assert (q2["opening_qty"], q2["opening_value"]) == ("6.000", 600_000)
    assert (q2["in_qty"], q2["in_value"]) == ("24.000", 5_800_000)
    assert (q2["out_qty"], q2["unit_price"], q2["out_value"]) == ("15.000", 191_667, 2_875_000)
    assert (q2["close_qty"], q2["close_value"]) == ("15.000", 3_525_000)
    for line_ in (q1, q2):                                          # opening + in - out = close
        assert Decimal(line_["opening_qty"]) + Decimal(line_["in_qty"]) - Decimal(line_["out_qty"]) == Decimal(line_["close_qty"])
        assert line_["opening_value"] + line_["in_value"] - line_["out_value"] == line_["close_value"]


async def test_s7qa_d2_closing_of_one_period_is_opening_of_the_next(client):
    shop, product = await _stock_scenario(client)

    q1 = await _s2d_line(client, shop, "2026-01-01", "2026-03-31")
    q2 = await _s2d_line(client, shop, "2026-04-01", "2026-06-30")
    q3 = await _s2d_line(client, shop, "2026-07-01", "2026-09-30")

    assert (q1["close_qty"], q1["close_value"]) == (q2["opening_qty"], q2["opening_value"])
    assert q2["close_qty"] == q3["opening_qty"] == "15.000"
    assert q2["close_value"] == q3["opening_value"] == 3_525_000      # continuity: moving-average value is additive
    assert q3["close_value"] == 3_290_000                              # hand: 1 more unit issued @235k from 3,525M
    stock = (await db_execute("SELECT stock_quantity FROM products WHERE id = :p", p=product["id"]))[0][0]
    assert Decimal(q3["close_qty"]) == stock == Decimal(14)


async def test_s7qa_d3_return_cancel_and_count_adjustment_keep_closing_equal_to_stock(client):
    shop = await shop_with_cash(client)
    manager = shop["admin"]
    product = await make_product(client, shop["admin"], price=1 * M, stock=None)
    supplier = await create_supplier(client, shop["admin"])
    await create_receipt(client, shop["admin"], receipt_payload(supplier["id"], [line(product["id"], "10", 100_000)]))
    sale = await sell_at(client, shop, product, vn(3, 5), quantity="4")                          # 6 left
    await return_at(client, shop, sale, vn(3, 10), quantity="1")                                  # 7 (RETURN_IN)
    pending = await sell(client, shop["staff"], [item(product, "2")], [pay("VIETQR", shop["bank"], 2 * M)])
    res = await client.post(f"{API}/invoices/{pending['id']}/cancel-pending", headers=shop["staff"],
                            json={"reason": "Hết hạn"})
    assert res.status_code == 200                                                                  # 7 again
    adj = await client.post("/api/v1/stock-adjustments", headers=manager, json={
        "id": str(new_uuid7()), "adjustment_type": "COUNT", "lines": [{"product_id": product["id"], "actual_quantity": "6"}]})
    assert adj.status_code == 201, adj.text
    assert (await client.post(f"/api/v1/stock-adjustments/{adj.json()['id']}/approve", headers=manager)).status_code == 200
    moves = await db_execute("SELECT movement_type FROM stock_movements WHERE product_id = :p ORDER BY seq", p=product["id"])
    assert [m[0] for m in moves] == ["IMPORT_IN", "SALE_OUT", "RETURN_IN", "SALE_OUT", "SALE_CANCEL_IN", "ADJUST_OUT"]
    await _retime("stock_movements", "product_id", product["id"], [_vn(3, 1 + i) for i in range(6)], "seq")

    row = await _s2d_line(client, shop, "2026-03-01", "2026-03-31")

    assert row["close_qty"] == "6.000" and row["close_value"] == 6 * 100_000           # every unit costs 100k
    assert Decimal(row["opening_qty"]) + Decimal(row["in_qty"]) - Decimal(row["out_qty"]) == Decimal(6)
    assert row["opening_value"] + row["in_value"] - row["out_value"] == row["close_value"]


async def test_s7qa_d4_product_without_movement_in_or_before_window_is_not_listed(client):
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=1 * M, stock="5")
    await _retime("stock_movements", "product_id", product["id"], [_vn(8, 1)], "seq")

    before = await get_book(client, shop["admin"], "S2D", "2026-01-01", "2026-07-31")
    inside = await get_book(client, shop["admin"], "S2D", "2026-08-01", "2026-08-31")
    after = await get_book(client, shop["admin"], "S2D", "2026-09-01", "2026-09-01")

    assert rows_of(before, "DATA") == [] and len(rows_of(inside, "DATA")) == 1
    assert [r["opening_qty"] for r in rows_of(after, "DATA")] == ["5.000"]      # carried stock is still reported


# ================================================================================ E. S2e
async def _cash_scenario(client):
    shop = await shop_with_cash(client, opening=100_000_000)
    p1 = await make_product(client, shop["admin"], price=200_000, stock="5")
    p2 = await make_product(client, shop["admin"], price=500_000, stock="5")
    inv1 = await sell_at(client, shop, p1, vn(3, 31))
    await spend(client, shop, await make_category(client, shop), 30_000)                     # cash, below 5M
    await sell_at(client, shop, p2, vn(4, 15))
    await return_at(client, shop, inv1, vn(5, 1), quantity="1")
    types = [r[0] for r in await db_execute(
        "SELECT txn_type FROM account_transactions WHERE account_id = :a ORDER BY occurred_at, id", a=shop["cash"]["id"])]
    assert types == ["OPENING", "PAYMENT_IN", "EXPENSE_OUT", "PAYMENT_IN", "REFUND_OUT"], types
    await _retime("account_transactions", "account_id", shop["cash"]["id"], [
        _vn(1, 1, 0, 0, 0), _vn(3, 31, 23, 59, 59, 999_999), _vn(4, 1, 0, 0, 0), _vn(4, 15), _vn(5, 1)],
        "occurred_at, id")
    return shop


def _cash_block(res) -> dict:
    rows = res.json()["rows"]
    assert rows[0]["row_type"] == "SECTION" and rows[0]["description"].startswith("Tiền mặt"), rows[0]
    by = {r["description"]: r for r in rows if r["row_type"] in ("SUBTOTAL", "TOTAL")}
    return {"opening": by["Số dư đầu kỳ"]["balance"], "in": by["Tổng thu / gửi vào trong kỳ"]["in_amount"],
            "out": by["Tổng chi / rút ra trong kỳ"]["out_amount"], "closing": by["Số dư cuối kỳ"]["balance"],
            "data": [r for r in rows if r["row_type"] == "DATA"]}


async def test_s7qa_e1_cash_book_hand_computed_with_day_edges_and_ties_to_balance(client):
    shop = await _cash_scenario(client)
    balance = (await db_execute("SELECT current_balance FROM accounts WHERE id = :a", a=shop["cash"]["id"]))[0][0]

    q1 = _cash_block(await get_book(client, shop["admin"], "S2E", "2026-01-01", "2026-03-31"))
    edge = _cash_block(await get_book(client, shop["admin"], "S2E", "2026-03-31", "2026-03-31"))
    q2 = _cash_block(await get_book(client, shop["admin"], "S2E", "2026-04-01", "2026-06-30"))
    after = _cash_block(await get_book(client, shop["admin"], "S2E", "2026-07-01", "2026-07-31"))

    assert balance == 100_470_000                                                         # hand: 100M+200k-30k+500k-200k
    assert (q1["opening"], q1["in"], q1["out"], q1["closing"]) == (0, 100_200_000, 0, 100_200_000)
    assert (edge["opening"], edge["in"], edge["out"], edge["closing"]) == (100_000_000, 200_000, 0, 100_200_000)
    assert (q2["opening"], q2["in"], q2["out"], q2["closing"]) == (100_200_000, 500_000, 230_000, 100_470_000)
    assert q2["opening"] + q2["in"] - q2["out"] == q2["closing"] == balance               # I-05
    assert (after["opening"], after["in"], after["out"], after["closing"]) == (balance, 0, 0, balance)
    assert [(r["in_amount"], r["out_amount"]) for r in q2["data"]] == [(None, 30_000), (500_000, None), (None, 200_000)]
    assert [r["date"] for r in q2["data"]] == ["2026-04-01", "2026-04-15", "2026-05-01"]


async def test_s7qa_e2_cash_book_rows_carry_a_running_balance_per_account(client):
    shop = await _cash_scenario(client)

    q2 = _cash_block(await get_book(client, shop["admin"], "S2E", "2026-04-01", "2026-06-30"))

    assert [r.get("balance") for r in q2["data"]] == [100_170_000, 100_670_000, 100_470_000]


async def test_s7qa_e3_every_account_block_closes_at_its_balance_after_transfer_and_adjustment(client):
    shop = await shop_with_cash(client, opening=10 * M)
    bank = await create_account(client, shop["admin"], account_type="BANK", opening_balance=5 * M)
    res = await client.post("/api/v1/accounts/transfer", headers=shop["admin"], json={
        "id": str(uuid.uuid4()), "from_account_id": shop["cash"]["id"], "to_account_id": bank["id"], "amount": M})
    assert res.status_code == 201, res.text
    res = await client.post(f"/api/v1/accounts/{bank['id']}/adjust", headers=shop["admin"], json={
        "id": str(uuid.uuid4()), "actual_balance": 4_500_000, "reason": "Kiểm quỹ"})
    assert res.status_code == 201, res.text
    start, end = _around_now()

    rows = (await get_book(client, shop["admin"], "S2E", start, end)).json()["rows"]
    closings = sorted(r["balance"] for r in rows if r["description"] == "Số dư cuối kỳ")
    expected = sorted(r[0] for r in await db_execute(
        "SELECT current_balance FROM accounts WHERE store_id = :s AND current_balance <> 0", s=shop["store_id"]))

    assert expected == [4_500_000, 9 * M] and closings == expected                        # I-05 for each block
    assert sum(closings) == 13_500_000


# ================================================================================ F. BK-STK, BK-HTK
async def test_s7qa_f1_bk_stk_lists_bank_and_wallet_not_cash_and_marks_closed(client):
    shop = await shop_with_cash(client)
    other = await shop_with_cash(client)
    await db_execute("UPDATE accounts SET account_holder = 'Nguyen Van A' WHERE id = :a", a=shop["bank"]["id"])
    wallet = await client.post("/api/v1/accounts", headers=shop["admin"], json={
        "name": "Vi test", "account_type": "E_WALLET", "opening_balance": 0, "account_number": "WALLET-TEST-0001",
        "account_holder": "Tran Thi B", "bank_name": "Vi Test"})
    assert wallet.status_code == 201, wallet.text
    old = await create_account(client, shop["admin"], account_type="BANK", opening_balance=0)
    assert (await client.post(f"/api/v1/accounts/{old['id']}/close", headers=shop["admin"])).status_code == 200

    res = await get_book(client, shop["admin"], "BK_STK")
    numbers = {r["account_number"]: r for r in rows_of(res, "DATA")}
    cash_name = shop["cash"]["name"]

    assert res.status_code == 200 and len(numbers) == 3                                    # bank, wallet, closed bank
    assert set(numbers) == {shop["bank"]["account_number"], "WALLET-TEST-0001", old["account_number"]}
    assert numbers["WALLET-TEST-0001"]["holder"] == "Tran Thi B"
    assert numbers[old["account_number"]]["status"] != numbers[shop["bank"]["account_number"]]["status"]
    assert cash_name not in res.text and other["bank"]["account_number"] not in res.text
    assert [r["stt"] for r in rows_of(res, "DATA")] == ["1", "2", "3"]


async def _htk_item(store_id, name, qty, value, kind, day, unit="cái"):
    await db_execute(
        "INSERT INTO tax_opening_inventory_items (id, store_id, as_of_date, item_name, unit, quantity, unit_value, type) "
        "VALUES (:id, :s, :d, :n, :u, :q, :v, :t)", id=str(uuid.uuid4()), s=store_id, d=day, n=name, u=unit,
        q=Decimal(qty), v=value, t=kind)


async def test_s7qa_f2_bk_htk_filters_by_date_rounds_half_up_and_isolates_stores(client):
    shop, other = await shop_with_cash(client), await shop_with_cash(client)
    await _htk_item(shop["store_id"], "Hàng A", "2.500", 3, "INVENTORY", date(2025, 12, 31))   # 7.5 -> 8
    await _htk_item(shop["store_id"], "Hàng B", "10.000", 1_000, "INVENTORY", date(2025, 12, 31))
    await _htk_item(shop["store_id"], "Máy C", "1.000", 2_000_000, "MACHINE", date(2025, 12, 31))
    await _htk_item(shop["store_id"], "Hàng sau", "1.000", 777, "INVENTORY", date(2026, 6, 30))
    await _htk_item(other["store_id"], "Hàng lạ", "1.000", 999, "INVENTORY", date(2025, 12, 31))

    day = await get_book(client, shop["admin"], "BK_HTK", "2025-12-31", "2025-12-31")
    everything = await get_book(client, shop["admin"], "BK_HTK")
    empty = await get_book(client, shop["admin"], "BK_HTK", "2024-01-01", "2024-12-31")

    assert [r["value"] for r in rows_of(day, "DATA")] == [8, 10_000, 2_000_000]
    assert rows_of(day, "TOTAL")[-1]["value"] == 2_010_008 and rows_of(day, "TOTAL")[-1]["quantity"] == "13.500"
    assert [r["description"] for r in rows_of(everything, "DATA")] == ["Hàng A", "Hàng B", "Máy C", "Hàng sau"]
    assert "Hàng lạ" not in everything.text and rows_of(empty, "DATA") == []
    assert [r["value"] for r in rows_of(everything, "TOTAL")] == [2_010_008, 777]            # one grand total per as-of date


# ================================================================================ G. access, isolation, plan
@pytest.mark.parametrize("code", ALL_CODES)
@pytest.mark.parametrize("role", ["MANAGER", "STAFF"])
async def test_s7qa_g1_no_flag_is_403_for_every_book_json_and_xlsx(client, role, code):
    owner = await register_store(client)
    staff = await ready_staff(client, owner["headers"], role=role)

    for fmt in (None, "xlsx"):
        res = await _any_book(client, staff["headers"], code, fmt)
        assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED", (code, fmt, res.status_code)
        assert not res.content.startswith(b"PK")


@pytest.mark.parametrize("flag", ["tax.view", "tax.manage"])
async def test_s7qa_g2_delegated_flag_reads_all_eight_books_and_xlsx(client, flag):
    owner = await register_store(client)
    # Owner decision: S2E, BK_STK need balance visibility and S2D needs product.write on top of the tax flag, so the
    # delegate is a MANAGER (cashbook.write and product.write by default); a STAFF is covered in test_s7_round2.py.
    headers = await _grant(client, owner["headers"], flag, role="MANAGER")

    for code in ALL_CODES:
        for fmt in (None, "xlsx"):
            res = await _any_book(client, headers, code, fmt)
            assert res.status_code == 200, (flag, code, fmt, res.text[:200])


async def test_s7qa_g3_expired_subscription_still_reads_every_book_but_writes_are_blocked(client, monkeypatch):
    monkeypatch.setattr(settings, "ENFORCE_SUBSCRIPTION_READ_ONLY", True)
    owner = await register_store(client)
    await put_profile(client, {"admin": owner["headers"]}, PERCENT)
    made = await create(client, owner["headers"], quarter(1))
    await db_execute("UPDATE store_subscriptions SET status = 'EXPIRED' WHERE store_id = :s", s=owner["store_id"])

    control = await client.put("/api/v1/tax/profiles/2026", headers=owner["headers"], json={**PERCENT, "prior_year_revenue": 0})
    assert control.status_code == 403 and control.json()["code"] == "SUBSCRIPTION_READ_ONLY"    # the flag is effective
    for code in ALL_CODES:
        for fmt in (None, "xlsx"):
            assert (await _any_book(client, owner["headers"], code, fmt)).status_code == 200, (code, fmt)
    assert (await client.get(f"{DECL}/{made.json()['id']}/export", headers=owner["headers"])).status_code == 200


async def test_s7qa_g4_anonymous_and_bad_token_are_401(client):
    for headers in ({}, {"Authorization": "Bearer not-a-token"}):
        assert (await client.get("/api/v1/tax/books/S1A", params={"from": "2026-01-01", "to": "2026-01-31"},
                                 headers=headers)).status_code == 401
        assert (await client.get(f"{DECL}/{uuid.uuid4()}/export", headers=headers)).status_code == 401


# ================================================================================ H. request parameters
@pytest.mark.parametrize("code", ["s1a", "S1a", "bk-stk", "Bk_Htk"])
async def test_s7qa_h1_code_is_case_and_dash_insensitive(client, code):
    shop = await shop_with_cash(client)
    res = await get_book(client, shop["admin"], code, "2026-01-01", "2026-01-31")
    assert res.status_code == 200 and res.json()["code"] in ("S1A", "BK_STK", "BK_HTK")


@pytest.mark.parametrize("code", ["S2F", "S1", "", "S1A;DROP", "S1AA", "BK_XYZ"])
async def test_s7qa_h2_unknown_code_is_400_not_500(client, code):
    shop = await shop_with_cash(client)
    res = await client.get(f"/api/v1/tax/books/{code}", headers=shop["admin"],
                           params={"from": "2026-01-01", "to": "2026-01-31"})
    assert res.status_code in (400, 404), (code, res.status_code)
    if res.status_code == 400:
        assert res.json()["code"] == "VALIDATION_FAILED"


@pytest.mark.parametrize("start, end, status", [
    ("2026-01-01", "2026-01-01", 200),                 # one day
    ("2026-01-01", "2026-12-31", 200),                 # 365 days
    ("2026-01-01", "2027-01-01", 200),                 # 366 days: n
    ("2026-01-01", "2027-01-02", 400),                 # 367 days: n+1
    ("2028-01-01", "2028-12-31", 200),                 # leap year, 366 days
    ("2028-01-01", "2029-01-01", 400),                 # 367 days
    ("2028-02-29", "2028-02-29", 200),                 # leap day itself
    ("2027-02-29", "2027-02-28", 400),                 # not a date and reversed
    ("2026-02-01", "2026-01-31", 400),                 # reversed
    ("2026-02-30", "2026-03-01", 400), ("2026-13-01", "2026-13-02", 400), ("01/02/2026", "28/02/2026", 400),
    ("", "2026-01-31", 400), ("2026-01-01", "", 400), ("abc", "def", 400), (None, None, 400),
    ("2026-01-01", None, 400), (None, "2026-01-31", 400),
])
async def test_s7qa_h3_range_boundaries_and_formats(client, start, end, status):
    shop = await shop_with_cash(client)
    res = await get_book(client, shop["admin"], "S1A", start, end) if start != "" and end != "" else await client.get(
        "/api/v1/tax/books/S1A", headers=shop["admin"], params={"from": start, "to": end})
    assert res.status_code == status, (start, end, res.status_code, res.text[:160])
    if status == 400:
        assert res.json()["code"] == "VALIDATION_FAILED"


@pytest.mark.parametrize("code", ["S2A", "S2B", "S2C", "S2D", "S2E", "S1A"])
@pytest.mark.parametrize("start, end", [("0001-01-01", "0001-01-31"), ("9999-12-01", "9999-12-31"),
                                        ("2030-01-01", "2030-12-31"), ("2020-01-01", "2020-12-31")])
async def test_s7qa_h4_out_of_range_years_never_crash(client, code, start, end):
    shop = await shop_with_cash(client)
    res = await get_book(client, shop["admin"], code, start, end)
    assert res.status_code < 500, (code, start, res.status_code, res.text[:200])


@pytest.mark.parametrize("limit, status", [(0, 400), (-1, 400), (5001, 400), ("abc", 400), (1, 200), (5000, 200)])
async def test_s7qa_h5_limit_range(client, limit, status):
    shop = await shop_with_cash(client)
    res = await get_book(client, shop["admin"], "S1A", "2026-01-01", "2026-01-31", limit=limit)
    assert res.status_code in (status, 422) if status == 400 else res.status_code == status, res.text[:160]


async def test_s7qa_h6_limit_boundary_n_minus_1_n_n_plus_1_and_totals_stay_exact(client):
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=10_000, stock="20")
    for day in range(1, 6):
        await sell_at(client, shop, product, vn(5, day))

    for limit, truncated, shown in ((4, True, 4), (5, False, 5), (6, False, 5)):
        for code in ("S1A", "S2A", "S2C"):
            res = await get_book(client, shop["admin"], code, "2026-05-01", "2026-05-31", limit=limit)
            body_ = res.json()
            assert body_["truncated"] is truncated, (code, limit)
            if code != "S2C":                       # S2c also lists the COGS line as DATA
                assert len(rows_of(res, "DATA")) == shown, (code, limit)
            assert (total_of(res) if code == "S1A" else _figures(res)["Tổng cộng (1)" if code == "S2A" else "Tổng doanh thu (1)"]) == 50_000


async def test_s7qa_h7_format_value_is_checked(client):
    shop = await shop_with_cash(client)
    for fmt in ("pdf", "csv", "XLSX1", ""):
        res = await get_book(client, shop["admin"], "S1A", "2026-01-01", "2026-01-31", format=fmt) if fmt else await client.get(
            "/api/v1/tax/books/S1A", headers=shop["admin"], params={"from": "2026-01-01", "to": "2026-01-31", "format": ""})
        assert res.status_code in (400, 422), (fmt, res.status_code)


# ================================================================================ I. xlsx
async def _full_dataset(client):
    """Seven books worth of data inside 2026 so every sheet has rows."""
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=1 * M, stock=None)
    supplier = await create_supplier(client, shop["admin"])
    await create_receipt(client, shop["admin"], receipt_payload(supplier["id"], [line(product["id"], "10", 600_000)]))
    sale = await sell_at(client, shop, product, vn(8, 8), quantity="3")
    await return_at(client, shop, sale, vn(8, 20), quantity="1")
    bank = await create_account(client, shop["admin"], account_type="BANK", opening_balance=50 * M)
    await db_execute("UPDATE accounts SET account_holder = 'Nguyen Van A', bank_name = 'MB Bank' WHERE id = :a", a=bank["id"])
    await spend(client, shop, await make_category(client, shop), 2 * M, account=bank, when=vn(8, 9), group="D")
    await _htk_item(shop["store_id"], "Gạo", "10.500", 20_000, "INVENTORY", date(2025, 12, 31), "kg")
    return shop


def _compare_sheet_with_json(res_json, res_xlsx) -> list[str]:
    data, rows = res_json.json(), _sheet_rows(res_xlsx.content)
    labels = [f"{c['ref']} {c['label']}".strip() for c in data["columns"]]
    idx = [i for i, r in enumerate(rows) if list(r[:len(labels)]) == labels]
    if len(idx) != 1:
        return [f"header row not found once: {labels}"]
    body_rows, problems = rows[idx[0] + 1: idx[0] + 1 + len(data["rows"])], []
    if len(body_rows) < len(data["rows"]):
        return ["fewer sheet rows than JSON rows"]
    for n, (j, x) in enumerate(zip(data["rows"], body_rows)):
        for k, col in enumerate(data["columns"]):
            want, got = j.get(col["key"]), x[k]
            if want in (None, "") and got in (None, ""):
                continue
            if col["kind"] == "qty":
                ok = got is not None and Decimal(str(got)) == Decimal(want)
            elif col["kind"] == "money":
                ok = isinstance(got, (int, float)) and not isinstance(got, bool) and got == want
            else:
                ok = got == _escaped(want)
            if not ok:
                problems.append(f"row {n} {col['key']}: json={want!r} xlsx={got!r}")
    if (idx[0] + 1 + len(data["rows"])) > len(rows):
        problems.append("short sheet")
    return problems


FORM_CODES = ("S1A", "S2A")
_FORM_COLUMN_CODES = (["A", "B", 1], ["A", "B", "C", 1])   # the code "1" is a number, so Excel shows no text-number flag


def _compare_form_with_json(res_json, res_xlsx) -> list[str]:
    """The form sheet has one row per JSON row after the column-code row; amounts and dates must match."""
    from app.modules.tax.books.form_xlsx import vn_day
    data, rows = res_json.json(), _sheet_rows(res_xlsx.content)
    if not any(isinstance(c, str) and c.startswith(f"Mẫu số {data['form_ref']}") for r in rows[:4] for c in r):
        return ["form number missing"]
    idx = [i for i, r in enumerate(rows) if [c for c in r if c is not None] in _FORM_COLUMN_CODES]
    if len(idx) != 1:
        return ["column-code row not found once"]
    body, problems = rows[idx[0] + 1: idx[0] + 1 + len(data["rows"])], []
    if len(body) < len(data["rows"]):
        return ["fewer sheet rows than JSON rows"]
    for n, (j, x) in enumerate(zip(data["rows"], body)):
        numbers = [c for c in x if isinstance(c, (int, float)) and not isinstance(c, bool)]
        want = j.get("amount")
        if numbers != ([] if want is None else [want]):
            problems.append(f"row {n} amount: json={want!r} xlsx={numbers!r}")
        if j.get("date") and vn_day(j["date"]) not in x:
            problems.append(f"row {n} date: json={j['date']!r} not in {x!r}")
    return problems


async def test_s7qa_i1_xlsx_cells_equal_json_for_all_eight_books(client):
    shop = await _full_dataset(client)
    problems = {}
    for code in ALL_CODES:
        args = ("2026-01-01", "2026-12-31") if code in PERIOD_CODES else (None, None)
        as_json = await get_book(client, shop["admin"], code, *args)
        as_xlsx = await get_book(client, shop["admin"], code, *args, format="xlsx")
        assert as_json.status_code == as_xlsx.status_code == 200, code
        assert as_xlsx.headers["content-type"].startswith(XLSX) and as_xlsx.content[:2] == b"PK"
        assert int(as_xlsx.headers["content-length"]) == len(as_xlsx.content)
        rows = _sheet_rows(as_xlsx.content)
        if code in FORM_CODES:   # S1a and S2a follow the state form, so they are compared by amounts and dates
            bad = _compare_form_with_json(as_json, as_xlsx)
            if bad:
                problems[code] = bad[:3]
            continue
        assert rows[0][0].startswith(as_json.json()["title"][:20]) and any(
            isinstance(c, str) and c.startswith("Hộ kinh doanh:") for r in rows[:8] for c in r)
        bad = _compare_sheet_with_json(as_json, as_xlsx)
        if bad:
            problems[code] = bad[:3]
    assert problems == {}


DANGEROUS_VALUES = {"name": '=HYPERLINK("http://evil.test","x")', "description": "+cmd|' /C calc'!A0",
                    "holder": "-2+3", "bank": "@SUM(1,1)", "item": "=1+1", "unit": "\t=1+1", "store": "=cmd", "ref": "\r=2+2"}


async def test_s7qa_i2_formula_prefixes_are_escaped_in_every_text_cell_of_every_book(client):
    shop = await _full_dataset(client)
    v = DANGEROUS_VALUES
    await db_execute("UPDATE products SET name = :n WHERE store_id = :s", n=v["name"], s=shop["store_id"])
    await db_execute("UPDATE expenses SET description = :d, document_ref = :r WHERE store_id = :s", d=v["description"],
                     r=v["ref"], s=shop["store_id"])
    await db_execute("UPDATE accounts SET account_holder = :h, bank_name = :b WHERE store_id = :s AND account_type = 'BANK'"
                     " AND bank_name IS NOT NULL", h=v["holder"], b=v["bank"], s=shop["store_id"])
    await db_execute("UPDATE tax_opening_inventory_items SET item_name = :n, unit = :u WHERE store_id = :s",
                     n=v["item"], u=v["unit"], s=shop["store_id"])
    await db_execute("UPDATE stores SET name = :n WHERE id = :s", n=v["store"], s=shop["store_id"])
    seen = set()

    for code in ALL_CODES:
        args = ("2026-01-01", "2026-12-31") if code in PERIOD_CODES else (None, None)
        res = await get_book(client, shop["admin"], code, *args, format="xlsx")
        assert res.status_code == 200, (code, res.text[:200])
        sheet = load_workbook(io.BytesIO(res.content)).worksheets[0]
        for row in sheet.iter_rows():
            for cell in row:
                if cell.value is None:
                    continue
                assert cell.data_type != "f", (code, cell.coordinate, cell.value)
                if isinstance(cell.value, str) and cell.value.startswith(DANGEROUS):   # kept as text, never evaluated
                    assert cell.data_type == "s" and cell.quotePrefix, (code, cell.coordinate, cell.value)
                seen.add(cell.value)
    for payload in ("=1+1", v["name"], v["description"], "-2+3", "@SUM(1,1)", "=cmd"):
        assert payload in seen, f"text lost or changed: {payload!r}"


CONTROL = "\x07\x1f"


@pytest.mark.parametrize("target, code", [
    ("product_name", "S2D"), ("expense_description", "S2C"), ("store_name", "S1A"), ("store_name", "BK_STK"),
    ("opening_item", "BK_HTK"), ("account_holder", "BK_STK"), ("expense_document_ref", "S2C")])
async def test_s7qa_i3_control_characters_in_text_never_break_the_xlsx(client, target, code):
    shop = await _full_dataset(client)
    updates = {
        "product_name": ("UPDATE products SET name = :v WHERE store_id = :s", {}),
        "expense_description": ("UPDATE expenses SET description = :v WHERE store_id = :s", {}),
        "expense_document_ref": ("UPDATE expenses SET document_ref = :v WHERE store_id = :s", {}),
        "store_name": ("UPDATE stores SET name = :v WHERE id = :s", {}),
        "opening_item": ("UPDATE tax_opening_inventory_items SET item_name = :v WHERE store_id = :s", {}),
        "account_holder": ("UPDATE accounts SET account_holder = :v WHERE store_id = :s", {}),
    }
    await db_execute(updates[target][0], v=f"Tên{CONTROL}lạ", s=shop["store_id"])
    args = ("2026-01-01", "2026-12-31") if code in PERIOD_CODES else (None, None)

    as_json = await get_book(client, shop["admin"], code, *args)
    try:
        as_xlsx = await get_book(client, shop["admin"], code, *args, format="xlsx")
    except Exception as exc:  # the ASGI test client re-raises server errors
        pytest.fail(f"xlsx export crashed on a control character in {target}: {exc!r}")

    assert as_json.status_code == 200
    assert as_xlsx.status_code == 200 and load_workbook(io.BytesIO(as_xlsx.content)).worksheets


async def test_s7qa_i4_file_name_is_fixed_ascii_and_never_carries_store_text(client):
    shop = await _full_dataset(client)
    await db_execute("UPDATE stores SET name = :n WHERE id = :s", n='x"; filename="evil.exe', s=shop["store_id"])

    res = await get_book(client, shop["admin"], "S1A", "2026-01-01", "2026-12-31", format="xlsx")
    disposition = res.headers["content-disposition"]

    assert disposition == 'attachment; filename="s1a-2026-01-01-2026-12-31.xlsx"'
    assert "evil" not in disposition
    for code in ("BK_STK", "BK_HTK"):
        assert 'filename="' + code.lower() + '-all.xlsx"' in (await get_book(client, shop["admin"], code, format="xlsx")).headers["content-disposition"]


async def test_s7qa_i5_empty_period_xlsx_opens_with_header_and_zero_total(client):
    shop = await shop_with_cash(client)
    for code in ("S1A", "S2A", "S2C", "S2D", "S2E"):
        res = await get_book(client, shop["admin"], code, "2026-01-01", "2026-01-31", format="xlsx")
        rows = _sheet_rows(res.content)
        assert res.status_code == 200 and rows, code
        if code in FORM_CODES:   # state-form layout: starts with an empty row, the form number sits in the identity row
            assert any(isinstance(c, str) and c.startswith("Mẫu số " + code[:2].upper() + code[2].lower())
                       for r in rows[:4] for c in r), code
            if code == "S1A":
                assert any("Tổng cộng" in r for r in rows), code
        else:
            assert rows[0][0], code


# ================================================================================ J. declaration export
async def test_s7qa_j1_export_matches_declaration_detail_and_golden_case_b(client):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, {**PERCENT, "pit_reduction_enabled": True})
    await seed_case_b(client, shop)
    made = (await create(client, shop["admin"], quarter(4))).json()
    res = await client.get(f"{DECL}/{made['id']}/export", headers=shop["admin"], params={"format": "xlsx"})
    cells = {r[0]: r[2] for r in _sheet_rows(res.content) if r[0]}

    assert res.status_code == 200 and res.headers["content-type"].startswith(XLSX)
    for no, quarter_ in enumerate(made["result"]["quarters"], start=1):                     # equals the JSON detail
        for key in ("revenue_cum", "revenue_period", "vat_cum", "vat_period", "pit_cum", "pit_period",
                    "pit_after_reduction_cum", "pit_after_reduction_period"):
            assert cells[f"Q{no}.{key}"] == quarter_[key], (no, key)
    assert [cells[f"Q{n}.vat_cum"] for n in (1, 2, 3, 4)] == [0, 0, 15 * M, 20 * M]           # spec 3.8 case B
    assert [cells[f"Q{n}.vat_period"] for n in (1, 2, 3, 4)] == [0, 0, 15 * M, 5 * M]
    assert [cells[f"Q{n}.pit_cum"] for n in (1, 2, 3, 4)] == [0, 0, 2_500_000, 5_000_000]
    assert [cells[f"Q{n}.pit_after_reduction_cum"] for n in (3, 4)] == [1_750_000, 3_500_000]
    assert [cells[f"Q{n}.pit_after_reduction_period"] for n in (3, 4)] == [1_750_000, 1_750_000]


async def test_s7qa_j2_draft_amendment_is_marked_but_finalized_and_submitted_are_not(client, monkeypatch):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    await seed_case_b(client, shop)
    freeze_clock(monkeypatch, JAN_10)
    h = shop["admin"]
    first = (await create(client, h, quarter(1))).json()
    assert (await finalize(client, h, first["id"], first["inputs_hash"])).status_code == 200
    final_cells = [c for r in _sheet_rows((await client.get(f"{DECL}/{first['id']}/export", headers=h,
                                                           params={"format": "xlsx"})).content) for c in r if c]
    sub = await client.post(f"{DECL}/{first['id']}/submitted", headers=h,
                            json={"submitted_at": "2027-01-10T05:00:00Z", "submission_ref": "TN-1"})
    assert sub.status_code == 200, sub.text
    submitted_cells = [c for r in _sheet_rows((await client.get(f"{DECL}/{first['id']}/export", headers=h,
                                                              params={"format": "xlsx"})).content) for c in r if c]
    amend = await client.post(f"{DECL}/{first['id']}/amend", headers=h)
    assert amend.status_code == 201, amend.text
    draft_cells = [c for r in _sheet_rows((await client.get(f"{DECL}/{amend.json()['id']}/export", headers=h,
                                                          params={"format": "xlsx"})).content) for c in r if c]

    assert not any(isinstance(c, str) and "NHÁP" in c.upper() for c in final_cells)
    assert not any(isinstance(c, str) and "NHÁP" in c.upper() for c in submitted_cells)
    assert "Trạng thái: Đã nộp (bổ sung lần 0)" in submitted_cells
    assert any(isinstance(c, str) and c.startswith("BẢN NHÁP") for c in draft_cells)
    assert "Trạng thái: Bản nháp (bổ sung lần 1)" in draft_cells


@pytest.mark.parametrize("fmt", ["csv", "pdf", "xls", "", "json"])
async def test_s7qa_j3_export_wrong_format_is_400(client, fmt):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    made = (await create(client, shop["admin"], quarter(1))).json()

    res = await client.get(f"{DECL}/{made['id']}/export", headers=shop["admin"], params={"format": fmt})

    assert res.status_code in (400, 422), (fmt, res.status_code)
    assert res.json()["code"] == "VALIDATION_FAILED" and not res.content.startswith(b"PK")


async def test_s7qa_j4_export_of_other_store_or_unknown_id_is_404_not_found(client):
    one, two = await shop_with_cash(client), await shop_with_cash(client)
    await put_profile(client, one, PERCENT)
    made = (await create(client, one["admin"], quarter(1))).json()

    for declaration_id in (made["id"], str(uuid.uuid4())):
        res = await client.get(f"{DECL}/{declaration_id}/export", headers=two["admin"], params={"format": "xlsx"})
        assert res.status_code == 404 and res.json()["code"] == "NOT_FOUND"
    bad = await client.get(f"{DECL}/not-a-uuid/export", headers=two["admin"], params={"format": "xlsx"})
    assert bad.status_code in (400, 404, 422)


@pytest.mark.usefixtures("profit_method_on")
async def test_s7qa_j5_settlement_export_keeps_13a_internal_and_matches_detail(client, monkeypatch):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, {**PROFIT, "pit_reduction_enabled": True})
    product = await make_product(client, shop["admin"], price=1_000 * M, stock="5", purchase_price=400 * M)
    await sell_at(client, shop, product, vn(5, 5), quantity="2")                              # revenue 2B, COGS 800M
    freeze_clock(monkeypatch, JAN_10)
    made = (await create(client, shop["admin"], body("ANNUAL_SETTLEMENT", pit_provisional_paid=0))).json()

    res = await client.get(f"{DECL}/{made['id']}/export", headers=shop["admin"], params={"format": "xlsx"})
    by_code = {r[0]: r for r in _sheet_rows(res.content) if r[0]}
    st = made["result"]["settlement"]

    assert (st["l09"], st["l10"], st["l11"], st["l13"]) == (2_000 * M, 800 * M, 1_200 * M, 180 * M)   # hand: 1,2B x 15%
    assert by_code["[13a]"][2] == st["l13a"] == 54 * M and "nội bộ" in by_code["[13a]"][3]            # 30% of 180M
    assert [by_code[c][2] for c in ("[09]", "[10]", "[11]", "[13]", "[17]")] == [st["l09"], st["l10"], st["l11"], st["l13"], st["l17"]]
    assert by_code["[10a]"][2] == 800 * M and by_code["[12]"][2] == "15%"
    assert not any(c.startswith("Q1.") for c in by_code)                                        # quarter rows not on mẫu 02


@pytest.mark.parametrize("target", ["store_name"])
async def test_s7qa_j6_export_survives_control_chars_and_formula_text_in_store_name(client, target):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    made = (await create(client, shop["admin"], quarter(1))).json()
    await db_execute("UPDATE stores SET name = :n WHERE id = :s", n="=cmd\x07x", s=shop["store_id"])
    try:
        res = await client.get(f"{DECL}/{made['id']}/export", headers=shop["admin"], params={"format": "xlsx"})
    except Exception as exc:
        pytest.fail(f"declaration export crashed on a control character in the store name: {exc!r}")
    assert res.status_code == 200 and load_workbook(io.BytesIO(res.content)).worksheets


# ================================================================================ K. Q-I warnings
DOC = "/api/v1/tax/expenses/{}/document"


async def _profit_shop(client, monkeypatch):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PROFIT)
    freeze_clock(monkeypatch, JAN_10)
    bank = await create_account(client, shop["admin"], account_type="BANK", opening_balance=900 * M)
    return shop, bank, await make_category(client, shop)


def _codes(declaration: dict) -> dict:
    return {w["code"]: w for w in declaration["warnings"]}


@pytest.mark.parametrize("amount, warns", [(100 * M - 1, False), (100 * M, False), (100 * M + 1, True)])
@pytest.mark.usefixtures("profit_method_on")
async def test_s7qa_k1_expense_exceeds_revenue_boundary_keeps_l13_zero_and_never_blocks(client, monkeypatch, amount, warns):
    shop, bank, category = await _profit_shop(client, monkeypatch)
    product = await make_product(client, shop["admin"], price=100 * M, stock="5")
    await sell_at(client, shop, product, vn(5, 5))
    await spend(client, shop, category, amount, account=bank, when=vn(6, 1), group="D")

    seen = (await preview(client, shop["admin"], body("ANNUAL_SETTLEMENT"))).json()
    made = (await create(client, shop["admin"], body("ANNUAL_SETTLEMENT"))).json()
    st = made["result"]["settlement"]
    done = await finalize(client, shop["admin"], made["id"], made["inputs_hash"])

    assert (st["l09"], st["l10"], st["l13"]) == (100 * M, amount, 0)
    assert ("EXPENSE_EXCEEDS_REVENUE" in _codes(made)) is warns
    assert seen["blocked"] is False
    assert done.status_code == 200 and done.json()["status"] == "FINALIZED", done.text
    assert ("EXPENSE_EXCEEDS_REVENUE" in _codes(done.json())) is warns
    assert done.json()["result"]["settlement"]["l13"] == 0


@pytest.mark.usefixtures("profit_method_on")
async def test_s7qa_k2_cogs_alone_above_revenue_also_warns_and_quarter_preview_does_not(client, monkeypatch):
    shop, bank, category = await _profit_shop(client, monkeypatch)
    product = await make_product(client, shop["admin"], price=100 * M, stock="5", purchase_price=150 * M)
    await sell_at(client, shop, product, vn(5, 5))                                           # revenue 100M, COGS 150M

    settlement = (await preview(client, shop["admin"], body("ANNUAL_SETTLEMENT"))).json()
    q2 = (await preview(client, shop["admin"], quarter(2))).json()

    assert settlement["result"]["settlement"]["l10"] == 150 * M and settlement["result"]["settlement"]["l13"] == 0
    assert _codes(settlement)["EXPENSE_EXCEEDS_REVENUE"]["params"] == {"revenue": str(100 * M), "expenses": str(150 * M)}
    assert not {"EXPENSE_EXCEEDS_REVENUE", "DEDUCTION_OVERLAP_COGS"} & set(_codes(q2))


async def _overlap_case(client, monkeypatch, *, group_a: str, cogs: bool, deductible_category=True, cash_6m=False,
                        voided=False, units_returned: int = 0):
    shop, bank, _ = await _profit_shop(client, monkeypatch)
    product = await make_product(client, shop["admin"], price=100 * M, stock="9",
                                 **({"purchase_price": 60 * M} if cogs else {}))
    sale = await sell_at(client, shop, product, vn(5, 5), quantity="2")
    if units_returned:
        await return_at(client, shop, sale, vn(5, 6), quantity=str(units_returned))
    category = await make_category(client, shop, deductible=deductible_category)
    expense = await spend(client, shop, category, 6 * M if cash_6m else 4 * M, account=None if cash_6m else bank,
                          when=vn(6, 1), group=group_a)
    if voided:
        res = await client.post(f"/api/v1/expenses/{expense['id']}/void", headers=shop["admin"], json={"reason": "Nhập nhầm"})
        assert res.status_code == 200, res.text
    settlement = (await preview(client, shop["admin"], body("ANNUAL_SETTLEMENT"))).json()
    document = await client.put(DOC.format(expense["id"]), headers=shop["admin"], json={
        "document_type": "HOA_DON", "document_ref": expense["document_ref"], "pit_expense_group": group_a})
    return settlement, document


@pytest.mark.parametrize("case, kwargs, warns", [
    ("A deductible, COGS > 0", {}, True),                                                    # (T, T)
    ("A deductible, COGS = 0", {"cogs": False}, False),                                      # (T, F)
    ("A not deductible (cash >= 5M), COGS > 0", {"cash_6m": True}, False),                   # (F, T)
    ("A category not deductible, COGS > 0", {"deductible_category": False}, False),          # (F, T)
    ("A voided, COGS > 0", {"voided": True}, False),                                         # (F, T)
    ("COGS netted to 0 by a full return", {"units_returned": 2}, False),                     # cogs boundary 0
    ("COGS 60M after returning 1 of 2", {"units_returned": 1}, True),                        # cogs boundary > 0
])
@pytest.mark.usefixtures("profit_method_on")
async def test_s7qa_k3_overlap_only_when_group_a_is_deductible_and_cogs_positive(client, monkeypatch, case, kwargs, warns):
    settlement, document = await _overlap_case(client, monkeypatch, group_a="A", **{"cogs": True, **kwargs})

    assert ("DEDUCTION_OVERLAP_COGS" in _codes(settlement)) is warns, case
    assert settlement["blocked"] is False
    if kwargs.get("voided"):                                           # a voided expense cannot be edited at all
        assert document.status_code == 409 and document.json()["code"] == "EXPENSE_ALREADY_VOIDED"
        return
    assert document.status_code == 200, document.text
    assert [w["code"] for w in document.json()["warnings"]] == (["DEDUCTION_OVERLAP_COGS"] if warns else []), case


@pytest.mark.parametrize("group", ["B", "C", "D", "DD", "E", "NONE"])
@pytest.mark.usefixtures("profit_method_on")
async def test_s7qa_k4_other_groups_never_raise_the_overlap_warning(client, monkeypatch, group):
    settlement, document = await _overlap_case(client, monkeypatch, group_a=group, cogs=True)

    assert document.status_code == 200, document.text
    assert document.json()["warnings"] == [] and "DEDUCTION_OVERLAP_COGS" not in _codes(settlement)


@pytest.mark.usefixtures("profit_method_on")
async def test_s7qa_k5_overlap_warning_does_not_block_save_or_finalize_and_keeps_figures(client, monkeypatch):
    shop, bank, category = await _profit_shop(client, monkeypatch)
    product = await make_product(client, shop["admin"], price=1_000 * M, stock="5", purchase_price=600 * M)
    await sell_at(client, shop, product, vn(5, 5), quantity="2")                              # revenue 2B, COGS 1,2B
    expense = await spend(client, shop, category, 10 * M, account=bank, when=vn(6, 1), group="D")
    manual = {"pit_provisional_paid": 0}                                                      # required above 1B
    before = (await preview(client, shop["admin"], body("ANNUAL_SETTLEMENT", **manual))).json()["result"]["settlement"]

    saved = await client.put(DOC.format(expense["id"]), headers=shop["admin"], json={
        "document_type": "HOA_DON", "document_ref": expense["document_ref"], "pit_expense_group": "A"})
    made = (await create(client, shop["admin"], body("ANNUAL_SETTLEMENT", **manual))).json()
    done = await finalize(client, shop["admin"], made["id"], made["inputs_hash"])
    after = made["result"]["settlement"]

    assert saved.status_code == 200 and [w["code"] for w in saved.json()["warnings"]] == ["DEDUCTION_OVERLAP_COGS"]
    assert "DEDUCTION_OVERLAP_COGS" in _codes(made)
    assert done.status_code == 200 and done.json()["status"] == "FINALIZED", done.text
    assert (after["l10"], after["l13"]) == (before["l10"], before["l13"]) == (1_210 * M, 118_500_000)   # unchanged
    assert _codes(made)["DEDUCTION_OVERLAP_COGS"]["params"] == {"expense_group_a": str(10 * M), "cogs": str(1_200 * M)}


@pytest.mark.usefixtures("profit_method_on")
async def test_s7qa_k6_quarter_preview_has_no_settlement_only_warnings(client, monkeypatch):
    shop, bank, category = await _profit_shop(client, monkeypatch)
    product = await make_product(client, shop["admin"], price=100 * M, stock="5", purchase_price=60 * M)
    await sell_at(client, shop, product, vn(5, 5), quantity="2")
    await spend(client, shop, category, 10 * M, account=bank, when=vn(6, 1), group="A")

    q2 = (await preview(client, shop["admin"], quarter(2))).json()

    assert not {"EXPENSE_EXCEEDS_REVENUE", "DEDUCTION_OVERLAP_COGS"} & set(_codes(q2))


# ================================================================================ L. S2a / S2b "tax payable" lines vs declaration
VAT_TOTAL, PIT_TOTAL = "Tổng thuế GTGT phải nộp tính như tờ khai", "Tổng thuế TNCN phải nộp tính như tờ khai"
PIT_LINE = "Thuế TNCN tính như tờ khai, trước giảm thuế"


async def test_s7qa_l1_s2a_tax_lines_come_from_the_declaration_engine(client):
    """The book takes its tax from the declaration engine: exempt under 1B, then the cumulative figures."""
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    await seed_case_b(client, shop)                                                         # spec 3.8 case B
    q1 = (await preview(client, shop["admin"], quarter(1))).json()
    year = (await preview(client, shop["admin"], quarter(4))).json()
    q1_book = _figures(await get_book(client, shop["admin"], "S2A", "2026-01-01", "2026-03-31"))
    year_book = _figures(await get_book(client, shop["admin"], "S2A", "2026-01-01", "2026-12-31"))

    assert (q1["vat_payable"], q1["pit_payable"]) == (0, 0)                                  # 400M <= 1B: spec 3.4, 3.5
    assert (q1_book[VAT_TOTAL], q1_book[PIT_TOTAL]) == (0, 0), q1_book
    declared = year["result"]["quarters"][3]
    assert (declared["vat_cum"], declared["pit_cum"]) == (20 * M, 5_000_000)                 # official: (2B - 1B) x 0,5%
    assert (year_book[VAT_TOTAL], year_book[PIT_LINE]) == (20 * M, 5_000_000), year_book
    assert year_book[PIT_TOTAL] == declared["pit_after_reduction_cum"]                      # after the 30% cut, if any


@pytest.mark.usefixtures("profit_method_on")
async def test_s7qa_l2_s2b_vat_is_zero_under_1b_like_the_declaration(client):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PROFIT)
    product = await make_product(client, shop["admin"], price=100 * M, stock="9")
    await sell_at(client, shop, product, vn(5, 5), quantity="4")                            # 400M, below the 1B threshold

    book = _figures(await get_book(client, shop["admin"], "S2B", "2026-01-01", "2026-12-31"))
    declared = (await preview(client, shop["admin"], quarter(2))).json()

    assert book["Tổng cộng (1)"] == 400 * M
    assert book[VAT_TOTAL] == 0 == declared["vat_payable"], book                             # under 1B: exempt
