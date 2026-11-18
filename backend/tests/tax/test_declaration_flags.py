"""Declaration read flags `is_latest`, `is_overdue` (list and detail) and `TAX_DRAFT_EXISTS` with the draft id."""
from datetime import date, datetime, timezone

from tests.helpers import db_execute
from tests.tax.declaration_api_helpers import DECL, freeze_clock, put_profile
from tests.tax.declaration_helpers import insert_declaration
from tests.tax.source_helpers import shop_with_cash

DUE = date(2026, 4, 30)
BODY = ('{"rule_set_code": "HKD_2026_V1", "engine_version": "m11-engine/2", "pit_method": "REVENUE_PERCENT", '
        '"provisional_mode": "NONE", "through_quarter": 1, "blocked": false, "warnings": [], "quarters": [], '
        '"settlement": null, "manual_inputs": {"pit_provisional_paid": null, "disaster_reduction": 0}}')


def utc(*args) -> datetime:
    return datetime(*args, tzinfo=timezone.utc)


async def _items(client, shop, **params):
    res = await client.get(DECL, headers=shop["admin"], params=params)
    assert res.status_code == 200, res.text
    return {i["id"]: i for i in res.json()["items"]}


async def _set_due(declaration_id: str, due: date) -> None:
    await db_execute("UPDATE tax_declarations SET due_date = :d WHERE id = :i", d=due, i=declaration_id)



async def _ready(client, shop) -> None:
    """Profile of 2026 (declaration writes need it) and a body the detail endpoint can render for inserted rows."""
    await put_profile(client, shop)
    await db_execute("UPDATE tax_declarations SET result_json = CAST(:b AS jsonb) WHERE store_id = :s",
                     b=BODY, s=shop["store_id"])

async def test_overdue_boundary_in_vietnam_time(client, monkeypatch):
    shop = await shop_with_cash(client)
    decl = await insert_declaration(shop, status="FINALIZED", period_no=1)
    await _set_due(decl, DUE)
    await _ready(client, shop)

    freeze_clock(monkeypatch, utc(2026, 4, 30, 16, 59))          # 23:59 VN on the due day
    assert (await _items(client, shop))[decl]["is_overdue"] is False
    assert (await client.get(f"{DECL}/{decl}", headers=shop["admin"])).json()["is_overdue"] is False

    freeze_clock(monkeypatch, utc(2026, 4, 30, 17, 0))           # 00:00 VN the next day
    assert (await _items(client, shop))[decl]["is_overdue"] is True
    assert (await client.get(f"{DECL}/{decl}", headers=shop["admin"])).json()["is_overdue"] is True


async def test_submitted_and_draft_flags(client, monkeypatch):
    shop = await shop_with_cash(client)
    submitted = await insert_declaration(shop, status="SUBMITTED", period_no=1)
    draft = await insert_declaration(shop, status="DRAFT", period_no=2)
    finalized = await insert_declaration(shop, status="FINALIZED", period_no=3)
    for d in (submitted, draft, finalized):
        await _set_due(d, DUE)
    freeze_clock(monkeypatch, utc(2026, 6, 1, 5))

    items = await _items(client, shop)

    assert [items[d]["is_overdue"] for d in (submitted, draft, finalized)] == [False, True, True]


async def test_is_latest_with_amendments_and_filtered_pages(client, monkeypatch):
    shop = await shop_with_cash(client)
    first = await insert_declaration(shop, status="FINALIZED", period_no=1)
    second = await insert_declaration(shop, status="SUBMITTED", period_no=1, amendment_no=1, supersedes_id=first)
    third = await insert_declaration(shop, status="DRAFT", period_no=1, amendment_no=2, supersedes_id=second)
    other = await insert_declaration(shop, status="FINALIZED", period_no=2)
    await _ready(client, shop)
    freeze_clock(monkeypatch, utc(2026, 4, 1, 5))

    items = await _items(client, shop)
    assert {k: v["is_latest"] for k, v in items.items()} == {first: False, second: False, third: True, other: True}
    only_closed = await _items(client, shop, status="FINALIZED")             # the newer DRAFT is not on the page
    assert {k: v["is_latest"] for k, v in only_closed.items()} == {first: False, other: True}
    for declaration_id, expected in ((first, False), (third, True), (other, True)):
        detail = (await client.get(f"{DECL}/{declaration_id}", headers=shop["admin"])).json()
        assert detail["is_latest"] is expected


async def test_flags_do_not_cross_stores_and_hash_is_untouched(client, monkeypatch):
    shop, other = await shop_with_cash(client), await shop_with_cash(client)
    mine = await insert_declaration(shop, status="FINALIZED", period_no=1)
    base = await insert_declaration(other, status="FINALIZED", period_no=1)
    theirs = await insert_declaration(other, status="FINALIZED", period_no=1, amendment_no=1, supersedes_id=base)
    await _ready(client, shop)
    freeze_clock(monkeypatch, utc(2026, 4, 1, 5))

    items = await _items(client, shop)

    assert list(items) == [mine] and items[mine]["is_latest"] is True       # the other store's amendment does not count
    assert (await client.get(f"{DECL}/{theirs}", headers=shop["admin"])).status_code == 404
    assert items[mine]["inputs_hash"] == "a" * 64


async def test_amend_with_existing_draft_returns_its_id(client):
    shop = await shop_with_cash(client)
    closed = await insert_declaration(shop, status="FINALIZED", period_no=1)
    draft = await insert_declaration(shop, status="DRAFT", period_no=1, amendment_no=1, supersedes_id=closed)
    await put_profile(client, shop)

    res = await client.post(f"{DECL}/{closed}/amend", headers=shop["admin"])

    assert res.status_code == 409 and res.json()["code"] == "TAX_DRAFT_EXISTS"
    assert res.json()["details"] == {"declaration_id": draft}
