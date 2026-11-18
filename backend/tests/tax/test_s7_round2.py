"""S7 review round: gates by book, cut rows keep exact totals, combo, many industries, no rule set, Excel limits.

Hand figures come from the spec and the owner decisions of the round (see the module docstrings of `books/s2d.py` and
`books/revenue_blocks.py`). Pure label-table tests need no database.
"""
import io
import threading
from datetime import timedelta

import pytest
from openpyxl import load_workbook

import app.modules.tax.api.books_controller as books_controller
from app.db.enum import AccountStatus, AccountTxnType, AccountType, DeclarationStatus, PitExpenseGroup
from app.modules.tax.books import bk_forms, declaration_sheet, s2e
from app.modules.tax.books.codes import BookCode, BookFormat, RowType
from app.modules.tax.books.common import EXPENSE_GROUP_LABELS, money_text
from app.modules.tax.books.registry import BALANCE_BOOKS, LOADERS, PRODUCT_WRITE_BOOKS
from app.modules.tax.books.warning_labels import WARNING_LABELS
from app.modules.tax.books.xlsx import SheetSpec, render
from app.modules.tax.engine.codes import WarningCode
from app.modules.tax.service.codes import ServiceWarningCode
from app.services.ledger import utcnow, vn_date
from tests.helpers import db_execute, ready_staff, register_store
from tests.m3_helpers import create_account, create_receipt, create_supplier, line, receipt_payload
from tests.pos.pos_helpers import make_combo
from tests.tax.books_helpers import get_book, rows_of, total_of
from tests.tax.declaration_api_helpers import DECL, JAN_10, PERCENT, PROFIT, body, clock, create, freeze_clock, preview, \
    put_profile, quarter
from tests.tax.source_helpers import make_category, make_product, sell_at, shop_with_cash, spend, void_expense, vn

__all__ = ["clock"]
M = 1_000_000
ALL_CODES = tuple(BookCode)
PERIOD_CODES = tuple(c for c in BookCode if c not in (BookCode.BK_STK, BookCode.BK_HTK))
XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
REF = "(tham khảo, chưa xét ngưỡng miễn thuế 1 tỷ, khoản trừ và giảm thuế)"


async def _get(client, headers, code: BookCode, fmt: str | None = None, **query):
    extra = {"format": fmt} if fmt else {}
    if code in PERIOD_CODES:
        return await get_book(client, headers, code.value, "2026-01-01", "2026-12-31", **extra, **query)
    return await get_book(client, headers, code.value, **extra, **query)


def _figures(res) -> dict:
    return {r["description"]: r.get("amount") for r in res.json()["rows"] if r["row_type"] in ("SUBTOTAL", "TOTAL")}


def _around_now() -> tuple[str, str]:
    today = vn_date(utcnow())
    return (today - timedelta(days=1)).isoformat(), (today + timedelta(days=1)).isoformat()


# ------------------------------------------------------------------------------------------ label tables (no DB)
def test_label_tables_cover_every_enum_value():
    assert set(s2e.TXN_LABELS) == set(AccountTxnType)
    assert set(s2e.GROUP_TITLES) == set(AccountType)
    assert set(bk_forms.ACCOUNT_STATUS_LABELS) == set(AccountStatus)
    assert set(EXPENSE_GROUP_LABELS) == set(PitExpenseGroup) - {PitExpenseGroup.NONE}
    assert set(declaration_sheet.GROUP_CODES) == set(PitExpenseGroup) - {PitExpenseGroup.NONE}
    assert set(declaration_sheet.STATUS_TEXT) == set(DeclarationStatus)
    assert set(WARNING_LABELS) == set(WarningCode) | set(ServiceWarningCode)
    assert all(label.strip() for label in WARNING_LABELS.values())


def test_registry_and_enums_are_complete():
    assert set(LOADERS) == set(BookCode)
    assert {f.value for f in BookFormat} == {"json", "xlsx"}
    assert {r.value for r in RowType} == {"DATA", "SECTION", "SUBTOTAL", "TOTAL"}
    assert BALANCE_BOOKS == {BookCode.S2E, BookCode.BK_STK} and PRODUCT_WRITE_BOOKS == {BookCode.S2D, BookCode.BK_HTK}


