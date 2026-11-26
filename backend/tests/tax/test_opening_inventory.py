"""GET/PUT /tax/opening-inventory/{as_of_date}: AC-OI-01..23 of the opening inventory spec, permission matrix, store
isolation, year lock, boundaries, idempotency, concurrency, and the saved rows read back by the BK_HTK book."""
import asyncio
from datetime import date, timedelta

import pytest

from app.core.config import settings
from app.core.ids import new_uuid7
from app.modules.tax.api.controller import _today
from tests.helpers import db_execute, ready_staff
from tests.tax.books_helpers import get_book, rows_of
from tests.tax.declaration_helpers import insert_declaration
from tests.tax.source_helpers import shop_with_cash

DAY = "2026-01-01"
URL = "/api/v1/tax/opening-inventory/{}"
AUDIT_SQL = "SELECT count(*) FROM audit_logs WHERE store_id = :s AND action_type = 'OPENING_INVENTORY_UPDATE'"


def line(name="Gạo ST25", quantity="10.500", unit_value=12_000, kind="INVENTORY", unit="kg", **extra):
    return {"id": str(new_uuid7()), "item_name": name, "unit": unit, "quantity": quantity, "unit_value": unit_value,
            "type": kind, **extra}


def example():
    return [line(), line("Nước mắm", "3.333", 25_000, unit="chai"), line("Tủ lạnh", "1", 5_000_000, "MACHINE", "cái")]


async def put(client, headers, items, day=DAY):
    return await client.put(URL.format(day), headers=headers, json={"items": items})


async def get(client, headers, day=DAY):
    return await client.get(URL.format(day), headers=headers)


async def audits(shop) -> int:
    return (await db_execute(AUDIT_SQL, s=shop["store_id"]))[0][0]


async def stored(shop, day=DAY) -> int:
    return (await db_execute("SELECT count(*) FROM tax_opening_inventory_items WHERE store_id = :s AND as_of_date = :d",
                             s=shop["store_id"], d=date.fromisoformat(day)))[0][0]


def fields_of(res) -> list[str]:
    return [f["field"] for f in res.json()["details"]["fields"]]


# ---------------------------------------------------------------- GET (UC-OI-01)
async def test_get_returns_rows_and_totals(client):
    shop = await shop_with_cash(client)
    items = example()
    assert (await put(client, shop["admin"], items)).status_code == 200

    res = await get(client, shop["admin"])

    body = res.json()
    assert res.status_code == 200
    assert [(i["item_name"], i["amount"]) for i in body["items"]] == [
        ("Gạo ST25", 126_000), ("Nước mắm", 83_325), ("Tủ lạnh", 5_000_000)]
    assert (body["total_inventory"], body["total_machine"], body["total_amount"]) == (209_325, 5_000_000, 5_209_325)
    assert body["items"][0]["quantity"] == "10.500" and body["items"][0]["unit_value"] == 12_000


async def test_get_empty_day_returns_empty_list_without_stock_suggestion(client):
    shop = await shop_with_cash(client)
    res = await get(client, shop["admin"])
    assert res.status_code == 200 and res.json()["items"] == [] and res.json()["total_amount"] == 0


@pytest.mark.parametrize("day", ["2026-13-01", "abc", "2026-02-30"])
async def test_get_bad_date_is_400(client, day):
    shop = await shop_with_cash(client)
    res = await get(client, shop["admin"], day)
    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"


async def test_get_without_token_is_401(client):
    assert (await client.get(URL.format(DAY))).status_code == 401


async def test_get_stays_readable_when_subscription_expired(client, monkeypatch):
    shop = await shop_with_cash(client)
    await put(client, shop["admin"], example())
    monkeypatch.setattr(settings, "ENFORCE_SUBSCRIPTION_READ_ONLY", True)
    await db_execute("UPDATE store_subscriptions SET status = 'EXPIRED' WHERE store_id = :s", s=shop["store_id"])

    res = await get(client, shop["admin"])

    assert res.status_code == 200 and len(res.json()["items"]) == 3


