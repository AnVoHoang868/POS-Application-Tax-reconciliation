"""Word export of a quarterly declaration (state form 01/CNKD) and of the annual notice (01/TKN-CNKD):
`GET /tax/declarations/{id}/export?format=docx`."""
import io
import uuid
from types import SimpleNamespace

import pytest

from app.core.errors import AppError
from app.db.enum import DeclarationStatus
from app.modules.tax.engine.codes import PeriodType
from app.modules.tax.books.codes import OverpaidAction
from app.modules.tax.books.common import money_text
from app.modules.tax.books.declaration_form import declaration_form
from app.modules.tax.service.declaration_queries import has_paid_quarters, overpaid_of_year
from tests.tax.books_helpers import MIL, seed_seven_invoices
from tests.tax.declaration_api_helpers import (
    DECL, JAN_10, PERCENT, body, clock, create, draft_and_finalize, freeze_clock, put_profile, quarter, seed_case_b,
)
from tests.tax.source_helpers import make_product, sell_at, shop_with_cash, vn

docx = pytest.importorskip("docx")

__all__ = ["clock"]
DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
SUBMIT = {"submitted_at": "2026-12-15T05:00:00Z", "submission_ref": "HTKK-1"}


async def _export(client, headers: dict, declaration_id: str, **params):
    return await client.get(f"{DECL}/{declaration_id}/export", headers=headers, params=params or {"format": "docx"})


def _text(res) -> str:
    document = docx.Document(io.BytesIO(res.content))
    parts = [p.text for p in document.paragraphs]
    parts += [cell.text for table in document.tables for row in table.rows for cell in row.cells]
    return "\n".join(parts)


def _table_a(res) -> dict[str, list[str]]:
    """Rows of table A by their label in the second column: the cells from [11] to [17]."""
    table = next(t for t in docx.Document(io.BytesIO(res.content)).tables if "Nhóm ngành nghề" in t.rows[0].cells[1].text)
    return {row.cells[1].text.strip(): [c.text.strip() for c in row.cells[3:10]] for row in table.rows}


async def test_quarter_form_is_filled_with_the_stored_figures(client):
    shop, _ = await seed_seven_invoices(client)
    await put_profile(client, shop, PERCENT)
    final = await draft_and_finalize(client, shop, quarter(3))

    res = await _export(client, shop["admin"], final["id"])
    text, rows = _text(res), _table_a(res)

    assert res.status_code == 200 and res.headers["content-type"].startswith(DOCX)
    assert ".docx" in res.headers["content-disposition"] and res.headers["cache-control"] == "no-store"
    assert "☑ Hộ kinh doanh, cá nhân kinh doanh thuộc đối tượng nộp thuế TNCN trên doanh thu" in text
    assert "[01b] Quý 3 năm 2026" in text and "[02] Lần đầu: ☑" in text
    assert "BẢN NHÁP" not in text
    row = rows["Phân phối, cung cấp hàng hóa"]                       # [11] .. [17] of group (a)
    assert row[0] == money_text(500 * MIL) and row[3] == money_text(final["vat_payable"])
    assert row[6] == money_text(final["lines"][0]["pit_period"])
    assert rows["Tổng cộng"][0] == money_text(final["revenue_total"])
    assert rows["Số thuế còn phải nộp"][3] == money_text(final["vat_payable"])
    assert rows["Số thuế còn phải nộp"][6] == money_text(final["pit_payable"])
    assert "tiếp tục trừ 0 đồng" in text                            # revenue passed 1 billion in this quarter


async def test_form_keeps_the_sections_the_system_does_not_support_with_empty_samples(client):
    shop, _ = await seed_seven_invoices(client)
    await put_profile(client, shop, PERCENT)
    final = await draft_and_finalize(client, shop, quarter(3))

    text = _text(await _export(client, shop["admin"], final["id"]))

    assert "B. KÊ KHAI THUẾ TIÊU THỤ ĐẶC BIỆT" in text and "C. KÊ KHAI THUẾ TÀI NGUYÊN, BẢO VỆ MÔI TRƯỜNG" in text
    assert "Hàng hóa, dịch vụ A" not in text and "Tài nguyên C" not in text and "Khoáng sản" not in text.replace(
        "khai thác khoáng sản", "")
    assert "D. HỖ TRỢ TỰ ĐỘNG THÔNG TIN NỘP THUẾ" in text and "Tôi cam đoan" in text