@pytest.mark.parametrize("amount, text", [(0, "0"), (999, "999"), (6_000_000, "6.000.000"), (-1_234_567, "-1.234.567")])
def test_money_text_uses_dots(amount, text):
    assert money_text(amount) == text


def test_render_drops_control_characters_in_every_part_of_the_sheet():
    spec = SheetSpec("Do\x07i\x1fchieu", ["Tiêu\x07đề", "=cmd\x1f"], ["Cột\x07"], [None],
                     [(["Giá\x0btrị", ], False)], ["Ghi\x00chú"])

    sheet = load_workbook(io.BytesIO(render(spec))).worksheets[0]
    values = [c.value for row in sheet.iter_rows() for c in row if c.value is not None]

    assert sheet.title == "Doichieu"
    assert values == ["Tiêuđề", "=cmd", "Cột", "Giátrị", "Ghichú"]


# ------------------------------------------------------------------------------------------ permission gates
async def _delegate(client, owner, role: str, grant=(), revoke=()):
    staff = await ready_staff(client, owner["headers"], role=role, permissions={"grant": list(grant),
                                                                                "revoke": list(revoke)})
    return staff["headers"]


@pytest.mark.parametrize("fmt", [None, "xlsx"])
async def test_staff_with_tax_view_is_denied_balance_and_stock_books_but_reads_the_rest(client, fmt):
    owner = await register_store(client)
    headers = await _delegate(client, owner, "STAFF", ["tax.view"])

    for code in ALL_CODES:
        res = await _get(client, headers, code, fmt)
        if code in BALANCE_BOOKS | PRODUCT_WRITE_BOOKS:
            assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED", (code, fmt)
            assert not res.content.startswith(b"PK")
        else:
            assert res.status_code == 200, (code, fmt, res.text[:200])


async def test_the_matching_flag_opens_each_gated_book_but_a_staff_never_sees_balances(client):
    owner = await register_store(client)
    stock_staff = await _delegate(client, owner, "STAFF", ["tax.view", "product.write"])
    cash_staff = await _delegate(client, owner, "STAFF", ["tax.view", "cashbook.write"])
    manager = await _delegate(client, owner, "MANAGER", ["tax.view"])
    no_stock_manager = await _delegate(client, owner, "MANAGER", ["tax.view"], revoke=["product.write"])

    for code in PRODUCT_WRITE_BOOKS:                                                    # S2D and BK_HTK
        for fmt in (None, "xlsx"):
            assert (await _get(client, stock_staff, code, fmt)).status_code == 200, (code, fmt)
    assert (await _get(client, stock_staff, BookCode.S2E)).status_code == 403
    assert (await _get(client, cash_staff, BookCode.S2E)).status_code == 403          # cashbook.write is not enough
    assert (await _get(client, cash_staff, BookCode.BK_STK)).status_code == 403
    for code in (BookCode.S2D, BookCode.S2E, BookCode.BK_STK):                          # MANAGER: balances and stock
        for fmt in (None, "xlsx"):
            assert (await _get(client, manager, code, fmt)).status_code == 200, (code, fmt)
    for code in PRODUCT_WRITE_BOOKS:
        assert (await _get(client, no_stock_manager, code)).status_code == 403, code
    assert (await _get(client, no_stock_manager, BookCode.S2E)).status_code == 200


async def test_the_gate_answers_before_the_period_is_validated(client):
    owner = await register_store(client)
    headers = await _delegate(client, owner, "STAFF", ["tax.view"])

    res = await get_book(client, headers, "S2E")                                         # no from/to at all

    assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED"
    assert (await get_book(client, owner["headers"], "S2E")).status_code == 400          # the owner gets the 400