async def test_rows_order_by_type_then_name(client):
    shop = await shop_with_cash(client)
    await put(client, shop["admin"], [line("b", kind="MACHINE"), line("z"), line("a")])
    names = [i["item_name"] for i in (await get(client, shop["admin"])).json()["items"]]
    assert names == ["a", "z", "b"]


# ---------------------------------------------------------------- permission matrix
# (role, grant, revoke, can GET, can PUT)
MATRIX = [
    ("STAFF", [], [], False, False),
    ("STAFF", ["tax.view", "product.write"], [], True, False),
    ("STAFF", ["tax.manage", "product.write"], [], True, True),
    ("STAFF", ["tax.manage"], [], False, True),
    ("MANAGER", [], [], False, False),                          # has product.write, no tax flag
    ("MANAGER", ["tax.view"], [], True, False),
    ("MANAGER", ["tax.view"], ["product.write"], False, False),  # tax.view without product.write
    ("MANAGER", ["tax.manage"], [], True, True),
    ("MANAGER", ["tax.manage"], ["product.write"], False, True),
]


@pytest.mark.parametrize("role, grant, revoke, can_get, can_put", MATRIX)
async def test_permission_matrix(client, role, grant, revoke, can_get, can_put):
    shop = await shop_with_cash(client)
    await put(client, shop["admin"], [line("Có sẵn")])
    user = await ready_staff(client, shop["admin"], role=role, permissions={"grant": grant, "revoke": revoke})

    got = await get(client, user["headers"])
    assert got.status_code == (200 if can_get else 403), got.text
    if not can_get:
        assert got.json()["code"] == "PERMISSION_DENIED"

    before = await audits(shop)
    wrote = await put(client, user["headers"], [line("Mới")])
    assert wrote.status_code == (200 if can_put else 403), wrote.text
    if not can_put:
        assert wrote.json()["code"] == "PERMISSION_DENIED"
        assert await audits(shop) == before
        assert (await db_execute("SELECT item_name FROM tax_opening_inventory_items WHERE store_id = :s",
                                 s=shop["store_id"]))[0][0] == "Có sẵn"


async def test_admin_can_do_both(client):
    shop = await shop_with_cash(client)
    assert (await put(client, shop["admin"], example())).status_code == 200
    assert (await get(client, shop["admin"])).status_code == 200


async def test_put_on_expired_subscription_is_read_only(client, monkeypatch):
    shop = await shop_with_cash(client)
    await put(client, shop["admin"], [line("Cũ")])
    monkeypatch.setattr(settings, "ENFORCE_SUBSCRIPTION_READ_ONLY", True)
    await db_execute("UPDATE store_subscriptions SET status = 'EXPIRED' WHERE store_id = :s", s=shop["store_id"])

    res = await put(client, shop["admin"], [line("Mới")])

    assert res.status_code == 403 and res.json()["code"] == "SUBSCRIPTION_READ_ONLY"
    assert (await db_execute("SELECT item_name FROM tax_opening_inventory_items WHERE store_id = :s",
                             s=shop["store_id"]))[0][0] == "Cũ"


# ---------------------------------------------------------------- store isolation
async def test_other_store_does_not_see_or_change_rows(client):
    a, b = await shop_with_cash(client), await shop_with_cash(client)
    await put(client, b["admin"], example())

    assert (await get(client, a["admin"])).json()["items"] == []
    assert (await put(client, a["admin"], [])).status_code == 200            # empty PUT never deletes B's rows
    assert await stored(b) == 3


async def test_id_owned_by_other_store_is_409_and_leaks_nothing(client):
    a, b = await shop_with_cash(client), await shop_with_cash(client)
    theirs = line("Hàng của B", "7", 999_999)
    await put(client, b["admin"], [theirs])

    res = await put(client, a["admin"], [{**line("Của A"), "id": theirs["id"]}])

    assert res.status_code == 409 and res.json()["code"] == "DUPLICATE_REQUEST"
    assert "Hàng của B" not in res.text and "999999" not in res.text
    assert await stored(a) == 0 and await stored(b) == 1


async def test_id_used_on_another_date_is_409(client):
    shop = await shop_with_cash(client)
    first = line("Gạo")
    await put(client, shop["admin"], [first], "2026-01-01")

    res = await put(client, shop["admin"], [{**line("Gạo"), "id": first["id"]}], "2026-01-02")

    assert res.status_code == 409 and res.json()["code"] == "DUPLICATE_REQUEST"


