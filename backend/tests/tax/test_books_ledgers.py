"""S7: S2c (revenue and expenses), S2d (stock), S2e (money), 01/BK-STK, 01/BK-HTK with hand-computed figures."""
import uuid
from datetime import date, timedelta
from decimal import Decimal

from app.services.ledger import utcnow, vn_date
from tests.helpers import db_execute
from tests.m3_helpers import create_account, create_receipt, create_supplier, line, receipt_payload
from tests.tax.books_helpers import MIL, UNIT, get_book, rows_of
from tests.tax.declaration_api_helpers import JAN_10, PROFIT, body, clock, freeze_clock, preview, put_profile
from tests.tax.source_helpers import make_category, make_product, sell_at, shop_with_cash, spend, vn

__all__ = ["clock"]
S2C_PIT = ("4. Thuế TNCN tính theo tỷ lệ (4) = (3) x thuế suất "
           "(tham khảo, chưa xét ngưỡng miễn thuế 1 tỷ, khoản trừ và giảm thuế)")


def _around_now() -> tuple[str, str]:
    today = vn_date(utcnow())
    return (today - timedelta(days=1)).isoformat(), (today + timedelta(days=1)).isoformat()


def _figures(res) -> dict:
    return {r["description"]: r["amount"] for r in res.json()["rows"] if r["row_type"] in ("SUBTOTAL", "TOTAL")}


async def test_s2c_figures_tie_to_the_settlement(client, monkeypatch):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PROFIT)
    product = await make_product(client, shop["admin"], price=UNIT, stock="10", purchase_price=60 * MIL)
    await sell_at(client, shop, product, vn(8, 8), quantity="2")
    bank = await create_account(client, shop["admin"], account_type="BANK", opening_balance=600 * MIL)
    category = await make_category(client, shop)
    await spend(client, shop, category, 20 * MIL, account=bank, when=vn(8, 9), group="D")
    await spend(client, shop, category, 6 * MIL, when=vn(8, 10), group="B")  # cash >= 5M: not deductible

    res = await get_book(client, shop["admin"], "S2C", "2026-07-01", "2026-09-30")
    figures = _figures(res)
    freeze_clock(monkeypatch, JAN_10)
    settlement = (await preview(client, shop["admin"], body("ANNUAL_SETTLEMENT"))).json()["result"]["settlement"]

    assert res.status_code == 200
    assert figures["Tổng doanh thu (1)"] == 200 * MIL
    assert figures["a) Chi phí nguyên liệu, vật liệu, nhiên liệu, năng lượng, hàng hóa"] == 120 * MIL
    assert figures["d) Chi phí dịch vụ mua ngoài"] == 20 * MIL and figures["b) Chi phí tiền lương, tiền công, phụ cấp, bảo hiểm bắt buộc"] == 0
    assert figures["Tổng chi phí hợp lý (2)"] == 140 * MIL == settlement["l10"]
    assert figures["3. Chênh lệch (3) = (1) - (2)"] == 60 * MIL
    assert figures[S2C_PIT] == 9 * MIL
    assert settlement["l09"] == figures["Tổng doanh thu (1)"]
    assert any("1 phiếu chi" in note for note in res.json()["notes"])
    assert [r["amount"] for r in rows_of(res, "DATA") if r["description"] == "Chi phí"] == [20 * MIL]


async def test_s2d_moving_average_issue_price_and_closing(client):
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=UNIT, stock=None)
    supplier = await create_supplier(client, shop["admin"])
    await create_receipt(client, shop["admin"], receipt_payload(supplier["id"], [line(product["id"], "10", 60 * MIL)]))
    await sell_at(client, shop, product, vn(8, 8), quantity="2")
    await create_receipt(client, shop["admin"], receipt_payload(supplier["id"], [line(product["id"], "10", 80 * MIL)]))
    start, end = _around_now()

    res = await get_book(client, shop["admin"], "S2D", start, end)
    (item,) = rows_of(res, "DATA")

    assert res.status_code == 200 and res.json()["column_source"] == "assumed"
    assert (item["opening_qty"], item["in_qty"], item["out_qty"], item["close_qty"]) == ("0.000", "20.000", "2.000", "18.000")
    # Moving average (owner decision): the sale of 2 is issued at 60M = the cost of goods sold; the second receipt
    # at 80M enters afterwards. Hand: closing = 8 x 60M + 10 x 80M = 1.280M.
    assert (item["in_value"], item["unit_price"]) == (1_400 * MIL, 60 * MIL)
    assert (item["out_value"], item["close_value"]) == (120 * MIL, 1_280 * MIL)
    assert rows_of(res, "TOTAL")[0]["close_value"] == 1_280 * MIL
    assert any("bình quân gia quyền di động" in note for note in res.json()["notes"])