# ------------------------------------------------------------------------------------------ store isolation
async def test_s2d_and_s2e_of_one_store_never_show_the_other_store(client):
    one, two = await shop_with_cash(client), await shop_with_cash(client, opening=777_000)
    p1 = await make_product(client, one["admin"], price=100_000, stock="5", purchase_price=40_000)
    p2 = await make_product(client, two["admin"], price=900_000, stock="9", purchase_price=300_000)
    await sell_at(client, two, p2, vn(5, 5))
    start, end = _around_now()

    stock = await get_book(client, one["admin"], "S2D", start, end)
    cash = await get_book(client, one["admin"], "S2E", start, end)

    assert [r["sku"] for r in rows_of(stock, "DATA")] == [p1["sku"]]
    assert p2["name"] not in stock.text and p2["sku"] not in stock.text
    assert two["cash"]["name"] not in cash.text and "777.000" not in cash.text
    assert all(r.get("balance") != 777_000 for r in cash.json()["rows"])
    other = await get_book(client, two["admin"], "S2D", start, end)
    assert [r["sku"] for r in rows_of(other, "DATA")] == [p2["sku"]] and p1["sku"] not in other.text


# ------------------------------------------------------------------------------------------ cut rows, exact totals
async def test_s2c_totals_are_exact_when_the_listed_rows_are_cut(client):
    shop = await shop_with_cash(client)
    products = [await make_product(client, shop["admin"], price=100_000, stock="9", purchase_price=40_000)
                for _ in range(2)]
    for day, product in enumerate(products, start=5):
        await sell_at(client, shop, product, vn(5, day), quantity="2")                   # revenue 400k, COGS 160k
    bank = await create_account(client, shop["admin"], account_type="BANK", opening_balance=100 * M)
    category = await make_category(client, shop)
    await spend(client, shop, category, 20 * M, account=bank, when=vn(6, 1), group="D")
    await spend(client, shop, category, 10 * M, account=bank, when=vn(6, 2), group="D")

    full = await get_book(client, shop["admin"], "S2C", "2026-01-01", "2026-12-31", limit=1000)
    cut = await get_book(client, shop["admin"], "S2C", "2026-01-01", "2026-12-31", limit=1)

    assert full.json()["truncated"] is False and cut.json()["truncated"] is True
    assert _figures(cut) == _figures(full)                                               # every figure, not only totals
    assert _figures(cut)["Tổng doanh thu (1)"] == 400_000
    assert _figures(cut)["d) Chi phí dịch vụ mua ngoài"] == 30 * M
    assert len(rows_of(cut, "DATA")) < len(rows_of(full, "DATA"))


async def test_s2d_totals_are_exact_when_the_listed_rows_are_cut(client):
    shop = await shop_with_cash(client)
    supplier = await create_supplier(client, shop["admin"])
    for qty, cost in (("5", 100_000), ("3", 200_000)):                       # receipts carry the purchase cost
        product = await make_product(client, shop["admin"], price=100_000, stock=None)
        await create_receipt(client, shop["admin"], receipt_payload(supplier["id"], [line(product["id"], qty, cost)]))
    start, end = _around_now()

    full = await get_book(client, shop["admin"], "S2D", start, end, limit=1000)
    cut = await get_book(client, shop["admin"], "S2D", start, end, limit=1)

    assert len(rows_of(full, "DATA")) == 2 and len(rows_of(cut, "DATA")) == 1
    assert cut.json()["truncated"] is True and full.json()["truncated"] is False
    assert rows_of(cut, "TOTAL") == rows_of(full, "TOTAL")                               # totals add ALL products
    (total,) = rows_of(full, "TOTAL")
    assert total["close_value"] == sum(r["close_value"] for r in rows_of(full, "DATA"))
    assert total["close_value"] == 5 * 100_000 + 3 * 200_000                             # hand: 1.100.000