async def test_draft_form_is_marked_as_a_draft(client):
    shop, _ = await seed_seven_invoices(client)
    await put_profile(client, shop, PERCENT)
    draft = (await create(client, shop["admin"], quarter(3))).json()

    text = _text(await _export(client, shop["admin"], draft["id"]))

    assert "BẢN NHÁP - chưa chốt" in text


async def _notice_with_800_million(client, monkeypatch, *, finalize: bool = True) -> tuple[dict, dict]:
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    product = await make_product(client, shop["admin"], price=200_000_000, stock="10")
    for month in (2, 5, 8, 11):
        await sell_at(client, shop, product, vn(month, 10))                          # 4 x 200 million = 800 million
    freeze_clock(monkeypatch, JAN_10)
    if finalize:
        return shop, await draft_and_finalize(client, shop, body("ANNUAL_NOTICE"))
    return shop, (await create(client, shop["admin"], body("ANNUAL_NOTICE"))).json()


def _notice_rows(res) -> dict[str, list[str]]:
    table = next(t for t in docx.Document(io.BytesIO(res.content)).tables if "Nhóm ngành nghề" in t.rows[0]._tr.xml)
    return {row.cells[1].text.strip(): [c.text.strip() for c in row.cells[3:6]] for row in table.rows}


async def test_annual_notice_form_is_filled_with_the_revenue_of_the_year(client, monkeypatch):
    shop, done = await _notice_with_800_million(client, monkeypatch)

    res = await _export(client, shop["admin"], done["id"])
    text, rows = _text(res), _notice_rows(res)

    assert res.status_code == 200 and res.headers["content-type"].startswith(DOCX)
    assert "THÔNG BÁO DOANH THU/TỜ KHAI THUẾ NĂM" in text and "BẢN NHÁP" not in text
    assert "☑ Hộ kinh doanh, cá nhân kinh doanh có doanh thu năm từ 01 tỷ đồng trở xuống" in text
    assert "[01a] Năm 2026" in text and "[02] Lần đầu: ☑" in text
    head_office = next(v for k, v in rows.items() if k.startswith("Hoạt động sản xuất, kinh doanh hàng hóa, cung cấp dịch vụ có"))
    assert head_office[0] == "1" and head_office[1] == money_text(800 * MIL)     # group (1) distribution, revenue (2)
    assert rows["Tổng cộng"][1] == money_text(done["revenue_total"]) and head_office[2] == ""   # no tax column filled


async def test_notice_revenue_fits_its_narrow_column_on_one_line(client, monkeypatch):
    """The "Tổng doanh thu" column is 1.5 cm wide: the amount gets zero side margins and a smaller font."""
    shop, done = await _notice_with_800_million(client, monkeypatch)

    table = next(t for t in docx.Document(io.BytesIO((await _export(client, shop["admin"], done["id"])).content)).tables
                 if "Nhóm ngành nghề" in t.rows[0]._tr.xml)
    cell = next(c for c in table.rows[4].cells if c.text.strip() == money_text(800 * MIL))

    assert 'w:tcMar' in cell._tc.xml and 'w:w="0"' in cell._tc.xml
    assert cell.paragraphs[0].runs[0].font.size.pt <= 8                    # 11 characters in about 40 points


