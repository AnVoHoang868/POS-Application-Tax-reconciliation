"""`total_payable` (declarations) and `total_cum` / `total_period` (summary quarters) = VAT + PIT, integer VND."""
from tests.tax.declaration_api_helpers import DECL, create, preview, put_profile, quarter, seed_case_b
from tests.tax.source_helpers import shop_with_cash

SUMMARY = "/api/v1/tax/summary"


def _check(item: dict) -> None:
    assert isinstance(item["total_payable"], int)
    assert item["total_payable"] == item["vat_payable"] + item["pit_payable"]


async def test_total_payable_in_preview_create_detail_and_list(client):
    shop = await shop_with_cash(client)
    await put_profile(client, shop)
    await seed_case_b(client, shop)

    seen = (await preview(client, shop["admin"], quarter(4))).json()
    made = (await create(client, shop["admin"], quarter(4))).json()
    detail = (await client.get(f"{DECL}/{made['id']}", headers=shop["admin"])).json()
    listed = (await client.get(DECL, headers=shop["admin"])).json()["items"]

    for view in (seen, made, detail, *listed):
        _check(view)
    assert seen["total_payable"] > 0 and detail["total_payable"] == seen["total_payable"]


async def test_total_payable_zero_when_no_revenue(client):
    shop = await shop_with_cash(client)
    await put_profile(client, shop)

    seen = (await preview(client, shop["admin"], quarter(1))).json()

    assert (seen["vat_payable"], seen["pit_payable"], seen["total_payable"]) == (0, 0, 0)


async def test_summary_quarters_total_is_vat_plus_pit(client):
    shop = await shop_with_cash(client)
    await put_profile(client, shop)
    await seed_case_b(client, shop)

    quarters = (await client.get(SUMMARY, headers=shop["admin"], params={"year": 2026})).json()["quarters"]

    assert quarters
    for q in quarters:
        for total, vat, pit in (("total_cum", "vat_cum", "pit_cum"), ("total_period", "vat_period", "pit_period")):
            if q[vat] is None and q[pit] is None:
                assert q[total] is None
            else:
                assert q[total] == (q[vat] or 0) + (q[pit] or 0)