async def test_s2e_totals_are_exact_when_the_listed_entries_are_cut(client):
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=200_000, stock="9")
    for day in (5, 6):
        await sell_at(client, shop, product, vn(5, day))
    (balance,) = (await db_execute("SELECT current_balance FROM accounts WHERE id = :a", a=shop["cash"]["id"]))[0]
    start, end = _around_now()

    cut = await get_book(client, shop["admin"], "S2E", start, end, limit=1)
    by = {r["description"]: r for r in cut.json()["rows"] if r["row_type"] in ("SUBTOTAL", "TOTAL")}

    assert cut.json()["truncated"] is True and len(rows_of(cut, "DATA")) == 1
    assert by["Số dư cuối kỳ"]["balance"] == balance == 100_400_000
    assert by["Tổng thu / gửi vào trong kỳ"]["in_amount"] == 100_400_000                # opening 100M + 2 sales of 200k


# ------------------------------------------------------------------------------------------ combo, industries
async def test_combo_parent_is_left_out_of_s1a_s2c_and_the_cost_of_goods(client):
    shop = await shop_with_cash(client)
    a = await make_product(client, shop["admin"], price=100_000, stock="20", purchase_price=40_000)
    b = await make_product(client, shop["admin"], price=150_000, stock="20", purchase_price=60_000)
    combo = await make_combo(client, shop["admin"], 240_000, [(a, "1"), (b, "1")])
    await sell_at(client, shop, combo, vn(5, 5))

    s1a = await get_book(client, shop["admin"], "S1A", "2026-05-05", "2026-05-05")
    s2c = await get_book(client, shop["admin"], "S2C", "2026-05-05", "2026-05-05")
    cogs = [r["amount"] for r in rows_of(s2c, "DATA") if r["description"].startswith("Giá vốn hàng bán")]

    assert total_of(s1a) == 240_000 and [r["amount"] for r in rows_of(s1a, "DATA")] == [240_000]   # not 240k + 250k
    assert _figures(s2c)["Tổng doanh thu (1)"] == 240_000
    assert cogs == [100_000]                                                             # 40k + 60k of the components
    assert _figures(s2c)["a) Chi phí nguyên liệu, vật liệu, nhiên liệu, năng lượng, hàng hóa"] == 100_000


async def test_two_industries_get_their_own_block_rate_and_reference_tax(client):
    shop = await shop_with_cash(client)
    goods = await make_product(client, shop["admin"], price=100_000, stock="5")
    service = await make_product(client, shop["admin"], price=200_000, stock="5",
                                 tax_category_code="SERVICES_CONSTRUCTION")
    await sell_at(client, shop, goods, vn(5, 5))
    await sell_at(client, shop, service, vn(5, 6))

    s2a = await get_book(client, shop["admin"], "S2A", "2026-05-01", "2026-05-31")
    s2b = await get_book(client, shop["admin"], "S2B", "2026-05-01", "2026-05-31")
    sections = [r["description"] for r in s2a.json()["rows"] if r["row_type"] == "SECTION"]
    vat_lines = [r["amount"] for r in s2a.json()["rows"] if r["description"] == f"Thuế GTGT tính theo tỷ lệ {REF}"]
    pit_lines = [r["amount"] for r in s2a.json()["rows"] if r["description"] == f"Thuế TNCN tính theo tỷ lệ {REF}"]

    assert len(sections) == 2 and "GTGT 1%, TNCN 0.5%" in sections[0] and "GTGT 5%, TNCN 2%" in sections[1]
    assert vat_lines == [1_000, 10_000] and pit_lines == [500, 4_000]                    # hand: 100k x 1%, 200k x 5% ...
    assert _figures(s2a)[f"Tổng thuế GTGT tính theo tỷ lệ {REF}"] == 11_000
    assert _figures(s2a)[f"Tổng thuế TNCN tính theo tỷ lệ {REF}"] == 4_500
    assert _figures(s2b)[f"Tổng thuế GTGT tính theo tỷ lệ {REF}"] == 11_000
    assert [r["amount"] for r in rows_of(await get_book(client, shop["admin"], "S1A", "2026-05-01", "2026-05-31"),
                                         "DATA")] == [100_000, 200_000]