async def test_annual_notice_form_keeps_sections_b_to_e_with_empty_samples(client, monkeypatch):
    shop, done = await _notice_with_800_million(client, monkeypatch)

    text = _text(await _export(client, shop["admin"], done["id"]))

    for kept in ("B. KÊ KHAI THUẾ TIÊU THỤ ĐẶC BIỆT", "C. KÊ KHAI THUẾ TÀI NGUYÊN, BẢO VỆ MÔI TRƯỜNG",
                 "D. HỖ TRỢ THÔNG TIN NỘP THUẾ", "E. ĐỀ NGHỊ XỬ LÝ KHOẢN NỘP THỪA", "[49] Đề nghị hoàn trả",
                 "[50] Số bù trừ cho các phát sinh của kỳ sau", "Hệ số K tính phí"):
        assert kept in text
    for sample in ("Hàng hóa, dịch vụ A", "Hàng hóa, dịch vụ B", "Tài nguyên C", "Hàng hóa E", "Khoáng sản X"):
        assert sample not in text
    assert "Tôi cam đoan" in text and "chỉ thực hiện thông báo doanh thu" in text


REFUND_LINE = "Hộ kinh doanh, cá nhân kinh doanh nộp thuế TNCN theo phương pháp thuế suất nhân với doanh thu tính thuế đề nghị hoàn thuế"


async def test_annual_notice_ticks_the_refund_box_only_when_asked(client, monkeypatch):
    shop, done = await _notice_with_800_million(client, monkeypatch)
    detail = (await client.get(f"{DECL}/{done['id']}", headers=shop["admin"])).json()
    store = SimpleNamespace(name="Tạp hóa thử", tax_code="0102030405")

    def paragraphs(refund: bool) -> str:
        data = declaration_form(detail, store, None, refund)
        return "\n".join(p.text for p in docx.Document(io.BytesIO(data)).paragraphs)

    assert f"□ {REFUND_LINE}" in paragraphs(False)
    assert f"☑ {REFUND_LINE}" in paragraphs(True)
    assert "☑ Hộ kinh doanh, cá nhân kinh doanh có doanh thu năm từ 01 tỷ đồng trở xuống" in paragraphs(True)


async def test_annual_notice_writes_the_surplus_under_refund_or_offset(client, monkeypatch):
    shop, done = await _notice_with_800_million(client, monkeypatch)
    detail = (await client.get(f"{DECL}/{done['id']}", headers=shop["admin"])).json()
    store = SimpleNamespace(name="Tạp hóa thử", tax_code="0102030405")

    def lines(action) -> dict[str, str]:
        data = declaration_form(detail, store, None, False, (11_000_000, 350_000), action)
        found = {}
        for p in docx.Document(io.BytesIO(data)).paragraphs:
            code = p.text.strip().split(" ", 1)[0]
            if code in ("[49.1]", "[49.2]", "[49.4]", "[50.1]", "[50.2]", "[50.4]", "[49.3]", "[50.3]"):
                found[code] = p.text
        return found

    refund, offset, none = lines(OverpaidAction.REFUND), lines(OverpaidAction.OFFSET), lines(None)

    assert money_text(11_000_000) in refund["[49.1]"] and money_text(350_000) in refund["[49.2]"]
    assert money_text(11_350_000) in refund["[49.4]"]
    assert not any(ch.isdigit() for ch in refund["[50.4]"].split("]", 1)[1])      # the other block stays blank
    assert money_text(11_350_000) in offset["[50.4]"] and money_text(11_000_000) in offset["[50.1]"]
    assert not any(ch.isdigit() for ch in offset["[49.4]"].split("]", 1)[1])
    assert not any(ch.isdigit() for ch in refund["[49.3]"].split("]", 1)[1])      # rental line is left to the household
    assert not any(ch.isdigit() for line in none.values() for ch in line.split("]", 1)[1])


