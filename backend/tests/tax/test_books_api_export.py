"""S7: access matrix, range validation, xlsx output (headers, numbers, injection, truncation) and the declaration export."""
import io
import uuid
from datetime import date
from decimal import Decimal

import pytest
from openpyxl import load_workbook

import app.modules.tax.api.books_controller as books_controller
from app.core.config import settings
from tests.helpers import db_execute, ready_staff, register_store
from tests.tax.books_helpers import MIL, get_book, seed_seven_invoices, sheet_cells
from tests.tax.declaration_api_helpers import (
    DECL, JAN_10, PERCENT, PROFIT, body, clock, create, draft_and_finalize, freeze_clock, put_profile, quarter,
    seed_case_d,
)
from tests.tax.source_helpers import shop_with_cash

__all__ = ["clock"]
XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
NOT_A_FORM = "Bảng đối chiếu, không phải mẫu nộp thuế"


def _rows(res) -> list[tuple]:
    return list(load_workbook(io.BytesIO(res.content)).worksheets[0].iter_rows(values_only=True))


async def _export(client, headers: dict, declaration_id: str, **params):
    return await client.get(f"{DECL}/{declaration_id}/export", headers=headers, params=params or {"format": "xlsx"})


# ------------------------------------------------------------------ access
@pytest.mark.parametrize("role", ["MANAGER", "STAFF"])
async def test_role_without_flag_is_denied(client, role):
    owner = await register_store(client)
    staff = await ready_staff(client, owner["headers"], role=role)

    books = await get_book(client, staff["headers"], "S1A", "2026-01-01", "2026-01-31")
    export = await _export(client, staff["headers"], str(uuid.uuid4()))

    assert books.status_code == export.status_code == 403
    assert books.json()["code"] == export.json()["code"] == "PERMISSION_DENIED"


@pytest.mark.parametrize("flag", ["tax.view", "tax.manage"])
async def test_delegated_flag_reads_books_and_export(client, flag):
    owner = await register_store(client)
    staff = await ready_staff(client, owner["headers"], role="STAFF", permissions={"grant": [flag]})
    await put_profile(client, {"admin": owner["headers"]}, PERCENT)
    made = await create(client, owner["headers"], quarter(1))

    assert (await get_book(client, staff["headers"], "S1A", "2026-01-01", "2026-01-31")).status_code == 200
    assert (await _export(client, staff["headers"], made.json()["id"])).status_code == 200


async def test_missing_token_is_401(client):
    assert (await client.get("/api/v1/tax/books/S1A")).status_code == 401


async def test_expired_subscription_can_still_export(client, monkeypatch):
    monkeypatch.setattr(settings, "ENFORCE_SUBSCRIPTION_READ_ONLY", True)
    owner = await register_store(client)
    await put_profile(client, {"admin": owner["headers"]}, PERCENT)
    made = await create(client, owner["headers"], quarter(1))
    await db_execute("UPDATE store_subscriptions SET status = 'EXPIRED' WHERE store_id = :s", s=owner["store_id"])

    assert (await get_book(client, owner["headers"], "S1A", "2026-01-01", "2026-01-31")).status_code == 200
    assert (await _export(client, owner["headers"], made.json()["id"])).status_code == 200


async def test_export_of_another_store_declaration_is_404(client):
    one, two = await shop_with_cash(client), await shop_with_cash(client)
    await put_profile(client, one, PERCENT)
    made = await create(client, one["admin"], quarter(1))

    res = await _export(client, two["admin"], made.json()["id"])

    assert res.status_code == 404
    assert (await _export(client, two["admin"], str(uuid.uuid4()))).status_code == 404


# ------------------------------------------------------------------ validation
@pytest.mark.parametrize("code, start, end", [
    ("S1A", None, "2026-01-31"), ("S1A", "2026-01-01", None), ("S1A", "2026-02-01", "2026-01-01"),
    ("S1A", "2026-01-01", "2027-01-02"), ("S9Z", "2026-01-01", "2026-01-31"), ("S1A", "not-a-date", "2026-01-31"),
])
async def test_bad_request_is_400(client, code, start, end):
    shop = await shop_with_cash(client)

    res = await get_book(client, shop["admin"], code, start, end)

    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"


