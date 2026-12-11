"""S7: revenue books S1a, S2a, S2b with the 7-invoice dataset: VN day edges, returns, totals tie to the declaration."""
import pytest

from tests.tax.books_helpers import MIL, get_book, rows_of, seed_seven_invoices, total_of
from tests.tax.declaration_api_helpers import clock, preview, quarter
from tests.tax.source_helpers import shop_with_cash

__all__ = ["clock"]
VAT_LINE, PIT_LINE = "Thuế GTGT tính như tờ khai", "Thuế TNCN tính như tờ khai, trước giảm thuế"
VAT_TOTAL, PIT_TOTAL = "Tổng thuế GTGT phải nộp tính như tờ khai", "Tổng thuế TNCN phải nộp tính như tờ khai"
PIT_CUT = "Thuế TNCN được giảm 30%"


def _tax_of(res) -> dict:
    return {r["description"]: r["amount"] for r in res.json()["rows"] if r["row_type"] in ("SUBTOTAL", "TOTAL")}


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


async def test_s2a_blocks_and_documents(client):
    shop, _ = await seed_seven_invoices(client)

    res = await get_book(client, shop["admin"], "S2A", "2026-07-01", "2026-09-30")
    rows = res.json()["rows"]

    assert rows[0]["row_type"] == "SECTION" and "Phân phối" in rows[0]["description"]
    assert _tax_of(res)["Tổng cộng (1)"] == 500 * MIL
    assert [r["amount"] for r in rows_of(res, "DATA")] == [600 * MIL, -100 * MIL]
    assert [c["ref"] for c in res.json()["columns"]] == ["A", "B", "C", "1"]


async def test_s2a_tax_equals_the_declaration_of_the_same_quarter(client):
    """The book prices a quarter with the declaration engine: below 1 billion nothing, above it the cumulative
    figures of the two quarter ends, with the 1 billion deduction and the PIT cut."""
    shop, _ = await seed_seven_invoices(client)

    for no, (start, end) in enumerate((("2026-01-01", "2026-03-31"), ("2026-04-01", "2026-06-30"),
                                       ("2026-07-01", "2026-09-30")), start=1):
        book = _tax_of(await get_book(client, shop["admin"], "S2A", start, end))
        declared = (await preview(client, shop["admin"], quarter(no))).json()

        assert book[VAT_TOTAL] == declared["vat_payable"] == book[VAT_LINE], no
        assert book[PIT_TOTAL] == declared["pit_payable"], no
        assert book.get(PIT_CUT, 0) == declared["pit_reduction_amount"], no


async def test_s2a_below_one_billion_has_no_tax_and_above_it_has_some(client):
    shop, _ = await seed_seven_invoices(client)

    first = _tax_of(await get_book(client, shop["admin"], "S2A", "2026-01-01", "2026-03-31"))
    third = _tax_of(await get_book(client, shop["admin"], "S2A", "2026-07-01", "2026-09-30"))

    assert (first[VAT_TOTAL], first[PIT_TOTAL]) == (0, 0)            # 500M so far: exempt
    assert third[VAT_TOTAL] == 5 * MIL                                # 1,6 billion x 1% minus 1,1 billion x 1%
    assert third[PIT_LINE] == 2_500_000                               # (1,6 - 1) billion x 0,5% minus (1,1 - 1) x 0,5%


async def test_s2a_period_inside_a_quarter_uses_the_two_day_cumulatives(client):
    shop, _ = await seed_seven_invoices(client)

    august = _tax_of(await get_book(client, shop["admin"], "S2A", "2026-08-01", "2026-08-31"))
    quarter_three = _tax_of(await get_book(client, shop["admin"], "S2A", "2026-07-01", "2026-09-30"))

    assert august[VAT_TOTAL] == quarter_three[VAT_TOTAL]               # every sale of the quarter is in August
    assert august[PIT_TOTAL] == quarter_three[PIT_TOTAL]


async def test_s2a_period_across_two_years_has_no_tax_amounts(client):
    shop, _ = await seed_seven_invoices(client)

    res = await get_book(client, shop["admin"], "S2A", "2026-12-15", "2027-01-14")

    assert res.status_code == 200, res.text
    taxes = [r["amount"] for r in res.json()["rows"] if r.get("description") in (VAT_LINE, PIT_LINE, VAT_TOTAL, PIT_TOTAL)]
    assert all(amount is None for amount in taxes)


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