# ---------------------------------------------------------------- PUT happy paths and replace semantics
async def test_put_creates_rows_and_audits_added_ids(client):
    shop = await shop_with_cash(client)
    items = example()

    res = await put(client, shop["admin"], items)

    assert res.status_code == 200 and res.json()["total_amount"] == 5_209_325
    (row,) = await db_execute("SELECT before_data, after_data, function_module, changes_summary FROM audit_logs "
                              "WHERE store_id = :s AND action_type = 'OPENING_INVENTORY_UPDATE'", s=shop["store_id"])
    assert row[2] == "TAX" and sorted(row[1]["added_ids"]) == sorted(i["id"] for i in items)
    assert row[0]["item_count"] == 0 and row[1]["item_count"] == 3 and row[1]["total_amount"] == 5_209_325
    assert "12000" not in str(row) and "25000" not in str(row)              # unit values never in the audit


async def test_same_body_again_is_noop_without_audit(client):
    shop = await shop_with_cash(client)
    items = example()
    await put(client, shop["admin"], items)

    res = await put(client, shop["admin"], items)

    assert res.status_code == 200 and res.json()["total_amount"] == 5_209_325
    assert await audits(shop) == 1 and await stored(shop) == 3


async def test_equal_quantity_with_other_scale_is_still_noop(client):
    shop = await shop_with_cash(client)
    items = [line(quantity="10.5")]
    await put(client, shop["admin"], items)
    await put(client, shop["admin"], [{**items[0], "quantity": "10.500"}])
    assert await audits(shop) == 1


async def test_missing_rows_are_deleted_and_changed_rows_updated(client):
    shop = await shop_with_cash(client)
    items = example()
    await put(client, shop["admin"], items)

    res = await put(client, shop["admin"], [{**items[0], "quantity": "11"}, items[1]])

    body = res.json()
    assert res.status_code == 200 and [i["amount"] for i in body["items"]] == [132_000, 83_325]
    assert body["total_machine"] == 0
    after = (await db_execute("SELECT after_data FROM audit_logs WHERE store_id = :s ORDER BY id DESC LIMIT 1",
                              s=shop["store_id"]))[0][0]
    assert after["removed_ids"] == [items[2]["id"]] and after["changed_ids"] == [items[0]["id"]]
    assert after["added_ids"] == []


async def test_empty_list_clears_the_day_and_only_that_day(client):
    shop = await shop_with_cash(client)
    await put(client, shop["admin"], example(), "2026-01-01")
    await put(client, shop["admin"], [line("Ngày khác")], "2026-01-02")

    res = await put(client, shop["admin"], [], "2026-01-01")

    assert res.status_code == 200 and res.json()["items"] == [] and res.json()["total_amount"] == 0
    assert await stored(shop, "2026-01-01") == 0 and await stored(shop, "2026-01-02") == 1
    assert await audits(shop) == 3


async def test_empty_put_on_empty_day_is_noop(client):
    shop = await shop_with_cash(client)
    assert (await put(client, shop["admin"], [])).status_code == 200
    assert await audits(shop) == 0


async def test_line_rounds_half_up_once_per_line(client):
    shop = await shop_with_cash(client)
    res = await put(client, shop["admin"], [line("A", "2.5", 1_001), line("B", "0.001", 499)])
    assert [i["amount"] for i in res.json()["items"]] == [2_503, 0]


async def test_no_tax_profile_is_required(client):
    shop = await shop_with_cash(client)
    assert (await db_execute("SELECT count(*) FROM tax_profiles WHERE store_id = :s", s=shop["store_id"]))[0][0] == 0
    assert (await put(client, shop["admin"], example())).status_code == 200


async def test_unit_is_optional_and_blank_means_null(client):
    shop = await shop_with_cash(client)
    res = await put(client, shop["admin"], [line(unit=""), line("B", unit=None)])
    assert [i["unit"] for i in res.json()["items"]] == [None, None]