def test_annual_notice_repeats_the_surplus_on_the_total_row_of_table_a():
    """A surplus is paid-in-excess tax: columns (9)/(10) hold what was paid and (15)/(16) the same amount as surplus;
    the owed columns stay empty, and nothing is written without a surplus or a chosen action."""
    notice = {"period_type": PeriodType.ANNUAL_NOTICE, "tax_year": 2026, "amendment_no": 0,
              "status": DeclarationStatus.FINALIZED,
              "lines": [{"line_kind": "INDUSTRY", "industry_code": "DISTRIBUTION", "revenue_cum": 900_000_000}]}
    store = SimpleNamespace(name="Tạp hóa thử", tax_code="0102030405")

    def total_row(overpaid, action):
        document = docx.Document(io.BytesIO(declaration_form(notice, store, None, True, overpaid, action)))
        table = next(t for t in document.tables if any("Nhóm ngành nghề" in c.text for c in t.rows[0].cells))
        row = next(r for r in table.rows if r.cells[2].text.strip() == "[13]")
        return {i: c.text.strip() for i, c in enumerate(row.cells) if c.text.strip()}

    cells = total_row((10_500_000, 250_000), OverpaidAction.REFUND)
    assert cells[4] == money_text(900_000_000)                                            # (2) revenue of the year
    assert (cells[11], cells[12]) == (money_text(10_500_000), money_text(250_000))        # (9), (10) paid
    assert (cells[17], cells[18]) == (money_text(10_500_000), money_text(250_000))        # (15), (16) surplus
    assert not {7, 10, 15, 16} & cells.keys()                                             # owed columns (5), (8), (13), (14)
    assert set(total_row((10_500_000, 250_000), OverpaidAction.OFFSET)) == set(cells)
    assert set(total_row((0, 0), OverpaidAction.REFUND)) == {0, 1, 2, 4}
    assert set(total_row((10_500_000, 250_000), None)) == {0, 1, 2, 4}


def test_annual_notice_of_a_year_above_the_threshold_shows_owed_paid_and_surplus():
    """Thông tư 18 Điều 5: a household above the threshold all year that paid more than the tax of the year files the
    notice to ask for the surplus. (5), (8) hold the tax of the year, (9), (10) what was paid, (15), (16) the surplus,
    and the box "01 tỷ đồng trở xuống" stays empty."""
    notice = {"period_type": PeriodType.ANNUAL_NOTICE, "tax_year": 2026, "amendment_no": 0,
              "status": DeclarationStatus.FINALIZED, "vat_payable": 18_000_000, "pit_payable": 4_000_000,
              "lines": [{"line_kind": "INDUSTRY", "industry_code": "DISTRIBUTION", "revenue_cum": 1_800_000_000}]}
    store = SimpleNamespace(name="Tạp hóa thử", tax_code="0102030405")
    data = declaration_form(notice, store, None, True, (9_000_000, 0), OverpaidAction.REFUND, (27_000_000, 4_000_000))
    document = docx.Document(io.BytesIO(data))
    table = next(t for t in document.tables if any("Nhóm ngành nghề" in c.text for c in t.rows[0].cells))
    row = next(r for r in table.rows if r.cells[2].text.strip() == "[13]")
    cells = {i: c.text.strip() for i, c in enumerate(row.cells) if c.text.strip()}

    assert (cells[7], cells[10]) == (money_text(18_000_000), money_text(4_000_000))       # (5), (8) owed
    assert (cells[11], cells[12]) == (money_text(27_000_000), money_text(4_000_000))      # (9), (10) paid
    assert cells[17] == money_text(9_000_000) and cells.get(18, "0") == "0"               # (15) surplus, (16) none
    text = "\n".join(p.text for p in document.paragraphs)
    assert "□ Hộ kinh doanh, cá nhân kinh doanh có doanh thu năm từ 01 tỷ đồng trở xuống" in text
    assert "☑ Hộ kinh doanh, cá nhân kinh doanh có doanh thu năm từ 01 tỷ đồng trở xuống" not in text


async def _new_business_notice(client, monkeypatch, start: str):
    """A household that started on `start` (2026): sells 200 million in May, 200 in August and 200 in November."""
    shop = await shop_with_cash(client)
    await put_profile(client, shop, {**PERCENT, "business_start_date": start})
    product = await make_product(client, shop["admin"], price=200_000_000, stock="10")
    for month in (5, 8, 11):
        await sell_at(client, shop, product, vn(month, 10))
    freeze_clock(monkeypatch, JAN_10)
    return shop, await draft_and_finalize(client, shop, body("ANNUAL_NOTICE"))