# ------------------------------------------------------------------------------------------ no rule set
@pytest.mark.parametrize("code", ["S2A", "S2B", "S2C"])
async def test_a_period_without_rule_set_builds_the_book_without_tax_lines(client, code):
    shop = await shop_with_cash(client)
    category = await make_category(client, shop)
    await spend(client, shop, category, 6 * M, when=vn(5, 5, year=2020), group="D")      # cash 6M, dated 2020

    res = await get_book(client, shop["admin"], code, "2020-01-01", "2020-12-31")
    labels = [r["description"] for r in res.json()["rows"] if "description" in r]

    assert res.status_code == 200
    assert any("Chưa có thuế suất cho kỳ này" in note for note in res.json()["notes"])
    assert not any("Thuế GTGT" in x or "Thuế TNCN" in x for x in labels)
    if code == "S2C":                                   # the cash limit needs the rule set, so it is not applied
        assert [r["amount"] for r in rows_of(res, "DATA") if r["description"] == "Chi phí"] == [6 * M]
        assert any("không dùng tiền mặt" in note for note in res.json()["notes"])


# ------------------------------------------------------------------------------------------ S2c eligibility parity
async def test_s2c_expense_rules_match_the_settlement_for_every_exclusion_reason(client, monkeypatch):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PROFIT)
    bank = await create_account(client, shop["admin"], account_type="BANK", opening_balance=100 * M)
    deductible, plain = await make_category(client, shop), await make_category(client, shop, deductible=False)
    await spend(client, shop, deductible, 20 * M, account=bank, when=vn(6, 1), group="D")           # counted
    await spend(client, shop, deductible, 4 * M, when=vn(6, 2), group="B")                          # cash < 5M: counted
    await spend(client, shop, deductible, 6 * M, when=vn(6, 3), group="E")                          # cash >= 5M
    await spend(client, shop, deductible, 3 * M, account=bank, when=vn(6, 4), group="C",
                document=("NONE", None))                                                            # no document
    await spend(client, shop, deductible, 2 * M, account=bank, when=vn(6, 5), group="NONE")         # no group
    await spend(client, shop, plain, 1 * M, account=bank, when=vn(6, 6), group="D")                 # category not deductible
    await void_expense(client, shop, await spend(client, shop, deductible, 5 * M, account=bank, when=vn(6, 7),
                                                 group="D"))                                        # voided
    freeze_clock(monkeypatch, JAN_10)

    book = await get_book(client, shop["admin"], "S2C", "2026-01-01", "2026-12-31")
    st = (await preview(client, shop["admin"], body("ANNUAL_SETTLEMENT"))).json()
    groups = st["result"]["settlement"]["l10_groups"]
    excluded = next(w for w in st["warnings"] if w["code"] == "EXPENSES_EXCLUDED")

    assert (groups["B"], groups["C"], groups["D"], groups["E"]) == (4 * M, 0, 20 * M, 0)
    for key, group in (("b) Chi phí tiền lương, tiền công, phụ cấp, bảo hiểm bắt buộc", "B"),
                       ("c) Chi phí khấu hao tài sản cố định", "C"), ("d) Chi phí dịch vụ mua ngoài", "D"),
                       ("e) Các khoản chi khác phục vụ trực tiếp hoạt động kinh doanh", "E")):
        assert _figures(book)[key] == groups[group], key
    assert excluded["params"]["count"] == "5"
    note = next(n for n in book.json()["notes"] if "không đủ điều kiện" in n)
    assert note.startswith("5 phiếu chi (17.000.000 đồng)")                              # 6M + 3M + 2M + 1M + 5M, dots


# ------------------------------------------------------------------------------------------ BK-STK status
async def test_bk_stk_marks_an_inactive_account_as_stopped(client):
    shop = await shop_with_cash(client)
    await db_execute("UPDATE accounts SET status = 'INACTIVE' WHERE id = :a", a=shop["bank"]["id"])

    (row,) = rows_of(await get_book(client, shop["admin"], "BK_STK"), "DATA")

    assert row["status"] == "Ngừng hoạt động"