# ---------------------------------------------------------------- validation and boundaries
async def test_tomorrow_is_rejected_today_is_accepted(client):
    shop = await shop_with_cash(client)
    today = _today()
    ok = await put(client, shop["admin"], [line()], today.isoformat())
    bad = await put(client, shop["admin"], [line()], (today + timedelta(days=1)).isoformat())
    assert ok.status_code == 200
    assert bad.status_code == 400 and bad.json()["code"] == "VALIDATION_FAILED" and fields_of(bad) == ["as_of_date"]


async def test_year_before_2026_is_rejected(client):
    shop = await shop_with_cash(client)
    res = await put(client, shop["admin"], [line()], "2025-12-31")
    assert res.status_code == 400 and fields_of(res) == ["as_of_date"]


@pytest.mark.parametrize("count, status", [(500, 200), (501, 400)])
async def test_item_count_limit(client, count, status):
    shop = await shop_with_cash(client)
    res = await put(client, shop["admin"], [line(f"Hàng {i}", "1", 1) for i in range(count)])
    assert res.status_code == status
    assert await stored(shop) == (count if status == 200 else 0)


@pytest.mark.parametrize("bad, field", [
    ({"quantity": "0"}, "quantity"), ({"quantity": "-1"}, "quantity"), ({"quantity": "0.0001"}, "quantity"),
    ({"quantity": "1.2345"}, "quantity"), ({"quantity": "1000000000000000"}, "quantity"),
    ({"quantity": "abc"}, "quantity"), ({"quantity": "NaN"}, "quantity"),
    ({"unit_value": -1}, "unit_value"), ({"unit_value": 12000.5}, "unit_value"), ({"unit_value": "12000"}, "unit_value"),
    ({"unit_value": 10**14}, "unit_value"),
    ({"type": "OTHER"}, "type"), ({"item_name": "  "}, "item_name"), ({"item_name": "x" * 256}, "item_name"),
    ({"unit": "u" * 51}, "unit"), ({"id": "not-a-uuid"}, "id"), ({"id": "11111111-1111-4111-8111-111111111111"}, "id"),
    ({"extra": 1}, "extra"),
])
async def test_invalid_line_rejects_whole_request(client, bad, field):
    shop = await shop_with_cash(client)
    items = [line("Hợp lệ"), {**line("Lỗi"), **bad}]

    res = await put(client, shop["admin"], items)

    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"
    assert any(f.startswith(f"items.1.{field}") for f in fields_of(res)), fields_of(res)
    assert await stored(shop) == 0 and await audits(shop) == 0


@pytest.mark.parametrize("good", [{"quantity": "0.001"}, {"quantity": "999999999999999.999", "unit_value": 0},
                                  {"unit_value": 0}, {"item_name": "x" * 255}, {"unit": "u" * 50},
                                  {"quantity": 10.5}])
async def test_valid_boundaries(client, good):
    shop = await shop_with_cash(client)
    res = await put(client, shop["admin"], [{**line(), **good}])
    assert res.status_code == 200, res.text


async def test_duplicate_id_in_request_is_400(client):
    shop = await shop_with_cash(client)
    one = line("A")
    res = await put(client, shop["admin"], [one, {**line("B"), "id": one["id"]}])
    assert res.status_code == 400 and "items.1.id" in fields_of(res) and await stored(shop) == 0


async def test_duplicate_name_same_type_is_400_other_type_is_fine(client):
    shop = await shop_with_cash(client)
    bad = await put(client, shop["admin"], [line("Gạo"), line("  gạo ")])
    ok = await put(client, shop["admin"], [line("Gạo"), line("Gạo", kind="MACHINE")])
    assert bad.status_code == 400 and "items.1.item_name" in fields_of(bad)
    assert ok.status_code == 200


async def test_missing_items_key_is_400(client):
    shop = await shop_with_cash(client)
    res = await client.put(URL.format(DAY), headers=shop["admin"], json={})
    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"