async def test_range_of_366_days_is_allowed_and_format_is_checked(client):
    shop = await shop_with_cash(client)

    assert (await get_book(client, shop["admin"], "S1A", "2026-01-01", "2027-01-01")).status_code == 200
    assert (await get_book(client, shop["admin"], "S1A", "2026-01-01", "2026-01-31", format="pdf")).status_code == 400
    await put_profile(client, shop, PERCENT)
    made = await create(client, shop["admin"], quarter(1))
    assert (await _export(client, shop["admin"], made.json()["id"], format="csv")).status_code == 400


# ------------------------------------------------------------------ xlsx books
async def test_s1a_xlsx_opens_with_title_and_numbers(client):
    shop, _ = await seed_seven_invoices(client)

    res = await get_book(client, shop["admin"], "S1A", "2026-04-01", "2026-06-30", format="xlsx")
    cells = sheet_cells(res)

    assert res.status_code == 200 and res.headers["content-type"].startswith(XLSX)
    assert "attachment" in res.headers["content-disposition"] and ".xlsx" in res.headers["content-disposition"]
    # layout of the state form (Thông tư 152/2025/TT-BTC): identity block, form number, title, period, column header
    assert any(isinstance(c, str) and c.startswith("HỘ, CÁ NHÂN KINH DOANH:") for c in cells)
    assert any(isinstance(c, str) and c.startswith("Mẫu số S1a-HKD") for c in cells)
    assert "SỔ CHI TIẾT DOANH THU BÁN HÀNG HÓA, DỊCH VỤ" in cells
    assert "Kỳ kê khai: từ ngày 01/04/2026 đến ngày 30/06/2026" in cells
    assert ["Ngày tháng", "Giao dịch", "Số tiền"] == [c for c in cells if c in ("Ngày tháng", "Giao dịch", "Số tiền")]
    assert 600 * MIL in cells and cells.count(200 * MIL) == 2 and "05/05/2026" in cells
    assert "Tổng cộng" in cells
    assert any(isinstance(c, str) and c.startswith("(Ký, ghi rõ họ tên") for c in cells)


async def test_text_that_looks_like_a_formula_is_escaped(client):
    shop = await shop_with_cash(client)
    await db_execute(
        "INSERT INTO tax_opening_inventory_items (id, store_id, as_of_date, item_name, quantity, unit_value, type) "
        "VALUES (:id, :s, :d, '=1+1', :q, 1000, 'INVENTORY')", id=str(uuid.uuid4()), s=shop["store_id"],
        d=date(2025, 12, 31), q=Decimal("2"))

    res = await get_book(client, shop["admin"], "BK_HTK", "2025-12-31", "2025-12-31", format="xlsx")
    sheet = load_workbook(io.BytesIO(res.content)).worksheets[0]
    values = [c.value for row in sheet.iter_rows() for c in row if c.value is not None]
    formulas = [c for row in sheet.iter_rows() for c in row if c.data_type == "f"]
    cell = next(c for row in sheet.iter_rows() for c in row if c.value == "=1+1")

    # the text keeps its exact value but is a string with the quote-prefix style, so no spreadsheet evaluates it
    assert "=1+1" in values and formulas == []
    assert cell.data_type == "s" and cell.quotePrefix


async def test_xlsx_flags_truncation(client, monkeypatch):
    shop, _ = await seed_seven_invoices(client)
    monkeypatch.setattr(books_controller, "MAX_XLSX_ROWS", 2)

    res = await get_book(client, shop["admin"], "S1A", "2026-04-01", "2026-06-30", format="xlsx")
    cells = sheet_cells(res)

    assert any(isinstance(c, str) and c.startswith("DỮ LIỆU BỊ CẮT") for c in cells)
    assert 600 * MIL in cells


