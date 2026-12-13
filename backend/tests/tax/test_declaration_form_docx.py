"""Word export of a quarterly declaration (state form 01/CNKD) and of the annual notice (01/TKN-CNKD):
`GET /tax/declarations/{id}/export?format=docx`."""
import io

import pytest

from app.core.errors import AppError
from app.modules.tax.books.common import money_text
from app.modules.tax.books.declaration_form import declaration_form
from tests.tax.books_helpers import MIL, seed_seven_invoices
from tests.tax.declaration_api_helpers import (
    DECL, JAN_10, PERCENT, body, clock, create, draft_and_finalize, freeze_clock, put_profile, quarter,
)
from tests.tax.source_helpers import make_product, sell_at, shop_with_cash, vn

docx = pytest.importorskip("docx")

__all__ = ["clock"]
DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"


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


async def test_form_drops_the_sections_the_system_does_not_support(client):
    shop, _ = await seed_seven_invoices(client)
    await put_profile(client, shop, PERCENT)
    final = await draft_and_finalize(client, shop, quarter(3))

    text = _text(await _export(client, shop["admin"], final["id"]))

    assert "KÊ KHAI THUẾ TIÊU THỤ ĐẶC BIỆT" not in text and "THUẾ TÀI NGUYÊN, BẢO VỆ MÔI TRƯỜNG" not in text
    assert "Hàng hóa, dịch vụ A" not in text and "Tài nguyên C" not in text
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


async def test_annual_notice_form_drops_sections_b_to_e(client, monkeypatch):
    shop, done = await _notice_with_800_million(client, monkeypatch)

    text = _text(await _export(client, shop["admin"], done["id"]))

    for gone in ("KÊ KHAI THUẾ TIÊU THỤ ĐẶC BIỆT", "THUẾ TÀI NGUYÊN, BẢO VỆ MÔI TRƯỜNG", "HỖ TRỢ THÔNG TIN NỘP THUẾ",
                 "ĐỀ NGHỊ XỬ LÝ KHOẢN NỘP THỪA", "Hệ số K tính phí", "Hàng hóa, dịch vụ A"):
        assert gone not in text
    assert "Tôi cam đoan" in text and "chỉ thực hiện thông báo doanh thu" in text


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