# ------------------------------------------------------------------------------------------ response and limits
async def test_book_and_export_responses_are_never_cached(client):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    made = (await create(client, shop["admin"], quarter(1))).json()

    for code in ALL_CODES:
        for fmt in (None, "xlsx"):
            res = await _get(client, shop["admin"], code, fmt)
            assert res.status_code == 200 and res.headers["cache-control"] == "no-store", (code, fmt)
    export = await client.get(f"{DECL}/{made['id']}/export", headers=shop["admin"])
    assert export.status_code == 200 and export.headers["cache-control"] == "no-store"
    assert export.headers["content-type"].startswith(XLSX) and int(export.headers["content-length"]) == len(export.content)


async def test_the_workbook_is_built_in_a_worker_thread(client, monkeypatch):
    shop = await shop_with_cash(client)
    seen = []

    def spy(spec):
        seen.append(threading.current_thread() is not threading.main_thread())
        return render(spec)

    monkeypatch.setattr(books_controller, "render", spy)

    res = await _get(client, shop["admin"], BookCode.S1A, "xlsx")

    assert res.status_code == 200 and seen == [True]


async def test_too_many_exports_get_429_and_the_slot_is_released(client, monkeypatch):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    made = (await create(client, shop["admin"], quarter(1))).json()

    monkeypatch.setattr(books_controller, "MAX_CONCURRENT_XLSX", 0)
    book = await _get(client, shop["admin"], BookCode.S1A, "xlsx")
    export = await client.get(f"{DECL}/{made['id']}/export", headers=shop["admin"])
    as_json = await _get(client, shop["admin"], BookCode.S1A)

    assert book.status_code == export.status_code == 429
    assert book.json()["code"] == export.json()["code"] == "RATE_LIMITED" and not book.content.startswith(b"PK")
    assert as_json.status_code == 200                                                    # JSON is not limited

    monkeypatch.setattr(books_controller, "MAX_CONCURRENT_XLSX", 1)
    for _ in range(2):                                                                   # slot freed after each request
        assert (await _get(client, shop["admin"], BookCode.S1A, "xlsx")).status_code == 200
    missing = await client.get(f"{DECL}/{'0' * 8}-0000-0000-0000-{'0' * 12}/export", headers=shop["admin"])
    assert missing.status_code == 404
    assert (await _get(client, shop["admin"], BookCode.S2A, "xlsx")).status_code == 200  # a 404 freed it too
    assert books_controller._running_xlsx == 0



async def test_one_export_per_store_at_a_time_while_other_stores_still_export(client, monkeypatch):
    import uuid
    one, two = await shop_with_cash(client), await shop_with_cash(client)
    monkeypatch.setattr(books_controller, "_running_by_store", {uuid.UUID(str(one["store_id"])): 1})

    again = await _get(client, one["admin"], BookCode.S1A, "xlsx")
    other = await _get(client, two["admin"], BookCode.S1A, "xlsx")
    as_json = await _get(client, one["admin"], BookCode.S1A)

    assert again.status_code == 429 and again.json()["code"] == "RATE_LIMITED"
    assert other.status_code == 200 and other.content[:2] == b"PK"        # store B is not affected
    assert as_json.status_code == 200
    assert books_controller._running_xlsx == 0


async def test_both_counters_return_to_zero_when_building_the_workbook_fails(client, monkeypatch):
    shop = await shop_with_cash(client)

    def broken(spec):
        raise RuntimeError("boom")

    monkeypatch.setattr(books_controller, "render", broken)
    with pytest.raises(RuntimeError):
        await _get(client, shop["admin"], BookCode.S1A, "xlsx")

    assert books_controller._running_xlsx == 0 and books_controller._running_by_store == {}
    monkeypatch.undo()
    assert (await _get(client, shop["admin"], BookCode.S1A, "xlsx")).status_code == 200


# Legacy PROFIT_BASED coverage: the method is off by default (spec 16 point 51), these tests need it on.
import pytest as _pytest  # noqa: E402

pytestmark = _pytest.mark.usefixtures("profit_method_on")
