"""S7: revenue books S1a, S2a, S2b with the 7-invoice dataset: VN day edges, returns, totals tie to the declaration."""
import pytest

from tests.tax.books_helpers import MIL, get_book, rows_of, seed_seven_invoices, total_of
from tests.tax.declaration_api_helpers import clock, preview, quarter
from tests.tax.source_helpers import shop_with_cash

__all__ = ["clock"]
REF = "(tham khảo, chưa xét ngưỡng miễn thuế 1 tỷ, khoản trừ và giảm thuế)"
VAT_LINE, PIT_LINE = f"Thuế GTGT tính theo tỷ lệ {REF}", f"Thuế TNCN tính theo tỷ lệ {REF}"
VAT_TOTAL, PIT_TOTAL = f"Tổng thuế GTGT tính theo tỷ lệ {REF}", f"Tổng thuế TNCN tính theo tỷ lệ {REF}"


async def test_s1a_quarter_total_equals_declaration_revenue(client):
    shop, _ = await seed_seven_invoices(client)

    for no, (start, end, expected) in enumerate(
            (("2026-01-01", "2026-03-31", 500 * MIL), ("2026-04-01", "2026-06-30", 600 * MIL),
             ("2026-07-01", "2026-09-30", 500 * MIL)), start=1):
        res = await get_book(client, shop["admin"], "S1A", start, end)
        declared = (await preview(client, shop["admin"], quarter(no))).json()["revenue_total"]

        assert res.status_code == 200, res.text
        assert total_of(res) == expected == declared


async def test_s1a_rows_are_documents_in_vn_days(client):
    shop, _ = await seed_seven_invoices(client)

    res = await get_book(client, shop["admin"], "S1A", "2026-04-01", "2026-06-30")
    data = rows_of(res, "DATA")
    body = res.json()

    assert [(r["date"], r["amount"]) for r in data] == [
        ("2026-04-01", 100 * MIL), ("2026-05-05", 200 * MIL), ("2026-05-20", 200 * MIL), ("2026-06-30", 100 * MIL)]
    assert [c["key"] for c in body["columns"]] == ["date", "description", "amount"]
    assert (body["code"], body["form_ref"], body["column_source"], body["truncated"]) == (
        "S1A", "S1a-HKD", "spec", False)
    assert body["store"]["name"] and body["period_from"] == "2026-04-01"


@pytest.mark.parametrize("day, expected", [("2026-03-31", 100 * MIL), ("2026-04-01", 100 * MIL)])
async def test_day_edges_at_midnight_vn(client, day, expected):
    shop, _ = await seed_seven_invoices(client)

    res = await get_book(client, shop["admin"], "S1A", day, day)

    assert len(rows_of(res, "DATA")) == 1 and total_of(res) == expected


async def test_return_is_subtracted_on_the_return_day(client):
    shop, _ = await seed_seven_invoices(client)

    sale_day = await get_book(client, shop["admin"], "S1A", "2026-08-08", "2026-08-08")
    return_day = await get_book(client, shop["admin"], "S1A", "2026-08-20", "2026-08-20")
    august = await get_book(client, shop["admin"], "S1A", "2026-08-01", "2026-08-31")

    assert total_of(sale_day) == 600 * MIL
    assert total_of(return_day) == -100 * MIL
    assert "Hàng trả" in rows_of(return_day, "DATA")[0]["description"]
    assert total_of(august) == 500 * MIL


async def test_s2a_blocks_tax_lines_and_totals(client):
    shop, _ = await seed_seven_invoices(client)

    res = await get_book(client, shop["admin"], "S2A", "2026-07-01", "2026-09-30")
    rows = res.json()["rows"]
    by_label = {r["description"]: r["amount"] for r in rows if r["row_type"] in ("SUBTOTAL", "TOTAL")}

    assert rows[0]["row_type"] == "SECTION" and "Phân phối" in rows[0]["description"]
    assert by_label["Tổng cộng (1)"] == 500 * MIL
    assert (by_label[VAT_LINE], by_label[PIT_LINE]) == (5 * MIL, 2_500_000)             # reference: 500M x 1%, x 0,5%
    assert (by_label[VAT_TOTAL], by_label[PIT_TOTAL]) == (5 * MIL, 2_500_000)
    assert not any("phải nộp" in label for label in by_label)
    assert [r["amount"] for r in rows_of(res, "DATA")] == [600 * MIL, -100 * MIL]
    assert [c["ref"] for c in res.json()["columns"]] == ["A", "B", "C", "1"]


async def test_s2b_has_vat_only(client):
    shop, _ = await seed_seven_invoices(client)

    res = await get_book(client, shop["admin"], "S2B", "2026-07-01", "2026-09-30")
    labels = [r["description"] for r in res.json()["rows"] if "description" in r]

    assert VAT_LINE in labels and PIT_LINE not in labels
    assert PIT_TOTAL not in labels


async def test_empty_period_gives_zero_totals(client):
    shop = await shop_with_cash(client)

    res = await get_book(client, shop["admin"], "S1A", "2026-01-01", "2026-01-31")

    assert res.status_code == 200 and rows_of(res, "DATA") == [] and total_of(res) == 0


async def test_other_store_sees_none_of_the_revenue(client):
    await seed_seven_invoices(client)
    other = await shop_with_cash(client)

    res = await get_book(client, other["admin"], "S1A", "2026-01-01", "2026-12-31")

    assert rows_of(res, "DATA") == [] and total_of(res) == 0


async def test_truncated_flag_keeps_exact_total(client):
    shop, _ = await seed_seven_invoices(client)

    res = await get_book(client, shop["admin"], "S1A", "2026-04-01", "2026-06-30", limit=2)

    assert res.json()["truncated"] is True
    assert len(rows_of(res, "DATA")) == 2 and total_of(res) == 600 * MIL