async def test_new_household_started_before_july_files_two_half_year_notices(client, monkeypatch):
    """Nghị định 68 Điều 9 khoản 1: started up to 30/6 -> revenue up to 30/6 by 31/7 and revenue of the last six months
    by 31/01 of the next year; each half has its own form with [01b] or [01c] and the "mới ra kinh doanh" box."""
    shop, done = await _new_business_notice(client, monkeypatch, "2026-03-15")

    periods = (await client.get(f"{DECL}/{done['id']}/notice-periods", headers=shop["admin"])).json()
    assert periods["new_business"] and [(p["half"], p["due_date"]) for p in periods["periods"]] == [
        (1, "2026-07-31"), (2, "2027-02-01")]                                   # 31/01/2027 is a Sunday
    first = await _export(client, shop["admin"], done["id"], format="docx", half=1)
    last = await _export(client, shop["admin"], done["id"], format="docx", half=2)

    assert "[01b] 6 tháng đầu năm 2026" in _text(first) and "[01c] 6 tháng cuối năm 2026" in _text(last)
    assert "☑ Hộ kinh doanh, cá nhân kinh doanh mới ra kinh doanh có doanh thu năm" in _text(first)
    assert _notice_rows(first)["Tổng cộng"][1] == money_text(200 * MIL)           # May
    assert _notice_rows(last)["Tổng cộng"][1] == money_text(400 * MIL)            # August and November


async def test_new_household_started_in_july_files_only_the_last_half(client, monkeypatch):
    shop, done = await _new_business_notice(client, monkeypatch, "2026-07-02")

    periods = (await client.get(f"{DECL}/{done['id']}/notice-periods", headers=shop["admin"])).json()
    assert [p["half"] for p in periods["periods"]] == [2]
    assert (await _export(client, shop["admin"], done["id"], format="docx", half=1)).status_code == 400
    assert (await _export(client, shop["admin"], done["id"], format="docx", half=2)).status_code == 200


async def test_household_that_did_not_start_this_year_has_no_half_year_notice(client, monkeypatch):
    shop, done = await _notice_with_800_million(client, monkeypatch)

    periods = (await client.get(f"{DECL}/{done['id']}/notice-periods", headers=shop["admin"])).json()
    assert periods == {"new_business": False, "start_date": None, "periods": []}
    assert (await _export(client, shop["admin"], done["id"], format="docx", half=1)).status_code == 400


async def test_no_surplus_means_nothing_is_written_in_section_e(client, monkeypatch):
    shop, done = await _notice_with_800_million(client, monkeypatch)
    detail = (await client.get(f"{DECL}/{done['id']}", headers=shop["admin"])).json()
    store = SimpleNamespace(name="Tạp hóa thử", tax_code="0102030405")

    data = declaration_form(detail, store, None, False, (0, 0), OverpaidAction.REFUND)
    text = "\n".join(p.text for p in docx.Document(io.BytesIO(data)).paragraphs)

    line = next(row for row in text.split("\n") if row.startswith("[49.4]"))
    assert not any(ch.isdigit() for ch in line.split("]", 1)[1])


async def test_overpaid_endpoint_answers_for_a_notice_and_export_takes_the_choice(client, monkeypatch):
    shop, done = await _notice_with_800_million(client, monkeypatch)

    over = await client.get(f"{DECL}/{done['id']}/overpaid", headers=shop["admin"])
    offset = await _export(client, shop["admin"], done["id"], format="docx", overpaid_action="offset")
    bad = await _export(client, shop["admin"], done["id"], format="docx", overpaid_action="nonsense")

    assert over.status_code == 200 and over.json() == {"vat": 0, "pit": 0, "total": 0}   # nothing was paid yet
    assert offset.status_code == 200
    assert bad.status_code == 400                  # the project answers a bad parameter with 400 VALIDATION_FAILED