async def test_s2d_opening_balance_comes_from_earlier_movements(client):
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=UNIT, stock=None)
    supplier = await create_supplier(client, shop["admin"])
    await create_receipt(client, shop["admin"], receipt_payload(supplier["id"], [line(product["id"], "10", 60 * MIL)]))
    tomorrow = (vn_date(utcnow()) + timedelta(days=1)).isoformat()

    res = await get_book(client, shop["admin"], "S2D", tomorrow, tomorrow)
    (item,) = rows_of(res, "DATA")

    assert (item["opening_qty"], item["opening_value"], item["in_qty"], item["out_qty"]) == ("10.000", 600 * MIL, "0.000", "0.000")
    assert (item["unit_price"], item["close_qty"], item["close_value"]) == (60 * MIL, "10.000", 600 * MIL)


async def test_s2e_closing_equals_account_balance(client):
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=UNIT, stock="10")
    await sell_at(client, shop, product, vn(8, 8), quantity="2")
    start, end = _around_now()
    tomorrow = (vn_date(utcnow()) + timedelta(days=1)).isoformat()
    (balance,) = (await db_execute("SELECT current_balance FROM accounts WHERE id = :a", a=shop["cash"]["id"]))[0]

    res = await get_book(client, shop["admin"], "S2E", start, end)
    later = await get_book(client, shop["admin"], "S2E", tomorrow, tomorrow)
    rows = res.json()["rows"]
    texts = [r["description"] for r in rows if r["row_type"] == "DATA"]

    assert balance == 300 * MIL
    assert rows[0]["row_type"] == "SECTION" and rows[0]["description"].startswith("Tiền mặt")
    assert [r["balance"] for r in rows if r["description"] == "Số dư cuối kỳ"] == [balance]
    assert any(t.startswith("Số dư đầu") for t in texts) and any(t.startswith("Thu tiền bán hàng") for t in texts)
    assert [r["balance"] for r in later.json()["rows"] if r["description"] == "Số dư đầu kỳ"] == [balance]
    assert rows_of(later, "DATA") == []


async def test_bk_stk_lists_bank_accounts_only_for_this_store(client):
    shop = await shop_with_cash(client)
    other = await shop_with_cash(client)
    await db_execute("UPDATE accounts SET account_holder = 'Nguyen Van A' WHERE id = :a", a=shop["bank"]["id"])

    res = await get_book(client, shop["admin"], "BK-STK")
    rows = rows_of(res, "DATA")
    other_rows = rows_of(await get_book(client, other["admin"], "BK_STK"), "DATA")

    assert res.status_code == 200 and res.json()["column_source"] == "assumed"
    assert len(rows) == 1 and rows[0]["holder"] == "Nguyen Van A" and rows[0]["status"] == "Khai lần đầu"
    assert rows[0]["account_number"] and rows[0]["account_number"] != other_rows[0]["account_number"]
    assert [c["ref"] for c in res.json()["columns"]] == ["[03]", "[04]", "[05]", "[06]", "[07]", "[08]", "[09]"]


async def _insert_item(store_id: str, name: str, quantity: str, unit_value: int, kind: str, day: str = "2025-12-31"):
    await db_execute(
        "INSERT INTO tax_opening_inventory_items (id, store_id, as_of_date, item_name, unit, quantity, unit_value, type) "
        "VALUES (:id, :s, :d, :n, 'kg', :q, :v, :t)", id=str(uuid.uuid4()), s=store_id, d=date.fromisoformat(day), n=name, q=Decimal(quantity),
        v=unit_value, t=kind)


async def test_bk_htk_totals_and_one_time_note(client):
    shop = await shop_with_cash(client)
    other = await shop_with_cash(client)
    await _insert_item(shop["store_id"], "Gạo", "10.500", 20_000, "INVENTORY")
    await _insert_item(shop["store_id"], "Đường", "5.000", 1_000, "INVENTORY")
    await _insert_item(shop["store_id"], "Máy in", "1.000", 3_000_000, "MACHINE")
    await _insert_item(other["store_id"], "Hàng lạ", "1.000", 999, "INVENTORY")

    res = await get_book(client, shop["admin"], "BK_HTK", "2025-12-31", "2025-12-31")
    subtotals = [(r["quantity"], r["value"]) for r in rows_of(res, "SUBTOTAL")]
    (grand,) = rows_of(res, "TOTAL")

    values = {r["description"]: r["value"] for r in rows_of(res, "DATA")}               # no order: collation-free
    assert values == {"Gạo": 210_000, "Đường": 5_000, "Máy in": 3_000_000}
    assert rows_of(res, "DATA")[-1]["description"] == "Máy in"                          # machines follow inventory
    assert subtotals == [("15.500", 215_000), ("1.000", 3_000_000)]
    assert (grand["quantity"], grand["value"]) == ("16.500", 3_215_000)
    assert any("một lần" in note and "Điều 18.4" in note for note in res.json()["notes"])


# Legacy PROFIT_BASED coverage: the method is off by default (spec 16 point 51), these tests need it on.
import pytest as _pytest  # noqa: E402

pytestmark = _pytest.mark.usefixtures("profit_method_on")
