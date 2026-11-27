"""GET /pos/invoices: optional `product_id` and `payment_method` filters (additive, backward compatible)."""
import pytest
from httpx import AsyncClient

from tests.pos.pos_helpers import API, item, make_combo, make_product, new_shop, pay, sell


async def ids(client: AsyncClient, headers: dict, **params) -> list[str]:
    res = await client.get(f"{API}/invoices", headers=headers, params=params)
    assert res.status_code == 200, res.text
    return [r["id"] for r in res.json()["items"]]


async def build(client: AsyncClient):
    shop = await new_shop(client)
    a = await make_product(client, shop["admin"], price=1_000, stock="20")
    b = await make_product(client, shop["admin"], price=2_000, stock="20")
    combo = await make_combo(client, shop["admin"], 2_500, [(a, "1"), (b, "1")])
    cash_a = await sell(client, shop["staff"], [item(a)], [pay("CASH", shop["cash"], 1_000)])
    qr_b = await sell(client, shop["admin"], [item(b)], [pay("VIETQR", shop["bank"], 2_000)])
    await client.post(f"{API}/invoices/{qr_b['id']}/payments/{qr_b['payments'][0]['id']}/confirm",
                      headers=shop["admin"])
    mixed = await sell(client, shop["admin"], [item(a), item(b)],
                       [pay("CASH", shop["cash"], 1_000), pay("BANK_TRANSFER", shop["bank"], 2_000)])
    bank_id = next(p['id'] for p in mixed['payments'] if p['method'] == 'BANK_TRANSFER')
    await client.post(f"{API}/invoices/{mixed['id']}/payments/{bank_id}/confirm",
                      headers=shop["admin"])
    combo_inv = await sell(client, shop["staff"], [item(combo)], [pay("CASH", shop["cash"], 2_500)])
    return shop, a, b, combo, cash_a, qr_b, mixed, combo_inv


@pytest.mark.asyncio
async def test_filter_by_product_includes_combo_child_not_combo_parent(client: AsyncClient):
    shop, a, b, combo, cash_a, qr_b, mixed, combo_inv = await build(client)
    assert set(await ids(client, shop["admin"], product_id=a["id"])) == {cash_a["id"], mixed["id"], combo_inv["id"]}
    assert set(await ids(client, shop["admin"], product_id=b["id"])) == {qr_b["id"], mixed["id"], combo_inv["id"]}
    # the combo itself only appears as a display (COMBO_PARENT) line: not matched
    assert await ids(client, shop["admin"], product_id=combo["id"]) == []


@pytest.mark.asyncio
async def test_filter_by_payment_method_confirmed_only_and_split(client: AsyncClient):
    shop, a, b, combo, cash_a, qr_b, mixed, combo_inv = await build(client)
    assert set(await ids(client, shop["admin"], payment_method="CASH")) == {cash_a["id"], mixed["id"], combo_inv["id"]}
    assert await ids(client, shop["admin"], payment_method="VIETQR") == [qr_b["id"]]
    assert await ids(client, shop["admin"], payment_method="BANK_TRANSFER") == [mixed["id"]]
    assert await ids(client, shop["admin"], payment_method="CARD") == []
    # a pending (unconfirmed) transfer does not match
    pending = await sell(client, shop["admin"], [item(a)], [pay("VIETQR", shop["bank"], 1_000)])
    assert pending["id"] not in await ids(client, shop["admin"], payment_method="VIETQR")


@pytest.mark.asyncio
async def test_filters_combine_with_status_and_dates_and_each_other(client: AsyncClient):
    shop, a, b, combo, cash_a, qr_b, mixed, combo_inv = await build(client)
    assert set(await ids(client, shop["admin"], product_id=a["id"], payment_method="CASH", status="COMPLETED")) == {
        cash_a["id"], mixed["id"], combo_inv["id"]}
    assert await ids(client, shop["admin"], product_id=b["id"], payment_method="VIETQR") == [qr_b["id"]]
    assert await ids(client, shop["admin"], product_id=a["id"], status="CANCELLED") == []
    assert len(await ids(client, shop["admin"], product_id=a["id"], **{"from": "2000-01-01", "to": "2999-12-31"})) == 3
    assert await ids(client, shop["admin"], product_id=a["id"], **{"to": "2000-01-01"}) == []