async def test_overpaid_is_the_tax_of_submitted_quarters_net_of_the_annual_figure(client, db_session):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    await seed_case_b(client, shop)
    store_id = uuid.UUID(shop["store_id"])
    third = await draft_and_finalize(client, shop, quarter(3))
    await client.post(f"{DECL}/{third['id']}/submitted", headers=shop["admin"], json=SUBMIT)
    await db_session.rollback()

    notice = {"tax_year": 2026, "vat_payable": 0, "pit_payable": 0}
    whole = await overpaid_of_year(db_session, store_id, notice)
    part = await overpaid_of_year(db_session, store_id, {**notice, "vat_payable": third["vat_payable"] + 5})
    other_year = await overpaid_of_year(db_session, store_id, {**notice, "tax_year": 2025})

    assert whole == (third["vat_payable"], third["pit_payable"])
    assert part == (0, third["pit_payable"])                       # an annual amount is taken off first, never below 0
    assert other_year == (0, 0)


async def test_quarter_with_tax_to_pay_counts_as_paid_only_once_submitted(client, db_session):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    await seed_case_b(client, shop)                                  # Q3 is the first quarter over 1 billion
    store_id = uuid.UUID(shop["store_id"])
    third = await draft_and_finalize(client, shop, quarter(3))
    before = await has_paid_quarters(db_session, store_id, 2026)
    sent = await client.post(f"{DECL}/{third['id']}/submitted", headers=shop["admin"], json=SUBMIT)
    await db_session.rollback()                                      # a fresh snapshot of the committed rows
    after = await has_paid_quarters(db_session, store_id, 2026)
    other_year = await has_paid_quarters(db_session, store_id, 2025)

    assert sent.status_code == 200 and third["vat_payable"] + third["pit_payable"] > 0
    assert (before, after, other_year) == (False, True, False)


async def test_draft_annual_notice_is_marked_as_a_draft(client, monkeypatch):
    shop, draft = await _notice_with_800_million(client, monkeypatch, finalize=False)

    text = _text(await _export(client, shop["admin"], draft["id"]))

    assert "BẢN NHÁP - chưa chốt" in text


async def test_unknown_format_is_rejected_and_the_settlement_has_no_word_form(client, monkeypatch):
    shop, done = await _notice_with_800_million(client, monkeypatch)

    bad = await _export(client, shop["admin"], done["id"], format="pdf")
    with pytest.raises(AppError) as error:
        declaration_form({"period_type": "ANNUAL_SETTLEMENT"}, None, None)

    assert bad.status_code == 400
    assert error.value.status_code == 400 and error.value.code == "VALIDATION_FAILED"


def _reduction_table(res):
    return docx.Document(io.BytesIO(res.content)).tables[0]


async def test_pit_reduction_form_is_filled_with_the_reduction_of_the_quarter(client):
    shop, _ = await seed_seven_invoices(client)
    await put_profile(client, shop, PERCENT)
    final = await draft_and_finalize(client, shop, quarter(3))
    reduction = final["pit_reduction_amount"]

    res = await _export(client, shop["admin"], final["id"], format="docx_pit_reduction")
    text, table = _text(res), _reduction_table(res)
    row, total = table.rows[3], table.rows[4]

    assert reduction > 0 and res.status_code == 200 and res.headers["content-type"].startswith(DOCX)
    assert "giam-thue-tncn" in res.headers["content-disposition"] and "BẢN NHÁP" not in text
    assert "GIẢM THUẾ THU NHẬP CÁ NHÂN THEO NGHỊ QUYẾT SỐ 43/2026/QH16" in text and "Kỳ tính thuế: Quý 3 năm 2026" in text
    assert row.cells[0].text == "1" and row.cells[4].text == "Phân phối, cung cấp hàng hóa"
    assert row.cells[5].text == money_text(final["pit_payable"] + reduction)       # [11] before the reduction
    assert row.cells[6].text == money_text(reduction)                              # [12] the reduction
    assert total.cells[5].text == row.cells[5].text and total.cells[6].text == row.cells[6].text   # [13], [14]
    assert len(table.rows) == 5                                                    # the "…" row of the form is gone