# ------------------------------------------------------------------ declaration export
async def test_draft_export_is_marked_and_finalized_export_is_not(client):
    shop, _ = await seed_seven_invoices(client)
    await put_profile(client, shop, PERCENT)
    draft = (await create(client, shop["admin"], quarter(3))).json()
    final = await draft_and_finalize(client, shop, quarter(2))

    draft_cells = sheet_cells(await _export(client, shop["admin"], draft["id"]))
    final_res = await _export(client, shop["admin"], final["id"])
    final_cells = sheet_cells(final_res)

    assert final_res.status_code == 200 and final_res.headers["content-type"].startswith(XLSX)
    assert any(isinstance(c, str) and c.startswith("BẢN NHÁP") for c in draft_cells)
    assert not any(isinstance(c, str) and "BẢN NHÁP" in c for c in final_cells)
    for cells, declaration, period in ((draft_cells, draft, "Kỳ: Quý 3 2026"), (final_cells, final, "Kỳ: Quý 2 2026")):
        assert NOT_A_FORM in cells and f"inputs_hash: {declaration['inputs_hash']}" in cells
        assert any(isinstance(c, str) and c.startswith("engine_version: m11-engine") for c in cells)
        assert "Bộ luật: HKD_2026_V1" in cells and period in cells
    assert "Trạng thái: Đã chốt (bổ sung lần 0)" in final_cells
    assert "Trạng thái: Bản nháp (bổ sung lần 0)" in draft_cells


async def test_quarter_export_has_cumulative_and_period_figures(client):
    shop, _ = await seed_seven_invoices(client)
    await put_profile(client, shop, PERCENT)
    final = await draft_and_finalize(client, shop, quarter(3))

    rows = {r[0]: r[2] for r in _rows(await _export(client, shop["admin"], final["id"])) if r[0]}

    assert rows["Q3.revenue_cum"] == 1_600 * MIL and rows["Q3.revenue_period"] == 500 * MIL
    assert rows["Q3.vat_cum"] == final["result"]["quarters"][2]["vat_cum"]
    assert rows["DISTRIBUTION.revenue_cum"] == 1_600 * MIL


@pytest.mark.usefixtures("profit_method_on")
async def test_settlement_export_lists_lines_and_marks_13a_internal(client, monkeypatch):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PROFIT)
    await seed_case_d(client, shop)
    freeze_clock(monkeypatch, JAN_10)
    made = (await create(client, shop["admin"], body("ANNUAL_SETTLEMENT", pit_provisional_paid=0))).json()

    rows = _rows(await _export(client, shop["admin"], made["id"]))
    by_code = {r[0]: r for r in rows if r[0]}

    assert by_code["[09]"][2] == 3_000_000_000 and by_code["[10]"][2] == 2_400_000_000
    assert by_code["[10a]"][2] == 2_000_000_000 and by_code["[10d]"][2] == 400_000_000
    assert by_code["[12]"][2] == "15%" and by_code["[13]"][2] == made["result"]["settlement"]["l13"]
    assert "nội bộ" in by_code["[13a]"][3]
    assert all(code in by_code for code in ("[11]", "[14]", "[15]", "[16]", "[17]", "[18]", "[19]", "[20]"))
    assert any(r[0] and str(r[0]).startswith("BẢN NHÁP") for r in rows)


@pytest.mark.parametrize("value, expected", [
    ("=1+1", "=1+1"), ("a\x07b\x1fc", "abc"), ("\x07=cmd", "=cmd"), ("Gạo\t", "Gạo\t"), ("\x00\x0b\x0c", ""),
    ("a￾b￿c", "abc"), ("x\ud800y\udfffz", "xyz"),
    (-5, -5), (None, None),
])
def test_safe_text_drops_only_forbidden_control_characters(value, expected):
    from app.modules.tax.books.xlsx import safe_text

    assert safe_text(value) == expected


@pytest.mark.parametrize("value, flagged", [
    ("=1+1", True), ("+cmd", True), ("-1", True), ("@SUM(A1)", True), ("\t=x", True), ("\r=x", True),
    ("Gạo", False), ("a=b", False), ("", False), (-5, False), (None, False),
])
def test_looks_like_formula_flags_only_formula_prefixes(value, flagged):
    from app.modules.tax.books.xlsx import looks_like_formula

    assert looks_like_formula(value) is flagged