@pytest.mark.asyncio
async def test_staff_sees_only_own_when_filtered(client: AsyncClient):
    shop, a, b, combo, cash_a, qr_b, mixed, combo_inv = await build(client)
    assert set(await ids(client, shop["staff"], product_id=a["id"])) == {cash_a["id"], combo_inv["id"]}
    assert set(await ids(client, shop["staff"], payment_method="CASH")) == {cash_a["id"], combo_inv["id"]}


@pytest.mark.asyncio
async def test_filters_are_store_isolated(client: AsyncClient):
    shop, a, *_ = await build(client)
    other = await new_shop(client)
    assert await ids(client, other["admin"], product_id=a["id"]) == []
    assert await ids(client, other["admin"], payment_method="CASH") == []


@pytest.mark.asyncio
async def test_no_filters_unchanged_and_invalid_values_rejected(client: AsyncClient):
    shop, a, b, combo, *rest = await build(client)
    everything = await ids(client, shop["admin"])
    assert len(everything) == 4
    res = await client.get(f"{API}/invoices", headers=shop["admin"], params={"payment_method": "BITCOIN"})
    assert res.status_code in (400, 422)
    res = await client.get(f"{API}/invoices", headers=shop["admin"], params={"product_id": "abc"})
    assert res.status_code in (400, 422)


@pytest.mark.asyncio
async def test_date_basis_completed_matches_reports_revenue(client: AsyncClient):
    from tests.reports.reports_helpers import move_invoice, ok, vn
    from tests.helpers import db_execute
    import uuid
    shop = await new_shop(client)
    p = await make_product(client, shop["admin"], price=1_000, stock="20")
    h = shop["admin"]
    spill = await sell(client, h, [item(p)], [pay("CASH", shop["cash"], 1_000)])    # created Mar 31, done Apr 1
    inside = await sell(client, h, [item(p, "2")], [pay("CASH", shop["cash"], 2_000)])  # Apr 5
    await db_execute("UPDATE invoices SET created_time = :t WHERE id = :i", t=vn(2026, 3, 31, 23, 30),
                     i=uuid.UUID(spill["id"]))
    await db_execute("UPDATE invoices SET created_time = :t WHERE id = :i", t=vn(2026, 4, 5), i=uuid.UUID(inside["id"]))
    await move_invoice(spill, vn(2026, 4, 1, 0, 10))
    await move_invoice(inside, vn(2026, 4, 5))

    april = {"from": "2026-04-01", "to": "2026-04-30"}
    march = {"from": "2026-03-01", "to": "2026-03-31"}
    # default basis (created_time): unchanged behaviour
    assert await ids(client, h, **march) == [spill["id"]]
    assert await ids(client, h, **april) == [inside["id"]]
    # completed basis: newest completed_at first, same Vietnam day boundaries as reports
    assert await ids(client, h, date_basis="completed", **april) == [inside["id"], spill["id"]]
    assert await ids(client, h, date_basis="completed", **march) == []
    res = await client.get(f"{API}/invoices", headers=h,
                           params={"status": "COMPLETED", "date_basis": "completed", **april})
    rows = res.json()["items"]
    rev = await ok(client, h, "revenue", **april)
    assert rev["total_revenue"] == sum(r["payment_amount"] for r in rows) == 3_000
    assert sum(pt["order_count"] for pt in rev["points"]) == len(rows) == 2
    # an invoice without completed_at never appears on the completed basis
    pending = await sell(client, h, [item(p)], [pay("VIETQR", shop["bank"], 1_000)])
    assert pending["id"] not in await ids(client, h, date_basis="completed")
    bad = await client.get(f"{API}/invoices", headers=h, params={"date_basis": "other"})
    assert bad.status_code == 400 and "VALIDATION_FAILED" in bad.text, bad.text