async def test_pit_reduction_form_is_refused_when_the_quarter_has_no_reduction(client):
    shop, _ = await seed_seven_invoices(client)
    await put_profile(client, shop, {**PERCENT, "pit_reduction_enabled": False})
    final = await draft_and_finalize(client, shop, quarter(3))

    res = await _export(client, shop["admin"], final["id"], format="docx_pit_reduction")

    assert final["pit_reduction_amount"] == 0 and res.status_code == 400


def _quarter_declaration(vat_payable: int, pit_payable: int) -> dict:
    """A quarterly declaration dict as the form builder reads it (no database)."""
    line = {"line_kind": "INDUSTRY", "industry_code": "DISTRIBUTION", "is_vat_reduced_20": False,
            "revenue_cum": 950_000_000, "revenue_period": -100_000_000, "vat_cum": 0, "vat_period": vat_payable,
            "pit_taxable_revenue": 0, "pit_cum": 0, "pit_period": pit_payable, "expense_group": None,
            "expense_amount": None}
    return {"tax_year": 2026, "amendment_no": 0, "status": DeclarationStatus.FINALIZED, "pit_method": "REVENUE_PERCENT",
            "pit_reduction_amount": 0, "period_type": "QUARTER", "period_no": 4, "vat_payable": vat_payable,
            "pit_payable": pit_payable, "due_date": "2027-01-31", "lines": [line],
            "result": {"quarters": [{"lines": []}, {"lines": []}, {"lines": []}, {"lines": [line]}]}}


def _payment_table_text(declaration: dict, location_code: str | None = None) -> list[str]:
    store = SimpleNamespace(name="Tạp hóa Minh An", tax_code="8999000001", location_code=location_code)
    document = docx.Document(io.BytesIO(declaration_form(declaration, store, 1_000_000_000)))
    table = next(t for t in document.tables if "Nội dung các khoản nộp" in t.rows[0]._tr.xml)
    return [cell.text.strip() for row in table.rows[1:] for cell in row.cells if cell.text.strip()]


def test_negative_quarter_lists_no_payment_and_totals_zero():
    cells = _payment_table_text(_quarter_declaration(-10_500_000, -250_000))
    joined = " ".join(cells)
    assert "[47] 0" in joined
    assert "Thuế giá trị gia tăng" not in joined and "Thuế thu nhập cá nhân" not in joined
    assert "-" not in joined.replace("2027", "")                   # no negative amount in the payment table


def test_quarter_with_tax_to_pay_still_lists_its_payments():
    cells = _payment_table_text(_quarter_declaration(10_500_000, 250_000))
    joined = " ".join(cells)
    assert "Thuế giá trị gia tăng" in joined and "10.500.000" in joined and "[47] 10.750.000" in joined


def test_only_the_positive_part_of_a_mixed_quarter_is_listed():
    cells = _payment_table_text(_quarter_declaration(1_000_000, -250_000))
    joined = " ".join(cells)
    assert "Thuế giá trị gia tăng" in joined and "Thuế thu nhập cá nhân" not in joined
    assert "[47] 1.000.000" in joined


def test_payment_lines_carry_the_location_code_of_the_profile():
    cells = _payment_table_text(_quarter_declaration(10_500_000, 250_000), location_code="00001")
    assert cells.count("00001") == 2                               # one per payment line: VAT and PIT


def test_payment_lines_leave_the_location_code_empty_when_the_profile_has_none():
    cells = _payment_table_text(_quarter_declaration(10_500_000, 250_000), location_code=None)
    assert "00001" not in cells
    assert "Thuế giá trị gia tăng" in " ".join(cells)               # the lines are still written