# ---------------------------------------------------------------- year lock
@pytest.mark.parametrize("status", ["FINALIZED", "SUBMITTED"])
@pytest.mark.parametrize("period_no", [1, 4])
async def test_closed_declaration_of_any_quarter_blocks_change(client, status, period_no):
    shop = await shop_with_cash(client)
    old = line("Cũ")
    await put(client, shop["admin"], [old])
    await insert_declaration(shop, status=status, period_no=period_no)
    before = await audits(shop)

    res = await put(client, shop["admin"], [old, line("Mới")])

    assert res.status_code == 409 and res.json()["code"] == "TAX_PERIOD_FINALIZED"
    assert res.json()["details"] == {"tax_year": 2026}
    assert await stored(shop) == 1 and await audits(shop) == before


async def test_same_body_in_closed_year_is_still_200(client):
    shop = await shop_with_cash(client)
    items = example()
    await put(client, shop["admin"], items)
    await insert_declaration(shop, status="FINALIZED", period_no=2)
    assert (await put(client, shop["admin"], items)).status_code == 200


async def test_draft_other_year_and_other_store_do_not_lock(client):
    shop, other = await shop_with_cash(client), await shop_with_cash(client)
    await insert_declaration(shop, status="DRAFT", period_no=1)
    await insert_declaration(shop, status="FINALIZED", period_no=1, year=2027)
    await insert_declaration(other, status="FINALIZED", period_no=1)
    assert (await put(client, shop["admin"], [line()])).status_code == 200


async def test_draft_amendment_reopens_the_year_and_finalized_amendment_closes_it_again(client):
    shop = await shop_with_cash(client)
    first = await insert_declaration(shop, status="FINALIZED", period_no=1)
    await insert_declaration(shop, status="DRAFT", period_no=1, amendment_no=1, supersedes_id=first)
    assert (await put(client, shop["admin"], [line()])).status_code == 200
    await insert_declaration(shop, status="FINALIZED", period_no=2)
    assert (await put(client, shop["admin"], [line("Khác")])).status_code == 409


async def test_get_stays_readable_in_closed_year(client):
    shop = await shop_with_cash(client)
    await put(client, shop["admin"], example())
    await insert_declaration(shop, status="FINALIZED", period_no=1)
    assert (await get(client, shop["admin"])).json()["total_amount"] == 5_209_325


# ---------------------------------------------------------------- concurrency
async def test_two_puts_same_day_last_writer_wins_without_mixing(client):
    shop = await shop_with_cash(client)
    first = [line("Một", "1", 100), line("Hai", "2", 200)]
    second = [line("Ba", "3", 300)]

    results = await asyncio.gather(put(client, shop["admin"], first), put(client, shop["admin"], second))

    assert [r.status_code for r in results] == [200, 200]
    names = sorted(i["item_name"] for i in (await get(client, shop["admin"])).json()["items"])
    assert names in (["Hai", "Một"], ["Ba"])
    assert await audits(shop) == 2


async def test_same_ids_racing_from_two_stores_one_wins_one_409(client):
    a, b = await shop_with_cash(client), await shop_with_cash(client)
    shared = line("Chung")

    results = await asyncio.gather(put(client, a["admin"], [shared]), put(client, b["admin"], [shared]))

    assert sorted(r.status_code for r in results) == [200, 409]
    assert await stored(a) + await stored(b) == 1


# ---------------------------------------------------------------- BK_HTK reads what was saved (AC-OI-23)
async def test_saved_rows_show_up_in_bk_htk(client):
    shop = await shop_with_cash(client)
    other = await shop_with_cash(client)
    await put(client, other["admin"], [line("Hàng của B", "1", 777)])
    await put(client, shop["admin"], example())

    res = await get_book(client, shop["admin"], "BK_HTK", DAY, DAY)

    assert res.status_code == 200
    values = {r["description"]: r["value"] for r in rows_of(res, "DATA")}
    assert values == {"Gạo ST25": 126_000, "Nước mắm": 83_325, "Tủ lạnh": 5_000_000}
    (grand,) = rows_of(res, "TOTAL")
    assert grand["value"] == 5_209_325

    await put(client, shop["admin"], [example()[0]])                         # replaced: BK_HTK follows
    again = await get_book(client, shop["admin"], "BK_HTK", DAY, DAY)
    assert [r["description"] for r in rows_of(again, "DATA")] == ["Gạo ST25"]
